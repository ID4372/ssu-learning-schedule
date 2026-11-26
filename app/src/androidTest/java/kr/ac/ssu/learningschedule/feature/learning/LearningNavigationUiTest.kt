package kr.ac.ssu.learningschedule.feature.learning

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.navigation.SystemBackSupport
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
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.*
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningItemLink
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LearningNavigationUiTest {
    // Source mapping uses Dispatchers.Default. Await its actual result, not just Compose idleness.
    private val asyncTimeoutMillis = 10_000L
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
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
    private val detail = LearningDetailViewModel(model)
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
        detail.viewModelScope.cancel(); model.viewModelScope.cancel(); timetable.viewModelScope.cancel()
        login.viewModelScope.cancel(); semesters.close()
    }
    private fun launch() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a, b)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.setContent { SsuScheduleTheme {
            AppNavHost(isPreviewEnabled = false, loginViewModel = login, semesterViewModel = semesters.model,
                timetableViewModel = timetable, noticeRepository = notices, learningViewModel = model,
                learningDetailViewModel = detail)
        } }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.isNotEmpty() }
    }
    private fun result(term: Int, title: String) = LearningRemoteResult(listOf(RemoteLearningCourse(10, term,
        "합성 과목", false, listOf(RemoteLearningItem("assignment", 1, null, null, title, null,
            LearningDeadlines("2026-11-30T00:00:00Z", null, null, null, null))))))
    private fun click(text: String, scroll: Boolean = false) {
        val node = compose.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction())
        if (scroll) node.performScrollTo()
        node.performClick(); compose.waitForIdle()
    }
    private fun show(text: String) {
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            model.currentState().entries.any { it.item.title == text }
        }
        compose.onNodeWithTag("learning_list").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }
    private fun screen(): String? = when {
        compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() -> "detail"
        compose.onAllNodesWithTag("learning_list").fetchSemanticsNodes().isNotEmpty() -> "list"
        compose.onAllNodes(hasText("학습 일정 전체 보기") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() -> "home"
        else -> null
    }
    private fun backTo(expected: String) = SystemBackSupport(compose) { compose.activity }
        .pressAndAwait(expected, ::screen)
    @Test fun homeAndTabEntrySettingsUpAndSystemBackKeepRealOrigins() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "합성 과제 A")) }
        click("학습 일정 전체 보기", true)
        show("합성 과제 A")
        click("설정"); click("뒤로")
        show("합성 과제 A")
        backTo("home")
        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).assertExists()
        click("학습 일정")
        show("합성 과제 A")
        click("시간표")
        backTo("home")
        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).assertExists()
        compose.runOnIdle { assertEquals(1, callbacks.size) }
    }
    @Test fun semesterAtoBtoAAndLogoutHideOldResponsesAndFilters() {
        launch(); click("학습 일정")
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 2 }
        compose.runOnIdle {
            assertEquals(listOf(11, 22), callbacks.map { it.first })
            callbacks[0].second(result(11, "늦은 이전 과제"))
            callbacks[1].second(result(22, "합성 과제 B"))
        }
        show("합성 과제 B")
        compose.onNodeWithText("늦은 이전 과제").assertDoesNotExist()
        compose.runOnIdle { runBlocking { semesters.repository.select(a) } }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 3 }
        compose.runOnIdle { assertEquals(listOf(11, 22, 11), callbacks.map { it.first }) }
        compose.onNodeWithText("합성 과제 B").assertDoesNotExist()
        compose.runOnIdle { callbacks[2].second(result(11, "새로운 과제 A")) }
        show("새로운 과제 A")
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("새로운 과제 A").assertDoesNotExist()
        compose.runOnIdle { auth.login("synthetic-B", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.repository.state.value.session?.studentNumber == "synthetic-B" }
        compose.onNodeWithText("새로운 과제 A").assertDoesNotExist()
    }

    @Test fun listDetailUpPreservesCourseFilterAndHomeDetailReturnsHome() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "합성 상세 과제")) }
        click("학습 일정 전체 보기", true)
        compose.onNodeWithTag("learning_list").performScrollToNode(hasTestTag("learning_course_filter"))
        compose.onNodeWithTag("learning_course_filter").performClick()
        click("합성 과목")
        show("합성 상세 과제")
        compose.onNodeWithText("합성 상세 과제").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("learning_detail").assertExists()
        compose.onNodeWithText("합성 상세 과제").assertIsDisplayed()
        compose.onNodeWithText("LMS에서 항목 열기").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("LMS 항목 주소가 없어 연결할 수 없습니다.").assertExists()
        click("뒤로")
        compose.onNodeWithTag("learning_list").assertExists()
        compose.onNodeWithTag("learning_course_filter").assertTextContains("합성 과목")
        show("합성 상세 과제")
        compose.onNodeWithText("합성 상세 과제").performClick()
        compose.waitForIdle()
        backTo("list")
        compose.onNodeWithTag("learning_course_filter").assertTextContains("합성 과목")
        click("홈")
        click("학습 항목 상세 보기", true)
        compose.onNodeWithTag("learning_detail").assertExists()
        click("뒤로")
        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).assertExists()
        compose.onNodeWithTag("learning_detail").assertDoesNotExist()
        click("학습 항목 상세 보기", true)
        backTo("home")
    }

    @Test fun changingSemesterWhileDetailIsOpenImmediatelyRemovesOldContent() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "이전 상세 과제")) }
        click("학습 일정")
        show("이전 상세 과제")
        compose.onNodeWithText("이전 상세 과제").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("이전 상세 과제").assertIsDisplayed()
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.onNodeWithText("이전 상세 과제").assertDoesNotExist()
        compose.onNodeWithText("LMS에서 항목 열기").assertDoesNotExist()
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithTag("learning_detail").assertDoesNotExist()
    }

    @Test fun failedExternalLaunchStaysInDetailAndNeverReplaysOnRecomposition() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.isNotEmpty() }
        var token: String? = null
        var attempts = 0
        compose.runOnIdle {
            callbacks[0].second(LearningRemoteResult(listOf(RemoteLearningCourse(10, 11, "합성 과목", false,
                listOf(RemoteLearningItem("assignment", 7, null, null, "합성 원문 과제",
                    "https://canvas.ssu.ac.kr/courses/10/assignments/7",
                    LearningDeadlines(null, null, null, null, null)))))))
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { model.currentState().snapshot.entries.isNotEmpty() }
        compose.runOnIdle { token = detail.select(model.currentState().snapshot.entries.single(), LearningOrigin.LEARNING) }
        compose.setContent { SsuScheduleTheme {
            LearningDetailScreen(detail, token, onList = {}, launchLink = { attempts++; false })
        } }
        click("LMS에서 항목 열기", true)
        compose.onNodeWithTag("learning_detail").assertExists()
        compose.onNodeWithText("외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인한 뒤 다시 시도해 주세요.").assertExists()
        compose.onNodeWithText("마감일 정보 없음").assertExists()
        compose.runOnIdle { model.updateTime(java.time.Instant.parse("2026-11-21T01:00:00Z")) }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, attempts) }
    }

    @Test fun expiredLoginRestoresSameTargetWithNewTokenAndExplicitLogoutDiscardsIt() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "만료 전 과제")) }
        click("학습 일정")
        show("만료 전 과제")
        compose.onNodeWithText("만료 전 과제").performClick()
        compose.waitForIdle()
        val oldEntry = model.currentState().snapshot.entries.single()
        val oldToken = requireNotNull(detail.uiState.value.selection?.token)
        compose.runOnIdle { auth.expire(requireNotNull(auth.state.value.session).generation) }
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("만료 전 과제").assertDoesNotExist()
        compose.runOnIdle { assertTrue(detail.linkForClick(oldToken) is LearningItemLink.Unavailable) }
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 2 }
        compose.runOnIdle { callbacks[1].second(result(11, "재인증 후 과제")) }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { screen() == "detail" }
        // The restored route deliberately shows Loading before the background mapping completes.
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            detail.uiState.value.entry?.item?.title == "재인증 후 과제"
        }
        compose.onNodeWithText("재인증 후 과제").assertIsDisplayed()
        compose.runOnIdle {
            assertNotEquals(oldToken, detail.uiState.value.selection?.token)
            assertNull(detail.currentState(oldToken).entry)
            assertNull(detail.select(oldEntry, LearningOrigin.LEARNING))
        }
        click("설정")
        click("로그아웃", true)
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 3 }
        compose.runOnIdle { callbacks[2].second(result(11, "로그아웃 후 새 과제")) }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { screen() == "home" }
        compose.onNodeWithTag("learning_detail").assertDoesNotExist()
        compose.runOnIdle { assertNull(detail.restore()) }
    }

    @Test fun expiredTargetCannotRestoreIntoDifferentAccountOrPreviousSemesterGeneration() {
        launch()
        compose.runOnIdle { callbacks[0].second(result(11, "계정 A 과제")) }
        click("학습 일정")
        show("계정 A 과제")
        compose.onNodeWithText("계정 A 과제").performClick()
        compose.waitForIdle()
        val token = requireNotNull(detail.uiState.value.selection?.token)
        compose.runOnIdle { auth.expire(requireNotNull(auth.state.value.session).generation) }
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.runOnIdle { auth.login("synthetic-B", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null && semesters.repository.state.value.session?.studentNumber == "synthetic-B" }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a, b)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 2 }
        compose.runOnIdle { callbacks[1].second(result(11, "계정 B 과제")) }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { screen() == "home" }
        compose.onNodeWithTag("learning_detail").assertDoesNotExist()
        compose.runOnIdle { assertNull(detail.currentState(token).entry) }
        click("학습 일정")
        show("계정 B 과제")
        compose.onNodeWithText("계정 B 과제").performClick()
        compose.waitForIdle()
        val accountBToken = requireNotNull(detail.uiState.value.selection?.token)
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 3 }
        compose.runOnIdle { callbacks[2].second(result(22, "학기 B 과제")) }
        compose.runOnIdle { runBlocking { semesters.repository.select(a) } }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == 4 }
        compose.runOnIdle { callbacks[3].second(result(11, "다시 학기 A 과제")) }
        compose.onNodeWithText("계정 B 과제").assertDoesNotExist()
        compose.onNodeWithText("다시 학기 A 과제").assertDoesNotExist()
        compose.runOnIdle {
            assertNull(detail.currentState(accountBToken).entry)
            assertTrue(detail.linkForClick(accountBToken) is LearningItemLink.Unavailable)
        }
    }

    @Test fun originalUrlBuildsBrowsableIntentWhileInvalidMissingAndUnverifiedUrlsNeverLaunch() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.isNotEmpty() }
        val original = "https://canvas.ssu.ac.kr/courses/10/assignments/7"
        val intents = mutableListOf<Intent>()
        fun resultWithUrl(url: String?) = LearningRemoteResult(listOf(RemoteLearningCourse(10, 11, "합성 과목", false,
            listOf(RemoteLearningItem("assignment", 7, null, null, "합성 URL 과제", url,
                LearningDeadlines(null, null, null, null, null))))))
        compose.runOnIdle { callbacks[0].second(resultWithUrl(original)) }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { model.currentState().snapshot.status == LearningStatus.READY }
        var token: String? = null
        compose.runOnIdle { token = detail.select(model.currentState().snapshot.entries.single(), LearningOrigin.LEARNING) }
        compose.setContent { SsuScheduleTheme {
            LearningDetailScreen(detail, token, onList = {}, launchLink = { url ->
                ExternalLinkLauncher { intent -> intents.add(intent) }.open(url)
            })
        } }
        click("LMS에서 항목 열기", true)
        compose.runOnIdle {
            val intent = intents.single()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertTrue(intent.categories.contains(Intent.CATEGORY_BROWSABLE))
            assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            assertEquals(original, intent.dataString)
            assertTrue(intent.extras == null || intent.extras!!.isEmpty)
        }
        for (url in listOf(null, "  ", "javascript:alert(1)", "https://canvas.ssu.ac.kr.evil.example/courses/10/assignments/7",
            "https://commons.ssu.ac.kr/unverified", "$original?access_token=synthetic")) {
            val before = callbacks.size
            compose.runOnIdle { model.refresh() }
            compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.size == before + 1 }
            compose.runOnIdle { callbacks.last().second(resultWithUrl(url)) }
            compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { model.currentState().snapshot.status == LearningStatus.READY }
            compose.onNodeWithText("LMS에서 항목 열기").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("합성 URL 과제").assertExists()
            compose.runOnIdle { assertEquals(1, intents.size) }
        }
    }

    @Test fun detailRendersSanitizedHtmlDescriptionPeriodBoundsAndSupportsDarkLargeFont() {
        compose.runOnIdle { auth.login("synthetic-A", "synthetic") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(a)))
            runBlocking { semesters.repository.select(a) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { callbacks.isNotEmpty() }
        val html = """
            <p>요구사항 기반 아키텍처 설계 안내문입니다.</p>
            <script>alert('xss')</script>
            <ul><li>모듈별 아키텍처</li><li><a href="javascript:alert(1)">차단 링크</a></li></ul>
        """.trimIndent()
        compose.runOnIdle {
            callbacks[0].second(
                LearningRemoteResult(
                    listOf(
                        RemoteLearningCourse(
                            10, 11, "소프트웨어공학", false,
                            listOf(
                                RemoteLearningItem(
                                    type = "assignment",
                                    assignmentId = 7,
                                    componentId = null,
                                    moduleItemId = null,
                                    title = "과제 5. 아키텍처 설계",
                                    url = "https://canvas.ssu.ac.kr/courses/10/assignments/7",
                                    deadlines = LearningDeadlines(
                                        dueDate = "2026-11-15T14:59:00Z",
                                        dueAt = "2026-11-15T14:59:00Z",
                                        submissionDeadline = null,
                                        lateAt = "2026-11-18T14:59:00Z",
                                        lockAt = "2026-11-21T14:59:00Z",
                                        unlockAt = "2026-11-02T15:00:00Z"
                                    ),
                                    description = html
                                )
                            )
                        )
                    )
                )
            )
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { model.currentState().snapshot.entries.isNotEmpty() }
        var token: String? = null
        compose.runOnIdle { token = detail.select(model.currentState().snapshot.entries.single(), LearningOrigin.LEARNING) }
        compose.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 2.0f)) {
                SsuScheduleTheme(darkTheme = true) {
                    LearningDetailScreen(detail, token, onList = {}, launchLink = { true })
                }
            }
        }
        compose.onNodeWithText("과제 5. 아키텍처 설계").assertIsDisplayed()
        compose.onNodeWithText("23:59").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("11/21 23:59 이후 잠김").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("요구사항 기반 아키텍처 설계 안내문입니다.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("모듈별 아키텍처").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("alert('xss')").assertDoesNotExist()
        compose.onNodeWithText("LMS에서 항목 열기").performScrollTo().assertIsEnabled()
    }
}
