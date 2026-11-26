package kr.ac.ssu.learningschedule.feature.account.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState

interface AuthRepository {
    val state: StateFlow<AuthState>
    fun restoreSession() {}
    fun login(studentNumber: String, password: String)
    /** Invalidates app access synchronously; library cleanup may complete later. */
    fun logout()
    /** Only the session that received an expiration result may be invalidated. */
    fun expire(expectedGeneration: Long)
}
