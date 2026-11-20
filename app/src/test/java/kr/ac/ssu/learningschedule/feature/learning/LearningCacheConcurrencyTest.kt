package kr.ac.ssu.learningschedule.feature.learning

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.learning.data.cache.*
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

/** Gates exercise the production account/semester barriers. Real SQL is tested on Android. */
@OptIn(ExperimentalCoroutinesApi::class)
class LearningCacheConcurrencyTest {
    private val a = SemesterOption(11, "Synthetic A")
    private val b = SemesterOption(22, "Synthetic B")
    private fun result() = LearningRemoteResult(listOf(RemoteLearningCourse(10, 11, "Synthetic", false,
        listOf(RemoteLearningItem("assignment", 1, null, null, "Synthetic", null,
            LearningDeadlines(null, null, null, null, null))))))

    private class ControlledCache : LearningCache {
        val records = MutableStateFlow<Map<String, LearningState>>(emptyMap())
        var writeGate: CompletableDeferred<Unit>? = null
        val entered = CompletableDeferred<Unit>()
        var failWrite = false
        var failRead = false
        var writes = 0
        var startedSaves = 0
        override fun observe(scope: CacheScope) = records.map { it[scope.key] }.distinctUntilChanged()
        override suspend fun read(scope: CacheScope): LearningState? {
            if (failRead) throw java.io.IOException("synthetic")
            return records.value[scope.key]
        }
        override suspend fun save(scope: CacheScope, state: LearningState, completeCourses: Set<Int>,
            courseIds: Set<Int>, attemptedAt: Long, succeededAt: Long) {
            startedSaves++
            entered.complete(Unit)
            writeGate?.await()
            if (failWrite) throw java.io.IOException("synthetic")
            writes++
            val old = records.value[scope.key]
            records.value = records.value + (scope.key to LearningState(query = state.query,
                status = state.status, entries = if (state.failure == null) state.entries else old?.entries.orEmpty(),
                failure = state.failure,
                succeededAt = if (state.failure == null) succeededAt else old?.succeededAt,
                attemptedAt = attemptedAt))
        }
    }

