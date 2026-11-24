package kr.ac.ssu.learningschedule.feature.account.data.repository

import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Process restart is simulated with a fresh AuthRepositoryImpl sharing only the durable flag. */
class PendingLogoutRecoveryTest {
    @Test
    fun crashBetweenRoomAndSemesterCleanup_recoversBeforeSameUserCanLogin() {
        val diskCheckpoint = MemoryCheckpoint()
        var personalCleanupInvocations = 0
        var roomRows = true
        var selectedSemester = true
        val first = AuthRepositoryImpl(
            source = ImmediateSource(),
            clearPersonalData = { _ ->
                // Simulate a process killed after Room commit but before DataStore clear/callback.
                roomRows = false
                personalCleanupInvocations++
            },
            pendingLogoutCheckpoint = diskCheckpoint
        )
        first.login("synthetic-A", "synthetic-password")
        assertEquals(AuthStatus.AUTHENTICATED, first.state.value.status)
        first.logout()
        assertTrue(diskCheckpoint.pending)
        assertNull(first.state.value.session)
        assertTrue(first.state.value.isCleaningUp)
        assertFalse(roomRows)
        assertTrue(selectedSemester)
        assertEquals(1, personalCleanupInvocations)

        // No process-local authenticated state or LMS cookie survives this recreation.
        val newSource = ImmediateSource()
        val recovered = AuthRepositoryImpl(
            source = newSource,
            clearPersonalData = { callback ->
                roomRows = false
                selectedSemester = false
                callback(true)
            },
            pendingLogoutCheckpoint = diskCheckpoint
        )
        assertTrue(recovered.state.value.isCleaningUp)
        assertEquals(AuthStatus.SIGNED_OUT, recovered.state.value.status)
        assertEquals(0, newSource.loginCalls)

        recovered.resumeInterruptedCleanup()
        assertFalse(recovered.state.value.isCleaningUp)
        assertFalse(diskCheckpoint.pending)
        assertFalse(roomRows)
        assertFalse(selectedSemester)
        assertEquals(0, newSource.logoutCalls) // No stale LMS singleton session to log out.

        recovered.login("synthetic-A", "new-synthetic-password")
        assertEquals(1, newSource.loginCalls)
        assertEquals(AuthStatus.AUTHENTICATED, recovered.state.value.status)
    }

    @Test
    fun failedRecoveryKeepsCheckpointAndBlocksAuthenticationUntilCleanupRetry() {
        val diskCheckpoint = MemoryCheckpoint(initialPending = true)
        var attempts = 0
        val newSource = ImmediateSource()
        val repository = AuthRepositoryImpl(
            source = newSource,
            clearPersonalData = { callback ->
                attempts += 1
                callback(attempts >= 2)
            },
            pendingLogoutCheckpoint = diskCheckpoint
        )
        repository.resumeInterruptedCleanup()
        assertTrue(diskCheckpoint.pending)
        assertTrue(repository.state.value.isCleaningUp)
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)

        repository.logout() // LoginScreen retry button invokes logout; retry local only.
        assertEquals(0, newSource.loginCalls)
        assertEquals(0, newSource.logoutCalls)
        assertFalse(repository.state.value.isCleaningUp)
        assertFalse(diskCheckpoint.pending)
        assertEquals(2, attempts)

