package kr.ac.ssu.learningschedule.app.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** 화면 이벤트와 실제 Navigation 스택을 함께 확인한다. 인증·학사 데이터는 만들지 않는다. */
@RunWith(AndroidJUnit4::class)
class AppNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var navController: TestNavHostController

    @Test
    fun firstLaunchShowsEmptyLoginAndSeparatePreview() {
        launch()
        assertDestination(AppDestination.LOGIN)
        compose.onNode(hasText("로그인") and hasClickAction()).assertIsNotEnabled()
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("비밀번호").assertIsDisplayed()
        compose.onNodeWithText("화면 이동 미리보기").assertIsDisplayed()
        compose.onNodeWithText("홈").assertDoesNotExist()
    }

    @Test
    fun previewDisabledOmitsEntryAndNonLoginDestinations() {
        launch(isPreviewEnabled = false)
        compose.onNodeWithText("화면 이동 미리보기").assertDoesNotExist()
        compose.runOnIdle {
            for (destination in AppDestination.entries) {
                if (destination != AppDestination.LOGIN) {
                    assertNull(navController.graph.findNode(destination.route))
                }
            }
        }
        assertDestination(AppDestination.LOGIN)
    }

    @Test
    fun repeatedTabsAndLeavingDetailDoNotAccumulateDestinations() {
        launch()
        click("화면 이동 미리보기")
        repeat(3) {
            click("시간표")
            click("시간표")
            click("학습 일정")
            click("학교 공지")
            click("홈")
        }
        click("시간표")
        click("수업 상세 미리보기")
        click("학교 공지")
        assertDestination(AppDestination.NOTICE)
        // 공지 아래에는 이전 탭/상세가 아닌 홈, 로그인만 있어야 한다.
        popAndAssert(AppDestination.HOME)
        popAndAssert(AppDestination.LOGIN)
        compose.runOnIdle { assertFalse(navController.popBackStack()) }
    }

    @Test
    fun detailUpAndSystemBackReturnToTheirActualOrigins() {
        launch()
        click("화면 이동 미리보기")
        click("시간표")
        click("수업 상세 미리보기")
        assertDestination(AppDestination.CLASS_DETAIL)
        compose.onNodeWithText("기능 준비 중").assertIsDisplayed()
        click("뒤로")
        assertDestination(AppDestination.TIMETABLE)
        click("학습 일정")
        click("학습 항목 상세 미리보기")
        assertDestination(AppDestination.LEARNING_DETAIL)
        pressBack(AppDestination.LEARNING)
        assertDestination(AppDestination.LEARNING)
        click("홈")
        click("수업 상세 미리보기")
        click("뒤로")
        assertDestination(AppDestination.HOME)
        click("학습 항목 상세 미리보기")
        pressBack(AppDestination.HOME)
        assertDestination(AppDestination.HOME)
    }

    @Test
    fun settingsReturnsToOriginAndPreviewExitClearsTheStack() {
        launch()
        click("화면 이동 미리보기")
        click("학교 공지")
        click("설정")
        assertDestination(AppDestination.SETTINGS)
        compose.onNodeWithText("기능 준비 중").assertIsDisplayed()
        click("뒤로")
        assertDestination(AppDestination.NOTICE)
        click("미리보기 종료")
        assertDestination(AppDestination.LOGIN)
        click("화면 이동 미리보기")
        assertDestination(AppDestination.HOME)
        pressBack(AppDestination.LOGIN)
        assertDestination(AppDestination.LOGIN)
    }

    @Test
    fun savedPreviewNavigationRestoresDetailAndBackContext() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            SsuScheduleTheme { AppNavHost() }
        }
        click("화면 이동 미리보기")
        click("학습 일정")
        click("학습 항목 상세 미리보기")
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("학습 항목 상세").assertIsDisplayed()
        compose.onNodeWithText("화면 이동 미리보기 · 미인증 · 데이터 미조회").assertIsDisplayed()
        click("뒤로")
        compose.onNodeWithText("학습 항목 상세 미리보기").assertIsDisplayed()
    }

    private fun launch(isPreviewEnabled: Boolean = true) {
        compose.setContent {
            val context = LocalContext.current
            navController = remember {
                TestNavHostController(context).also { controller ->
                    controller.navigatorProvider.addNavigator(ComposeNavigator())
                }
            }
            SsuScheduleTheme {
                AppNavHost(navController = navController, isPreviewEnabled = isPreviewEnabled)
            }
        }
    }

    private fun click(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performClick()
        compose.waitForIdle()
    }

    private fun pressBack(expected: AppDestination) {
        SystemBackSupport(compose) { compose.activity }.pressAndAwait(expected.route, {
            compose.runOnUiThread { navController.currentDestination?.route }
        })
    }

    private fun assertDestination(destination: AppDestination) {
        compose.runOnIdle {
            assertEquals(destination.route, navController.currentDestination?.route)
        }
    }

    private fun popAndAssert(destination: AppDestination) {
        compose.runOnIdle { navController.popBackStack() }
        compose.waitForIdle()
        assertDestination(destination)
    }
}
