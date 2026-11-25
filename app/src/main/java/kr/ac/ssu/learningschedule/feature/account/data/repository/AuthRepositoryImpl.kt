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
    private val pendingLogoutCheckpoint: PendingLogoutCheckpoint = NoOpPendingLogoutCheckpoint,
    private val clearPersonalData: ((Boolean) -> Unit) -> Unit = { completion -> completion(true) }
) : AuthRepository {
    private val lock = Any()
    private val mutableState = MutableStateFlow(AuthState())
    override val state = mutableState.asStateFlow()
    private var activeLogin: Long? = null
    private var restoreAttempted = false
    private var cleanupSequence = 0L
    private var activeCleanup: Long? = null
    // A failed read cannot establish that previous personal data was safely cleared.
    private val startupCheckpointRead = runCatching { pendingLogoutCheckpoint.isPending() }
    private val interruptedAtStartup = startupCheckpointRead.getOrElse { true }
    // Only a confirmed durable write permits irreversible local-cache cleanup.
    // Access to these flags is always guarded by lock.
    private var checkpointDurable = startupCheckpointRead.getOrDefault(false)
    private var remoteLogoutSucceeded = interruptedAtStartup

    init {
        if (interruptedAtStartup) {
            mutableState.value = AuthState(isCleaningUp = true, failure = AuthFailure.CLEANUP)
        }
    }

    /**
     * Retry is fail-closed: no LMS logout or personal-cache deletion may start unless
     * the checkpoint is confirmed on disk. After a cold restart, there is no LMS session.
     */
    fun resumeInterruptedCleanup() {
        synchronized(lock) {
            if (!mutableState.value.isCleaningUp) return
            if (!ensureCheckpointDurable()) {
                mutableState.value = mutableState.value.copy(failure = AuthFailure.CLEANUP)
                return
            }
        }
        startCleanupIfReady()
    }

    /** Must only be invoked with lock held. */
    private fun ensureCheckpointDurable(): Boolean {
        if (checkpointDurable) return true
        val written = try {
            pendingLogoutCheckpoint.markPending()
        } catch (_: Exception) {
            false
        }
        if (written) checkpointDurable = true
        return written
    }

    /** One startup attempt; shares the login generation and logout cleanup barrier. */
    override fun restoreSession() {
        val generation = synchronized(lock) {
            if ((restoreAttempted && !mutableState.value.canRestore) || interruptedAtStartup || activeLogin != null ||
                mutableState.value.status != AuthStatus.SIGNED_OUT || mutableState.value.isCleaningUp) return
            restoreAttempted = true
            val next = mutableState.value.generation + 1
            activeLogin = next
            mutableState.value = AuthState(AuthStatus.SIGNING_IN, next)
            next
        }
        try {
            source.restore { restored ->
                val identity = restored.identity
                if (identity.isNullOrBlank()) {
                    synchronized(lock) {
                        if (activeLogin != generation) return@restore
                        activeLogin = null
                        if (mutableState.value.generation == generation) {
                            mutableState.value = AuthState(generation = generation, canRestore = restored.retryable,
                                failure = if (restored.retryable) AuthFailure.NETWORK else null)
                        }
                    }
                    startCleanupIfReady()
                } else completeLogin(generation, identity, null)
            }
        } catch (_: Exception) {
            completeLogin(generation, "", AuthFailure.SERVICE)
        }
    }

    override fun login(studentNumber: String, password: String) {
        // Never accept a login while local cleanup or checkpoint persistence is pending.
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
            // Even a rejected login may create a partial LMS session that needs logout.
            // Do not inherit the previous session's successful logout state.
            remoteLogoutSucceeded = false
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
        // The login screen's retry button calls logout(); preserve the current
        // cleanup barrier rather than invalidating it again.
        if (mutableState.value.isCleaningUp) {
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
            // Persist intent before exposing the signed-out state. On write failure,
            // still invalidate access immediately, but DO NOT delete local data or call
            // remote logout until a durable checkpoint can be established on retry.
            val durable = ensureCheckpointDurable()
            mutableState.value = AuthState(
                generation = current.generation + 1,
                isCleaningUp = true,
                failure = if (durable) failure else AuthFailure.CLEANUP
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
                    // A newly authenticated session requires its own LMS logout.
                    remoteLogoutSucceeded = false
                    AuthState(AuthStatus.AUTHENTICATED, generation, AuthSession(identity, generation))
                } else {
                    // Failed logins also clean personal caches, but never without
                    // a durable recovery checkpoint.
                    val durable = ensureCheckpointDurable()
                    AuthState(
                        generation = generation,
                        isCleaningUp = true,
                        failure = if (durable) failure else AuthFailure.CLEANUP
                    )
                }
            }
        }
        startCleanupIfReady()
    }

    private fun startCleanupIfReady() {
        val (cleanup, skipRemoteLogout) = synchronized(lock) {
            if (!mutableState.value.isCleaningUp || activeLogin != null || activeCleanup != null) {
                return
            }
            if (!checkpointDurable) {
                // Failed initial commit: allow only an explicit recovery attempt.
                mutableState.value = mutableState.value.copy(failure = AuthFailure.CLEANUP)
                return
            }
            cleanupSequence += 1
            activeCleanup = cleanupSequence
            cleanupSequence to remoteLogoutSucceeded
        }
        fun clearLocalData() {
            try {
                clearPersonalData { cleared -> completeCleanup(cleanup, cleared) }
            } catch (_: Exception) {
                completeCleanup(cleanup, false)
            }
        }
        // A cold restart has no LMS session; a previous successful remote logout
        // must not be repeated when only Room/DataStore cleanup needs retrying.
        if (skipRemoteLogout) {
            clearLocalData()
            return
        }
        val cleanupCompleted = AtomicBoolean(false)
        try {
            source.logout { success ->
                if (!cleanupCompleted.compareAndSet(false, true)) return@logout
                if (!success) {
                    completeCleanup(cleanup, false)
                } else {
                    val accepted = synchronized(lock) {
                        if (activeCleanup != cleanup) false else {
                            remoteLogoutSucceeded = true
                            true
                        }
                    }
                    if (accepted) clearLocalData()
                }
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
            if (durableSuccess) checkpointDurable = false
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
