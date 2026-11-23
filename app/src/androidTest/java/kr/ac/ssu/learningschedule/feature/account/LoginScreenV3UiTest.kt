package kr.ac.ssu.learningschedule.feature.account

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.cancel
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginScreen
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginUiState
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Synthetic inputs only. Verifies S01 V3 layout, visibility toggle, accessibility, and states. */
@RunWith(AndroidJUnit4::class)
class LoginScreenV3UiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun rendersV3BrandHeaderFieldsAndFooterInLightTheme() {
        compose.setContent {
            SsuScheduleTheme(darkTheme = false) {
                LoginScreen(
                    uiState = LoginUiState(),
                    onLogin = { _, _ -> },
                    onLogout = {},
                    onOpenPreview = null
                )
            }
        }
        assertCommonV3Structure()
    }

    @Test
    fun rendersV3BrandHeaderFieldsAndFooterInDarkTheme() {
        compose.setContent {
            SsuScheduleTheme(darkTheme = true) {
                LoginScreen(
                    uiState = LoginUiState(),
                    onLogin = { _, _ -> },
                    onLogout = {},
                    onOpenPreview = null
                )
            }
        }
        assertCommonV3Structure()
    }

    @Test
    fun passwordVisibilityToggleSwitchesMaskingAndMeetsTouchTarget() {
        compose.setContent {
            SsuScheduleTheme(darkTheme = false) {
                LoginScreen(
                    uiState = LoginUiState(),
                    onLogin = { _, _ -> },
                    onLogout = {},
                    onOpenPreview = null
                )
            }
        }

        val passwordField = compose.onNodeWithText("비밀번호")
        passwordField.performTextInput("synthetic-secret")
        passwordField.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        assertEquals("\u2022".repeat("synthetic-secret".length), renderedText(passwordField))

        val showToggle = compose.onNodeWithContentDescription("비밀번호 표시")
        showToggle.assertIsDisplayed()
        showToggle.assertWidthIsAtLeast(48.dp)
        showToggle.assertHeightIsAtLeast(48.dp)
        showToggle.performClick()

        assertEquals("synthetic-secret", renderedText(passwordField))
        val hideToggle = compose.onNodeWithContentDescription("비밀번호 숨기기")
        hideToggle.assertIsDisplayed()
        hideToggle.performClick()

        assertEquals("\u2022".repeat("synthetic-secret".length), renderedText(passwordField))
        compose.onNodeWithContentDescription("비밀번호 표시").assertIsDisplayed()
    }

    private fun renderedText(node: SemanticsNodeInteraction): String {
        val results = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.first().layoutInput.text.text
    }

    @Test
    fun blankImeSubmitTriggersValidationWithoutCallingAuthSource() {
        val source = RecordingSource()
        val repository = AuthRepositoryImpl(source)
        val model = LoginViewModel(repository)
        try {
            compose.setContent {
                SsuScheduleTheme {
                    val state by model.uiState.collectAsState()
                    LoginScreen(
                        uiState = state,
                        onLogin = model::login,
                        onLogout = model::logout,
                        onOpenPreview = null
                    )
                }
            }

            compose.onNodeWithText("비밀번호").performImeAction()
            compose.onNodeWithText("학번과 비밀번호를 입력해 주세요.").assertIsDisplayed()
            assertEquals(0, source.loginCalls)
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun loadingDisablesControlsAndBlocksDuplicateLoginRequests() {
        val source = RecordingSource()
        val repository = AuthRepositoryImpl(source)
        val model = LoginViewModel(repository)
        try {
            compose.setContent {
                SsuScheduleTheme {
                    val state by model.uiState.collectAsState()
                    LoginScreen(
                        uiState = state,
                        onLogin = model::login,
                        onLogout = model::logout,
                        onOpenPreview = null
                    )
                }
            }

            compose.onNodeWithText("학번").performTextInput("20260001")
            compose.onNodeWithText("비밀번호").performTextInput("synthetic-secret")
            val loginButton = compose.onNode(hasText("로그인") and hasClickAction())
            loginButton.assertIsEnabled().performClick()

            compose.onNodeWithText("학교 인증 요청 중").assertIsDisplayed()
            compose.onNodeWithText("로그인 취소 · 로그아웃").assertIsDisplayed()
            loginButton.assertIsNotEnabled()
            compose.onNodeWithText("학번").assertIsNotEnabled()
            compose.onNodeWithText("비밀번호").assertIsNotEnabled()
            assertEquals(1, source.loginCalls)
        } finally {
            model.viewModelScope.cancel()
        }
    }

    @Test
    fun errorAndCleanupRetryStatesRenderFixedMessages() {
        val cleanupState = LoginUiState.from(AuthState(failure = AuthFailure.CLEANUP))
        compose.setContent {
            SsuScheduleTheme {
                LoginScreen(
                    uiState = cleanupState,
                    onLogin = { _, _ -> },
                    onLogout = {},
                    onOpenPreview = null
                )
            }
        }

        compose.onNodeWithText("세션 정리에 실패했습니다. 정리를 다시 시도해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("세션 정리 다시 시도")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun smallScreen320dpAndLargeFontScaleAllowScrollingToAllControls() {
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 2.0f)
            ) {
                SsuScheduleTheme(darkTheme = false) {
                    Box(modifier = Modifier.width(320.dp).height(640.dp)) {
                        LoginScreen(
                            uiState = LoginUiState(),
                            onLogin = { _, _ -> },
                            onLogout = {},
                            onOpenPreview = null
                        )
                    }
                }
            }
        }

        compose.onNodeWithText("숭실 학습 일정").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("학번").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("비밀번호").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("로그인") and hasClickAction())
            .performScrollTo()
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("비밀번호는 기기에 저장하지 않습니다.")
            .performScrollTo()
            .assertIsDisplayed()
        compose.onNodeWithText(
            "숭실대학교 공식 앱이 아닌 학생 프로젝트입니다.\n학교 계정 인증을 위해서만 인증정보를 사용합니다."
        ).performScrollTo().assertIsDisplayed()
    }

    private fun assertCommonV3Structure() {
        compose.onNodeWithText("숭실 학습 일정").assertIsDisplayed()
        compose.onNodeWithText("시간표 · 학습 일정 · 학교 공지를 한곳에서").assertIsDisplayed()
        compose.onNodeWithText("학교 계정 로그인").assertIsDisplayed()
        compose.onNodeWithText("학번").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("비밀번호").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        compose.onNode(hasText("로그인") and hasClickAction())
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .assertHeightIsAtLeast(48.dp)
        compose.onNodeWithText("비밀번호는 기기에 저장하지 않습니다.").assertIsDisplayed()
        compose.onNodeWithText(
            "숭실대학교 공식 앱이 아닌 학생 프로젝트입니다.\n학교 계정 인증을 위해서만 인증정보를 사용합니다."
        ).performScrollTo().assertIsDisplayed()
    }

    private class RecordingSource : AuthDataSource {
        var loginCalls = 0
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
            loginCalls += 1
        }
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    }
}
