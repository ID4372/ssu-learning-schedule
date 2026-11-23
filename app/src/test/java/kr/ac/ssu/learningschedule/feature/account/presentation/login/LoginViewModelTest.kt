package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    @Test fun asynchronousResultsBecomeUiStateAndLogoutClearsIt() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = FakeSource()
        val repository = AuthRepositoryImpl(source)
        val model = LoginViewModel(repository)
        try {
            model.login("synthetic-student", "synthetic-password")
            runCurrent()
            assertTrue(model.uiState.value.isLoading)
            source.callback(null)
            runCurrent()
            assertTrue(model.uiState.value.isAuthenticated)
            repository.expire(repository.state.value.generation)
            runCurrent()
            assertFalse(model.uiState.value.isAuthenticated)
            assertEquals("인증이 만료되었습니다. 다시 로그인해 주세요.", model.uiState.value.message)
            model.logout()
            runCurrent()
            assertNull(model.uiState.value.message)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun everyFailureUsesFixedUiTextWithoutOriginalMessages() {
        val messages = AuthFailure.entries.map { failure ->
            LoginUiState.from(kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState(failure = failure)).message
        }
        assertEquals(AuthFailure.entries.size, messages.toSet().size)
        assertFalse(messages.contains(null))
    }

    @Test fun blankInputSetsValidationErrorAndDuplicateLoginWhileLoadingIsIgnored() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val source = FakeSource()
        val repository = AuthRepositoryImpl(source)
        val model = LoginViewModel(repository)
        try {
            model.login("   ", "")
            runCurrent()
            assertEquals("학번과 비밀번호를 입력해 주세요.", model.uiState.value.message)
            assertEquals(0, source.loginCalls)

            model.login("synthetic-student", "synthetic-password")
            model.login("synthetic-student", "synthetic-password")
            runCurrent()
            assertTrue(model.uiState.value.isLoading)
            assertEquals(1, source.loginCalls)
        } finally {
            model.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class FakeSource : AuthDataSource {
        var loginCalls = 0
        lateinit var callback: (AuthFailure?) -> Unit
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
            loginCalls += 1
            callback = completion
        }
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    }
}
