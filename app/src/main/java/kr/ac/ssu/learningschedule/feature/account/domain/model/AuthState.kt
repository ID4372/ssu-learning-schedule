package kr.ac.ssu.learningschedule.feature.account.domain.model

enum class AuthStatus { SIGNED_OUT, SIGNING_IN, AUTHENTICATED }

enum class AuthFailure { INPUT_REQUIRED, REJECTED, NETWORK, EXPIRED, SERVICE, CLEANUP }

/** Process-local identity, never a token/cookie and never persisted. */
data class AuthSession(val studentNumber: String, val generation: Long) {
    override fun toString(): String = "AuthSession(redacted)"
}

/** Execution state, separate from the seven business domain models. */
data class AuthState(
    val status: AuthStatus = AuthStatus.SIGNED_OUT,
    val generation: Long = 0,
    val session: AuthSession? = null,
    val isCleaningUp: Boolean = false,
    val failure: AuthFailure? = null
)