    private inner class Fixture(scope: CoroutineScope) {
        val cache = ControlledCache()
        val calls = mutableListOf<(LearningRemoteResult) -> Unit>()
        var selected: SemesterOption? = null
        var failDelete = false
        val events = mutableListOf<String>()
        val auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        }) { completion -> scope.launch {
            try {
                semesters.clearForLogout {
                    if (failDelete) throw java.io.IOException("synthetic")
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
        var time = 1000L
        val repository = LearningRepositoryImpl(auth, semesters,
            LearningRemoteDataSource { _, _, _, completion -> calls += completion }, scope,
            cache = cache, now = { time++ })
        suspend fun login(user: String = "synthetic-A") {
            auth.login(user, "synthetic")
            yield(); semesters.refresh(); semesters.select(a)
        }
    }

    @Test fun cacheRestoresOnSemesterAtoBtoAAndRepositoryRecreation() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val job = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result()); job.join(); runCurrent()
        val saved = f.repository.state.value.succeededAt
        f.semesters.select(b); runCurrent()
        assertTrue(f.repository.state.value.entries.isEmpty())
        f.semesters.select(a); runCurrent()
        assertEquals(1, f.repository.state.value.entries.size)
        assertEquals(saved, f.repository.state.value.succeededAt)
        val recreated = LearningRepositoryImpl(f.auth, f.semesters,
            LearningRemoteDataSource { _, _, _, _ -> fail("Unexpected network") }, backgroundScope, cache = f.cache)
        runCurrent()
        assertEquals(1, recreated.state.value.entries.size)
        assertEquals(saved, recreated.state.value.succeededAt)
        assertTrue(recreated.state.value.isFromCache)
    }

    @Test fun logoutBeforeResponseAndNewAccountCannotWriteOldSession() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val old = launch { f.repository.refresh() }; runCurrent()
        f.auth.logout(); runCurrent(); f.login("synthetic-B"); runCurrent()
        f.calls.last()(result()); old.join(); runCurrent()
        assertEquals(0, f.cache.writes)
        assertEquals("synthetic-B", f.auth.state.value.session!!.studentNumber)
        assertTrue(f.repository.state.value.entries.isEmpty())
    }

    @Test fun logoutDuringSaveWaitsForTransactionThenErasesAndBlocksLogin() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        f.cache.writeGate = CompletableDeferred()
        val job = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result())
        while (!f.cache.entered.isCompleted) yield()
        f.auth.logout(); runCurrent()
        assertTrue(f.auth.state.value.isCleaningUp)
        f.auth.login("synthetic-B", "synthetic"); runCurrent()
        assertNull(f.auth.state.value.session)
        assertTrue(f.events.isEmpty())
        f.cache.writeGate!!.complete(Unit); job.join(); runCurrent()
        assertEquals(listOf("delete"), f.events)
        assertTrue(f.cache.records.value.isEmpty())
        assertTrue(f.repository.state.value.entries.isEmpty())
        f.login("synthetic-B"); runCurrent()
        assertTrue(f.repository.state.value.entries.isEmpty())
    }

    @Test fun cleanupFailureBlocksNewLoginUntilDeletionRetry() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        f.failDelete = true; f.auth.logout(); runCurrent()
        f.auth.login("synthetic-B", "synthetic"); runCurrent()
        assertNull(f.auth.state.value.session)
        assertTrue(f.auth.state.value.isCleaningUp)
        f.failDelete = false; f.auth.logout(); runCurrent()
        f.login("synthetic-B"); runCurrent()
        assertEquals("synthetic-B", f.auth.state.value.session!!.studentNumber)
    }

    @Test fun semesterAtoBtoARejectsOldGenerationFromRoom() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val old = launch { f.repository.refresh() }; runCurrent()
        f.semesters.select(b); runCurrent(); f.semesters.select(a); runCurrent()
        f.calls.last()(result()); old.join(); runCurrent()
        assertEquals(0, f.cache.writes)
        assertTrue(f.cache.records.value.isEmpty())
    }

    @Test fun sameQueryCoalescesAndComparisonRejectsOlderTodoSave() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val old = launch { f.repository.refresh() }; runCurrent()
        f.repository.refresh(); assertEquals(1, f.calls.size)
        val recent = launch { f.repository.refresh(LearningQuery.SUBJECTS_COMPARISON) }; runCurrent()
        f.calls[1](LearningRemoteResult()); recent.join(); runCurrent()
        f.calls[0](result()); old.join(); runCurrent()
        assertEquals(1, f.cache.writes)
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
        assertEquals(LearningQuery.SUBJECTS_COMPARISON, f.repository.state.value.query)
    }

    @Test fun failedStorageCannotPublishSuccessOrAdvanceClockAndCanRetry() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val first = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); first.join(); runCurrent()
        val previous = f.repository.state.value
        f.cache.failWrite = true
        val next = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(LearningRemoteResult()); next.join(); runCurrent()
        assertEquals(LearningFailure.STORAGE, f.repository.state.value.failure)
        assertEquals(previous.succeededAt, f.repository.state.value.succeededAt)
        assertEquals(1, f.repository.state.value.entries.size)
        f.cache.failWrite = false
        val retry = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(LearningRemoteResult()); retry.join(); runCurrent()
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun cacheObservationReadFailureRetainsVisibleSuccessAndRefreshCanRecover() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val first = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(result()); first.join(); runCurrent()
        val before = f.repository.state.value
        f.cache.failRead = true
        f.cache.records.value = f.cache.records.value.mapValues { (_, saved) ->
            LearningState(query = saved.query, status = saved.status, entries = saved.entries,
                succeededAt = saved.succeededAt, attemptedAt = 9000)
        }
        runCurrent()
        assertEquals(LearningFailure.STORAGE, f.repository.state.value.failure)
        assertEquals(before.succeededAt, f.repository.state.value.succeededAt)
        assertEquals(1, f.repository.state.value.entries.size)
        f.cache.failRead = false
        val retry = launch { f.repository.refresh() }; runCurrent(); f.calls.last()(LearningRemoteResult()); retry.join(); runCurrent()
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun refreshAdmissionReadFailurePreservesSuccessMetadataAndDoesNotFetch() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val first = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result()); first.join(); runCurrent()
        val before = f.repository.state.value
        assertNotNull(before.succeededAt)
        assertNotNull(before.attemptedAt)
        f.cache.failRead = true
        f.repository.refresh(); runCurrent()
        val failed = f.repository.state.value
        assertEquals(LearningFailure.STORAGE, failed.failure)
        assertEquals(before.entries, failed.entries)
        assertEquals(before.succeededAt, failed.succeededAt)
        assertEquals(before.attemptedAt, failed.attemptedAt)
        assertEquals(before.courseSucceededAt, failed.courseSucceededAt)
        assertEquals(1, f.calls.size)
        assertEquals(1, f.cache.writes)
        f.cache.failRead = false
        val retry = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(LearningRemoteResult()); retry.join(); runCurrent()
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun leavingDuringCacheSaveFinishesTransactionAndReentryCanRefresh() = runTest {
        val f = Fixture(backgroundScope); f.login(); runCurrent()
        val first = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(result()); first.join(); runCurrent()
        val previous = f.repository.state.value
        f.cache.writeGate = CompletableDeferred()
        val cancelled = launch { f.repository.refresh() }; runCurrent()
        f.calls.last()(LearningRemoteResult())
        while (f.cache.startedSaves < 2) yield()
        assertEquals(LearningStatus.LOADING, f.repository.state.value.status)
        cancelled.cancel(); runCurrent()
        // The existing semester write barrier deliberately completes an admitted transaction.
        assertFalse(cancelled.isCompleted)
        f.cache.writeGate!!.complete(Unit)
        cancelled.join(); runCurrent()
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
        assertTrue(f.repository.state.value.entries.isEmpty())
        assertTrue(requireNotNull(f.repository.state.value.succeededAt) > requireNotNull(previous.succeededAt))
        f.cache.writeGate = null
        val retry = launch { f.repository.refresh() }; runCurrent()
        assertEquals(3, f.calls.size)
        f.calls.last()(LearningRemoteResult()); retry.join(); runCurrent()
        assertEquals(LearningStatus.EMPTY, f.repository.state.value.status)
    }

    @Test fun sourceIdentityIncludesOwnerTermCourseAndNamespaceButNotTitle() {
        val scope = LearningIdentity.scope("synthetic-owner", 11, LearningQuery.TODO)
        fun entry(course: Int = 10, key: String = "assignment:1", title: String = "Same") =
            LearningEntry(course, key, kr.ac.ssu.learningschedule.core.domain.model.LearningItem(
                kr.ac.ssu.learningschedule.core.domain.model.Subject("Same"), title,
                if (key.startsWith("assignment")) kr.ac.ssu.learningschedule.core.domain.model.LearningItemType.ASSIGNMENT
                else kr.ac.ssu.learningschedule.core.domain.model.LearningItemType.VIDEO_LECTURE))
        val id = LearningIdentity.item(scope, entry())
        assertEquals(id, LearningIdentity.item(scope, entry(title = "Renamed")))
        assertNotEquals(id, LearningIdentity.item(scope, entry(course = 20)))
        assertNotEquals(id, LearningIdentity.item(scope, entry(key = "module-item:1")))
        assertNotEquals(id, LearningIdentity.item(scope.copy(owner = "another"), entry()))
        assertNotEquals(id, LearningIdentity.item(scope.copy(lmsTermId = 22), entry()))
    }
}
