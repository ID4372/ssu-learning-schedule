package kr.ac.ssu.learningschedule.app.navigation

import android.os.ParcelFileDescriptor
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kr.ac.ssu.learningschedule.app.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real Activity/default NavController, offline preview only; never authenticates a school account. */
@RunWith(AndroidJUnit4::class)
class MainActivityBackTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun systemBackReturnsFromDetailToLearningAndFromHomeToLogin() {
        compose.onNodeWithText("화면 이동 미리보기").performClick()
        compose.onNode(hasText("학습 일정") and hasClickAction()).performClick()
        compose.onNodeWithText("학습 항목 상세 미리보기").performClick()
        compose.onNodeWithText("학습 항목 상세").assertIsDisplayed()
        backTo("learning")
        compose.onNodeWithText("학습 항목 상세 미리보기").assertIsDisplayed()
        compose.onNode(hasText("홈") and hasClickAction()).performClick()
        backTo("login")
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("화면 이동 미리보기").assertIsDisplayed()
    }

    private fun backTo(expected: String) {
        val support = SystemBackSupport(compose) { compose.activity }
        if (InstrumentationRegistry.getArguments().getString("backGesture") == "true") {
            check(Build.VERSION.SDK_INT >= 29 && Settings.Secure.getInt(
                compose.activity.contentResolver, "navigation_mode", -1) == 2) {
                "ENVIRONMENT_GESTURE_NAVIGATION_NOT_ENABLED"
            }
            support.pressAndAwait(expected, ::screen) {
                // Opt-in run on a guest explicitly configured for gesture navigation.
                val metrics = compose.activity.resources.displayMetrics
                val command = "input swipe 1 ${metrics.heightPixels / 2} " +
                    "${metrics.widthPixels / 2} ${metrics.heightPixels / 2} 400"
                val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
                    .executeShellCommand(command)
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.copyTo(java.io.ByteArrayOutputStream()) }
            }
        } else support.pressAndAwait(expected, ::screen)
    }

    private fun screen(): String = when {
        exists("학번") -> "login"
        exists("학습 항목 상세") -> "learning-detail"
        exists("수업 상세 미리보기") -> "home"
        exists("학습 항목 상세 미리보기") -> "learning"
        else -> "unknown"
    }

    private fun exists(text: String): Boolean =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
}
