package kr.ac.ssu.learningschedule.feature.account.presentation.login

import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus

data class LoginUiState(
    val isLoading: Boolean = false,
    val isAuthenticated: Boolean = false,
    val isCleaningUp: Boolean = false,
    val generation: Long = 0,
    val message: String? = null,
    val canRetryCleanup: Boolean = false,
    val canRestore: Boolean = false
) {
    companion object {
        fun from(state: AuthState): LoginUiState {
            val message = when (state.failure) {
                AuthFailure.INPUT_REQUIRED -> "학번과 비밀번호를 입력해 주세요."
                AuthFailure.REJECTED -> "학교 계정 인증에 실패했습니다. 입력 정보를 확인해 주세요."
                AuthFailure.NETWORK -> "네트워크 연결을 확인한 뒤 다시 시도해 주세요."
                AuthFailure.EXPIRED -> "인증이 만료되었습니다. 다시 로그인해 주세요."
                AuthFailure.SERVICE -> "학교 서버 응답을 확인할 수 없습니다. 잠시 후 다시 시도해 주세요."
                AuthFailure.CLEANUP -> "세션 정리에 실패했습니다. 정리를 다시 시도해 주세요."
                null -> null
            }
            return LoginUiState(
                isLoading = state.status == AuthStatus.SIGNING_IN,
                isAuthenticated = state.status == AuthStatus.AUTHENTICATED,
                isCleaningUp = state.isCleaningUp,
                generation = state.generation,
                message = message,
                canRetryCleanup = state.failure == AuthFailure.CLEANUP,
                canRestore = state.canRestore && !state.isCleaningUp
            )
        }
    }
}
