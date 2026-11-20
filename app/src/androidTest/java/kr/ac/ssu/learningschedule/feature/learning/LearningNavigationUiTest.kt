package kr.ac.ssu.learningschedule.feature.learning

import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.feature.account.SemesterUiHarness
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LearningNavigationUiTest {
    @get:Rule val compose = createComposeRule()
    private val a = SemesterOption(11, "합성 학기 A")
    private val b = SemesterOption(22, "합성 학기 B")
    private val auth = AuthRepositoryImpl(object : AuthDataSource {
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    })
    private val semesters = SemesterUiHarness(auth)
    private val login = LoginViewModel(auth)
    private val callbacks = mutableListOf<Pair<Int, (LearningRemoteResult) -> Unit>>()
    private val repository = LearningRepositoryImpl(auth, semesters.repository,
        LearningRemoteDataSource { term, _, _, callback -> callbacks.add(term to callback) }, semesters.scope)
    private val model = LearningListViewModel(repository, semesters.repository, auth)
    private val timetable = TimetableViewModel(object : TimetableRepository {
        override val state = MutableStateFlow(TimetableState())
        override suspend fun refresh() = Unit
    }, semesters.repository, auth)
    private val notices = object : NoticeRepository {
        override fun fetch(scope: NoticeScope) = flowOf(NoticeResult(scope, NoticeStatus.EMPTY))
        override suspend fun fetchCategories() = NoticeCategoriesResult(NoticeStatus.EMPTY)
        override fun observe(scope: NoticeScope) = flowOf(NoticeSnapshot(scope, status = NoticeStatus.EMPTY))
        override suspend fun refresh(scope: NoticeScope) = Unit
    }
    @After fun close() {
        model.viewModelScope.cancel(); timetable.viewModelScope.cancel()
        login.viewModelScope.cancel(); semesters.close()
    }
    private fun launch() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a, b)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.setContent { SsuScheduleTheme {
            AppNavHost(isPreviewEnabled = false, loginViewModel = login, semesterViewModel = semesters.model,
                timetableViewModel = timetable, noticeRepository = notices, learningViewModel = model)
        } }
        compose.waitUntil { callbacks.isNotEmpty() }
    }
    private fun result(term: Int, title: String) = LearningRemoteResult(listOf(RemoteLearningCourse(10, term,
        "합성 과목", false, listOf(RemoteLearningItem("assignment", 1, null, null, title, null,
            LearningDeadlines("2026-11-30T00:00:00Z", null, null, null, null))))))
    private fun click(text: String, scroll: Boolean = false) {
        val node = compose.onNode(hasText(text) and hasClickAction())
        if (scroll) node.performScrollTo()
        node.performClick(); compose.waitForIdle()
    }
    private fun show(text: String) {
        compose.onNodeWithTag("learning_list").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }
    @Test fun homeAndTabEntrySettingsUpAndSystemBackKeepRealOrigins() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "합성 과제 A")) }
        click("학습 일정 전체 보기", true)
        show("합성 과제 A")
        click("설정"); click("뒤로")
        show("합성 과제 A")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).assertExists()
        click("학습 일정")
        show("합성 과제 A")
        click("시간표")
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).assertExists()
        compose.runOnIdle { assertEquals(1, callbacks.size) }
    }
    @Test fun semesterAtoBtoAAndLogoutHideOldResponsesAndFilters() {
        launch(); click("학습 일정")
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.waitUntil { callbacks.size == 2 }
        compose.runOnIdle {
            callbacks[0].second(result(11, "늦은 이전 과제"))
            callbacks[1].second(result(22, "합성 과제 B"))
        }
        show("합성 과제 B")
        compose.onNodeWithText("늦은 이전 과제").assertDoesNotExist()
        compose.runOnIdle { runBlocking { semesters.repository.select(a) } }
        compose.waitUntil { callbacks.size == 3 }
        compose.onNodeWithText("합성 과제 B").assertDoesNotExist()
        compose.runOnIdle { callbacks[2].second(result(11, "새로운 과제 A")) }
        show("새로운 과제 A")
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("새로운 과제 A").assertDoesNotExist()
        compose.runOnIdle { auth.login("synthetic-B", "synthetic") }
        compose.waitUntil { semesters.repository.state.value.session?.studentNumber == "synthetic-B" }
        compose.onNodeWithText("새로운 과제 A").assertDoesNotExist()
    }
}
