package kr.ac.ssu.learningschedule.feature.account.data.repository

import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.integration.lms.SessionRestoreResult

class SessionRestoreTest {
    private class Source : AuthDataSource {
        var restoreCalls = 0
        var logoutCalls = 0
        lateinit var callback: (SessionRestoreResult) -> Unit
        fun restored(identity: String?) = callback(SessionRestoreResult(identity))
        override fun restore(completion: (SessionRestoreResult) -> Unit) { restoreCalls++; callback = completion }
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
        override fun logout(completion: (Boolean) -> Unit) { logoutCalls++; completion(true) }
    }

    @Test fun startupWaitsForVerifiedIdentityAndOnlyAttemptsOnce() {
        val source = Source()
        val auth = AuthRepositoryImpl(source)
        auth.restoreSession(); auth.restoreSession()
        assertEquals(1, source.restoreCalls)
        assertEquals(AuthStatus.SIGNING_IN, auth.state.value.status)
        assertNull(auth.state.value.session)
        source.restored("synthetic-A")
        assertEquals(AuthStatus.AUTHENTICATED, auth.state.value.status)
        assertEquals("synthetic-A", auth.state.value.session!!.studentNumber)
        assertFalse(auth.state.value.toString().contains("password"))
    }

    @Test fun missingOrExpiredSnapshotAllowsManualLoginAndIgnoresDuplicateRestore() {
        val source = Source()
        val auth = AuthRepositoryImpl(source)
        auth.restoreSession(); source.restored(null)
        assertEquals(AuthStatus.SIGNED_OUT, auth.state.value.status)
        auth.login("synthetic-B", "synthetic-password")
        source.restored("synthetic-A")
        assertEquals("synthetic-B", auth.state.value.session!!.studentNumber)
    }

    @Test fun logoutDuringRestoreNeverReauthenticatesAndWaitsForCleanup() {
        val source = Source()
        var cleared = false
        val auth = AuthRepositoryImpl(source, clearPersonalData = { cleared = true; it(true) })
        auth.restoreSession(); auth.logout()
        assertTrue(auth.state.value.isCleaningUp)
        assertFalse(cleared)
        source.restored("synthetic-A")
        assertEquals(AuthStatus.SIGNED_OUT, auth.state.value.status)
        assertNull(auth.state.value.session)
        assertTrue(cleared)
        assertEquals(1, source.logoutCalls)
    }

    @Test fun networkFailureCanRetryWithoutEnteringAPasswordOrGrantingOfflineAccess() {
        val source = Source()
        val auth = AuthRepositoryImpl(source)
        auth.restoreSession(); source.callback(SessionRestoreResult(retryable = true))
        assertEquals(AuthStatus.SIGNED_OUT, auth.state.value.status)
        assertNull(auth.state.value.session)
        assertTrue(auth.state.value.canRestore)
        auth.restoreSession(); source.restored("synthetic-A")
        assertEquals(2, source.restoreCalls)
        assertEquals(AuthStatus.AUTHENTICATED, auth.state.value.status)
        assertFalse(auth.state.value.canRestore)
    }

    @Test fun pendingLogoutPreventsAnySavedSessionFromRestoring() {
        val source = Source()
        val checkpoint = object : PendingLogoutCheckpoint {
            override fun isPending() = true
            override fun markPending() = true
            override fun clearPending() = true
        }
        val auth = AuthRepositoryImpl(source, checkpoint)
        auth.restoreSession()
        auth.resumeInterruptedCleanup()
        auth.restoreSession()
        assertEquals(0, source.restoreCalls)
        assertEquals(AuthStatus.SIGNED_OUT, auth.state.value.status)
    }
}