        repository.login("synthetic-A", "synthetic-password")
        assertEquals(1, newSource.loginCalls)
    }

    @Test
    fun failedCheckpointEraseIsFailClosedUntilRetry() {
        val diskCheckpoint = MemoryCheckpoint(initialPending = true)
        diskCheckpoint.failErase = true
        val newSource = ImmediateSource()
        val repository = AuthRepositoryImpl(
            source = newSource,
            clearPersonalData = { it(true) },
            pendingLogoutCheckpoint = diskCheckpoint
        )
        repository.resumeInterruptedCleanup()
        assertTrue(repository.state.value.isCleaningUp)
        assertTrue(diskCheckpoint.pending)
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        diskCheckpoint.failErase = false
        repository.logout() // Retry button must bypass a non-existent post-reboot LMS session.
        assertEquals(0, newSource.loginCalls)
        assertFalse(repository.state.value.isCleaningUp)
        repository.login("synthetic-A", "synthetic-password")
        assertEquals(AuthStatus.AUTHENTICATED, repository.state.value.status)
    }

    @Test
    fun successfulNormalLogoutClearsMarkerAfterBothLocalCleanups() {
        val diskCheckpoint = MemoryCheckpoint()
        var finishCleanup: ((Boolean) -> Unit)? = null
        val repository = AuthRepositoryImpl(
            source = ImmediateSource(),
            clearPersonalData = { finishCleanup = it },
            pendingLogoutCheckpoint = diskCheckpoint
        )
        repository.login("synthetic-A", "synthetic-password")
        repository.logout()
        assertTrue(diskCheckpoint.pending)
        assertTrue(repository.state.value.isCleaningUp)
        requireNotNull(finishCleanup)(true)
        assertFalse(diskCheckpoint.pending)
        assertFalse(repository.state.value.isCleaningUp)
    }

    @Test
    fun failedInitialCheckpointCommitBlocksAllCleanupAndNewLoginsUntilRetry() {
        val disk = MemoryCheckpoint().apply { failWrite = true }
        val source = ImmediateSource()
        var localCleanups = 0
        val repository = AuthRepositoryImpl(
            source = source,
            clearPersonalData = { localCleanups++; it(true) },
            pendingLogoutCheckpoint = disk
        )
        repository.login("synthetic-A", "synthetic-password")
        assertEquals(AuthStatus.AUTHENTICATED, repository.state.value.status)

        repository.logout()
        assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
        assertNull(repository.state.value.session)
        assertTrue(repository.state.value.isCleaningUp)
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        assertFalse(disk.pending)
        assertEquals(0, source.logoutCalls)
        assertEquals(0, localCleanups)

        repository.login("synthetic-B", "synthetic-password")
        assertEquals(1, source.loginCalls) // No login while the checkpoint is not durable.
        assertEquals(0, source.logoutCalls)
        assertEquals(0, localCleanups)

        disk.failWrite = false
        repository.logout() // Retry from the existing cleanup barrier.
        assertEquals(1, source.logoutCalls)
        assertEquals(1, localCleanups)
        assertFalse(repository.state.value.isCleaningUp)
        assertFalse(disk.pending)
        repository.login("synthetic-B", "synthetic-password")
        assertEquals(2, source.loginCalls)
    }

    @Test
    fun throwingCheckpointCommitAlsoFailsClosed() {
        val disk = MemoryCheckpoint().apply { throwOnWrite = true }
        val source = ImmediateSource()
        var localCleanups = 0
        val repository = AuthRepositoryImpl(
            source = source,
            clearPersonalData = { localCleanups++; it(true) },
            pendingLogoutCheckpoint = disk
        )
        repository.logout()
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        assertTrue(repository.state.value.isCleaningUp)
        assertEquals(0, source.logoutCalls)
        assertEquals(0, localCleanups)

        disk.throwOnWrite = false
        repository.logout()
        assertEquals(1, source.logoutCalls)
        assertEquals(1, localCleanups)
        assertFalse(repository.state.value.isCleaningUp)
    }

    @Test
    fun checkpointReadErrorAtColdStartRequiresSuccessfulCommitBeforeRecovery() {
        val disk = MemoryCheckpoint().apply { failRead = true; failWrite = true }
        val source = ImmediateSource()
        var localCleanups = 0
        val repository = AuthRepositoryImpl(
            source = source,
            clearPersonalData = { localCleanups++; it(true) },
            pendingLogoutCheckpoint = disk
        )
        assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
        assertTrue(repository.state.value.isCleaningUp)
        repository.resumeInterruptedCleanup()
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        assertEquals(0, source.logoutCalls)
        assertEquals(0, localCleanups)

        disk.failRead = false
        disk.failWrite = false
        repository.logout()
        assertEquals(0, source.logoutCalls) // No stale LMS session exists after process death.
        assertEquals(1, localCleanups)
        assertFalse(repository.state.value.isCleaningUp)
    }

    @Test
    fun localCleanupFailureRetriesLocallyWithoutRepeatingSuccessfulLmsLogout() {
        val disk = MemoryCheckpoint()
        val source = ImmediateSource()
        var localCleanups = 0
        val repository = AuthRepositoryImpl(
            source = source,
            clearPersonalData = {
                localCleanups++
                it(localCleanups >= 2)
            },
            pendingLogoutCheckpoint = disk
        )
        repository.login("synthetic-A", "synthetic-password")
        repository.logout()
        assertEquals(1, source.logoutCalls)
        assertEquals(1, localCleanups)
        assertTrue(repository.state.value.isCleaningUp)
        assertTrue(disk.pending)

        repository.logout()
        assertEquals(1, source.logoutCalls) // The remote session was already invalidated.
        assertEquals(2, localCleanups)
        assertFalse(repository.state.value.isCleaningUp)
        assertFalse(disk.pending)
    }

    @Test
    fun failedLoginAlsoRequiresDurableMarkerBeforeCleanup() {
        val disk = MemoryCheckpoint().apply { failWrite = true }
        var logouts = 0
        val source = object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
                completion(AuthFailure.REJECTED)
            }
            override fun logout(completion: (Boolean) -> Unit) {
                logouts++
                completion(true)
            }
        }
        var localCleanups = 0
        val repository = AuthRepositoryImpl(
            source = source,
            clearPersonalData = { localCleanups++; it(true) },
            pendingLogoutCheckpoint = disk
        )
        repository.login("synthetic-A", "synthetic-password")
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        assertTrue(repository.state.value.isCleaningUp)
        assertEquals(0, logouts)
        assertEquals(0, localCleanups)

        disk.failWrite = false
        repository.logout()
        assertEquals(1, logouts)
        assertEquals(1, localCleanups)
        assertFalse(repository.state.value.isCleaningUp)
    }

    private class MemoryCheckpoint(initialPending: Boolean = false) : PendingLogoutCheckpoint {
        var pending = initialPending
        var failErase = false
        var failRead = false
        var failWrite = false
        var throwOnWrite = false
        override fun isPending(): Boolean {
            if (failRead) throw IllegalStateException("synthetic read failure")
            return pending
        }
        override fun markPending(): Boolean {
            if (throwOnWrite) throw IllegalStateException("synthetic commit failure")
            if (failWrite) return false
            pending = true
            return true
        }
        override fun clearPending(): Boolean {
            if (failErase) return false
            pending = false
            return true
        }
    }

    private class ImmediateSource : AuthDataSource {
        var loginCalls = 0
        var logoutCalls = 0
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
            loginCalls++
            completion(null)
        }
        override fun logout(completion: (Boolean) -> Unit) {
            logoutCalls++
            completion(true)
        }
    }
}
