package kr.ac.ssu.learningschedule.app.startup

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LogoSplashUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun completionRevealsAlreadyMountedContentOnce() {
        compose.mainClock.autoAdvance = false
        var visible by mutableStateOf(true)
        var completions = 0
        compose.setContent { SsuScheduleTheme {
            StartupSplashHost(visible, { completions++; visible = false }) { Text("ready content") }
        } }
        compose.onNodeWithText("ready content").assertDoesNotExist()
        compose.onNodeWithTag("startup_splash").assertExists()
        compose.mainClock.advanceTimeBy(1300)
        compose.waitForIdle()
        compose.onNodeWithTag("startup_splash").assertDoesNotExist()
        compose.onNodeWithText("ready content").assertIsDisplayed()
        assertEquals(1, completions)
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(1, completions)
    }

    @Test fun nativeStartingWindowCannotConsumeTheAnimation() {
        compose.mainClock.autoAdvance = false
        var visible by mutableStateOf(true)
        var ready by mutableStateOf(false)
        var completions = 0
        compose.setContent { SsuScheduleTheme {
            StartupSplashHost(visible, { completions++; visible = false }, playAnimation = ready) { Text("ready content") }
        } }
        compose.mainClock.advanceTimeBy(5000)
        compose.onNodeWithTag("startup_splash").assertExists()
        assertEquals(0, completions)
        compose.runOnIdle { ready = true }
        compose.mainClock.advanceTimeBy(1300)
        compose.waitForIdle()
        compose.onNodeWithText("ready content").assertIsDisplayed()
        assertEquals(1, completions)
    }

    @Test fun skippingCannotActivateControlsBehindTheSplash() {
        compose.mainClock.autoAdvance = false
        var visible by mutableStateOf(true)
        var underlyingClicks = 0
        compose.setContent { SsuScheduleTheme(darkTheme = true) {
            StartupSplashHost(visible, { visible = false }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Button(onClick = { underlyingClicks++ }) { Text("underlying button") }
                }
            }
        } }
        compose.onNodeWithText("underlying button").assertDoesNotExist()
        compose.onNodeWithTag("startup_splash").performTouchInput { click(center) }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        compose.onNodeWithText("underlying button").assertIsDisplayed()
        assertEquals(0, underlyingClicks)
    }
}
