package kr.ac.ssu.learningschedule.feature.account.data.repository

import android.content.SharedPreferences

/**
 * Durable, non-sensitive logout intent. Persist this BEFORE invalidating the in-memory
 * session so a process death between Room deletion and DataStore deletion is recoverable.
 * It contains only a boolean: never a student number, credential, token, or cookie.
 */
interface PendingLogoutCheckpoint {
    fun isPending(): Boolean
    fun markPending(): Boolean
    fun clearPending(): Boolean
}

/** Existing synthetic tests can opt into a deterministic checkpoint implementation. */
object NoOpPendingLogoutCheckpoint : PendingLogoutCheckpoint {
    override fun isPending(): Boolean = false
    override fun markPending(): Boolean = true
    override fun clearPending(): Boolean = true
}

/**
 * commit() is intentionally synchronous. Using apply() would leave a window where
 * the UI is signed out but the process can die before the logout intent hits disk.
 * The single boolean write must complete before the authentication state is invalidated.
 */
class SharedPreferencesPendingLogoutCheckpoint(
    private val preferences: SharedPreferences
) : PendingLogoutCheckpoint {
    override fun isPending(): Boolean = preferences.getBoolean(PENDING_KEY, false)

    override fun markPending(): Boolean =
        preferences.edit().putBoolean(PENDING_KEY, true).commit()

    override fun clearPending(): Boolean =
        preferences.edit().remove(PENDING_KEY).commit()

    companion object {
        const val PREFERENCES_NAME = "pending_logout_cleanup"
        private const val PENDING_KEY = "pending"
    }
}
