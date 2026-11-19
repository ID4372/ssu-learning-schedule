package kr.ac.ssu.learningschedule.feature.account.data.repository

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.usecase.LoginUseCase
import kr.ac.ssu.learningschedule.feature.account.domain.usecase.LogoutUseCase
import org.junit.Assert.*
import org.junit.Test

class AuthRepositoryTest {
    private val source = ControlledSource()
    private val repository = AuthRepositoryImpl(source)

    @Test fun loginSuccessCreatesOnlyProcessIdentity() {
        login()
        assertEquals(AuthStatus.SIGNING_IN, repository.state.value.status)
        source.finishLogin()
        val state = repository.state.value
        assertEquals(AuthStatus.AUTHENTICATED, state.status)
        assertEquals(state.generation, state.session?.generation)
        assertFalse(state.toString().contains("synthetic-student"))
    }

    @Test fun rejectedCredentialsAreSeparateFromNetworkAndServiceFailures() {
        for (failure in listOf(AuthFailure.REJECTED, AuthFailure.NETWORK, AuthFailure.SERVICE)) {
            login()
            source.finishLogin(failure)
            assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
            assertEquals(failure, repository.state.value.failure)
            assertNull(repository.state.value.session)
            source.finishCleanup()
        }
    }

    @Test fun blankInputNeverInvokesSource() {
        repository.login("", "")
        assertEquals(AuthFailure.INPUT_REQUIRED, repository.state.value.failure)
        assertEquals(0, source.logins.size)
    }

    @Test fun duplicateLoginRequestsAreRejected() {
        login()
        login()
        assertEquals(1, source.logins.size)
        source.finishLogin()
        login()
        assertEquals(1, source.logins.size)
    }

    @Test fun logoutDuringLoginInvalidatesImmediatelyAndWaitsBeforeCleaning() {
        login()
        val oldGeneration = repository.state.value.generation
        LogoutUseCase(repository)()
        assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
        assertTrue(repository.state.value.generation > oldGeneration)
        assertTrue(repository.state.value.isCleaningUp)
        assertEquals(0, source.cleanups.size)
        login()
        assertEquals(1, source.logins.size)
        source.finishLogin()
        assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
        assertEquals(1, source.cleanups.size)
        source.finishCleanup()
        assertFalse(repository.state.value.isCleaningUp)
    }

    @Test fun oldDuplicateCallbackCannotReviveOrClearNextSession() {
        login()
        val oldCallback = source.logins.single()
        repository.logout()
        oldCallback(null)
        source.finishCleanup()
        login()
        oldCallback(null)
        assertEquals(AuthStatus.SIGNING_IN, repository.state.value.status)
        source.finishLogin()
        oldCallback(AuthFailure.EXPIRED)
        assertEquals(AuthStatus.AUTHENTICATED, repository.state.value.status)
        assertEquals(1, source.cleanups.size)
    }

    @Test fun logoutClearsSessionBeforeExternalCompletion() {
        login()
        source.finishLogin()
        repository.logout()
        assertNull(repository.state.value.session)
        assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
        assertTrue(repository.state.value.isCleaningUp)
        login()
        assertEquals(1, source.logins.size)
        source.finishCleanup()
        login()
        assertEquals(2, source.logins.size)
    }

    @Test fun expirationInvalidatesOnlyMatchingAuthenticatedGeneration() {
        login()
        source.finishLogin()
        val generation = repository.state.value.generation
        repository.expire(generation - 1)
        assertEquals(AuthStatus.AUTHENTICATED, repository.state.value.status)
        repository.expire(generation)
        assertEquals(AuthFailure.EXPIRED, repository.state.value.failure)
        assertNull(repository.state.value.session)
        source.finishCleanup()
        login()
        source.finishLogin()
        repository.expire(generation)
        assertEquals(AuthStatus.AUTHENTICATED, repository.state.value.status)
    }

