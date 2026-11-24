package kr.ac.ssu.learningschedule.feature.account.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository

/**
 * One instance per process. App state changes and callback acceptance share the same lock.
 * Logout invalidates access first, then waits for any uncancellable LMS login to finish
 * before clearing its singleton session. New logins cannot overtake that cleanup barrier.
 */
class AuthRepositoryImpl(
    private val source: AuthDataSource,
    private val clearPersonalData: ((Boolean) -> Unit) -> Unit = { completion -> completion(true) },
    private val pendingLogoutCheckpoint: PendingLogoutCheckpoint = NoOpPendingLogoutCheckpoint
) : AuthRepository {
    private val lock = Any()
    private val mutableState = MutableStateFlow(AuthState())
    override val state = mutableState.asStateFlow()
    private var activeLogin: Long? = null
    private var cleanupSequence = 0L
    private var activeCleanup: Long? = null
    private val interruptedAtStartup = try {
        pendingLogoutCheckpoint.isPending()
    } catch (_: Exception) {
        // Cannot prove the old cache is safe. Fail closed until cleanup succeeds.
        true
    }

    init {
        if (interruptedAtStartup) {
            mutableState.value = AuthState(isCleaningUp = true, failure = AuthFailure.CLEANUP)
        }
    }

    /** Called after app dependency initialization; never invoke LMS logout after a cold restart. */
    fun resumeInterruptedCleanup() {
        if (mutableState.value.isCleaningUp) {
            startCleanupIfReady(recoverFromProcessDeath = interruptedAtStartup)
        }
    }

    override fun login(studentNumber: String, password: String) {
        // A previous cleanup failure remains a login barrier; let a retry restart it.
        if (mutableState.value.isCleaningUp) {
            resumeInterruptedCleanup()
            return
        }
        val identity = studentNumber.trim()
        val requestGeneration = synchronized(lock) {
            val current = mutableState.value
            if (activeLogin != null || current.isCleaningUp || current.status == AuthStatus.AUTHENTICATED) {
                return
            }
            if (identity.isBlank() || password.isBlank()) {
                mutableState.value = current.copy(failure = AuthFailure.INPUT_REQUIRED)
                return
            }
            val nextGeneration = current.generation + 1
            activeLogin = nextGeneration
            mutableState.value = AuthState(AuthStatus.SIGNING_IN, nextGeneration)
            nextGeneration
        }
        try {
            source.login(identity, password) { failure ->
                completeLogin(requestGeneration, identity, failure)
            }
        } catch (_: Exception) {
            completeLogin(requestGeneration, identity, AuthFailure.SERVICE)
        }
    }

    override fun logout() {
        // The login screen's "retry cleanup" button calls logout(). After a process
        // restart there is no LMS session, so retry only local disk cleanup.
        if (interruptedAtStartup && mutableState.value.isCleaningUp) {
            resumeInterruptedCleanup()
            return
        }
        invalidate(null, null)
    }

    override fun expire(expectedGeneration: Long) {
        invalidate(expectedGeneration, AuthFailure.EXPIRED)
    }

    private fun invalidate(expectedGeneration: Long?, failure: AuthFailure?) {
        synchronized(lock) {
            val current = mutableState.value
            if (expectedGeneration != null &&
                (current.status != AuthStatus.AUTHENTICATED || current.generation != expectedGeneration)) {
                return
            }
            // A durable checkpoint precedes visible logout. Even if Room was deleted but
            // DataStore was not, a new process will finish both deletions before login.
            try { pendingLogoutCheckpoint.markPending() } catch (_: Exception) { /* best effort; cleanup remains mandatory */ }
            mutableState.value = AuthState(
                generation = current.generation + 1,
                isCleaningUp = true,
                failure = failure
            )
        }
        startCleanupIfReady()
    }

    private fun completeLogin(generation: Long, identity: String, failure: AuthFailure?) {
        synchronized(lock) {
            // Also rejects duplicate callbacks after a subsequent login has started.
            if (activeLogin != generation) {
                return
            }
            activeLogin = null
            val current = mutableState.value
            if (current.generation == generation) {
                mutableState.value = if (failure == null) {
                    AuthState(AuthStatus.AUTHENTICATED, generation, AuthSession(identity, generation))
                } else {
                    // A failed login can also trigger personal-cache cleanup.
                    // It needs the same crash-recovery checkpoint as explicit logout.
                    try { pendingLogoutCheckpoint.markPending() } catch (_: Exception) { /* cleanup still runs */ }
                    AuthState(generation = generation, isCleaningUp = true, failure = failure)
                }
            }
        }
        startCleanupIfReady()
    }

    private fun startCleanupIfReady(recoverFromProcessDeath: Boolean = false) {
        val cleanup = synchronized(lock) {
            if (!mutableState.value.isCleaningUp || activeLogin != null || activeCleanup != null) {
                return
            }
            cleanupSequence += 1
            activeCleanup = cleanupSequence
            cleanupSequence
        }
        fun clearLocalData() {
            try {
                clearPersonalData { cleared -> completeCleanup(cleanup, cleared) }
            } catch (_: Exception) {
                completeCleanup(cleanup, false)
            }
        }
        // The process-local LMS session no longer exists after a crash. Replaying a remote
        // logout can fail on an uninitialized gateway; recover the persistent caches directly.
        if (recoverFromProcessDeath) {
            clearLocalData()
            return
        }
        val cleanupCompleted = AtomicBoolean(false)
        try {
            source.logout { success ->
                if (!cleanupCompleted.compareAndSet(false, true)) return@logout
                if (!success) completeCleanup(cleanup, false) else clearLocalData()
            }
        } catch (_: Exception) {
            completeCleanup(cleanup, false)
        }
    }

    private fun completeCleanup(cleanup: Long, success: Boolean) {
        synchronized(lock) {
            if (activeCleanup != cleanup) {
                return
            }
            activeCleanup = null
            // Clear the checkpoint only AFTER the Room transaction and selected-semester
            // DataStore deletion both succeeded; failed I/O keeps login blocked.
            val durableSuccess = success && try {
                pendingLogoutCheckpoint.clearPending()
            } catch (_: Exception) {
                false
            }
            val current = mutableState.value
            mutableState.value = current.copy(
                isCleaningUp = !durableSuccess,
                failure = when {
                    !durableSuccess -> AuthFailure.CLEANUP
                    current.failure == AuthFailure.CLEANUP -> null
                    else -> current.failure
                }
            )
        }
    }
}
