package kr.ac.ssu.learningschedule.feature.timetable

import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.sync.*
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.*
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TimetableCacheConcurrencyTest {
    @Test fun structuralDiagnosticSurvivesCacheEmissionButNotRecreationOrNextSuccess() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val code = "D1-T1-H0-E0-B1-P7-I1-J1-C99"
        val request = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(TimetableRemoteResult(failure = TimetableFailure.PARSE_MISSING_HEADER,
            diagnosticCode = code)); request.join(); runCurrent()
        assertEquals(code, f.repository.state.value.diagnosticCode)
        val second = Fixture(backgroundScope, f.cache); second.login(); runCurrent()
        assertEquals(TimetableFailure.PARSE_MISSING_HEADER, second.repository.state.value.failure)
        assertNull(second.repository.state.value.diagnosticCode)
        val retry = launch { f.repository.refresh() }; runCurrent()
        assertNull(f.repository.state.value.diagnosticCode)
        f.calls.last()(result()); retry.join(); runCurrent()
        assertNull(f.repository.state.value.diagnosticCode)
    }
    private val a = SemesterOption(11, "A", semester = Semester(2026, "2\uD559\uAE30"))
    private val b = SemesterOption(22, "B", semester = Semester(2025, "1\uD559\uAE30"))
    private fun result(empty: Boolean = false) = TimetableRemoteResult(RemoteTimetable("2026", "2\uD559\uAE30",
        if (empty) emptyList() else listOf(RemoteTimetableCell("MONDAY", null, null, "Synthetic", null, "09:00-10:00", null))))

    @Test fun cacheRestoresOnRepositoryRecreationAndSameUserProcessRelogin() = runTest {
        val cache = ControlledCache()
        val first = Fixture(backgroundScope, cache)
        first.login()
        val request = launch { first.repository.refresh() }; runCurrent()
        first.calls.last()(result()); request.join(); runCurrent()
        val saved = first.repository.state.value
        val second = Fixture(backgroundScope, cache)
        second.login(); runCurrent()
        assertSame(saved.snapshot, second.repository.state.value.snapshot)
        assertEquals(saved.succeededAt, second.repository.state.value.succeededAt)
        second.semesters.select(b); runCurrent()
        assertNull(second.repository.state.value.snapshot)
        second.semesters.select(a); runCurrent()
        assertSame(saved.snapshot, second.repository.state.value.snapshot)
    }

    @Test fun failuresAndNormalEmptyPersistDifferentAttemptResults() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val success = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); success.join(); runCurrent()
        val previous = f.repository.state.value
        val failed = launch { f.repository.refresh() }; runCurrent()
        assertEquals(TimetableStatus.LOADING, f.repository.state.value.status)
        assertSame(previous.snapshot, f.repository.state.value.snapshot)
        f.calls.last()(TimetableRemoteResult(failure = TimetableFailure.NETWORK)); failed.join(); runCurrent()
        assertSame(previous.snapshot, f.repository.state.value.snapshot)
        assertEquals(previous.succeededAt, f.repository.state.value.succeededAt)
        assertEquals(SyncAttemptResult.FAILED, f.repository.state.value.attemptResult)
        assertNotNull(f.repository.state.value.attemptedAt)
        val empty = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result(true)); empty.join(); runCurrent()
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
        assertEquals(SyncAttemptResult.EMPTY, f.repository.state.value.attemptResult)
        assertNull(f.repository.state.value.failure)
        assertTrue(f.repository.state.value.snapshot!!.observations.isEmpty())
    }

    @Test fun failedDatabaseWriteNeverPublishesNetworkSuccess() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val first = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); first.join(); runCurrent()
        val previous = f.repository.state.value
        f.cache.failWrite = true
        val next = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result(true)); next.join(); runCurrent()
        assertEquals(TimetableStatus.FAILED, f.repository.state.value.status)
        assertEquals(TimetableFailure.STORAGE, f.repository.state.value.failure)
        assertSame(previous.snapshot, f.repository.state.value.snapshot)
        assertEquals(previous.succeededAt, f.repository.state.value.succeededAt)
        f.cache.failWrite = false
        val retry = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result(true)); retry.join(); runCurrent()
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun logoutBeforeWriteRejectsOldResponseAndDeletionFailureBlocksNextLoginUntilRetry() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val old = launch { f.repository.refresh() }; runCurrent()
        f.failDelete = true
        f.auth.logout(); runCurrent()
        assertNull(f.auth.state.value.session)
        assertTrue(f.auth.state.value.isCleaningUp)
        assertEquals(AuthFailure.CLEANUP, f.auth.state.value.failure)
        f.auth.login("synthetic-B", "synthetic"); runCurrent()
        assertNull(f.auth.state.value.session)
        f.calls.last()(result()); old.join(); runCurrent()
        assertEquals(0, f.cache.writeCount)
        f.failDelete = false
        f.auth.logout(); runCurrent()
        assertFalse(f.auth.state.value.isCleaningUp)
        f.auth.login("synthetic-B", "synthetic"); runCurrent()
        assertEquals("synthetic-B", f.auth.state.value.session!!.studentNumber)
        assertTrue(f.cache.records.value.isEmpty())
    }

    @Test fun logoutDuringWriteWaitsThenErasesAndCannotPublishOldUserResult() = runTest {
        val f = Fixture(backgroundScope); f.login()
        f.cache.writeGate = CompletableDeferred()
        val request = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); runCurrent()
        assertTrue(f.cache.entered.isCompleted)
        f.auth.logout(); runCurrent()
        assertNull(f.auth.state.value.session)
        assertTrue(f.auth.state.value.isCleaningUp)
        assertFalse(f.events.contains("delete"))
        f.auth.login("synthetic-B", "synthetic"); runCurrent()
        assertNull(f.auth.state.value.session)
        f.cache.writeGate!!.complete(Unit); request.join(); runCurrent()
        assertEquals(listOf("write", "delete"), f.events)
        assertTrue(f.cache.records.value.isEmpty())
        assertNull(f.repository.state.value.snapshot)
        f.auth.login("synthetic-B", "synthetic"); runCurrent(); f.semesters.select(a); runCurrent()
        assertNull(f.repository.state.value.snapshot)
    }

    @Test fun cacheReadDuringLogoutCannotRestoreOrOvertakeCleanup() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val success = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); success.join(); runCurrent()
        f.semesters.select(b); runCurrent()
        f.cache.readGate = CompletableDeferred()
        f.semesters.select(a); runCurrent()
        assertTrue(f.cache.readEntered.isCompleted)
        f.auth.logout(); runCurrent()
        assertTrue(f.auth.state.value.isCleaningUp)
        f.cache.readGate!!.complete(Unit); runCurrent()
        assertNull(f.repository.state.value.snapshot)
        assertTrue(f.cache.records.value.isEmpty())
        assertFalse(f.auth.state.value.isCleaningUp)
    }

    @Test fun sameLmsIdRebindingAndReversedRequestsCannotWriteStaleScope() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val old = launch { f.repository.refresh() }; runCurrent()
        f.semesters.bindTimetableSemester(f.semesters.state.value, Semester(2024, "1\uD559\uAE30")); runCurrent()
        f.calls.last()(result()); old.join(); runCurrent()
        assertEquals(0, f.cache.writeCount)
        assertTrue(f.cache.records.value.isEmpty())
        f.semesters.bindTimetableSemester(f.semesters.state.value, a.semester!!); runCurrent()
        val earlier = launch { f.repository.refresh() }; runCurrent()
        val latest = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result(true)); latest.join()
        f.calls[f.calls.size - 2](result()); earlier.join(); runCurrent()
        assertEquals(1, f.cache.writeCount)
        assertEquals(TimetableStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun semesterChangeDuringRestoreWaitsForBarrierAndNeverShowsOtherSemesterCache() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val success = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); success.join(); runCurrent()
        f.semesters.select(b); runCurrent()
        f.cache.readGate = CompletableDeferred()
        f.semesters.select(a); runCurrent()
        assertTrue(f.cache.readEntered.isCompleted)
        val change = launch { f.semesters.select(b) }; runCurrent()
        assertFalse(change.isCompleted)
        f.cache.readGate!!.complete(Unit)
        change.join(); runCurrent()
        assertEquals(b, f.semesters.state.value.selected)
        assertNull(f.repository.state.value.snapshot)
    }

    @Test fun failureMetadataWriteAndReadFailureAreVisibleAndRecoverable() = runTest {
        val f = Fixture(backgroundScope); f.login()
        f.cache.failRead = true
        val refresh = launch { f.repository.refresh() }; runCurrent()
        f.cache.failFailure = true
        f.calls.last()(TimetableRemoteResult(failure = TimetableFailure.NETWORK)); refresh.join(); runCurrent()
        assertEquals(TimetableFailure.STORAGE, f.repository.state.value.failure)
        assertNull(f.repository.state.value.succeededAt)
        f.cache.failRead = false; f.cache.failFailure = false
        val retry = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); retry.join(); runCurrent()
        assertEquals(TimetableStatus.READY, f.repository.state.value.status)
    }

    @Test fun newRemoteFailuresKeepTheirMeaningAndPreserveTheLastSuccessfulSnapshot() = runTest {
        val f = Fixture(backgroundScope); f.login()
        val success = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result()); success.join(); runCurrent()
        val previous = f.repository.state.value
        for (failure in TimetableFailure.entries.filter {
            it.name.startsWith("PARSE") || it == TimetableFailure.SESSION || it == TimetableFailure.TIMEOUT
        }) {
            val request = launch { f.repository.refresh() }; runCurrent()
            f.calls.last()(TimetableRemoteResult(failure = failure)); request.join(); runCurrent()
            assertEquals(failure, f.repository.state.value.failure)
            assertEquals(TimetableStatus.FAILED, f.repository.state.value.status)
            assertEquals(SyncAttemptResult.FAILED, f.repository.state.value.attemptResult)
            assertSame(previous.snapshot, f.repository.state.value.snapshot)
            assertEquals(previous.succeededAt, f.repository.state.value.succeededAt)
        }
    }

    private class ControlledCache : MemoryTimetableCache() {
        var failWrite = false
        var failRead = false
        var failFailure = false
        var writeCount = 0
        var writeGate: CompletableDeferred<Unit>? = null
        var readGate: CompletableDeferred<Unit>? = null
        val entered = CompletableDeferred<Unit>()
        val readEntered = CompletableDeferred<Unit>()
        var onWrite: () -> Unit = {}
        override suspend fun read(scope: CacheScope): CachedTimetable? {
            readGate?.let { readEntered.complete(Unit); it.await() }
            if (failRead) throw java.io.IOException()
            return super.read(scope)
        }
        override suspend fun replace(scope: CacheScope, snapshot: TimetableSnapshot, attemptedAt: Instant, succeededAt: Instant) {
            entered.complete(Unit)
            writeGate?.await()
            if (failWrite) throw java.io.IOException()
            writeCount++
            super.replace(scope, snapshot, attemptedAt, succeededAt)
            onWrite()
        }
        override suspend fun failure(scope: CacheScope, attemptedAt: Instant, failure: TimetableFailure) {
            if (failFailure) throw java.io.IOException()
            // Exercise the production wire-code boundary as well as repository ordering.
            val code = TimetableFailureCodec.encode(failure).name
            super.failure(scope, attemptedAt, TimetableFailureCodec.decode(code))
        }
    }

    private inner class Fixture(scope: CoroutineScope, val cache: ControlledCache = ControlledCache()) {
        val events = mutableListOf<String>()
        var failDelete = false
        val calls = mutableListOf<(TimetableRemoteResult) -> Unit>()
        var selected: SemesterOption? = null
        val auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        }) { completion -> scope.launch {
            try {
                semesters.clearForLogout {
                    if (failDelete) throw java.io.IOException()
                    events += "delete"
                    cache.records.value = emptyMap()
                }
                completion(true)
            } catch (_: Exception) { completion(false) }
        } }
        val semesters: SemesterRepositoryImpl = SemesterRepositoryImpl(auth, object : SemesterDataSource {
            override fun getTerms(completion: (SemesterListResult) -> Unit) = completion(SemesterListResult(listOf(a, b)))
        }, object : SelectedSemesterStore {
            override suspend fun read(studentNumber: String) = selected
            override suspend fun write(studentNumber: String, option: SemesterOption) { selected = option }
            override suspend fun clear() { selected = null }
        }, scope)
        val repository = TimetableRepositoryImpl(auth, semesters,
            TimetableRemoteDataSource { _, _, completion -> calls += completion }, scope, cache = cache)
        init { cache.onWrite = { events += "write" } }
        suspend fun login() {
            auth.login("synthetic-A", "synthetic")
            // advance by yielding to the test scheduler before selecting the fetched option
            yield()
            semesters.refresh()
            semesters.select(a)
        }
    }
}
