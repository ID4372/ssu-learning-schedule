package kr.ac.ssu.learningschedule.feature.account

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.cancel
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic credentials and controllable callbacks only. No school requests. */
@RunWith(AndroidJUnit4::class)
class AuthenticationUiTest {
    @get:Rule val compose = createComposeRule()
    private val source = ControlledSource()
    private val repository = AuthRepositoryImpl(source)
    private val model = LoginViewModel(repository)
    private val semesters = SemesterUiHarness(repository, autoEmpty = true)
    private lateinit var navController: TestNavHostController

    @After fun releaseModel() { model.viewModelScope.cancel(); semesters.close() }

    @Test fun successfulLoginShowsSemesterSelectionAndLogoutReturnsToLogin() {
        launch()
        enterCredentials()
        click("로그인")
        compose.onNodeWithText("학교 인증 요청 중").assertIsDisplayed()
        assertPasswordEmpty()
        compose.runOnIdle { source.callback(null) }
        compose.onNodeWithText("로그인 완료").assertIsDisplayed()
        compose.onNodeWithText("조회 가능한 학기가 없습니다.").assertIsDisplayed()
        compose.onNodeWithText("화면 이동 미리보기").assertDoesNotExist()
        click("로그아웃")
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("로그인 완료").assertDoesNotExist()
        compose.runOnIdle {
            assertNull(repository.state.value.session)
            assertEquals("login", navController.currentDestination?.route)
            assertFalse(navController.popBackStack())
        }
    }

    @Test fun cancellingLoginDoesNotAcceptLateSuccess() {
        launch()
        enterCredentials()
        click("로그인")
        click("로그인 취소 · 로그아웃")
        compose.runOnIdle { source.callback(null) }
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("로그인 완료").assertDoesNotExist()
        compose.runOnIdle { assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status) }
    }

    @Test fun networkFailureAndExpirationHaveDistinctFixedMessages() {
        launch()
        enterCredentials()
        click("로그인")
        compose.runOnIdle { source.callback(AuthFailure.NETWORK) }
        compose.onNodeWithText("네트워크 연결을 확인한 뒤 다시 시도해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("학번").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("00000000"))
        )
        compose.onNodeWithText("비밀번호").performTextInput("synthetic-password")
        click("로그인")
        compose.runOnIdle { source.callback(null) }
        val loginComplete = compose.onNodeWithText("로그인 완료")
        compose.waitUntil(timeoutMillis = 5_000) { loginComplete.isDisplayed() }
        loginComplete.assertIsDisplayed()
        compose.runOnIdle { repository.expire(repository.state.value.generation) }
        compose.onNodeWithText("인증이 만료되었습니다. 다시 로그인해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("로그인 완료").assertDoesNotExist()
    }

    @Test fun previewNeverChangesAuthenticationOrCallsSource() {
        launch(preview = true)
        click("화면 이동 미리보기")
        compose.onNodeWithText("화면 이동 미리보기 · 미인증 · 데이터 미조회").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(AuthStatus.SIGNED_OUT, repository.state.value.status)
            assertEquals(0, source.loginCalls)
        }
        click("미리보기 종료")
        compose.onNodeWithText("학번").assertIsDisplayed()
    }

    @Test fun passwordIsMaskedAndExcludedFromSavedInstanceState() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            SsuScheduleTheme { AppNavHost(isPreviewEnabled = false, loginViewModel = model, semesterViewModel = semesters.model) }
        }
        enterCredentials()
        compose.onNodeWithText("비밀번호").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        restoration.emulateSavedInstanceStateRestore()
        assertPasswordEmpty()
        compose.runOnIdle { assertEquals(0, source.loginCalls) }
    }

    private fun launch(preview: Boolean = false) {
        compose.setContent {
            val context = LocalContext.current
            navController = remember {
                TestNavHostController(context).also { controller ->
                    controller.navigatorProvider.addNavigator(ComposeNavigator())
                }
            }
            SsuScheduleTheme {
                AppNavHost(navController = navController, isPreviewEnabled = preview, loginViewModel = model, semesterViewModel = semesters.model)
            }
        }
    }
    private fun enterCredentials() {
        compose.onNodeWithText("학번").performTextInput("00000000")
        compose.onNodeWithText("비밀번호").performTextInput("synthetic-password")
    }
    private fun assertPasswordEmpty() {
        compose.onNodeWithText("비밀번호").assert(
            SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(""))
        )
    }
    private fun click(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).assertIsEnabled().performClick()
        compose.waitForIdle()
    }
    private class ControlledSource : AuthDataSource {
        var loginCalls = 0
        lateinit var callback: (AuthFailure?) -> Unit
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
            loginCalls += 1
            callback = completion
        }
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    }
}