    @Test fun failedCleanupBlocksLoginUntilExplicitRetrySucceeds() {
        repository.logout()
        source.finishCleanup(false)
        assertEquals(AuthFailure.CLEANUP, repository.state.value.failure)
        login()
        assertEquals(0, source.logins.size)
        repository.logout()
        source.finishCleanup()
        login()
        assertEquals(1, source.logins.size)
    }

    @Test fun repeatedLogoutAndDuplicateCleanupDoNotAffectNextLogin() {
        repository.logout()
        val oldCleanup = source.cleanups.single()
        repository.logout()
        assertEquals(1, source.cleanups.size)
        oldCleanup(true)
        login()
        oldCleanup(false)
        assertEquals(AuthStatus.SIGNING_IN, repository.state.value.status)
        assertFalse(repository.state.value.isCleaningUp)
    }

    @Test fun concurrentLogoutAndLoginCompletionAlwaysEndSignedOut() {
        repeat(30) {
            val concurrentSource = ControlledSource()
            val concurrentRepository = AuthRepositoryImpl(concurrentSource)
            concurrentRepository.login("synthetic-student", "synthetic-password")
            val barrier = CyclicBarrier(2)
            val response = thread { barrier.await(); concurrentSource.finishLogin() }
            val logout = thread { barrier.await(); concurrentRepository.logout() }
            response.join(5000)
            logout.join(5000)
            assertFalse(response.isAlive)
            assertFalse(logout.isAlive)
            assertEquals(AuthStatus.SIGNED_OUT, concurrentRepository.state.value.status)
            assertEquals(1, concurrentSource.cleanups.size)
            concurrentSource.finishCleanup()
            assertNull(concurrentRepository.state.value.session)
        }
    }

    @Test fun synchronousSourceFailureIsSanitizedAndCleanupStillRuns() {
        val throwingSource = object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
                throw IllegalStateException("synthetic-private-error")
            }
            override fun logout(completion: (Boolean) -> Unit) = completion(true)
        }
        val failingRepository = AuthRepositoryImpl(throwingSource)
        failingRepository.login("synthetic-student", "synthetic-password")
        assertEquals(AuthFailure.SERVICE, failingRepository.state.value.failure)
        assertFalse(failingRepository.state.value.toString().contains("synthetic-private-error"))
    }

    @Test fun personalCleanupJoinsExistingBarrierAndOldSourceCallbackCannotRunItTwice() {
        val controlled = ControlledSource()
        var cleanups = 0
        lateinit var finishPersonalCleanup: (Boolean) -> Unit
        val coordinated = AuthRepositoryImpl(controlled) { completion ->
            cleanups++
            finishPersonalCleanup = completion
        }
        coordinated.login("synthetic-A", "synthetic-password")
        controlled.finishLogin()
        coordinated.logout()
        val oldLibraryCleanup = controlled.cleanups.last()
        oldLibraryCleanup(true)
        coordinated.login("synthetic-B", "synthetic-password")
        assertEquals(1, controlled.logins.size)
        assertTrue(coordinated.state.value.isCleaningUp)
        finishPersonalCleanup(true)
        coordinated.login("synthetic-B", "synthetic-password")
        controlled.finishLogin()
        oldLibraryCleanup(true)
        assertEquals(1, cleanups)
        assertEquals("synthetic-B", coordinated.state.value.session?.studentNumber)
    }

    private fun login() = LoginUseCase(repository)("synthetic-student", "synthetic-password")

    private class ControlledSource : AuthDataSource {
        val logins = CopyOnWriteArrayList<(AuthFailure?) -> Unit>()
        val cleanups = CopyOnWriteArrayList<(Boolean) -> Unit>()
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
            logins.add(completion)
        }
        override fun logout(completion: (Boolean) -> Unit) { cleanups.add(completion) }
        fun finishLogin(failure: AuthFailure? = null) { logins.last()(failure) }
        fun finishCleanup(success: Boolean = true) { cleanups.last()(success) }
    }
}
