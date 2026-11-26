package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.usecase.LoginUseCase
import kr.ac.ssu.learningschedule.feature.account.domain.usecase.LogoutUseCase

class LoginViewModel(private val repository: AuthRepository) : ViewModel() {
    private val loginUseCase = LoginUseCase(repository)
    private val logoutUseCase = LogoutUseCase(repository)
    val uiState = repository.state.map(LoginUiState::from).stateIn(
        viewModelScope, SharingStarted.Eagerly, LoginUiState.from(repository.state.value)
    )

    // Credentials are forwarded, never retained in ViewModel or SavedStateHandle.
    fun login(studentNumber: String, password: String) = loginUseCase(studentNumber, password)
    fun logout() = logoutUseCase()
    fun restore() = repository.restoreSession()
}
