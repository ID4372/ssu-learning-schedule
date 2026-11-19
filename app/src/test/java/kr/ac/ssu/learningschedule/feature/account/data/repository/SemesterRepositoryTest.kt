package kr.ac.ssu.learningschedule.feature.account.data.repository

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SemesterRepositoryTest {
    private val a = SemesterOption(11, "합성 학기 A")
    private val b = SemesterOption(22, "합성 학기 B")

    @Test fun normalListAndEmptyAreDifferentFromFailure() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent()
        fixture.source.finish(listOf(a, b)); runCurrent()
        assertEquals(SemesterListStatus.READY, fixture.repository.state.value.listStatus)
        assertEquals(listOf(a, b), fixture.repository.state.value.options)
        val retry = launch { fixture.repository.refresh() }; runCurrent()
        fixture.source.finish(emptyList()); retry.join()
        assertEquals(SemesterListStatus.EMPTY, fixture.repository.state.value.listStatus)
        assertNull(fixture.repository.state.value.failure)
    }

    @Test fun networkFailureCanRetryAndExpiredSessionReturnsToLogin() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent()
        fixture.source.fail(SemesterFailure.NETWORK); runCurrent()
        assertEquals(SemesterFailure.NETWORK, fixture.repository.state.value.failure)
        val retry = launch { fixture.repository.refresh() }; runCurrent()
        fixture.source.finish(listOf(a)); retry.join()
        assertEquals(SemesterListStatus.READY, fixture.repository.state.value.listStatus)
        val expired = launch { fixture.repository.refresh() }; runCurrent()
        fixture.source.fail(SemesterFailure.EXPIRED); expired.join(); runCurrent()
        assertNull(fixture.auth.state.value.session)
        assertEquals(AuthFailure.EXPIRED, fixture.auth.state.value.failure)
        assertNull(fixture.repository.state.value.selected)
    }

    @Test fun initialSelectionPublishesOnlyAfterDurableWriteAndSaveFailureKeepsOld() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a, b)); runCurrent()
        val gate = CompletableDeferred<Unit>()
        fixture.store.writeGate = gate
        val saving = launch { fixture.repository.select(a) }; runCurrent()
        assertTrue(fixture.repository.state.value.isSaving)
        assertNull(fixture.repository.state.value.selected)
        gate.complete(Unit); saving.join()
        assertEquals(a, fixture.store.value)
        assertEquals(a, fixture.repository.state.value.selected)
        fixture.store.failWrite = true
        fixture.repository.select(b)
        assertEquals(a, fixture.repository.state.value.selected)
        assertEquals(a, fixture.store.value)
        assertEquals(SemesterFailure.SAVE, fixture.repository.state.value.failure)
    }

    @Test fun sameUserReentryRestoresButDifferentUserDoesNotSeeStoredSelection() = runTest {
        val store = FakeStore()
        val first = Fixture(backgroundScope, store)
        first.login(); runCurrent(); first.source.finish(listOf(a)); runCurrent(); first.repository.select(a)
        // A new process-local auth owner, as on process re-entry (no logout occurred).
        val reentered = Fixture(backgroundScope, store)
        reentered.login(); runCurrent()
        assertEquals(a, reentered.repository.state.value.selected)
        val otherUser = Fixture(backgroundScope, store)
        otherUser.login("synthetic-B"); runCurrent()
        assertNull(otherUser.repository.state.value.selected)
    }

    @Test fun aToBToARejectsFirstAAndAcceptsOnlyNewARequest() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a, b)); runCurrent()
        fixture.repository.select(a)
        val oldA = requireNotNull(fixture.repository.beginRequest("fake-original"))
        fixture.repository.select(b)
        fixture.repository.select(a)
        val newA = requireNotNull(fixture.repository.beginRequest("fake-original"))
        var commits = 0
        assertFalse(fixture.repository.commitIfCurrent(oldA) { commits++ })
        assertTrue(fixture.repository.commitIfCurrent(newA) { commits++ })
        assertEquals(1, commits)
        assertNotEquals(oldA.selectionGeneration, newA.selectionGeneration)
    }

    @Test fun outOfOrderListAndDuplicateCallbackCannotOverwriteLatest() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent()
        val old = fixture.source.callbacks.last()
        val retry = launch { fixture.repository.refresh() }; runCurrent()
        fixture.source.finish(listOf(b)); retry.join()
        old(SemesterListResult(listOf(a))); runCurrent()
        old(SemesterListResult(failure = SemesterFailure.EXPIRED)); runCurrent()
        assertEquals(listOf(b), fixture.repository.state.value.options)
        assertNotNull(fixture.auth.state.value.session)
    }

    @Test fun logoutErasesSelectionAndRejectsOldRequestsEvenAfterSameUserRelogin() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a)); runCurrent(); fixture.repository.select(a)
        val old = requireNotNull(fixture.repository.beginRequest("fake-original"))
        fixture.auth.logout(); runCurrent()
        assertNull(fixture.store.value)
        assertNull(fixture.repository.state.value.selected)
        fixture.login(); runCurrent()
        assertNull(fixture.repository.state.value.selected)
        assertFalse(fixture.repository.commitIfCurrent(old) { fail("Old session committed") })
        fixture.auth.logout(); runCurrent(); fixture.login("synthetic-B"); runCurrent()
        assertNull(fixture.repository.state.value.selected)
    }

    @Test fun logoutDuringWriteBlocksNextLoginUntilEraseAndLateResponseIsDiscarded() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a, b)); runCurrent()
        val refresh = launch { fixture.repository.refresh() }; runCurrent()
        val late = fixture.source.callbacks.last()
        val gate = CompletableDeferred<Unit>()
        fixture.store.writeGate = gate
        val save = launch { fixture.repository.select(a) }; runCurrent()
        fixture.auth.logout()
        fixture.login("synthetic-B")
        assertNull(fixture.auth.state.value.session)
        assertTrue(fixture.auth.state.value.isCleaningUp)
        gate.complete(Unit); save.join(); runCurrent()
        late(SemesterListResult(listOf(b))); refresh.join(); runCurrent()
        assertNull(fixture.store.value)
        fixture.login("synthetic-B"); runCurrent()
        assertEquals("synthetic-B", fixture.auth.state.value.session?.studentNumber)
        assertTrue(fixture.repository.state.value.options.isEmpty())
    }

    @Test fun cancellationAndConcurrentSelectionsKeepDiskAndActiveStateInOrder() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a, b)); runCurrent()
        val gate = CompletableDeferred<Unit>()
        fixture.store.writeGate = gate
        val first = launch { fixture.repository.select(a) }; runCurrent()
        val second = launch { fixture.repository.select(b) }; runCurrent()
        first.cancel()
        gate.complete(Unit); first.join(); second.join()
        assertEquals(listOf(a, b), fixture.store.writes)
        assertEquals(b, fixture.store.value)
        assertEquals(b, fixture.repository.state.value.selected)
    }

    @Test fun originalFetchFailureDoesNotRollbackSavedSelectionOrExposeAnotherScope() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a, b)); runCurrent()
        fixture.repository.select(a)
        val old = requireNotNull(fixture.repository.beginRequest("fake-original"))
        fixture.repository.select(b)
        val current = requireNotNull(fixture.repository.beginRequest("fake-original"))
        var fakeFailure = false
        assertFalse(fixture.repository.commitIfCurrent(old) { fail("Wrong-semester data exposed") })
        assertTrue(fixture.repository.commitIfCurrent(current) { fakeFailure = true })
        assertTrue(fakeFailure)
        assertEquals(b, fixture.repository.state.value.selected)
        assertEquals(b, fixture.store.value)
    }

    @Test fun eraseFailureBlocksLoginUntilCleanupRetryAndDuplicateLogoutCannotEraseNextUser() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.login(); runCurrent(); fixture.source.finish(listOf(a)); runCurrent(); fixture.repository.select(a)
        fixture.store.failClear = true
        fixture.auth.logout(); runCurrent()
        assertEquals(AuthFailure.CLEANUP, fixture.auth.state.value.failure)
        fixture.login("synthetic-B"); assertNull(fixture.auth.state.value.session)
        fixture.store.failClear = false
        fixture.auth.logout(); runCurrent()
        fixture.login("synthetic-B"); runCurrent()
        assertNotNull(fixture.auth.state.value.session)
    }

    @Test fun readFailureIsNotMisreportedAsUnselectedAndInvalidIdsCannotBeSaved() = runTest {
        val fixture = Fixture(backgroundScope)
        fixture.store.failRead = true
        fixture.login(); runCurrent()
        assertEquals(SemesterFailure.READ, fixture.repository.state.value.failure)
        fixture.store.failRead = false
        val retry = launch { fixture.repository.refresh() }; runCurrent()
        fixture.source.finish(listOf(a, a, SemesterOption(null, null))); retry.join()
        assertTrue(fixture.repository.state.value.options.none { it.isSelectable })
        fixture.repository.select(a)
        assertEquals(SemesterFailure.INVALID_SELECTION, fixture.repository.state.value.failure)
        assertNull(fixture.store.value)
    }

    private class Fixture(scope: CoroutineScope, val store: FakeStore = FakeStore()) {
        val source = FakeSource()
        lateinit var repository: SemesterRepositoryImpl
        val auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        }) { completion ->
            scope.launch {
                val success = try { repository.clearForLogout(); true } catch (_: Exception) { false }
                completion(success)
            }
        }
        init { repository = SemesterRepositoryImpl(auth, source, store, scope) }
        fun login(user: String = "synthetic-A") { auth.login(user, "synthetic-password") }
    }

    private class FakeSource : SemesterDataSource {
        val callbacks = mutableListOf<(SemesterListResult) -> Unit>()
        override fun getTerms(completion: (SemesterListResult) -> Unit) { callbacks.add(completion) }
        fun finish(options: List<SemesterOption>) = callbacks.last()(SemesterListResult(options))
        fun fail(failure: SemesterFailure) = callbacks.last()(SemesterListResult(failure = failure))
    }

    private class FakeStore : SelectedSemesterStore {
        var owner: String? = null
        var value: SemesterOption? = null
        var failWrite = false
        var failRead = false
        var failClear = false
        var writeGate: CompletableDeferred<Unit>? = null
        val writes = mutableListOf<SemesterOption>()
        override suspend fun read(studentNumber: String): SemesterOption? {
            if (failRead) throw IOException()
            return if (studentNumber == owner) value else null
        }
        override suspend fun write(studentNumber: String, option: SemesterOption) {
            writeGate?.await()
            if (failWrite) throw IOException()
            owner = studentNumber; value = option; writes.add(option)
        }
        override suspend fun clear() {
            if (failClear) throw IOException()
            owner = null; value = null
        }
    }
}
