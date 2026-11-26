package kr.ac.ssu.learningschedule.feature.account

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SemesterSelectionUiTest {
    @get:Rule val compose = createComposeRule()
    private val a = SemesterOption(11, "합성 학기 A")
    private val b = SemesterOption(22, "합성 학기 B")
    private lateinit var semesters: SemesterUiHarness
    private val auth = AuthRepositoryImpl(object : AuthDataSource {
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    }) { completion ->
        semesters.scope.launch { semesters.repository.clearForLogout(); completion(true) }
    }
    private val login = LoginViewModel(auth)

    private lateinit var learning: LearningListViewModel
    private lateinit var timetable: TimetableViewModel
    private val notices = object : NoticeRepository {
        override fun fetch(scope: NoticeScope) = flowOf(NoticeResult(scope, NoticeStatus.EMPTY))
        override suspend fun fetchCategories() = NoticeCategoriesResult(NoticeStatus.EMPTY)
        override fun observe(scope: NoticeScope) = flowOf(NoticeSnapshot(scope, status = NoticeStatus.EMPTY))
        override suspend fun refresh(scope: NoticeScope) = Unit
    }
    @After fun close() {
        if (this::learning.isInitialized) learning.viewModelScope.cancel()
        if (this::timetable.isInitialized) timetable.viewModelScope.cancel()
        semesters.close(); login.viewModelScope.cancel()
    }

    @Test fun listLoadingEmptyNetworkRetryAndExpirationAreDistinct() {
        launch()
        compose.onNodeWithText("학기 확인 중").assertIsDisplayed()
        respond(SemesterListResult())
        compose.onNodeWithText("조회 가능한 학기가 없습니다.").assertIsDisplayed()
        click("학기 목록 다시 조회")
        respond(SemesterListResult(failure = SemesterFailure.NETWORK))
        compose.onNodeWithText("네트워크 연결을 확인한 뒤 다시 시도해 주세요.").assertIsDisplayed()
        click("학기 목록 다시 조회")
        respond(SemesterListResult(listOf(a, b)))
        compose.onNodeWithText(a.displayName).assertIsDisplayed()
        click("학기 목록 다시 조회")
        respond(SemesterListResult(failure = SemesterFailure.EXPIRED))
        compose.onNodeWithText("인증이 만료되었습니다. 다시 로그인해 주세요.").assertIsDisplayed()
        compose.onNodeWithText(a.displayName).assertDoesNotExist()
    }

    @Test fun applyWaitsForStoreThenHomeAndSettingsShowCurrentSemesterAndFailurePreservesIt() {
        launch(); respond(SemesterListResult(listOf(a, b)))
        selectRadio(0)
        compose.runOnIdle { semesters.store.gate = CompletableDeferred() }
        click("학기 적용")
        compose.onNodeWithText("학기 저장 중").assertIsDisplayed()
        compose.onNodeWithText("현재 선택 학기: 미선택").assertIsDisplayed()
        compose.onNodeWithText("학기 적용").assertIsNotEnabled()
        compose.runOnIdle { semesters.store.gate?.complete(Unit) }
        compose.onNodeWithText("현재 선택 학기: ${a.displayName}").assertIsDisplayed()
        // V3 home replaces the legacy placeholder with an actionable timetable entry.
        compose.onNode(hasText("주간 시간표 보기") and hasClickAction()).performScrollTo().assertIsDisplayed()
        click("설정")
        selectRadio(1)
        compose.runOnIdle { semesters.store.fail = true }
        click("학기 적용")
        compose.onNodeWithText("학기 저장에 실패했습니다. 기존 학기를 유지합니다. 적용을 다시 시도해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("현재 선택 학기: ${a.displayName}").assertIsDisplayed()
        compose.runOnIdle { semesters.store.fail = false }
        click("학기 적용")
        compose.onNodeWithText("현재 선택 학기: ${b.displayName}").assertIsDisplayed()
        click("뒤로")
        compose.onNodeWithText("현재 선택 학기: ${b.displayName}").assertIsDisplayed()
        click("설정")
        compose.onNodeWithText("현재 선택 학기: ${b.displayName}").assertIsDisplayed()
        click("로그아웃")
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.runOnIdle { assertNull(semesters.store.value) }
        compose.onNodeWithText("현재 선택 학기: ${b.displayName}").assertDoesNotExist()
    }

    @Test fun backgroundCallbackAndMissingIdentifiersAreHandledWithoutEnablingInvalidChoice() {
        launch()
        val worker = Thread {
            requireNotNull(semesters.callback)(SemesterListResult(listOf(SemesterOption(null, null), a)))
        }
        worker.start(); worker.join()
        compose.waitForIdle()
        compose.onNodeWithText("학기 이름 정보 없음").assertIsDisplayed()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[0].assertIsNotEnabled()
        compose.onNodeWithText("학기 적용").assertIsNotEnabled()
    }

    private fun launch() {
        semesters = SemesterUiHarness(auth)
        // Semester navigation tests use no school/public network or production authentication state.
        learning = LearningListViewModel(object : LearningRepository {
            override val state = MutableStateFlow(LearningState())
            override suspend fun refresh(query: LearningQuery) = Unit
        }, semesters.repository, auth)
        timetable = TimetableViewModel(object : TimetableRepository {
            override val state = MutableStateFlow(TimetableState())
            override suspend fun refresh() = Unit
        }, semesters.repository, auth)
        compose.runOnIdle { auth.login("synthetic-A", "synthetic-password") }
        compose.setContent {
            SsuScheduleTheme { AppNavHost(isPreviewEnabled = false, loginViewModel = login, semesterViewModel = semesters.model,
                learningViewModel = learning, timetableViewModel = timetable, noticeRepository = notices) }
        }
        compose.waitUntil { semesters.callback != null }
    }
    private fun respond(result: SemesterListResult) {
        compose.runOnIdle { requireNotNull(semesters.callback)(result) }
        compose.waitForIdle()
    }
    private fun selectRadio(index: Int) {
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))[index].performScrollTo().performClick()
    }
    private fun click(text: String) {
        val node = compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction())
        if (text != "설정" && text != "뒤로") node.performScrollTo()
        node.performClick()
        compose.waitForIdle()
    }
}
