package kr.ac.ssu.learningschedule.feature.timetable

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.data.matching.*
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableRepositoryTest {
    private val a = SemesterOption(11, "합성 LMS A", semester = Semester(2026, "2학기"))
    private val b = SemesterOption(22, "합성 LMS B", semester = Semester(2025, "1학기"))
    private fun empty(year: String = "2026", term: String = "2학기") =
        TimetableRemoteResult(RemoteTimetable(year, term, emptyList()))
    private fun populated() = TimetableRemoteResult(RemoteTimetable("2026학년도", "2학기", listOf(
        RemoteTimetableCell("MONDAY", "1교시", "", "합성 수업", null, "09:00-10:00", null))))

    @Test fun exactSavedYearAndTermArePassedAndMissingScopeDoesNotCallApi() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent()
        f.semesters.select(a); val request = launch { f.repository.refresh() }; runCurrent()
        assertEquals(a.semester, f.calls.single().first)
        f.calls.single().second(empty()); request.join()
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
        f.semesters.select(SemesterOption(33, "연결 없음"))
        f.repository.refresh()
        assertEquals(1, f.calls.size)
        assertEquals(TimetableStatus.NEEDS_SCOPE, f.repository.state.value.status)
    }

    @Test fun responseScopeMismatchIsNotNormalEmptyAndErrorsKeepLastSuccess() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val first = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); first.join()
        val success = f.repository.state.value
        for (result in listOf(empty("2025"), TimetableRemoteResult(failure = TimetableFailure.NETWORK),
            TimetableRemoteResult(failure = TimetableFailure.SERVICE), TimetableRemoteResult())) {
            val job = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(result); job.join()
            assertEquals(TimetableStatus.FAILED, f.repository.state.value.status)
            assertSame(success.snapshot, f.repository.state.value.snapshot)
            assertEquals(success.succeededAt, f.repository.state.value.succeededAt)
        }
    }

    @Test fun aToBToAAndReversedDuplicateResponsesApplyOnlyLatestRequest() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val oldA = launch { f.repository.refresh() }; runCurrent()
        f.semesters.select(b); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        val oldB = launch { f.repository.refresh() }; runCurrent()
        f.semesters.select(a); runCurrent()
        val newA = launch { f.repository.refresh() }; runCurrent()
        f.calls[2].second(empty()); newA.join()
        f.calls[1].second(empty("2025", "1학기")); oldB.join()
        f.calls[0].second(populated()); f.calls[0].second(populated()); oldA.join()
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
        assertTrue(f.repository.state.value.snapshot!!.observations.isEmpty())
        val newer = launch { f.repository.refresh() }; runCurrent()
        val latest = launch { f.repository.refresh() }; runCurrent()
        f.calls[4].second(populated()); latest.join()
        f.calls[3].second(empty()); newer.join()
        assertEquals(TimetableStatus.READY, f.repository.state.value.status)
    }

    @Test fun logoutThenUserBAndLateExpirationCannotExposeOrExpireNewUser() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val old = launch { f.repository.refresh() }; runCurrent()
        f.auth.logout(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        f.auth.login("synthetic-B", "synthetic"); runCurrent(); f.semesters.select(a)
        val current = launch { f.repository.refresh() }; runCurrent()
        f.calls[1].second(populated()); current.join()
        f.calls[0].second(TimetableRemoteResult(failure = TimetableFailure.EXPIRED)); old.join()
        assertEquals("synthetic-B", f.auth.state.value.session!!.studentNumber)
        assertEquals(TimetableStatus.READY, f.repository.state.value.status)
    }

    @Test fun currentExpirationUsesM11ContractAndLateSuccessAfterLogoutIsDiscarded() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val job = launch { f.repository.refresh() }; runCurrent()
        f.calls[0].second(TimetableRemoteResult(failure = TimetableFailure.EXPIRED)); job.join(); runCurrent()
        assertNull(f.auth.state.value.session)
        assertEquals(AuthFailure.EXPIRED, f.auth.state.value.failure)
        assertNull(f.repository.state.value.snapshot)
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val old = launch { f.repository.refresh() }; runCurrent(); f.auth.logout()
        f.calls.last().second(populated()); old.join(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
    }

    @Test fun bindingCommitsOnlyAfterSuccessfulStoreAndRejectsOldSelection() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent()
        f.semesters.select(SemesterOption(33, "연결 없음"))
        val before = f.semesters.state.value
        f.failWrite = true
        f.semesters.bindTimetableSemester(before, Semester(2024, "여름학기"))
        assertNull(f.semesters.state.value.selected!!.semester)
        f.failWrite = false
        f.semesters.bindTimetableSemester(f.semesters.state.value, Semester(2024, "여름학기"))
        assertEquals(Semester(2024, "여름학기"), f.stored!!.semester)
        assertEquals(before.selectionGeneration + 1, f.semesters.state.value.selectionGeneration)
        f.semesters.select(b)
        f.semesters.bindTimetableSemester(before, Semester(2020, "겨울학기"))
        assertEquals(b, f.semesters.state.value.selected)
    }

    @Test fun deployedPathPreservesSessionsAndRecordsUnavailableMetadata() = runTest {
        val f = Fixture(backgroundScope); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val job = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); job.join()
        val row = f.repository.state.value.snapshot!!.observations.single()
        assertNotNull(row.session)
        assertNull(row.subject!!.lmsCourseUrl)
        assertEquals(CourseMatchStatus.UNMATCHED, row.courseMatch!!.status)
        assertTrue(CourseMatchReason.CATALOG_UNAVAILABLE in row.courseMatch.reasons)
        f.auth.logout(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
    }

    @Test fun metadataFailureAndInvalidIdsPreserveTimetableAndDoNotAttachUrls() = runTest {
        val f = Fixture(backgroundScope); f.awaitCatalog = true
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        for (invalid in listOf(false, true)) {
            val job = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
            val (context, deferred) = f.catalogCalls.last()
            if (invalid) deferred.complete(CourseCatalog(context, listOf(LmsCourseIdentity(null, 11, "합성 수업", null))))
            else deferred.completeExceptionally(java.io.IOException("synthetic"))
            job.join()
            val row = f.repository.state.value.snapshot!!.observations.single()
            assertNotNull(row.session)
            assertNull(row.subject!!.lmsCourseUrl)
            assertEquals(if (invalid) CourseMatchStatus.INVALID else CourseMatchStatus.UNMATCHED, row.courseMatch!!.status)
            assertEquals(TimetableStatus.READY, f.repository.state.value.status)
        }
    }

    @Test fun delayedCatalogCannotOverwriteNewSemesterOrNewerRequest() = runTest {
        val f = Fixture(backgroundScope); f.awaitCatalog = true
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val old = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val oldCatalog = f.catalogCalls.last()
        f.semesters.select(b); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        f.semesters.select(a); runCurrent()
        val newer = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val newerCatalog = f.catalogCalls.last()
        val latest = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(empty()); runCurrent()
        val latestCatalog = f.catalogCalls.last()
        latestCatalog.second.complete(CourseCatalog(latestCatalog.first)); latest.join()
        newerCatalog.second.complete(CourseCatalog(newerCatalog.first)); newer.join()
        oldCatalog.second.complete(CourseCatalog(oldCatalog.first)); old.join()
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun delayedCatalogFromUserADoesNotExposeDataOrExpireUserB() = runTest {
        val f = Fixture(backgroundScope); f.awaitCatalog = true
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val old = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val oldCatalog = f.catalogCalls.last()
        f.auth.logout(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        f.auth.login("synthetic-B", "synthetic"); runCurrent(); f.semesters.select(a)
        val current = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val currentCatalog = f.catalogCalls.last()
        currentCatalog.second.complete(CourseCatalog(currentCatalog.first)); current.join()
        oldCatalog.second.complete(CourseCatalog(oldCatalog.first, availability = CourseCatalogAvailability.EXPIRED)); old.join()
        assertEquals("synthetic-B", f.auth.state.value.session!!.studentNumber)
        assertEquals(TimetableStatus.READY, f.repository.state.value.status)
        assertEquals(currentCatalog.first, f.repository.state.value.context)
    }

    @Test fun currentCatalogExpirationAndSameAccountReloginInvalidateResults() = runTest {
        val f = Fixture(backgroundScope); f.awaitCatalog = true
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val expired = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val expiration = f.catalogCalls.last()
        expiration.second.complete(CourseCatalog(expiration.first, availability = CourseCatalogAvailability.EXPIRED))
        expired.join(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        assertEquals(AuthFailure.EXPIRED, f.auth.state.value.failure)
        f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        val old = launch { f.repository.refresh() }; runCurrent(); f.calls.last().second(populated()); runCurrent()
        val beforeRelogin = f.catalogCalls.last()
        f.auth.logout(); runCurrent(); f.auth.login("synthetic-A", "synthetic"); runCurrent(); f.semesters.select(a)
        beforeRelogin.second.complete(CourseCatalog(beforeRelogin.first)); old.join(); runCurrent()
        assertNull(f.repository.state.value.snapshot)
    }

    private inner class Fixture(scope: CoroutineScope) {
        var awaitCatalog = false
        val catalogCalls = mutableListOf<Pair<SemesterRequestContext, CompletableDeferred<CourseCatalog>>>()
        var stored: SemesterOption? = null
        var failWrite = false
        val calls = mutableListOf<Pair<Semester, (TimetableRemoteResult) -> Unit>>()
        val auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        })
        val semesters = SemesterRepositoryImpl(auth, object : SemesterDataSource {
            override fun getTerms(completion: (SemesterListResult) -> Unit) = completion(
                SemesterListResult(listOf(a, b, SemesterOption(33, "연결 없음"))))
        }, object : SelectedSemesterStore {
            override suspend fun read(studentNumber: String): SemesterOption? = null
            override suspend fun write(studentNumber: String, option: SemesterOption) {
                if (failWrite) throw java.io.IOException()
                stored = option
            }
            override suspend fun clear() { stored = null }
        }, scope)
        val repository = TimetableRepositoryImpl(auth, semesters,
            TimetableRemoteDataSource { semester, _, completion -> calls += semester to completion }, scope,
            CourseCatalogSource { context ->
                if (!awaitCatalog) UnavailableCourseCatalogSource.load(context)
                else {
                    val deferred = CompletableDeferred<CourseCatalog>()
                    catalogCalls += context to deferred
                    deferred.await()
                }
            }, cache = MemoryTimetableCache())
    }
}
