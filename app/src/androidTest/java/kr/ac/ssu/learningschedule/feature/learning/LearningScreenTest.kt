package kr.ac.ssu.learningschedule.feature.learning

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import androidx.compose.runtime.*
import java.time.Instant
import android.os.Handler
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway
import io.github.chlwhdtn03.data.Lms.Term

/** Offline UI contract. No account, school request, screenshot or raw-response artifacts. */
class LearningScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyRetainsVideoCoverageWarningAndComparisonIsExplicit() {
        var selected: LearningQuery? = null
        compose.setContent {
            MaterialTheme { LearningListContent(ui(LearningStatus.EMPTY), refresh = { selected = it }) }
        }
        compose.onNodeWithText("조회 범위에서 반환된 항목 없음 (정상 0건)").assertIsDisplayed()
        scroll("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.").assertIsDisplayed()
        scroll("추가 강좌 조회로 비교").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(LearningQuery.SUBJECTS_COMPARISON, selected) }
    }

    @Test fun partialHasDistinctStatus() {
        compose.setContent {
            MaterialTheme { LearningListContent(ui(LearningStatus.PARTIAL), refresh = {}) }
        }
        compose.onNodeWithText("일부 조회 실패 또는 원본 정보 불완전").assertIsDisplayed()
    }

    @Test fun loadingDisablesBothQueries() {
        compose.setContent {
            MaterialTheme { LearningListContent(ui(LearningStatus.LOADING), refresh = {}) }
        }
        compose.onNodeWithText("학습 일정 새로고침").assertIsNotEnabled()
        scroll("추가 강좌 조회로 비교").assertIsNotEnabled()
    }

    private val now = Instant.parse("2026-11-21T00:00:00Z")
    private fun row(course: Int, id: Int, type: LearningItemType = LearningItemType.ASSIGNMENT,
        due: Instant? = now) = LearningEntry(course, "${type.name}:$id",
        LearningItem(Subject("합성 과목 $course"), "합성 항목 $course-$id", type, dueAt = due))
    private fun ui(status: LearningStatus, entries: List<LearningEntry> = emptyList(),
        failure: LearningFailure? = null, cached: Boolean = false): LearningListUiState {
        val session = AuthSession("synthetic", 1)
        val selection = SemesterSelectionState(session, SemesterOption(11, "합성 학기"), selectionGeneration = 1)
        val snapshot = LearningState(SemesterRequestContext(session, 11, 1, "learning", 1),
            status = status, entries = entries, failure = failure,
            succeededAt = if (cached) 0L else null, isFromCache = cached,
            courseSucceededAt = if (cached) mapOf(10 to 0L) else emptyMap())
        return learningListState(snapshot, selection, AuthState(session = session),
            LearningFilters(session, 11, 1), now)
    }
    private fun scroll(text: String): SemanticsNodeInteraction {
        compose.onNodeWithTag("learning_list").performScrollToNode(hasText(text))
        return compose.onNodeWithText(text)
    }

    @Test fun courseAndTypeControlsIntersectAndNeverRefresh() {
        val base = ui(LearningStatus.READY, listOf(row(10, 1), row(20, 2, LearningItemType.VIDEO_LECTURE)))
        var course by mutableStateOf<Int?>(null)
        var type by mutableStateOf<LearningItemType?>(null)
        var refreshes = 0
        compose.setContent {
            val filters = LearningFilters(base.selection.session, 11, 1, course, type)
            val state = learningListState(base.snapshot, base.selection, AuthState(session = base.selection.session), filters, now)
            MaterialTheme { LearningListContent(state, { refreshes++ }, { course = it }, { type = it }) }
        }
        compose.onNodeWithTag("learning_course_filter").performClick()
        compose.onNode(hasText("합성 과목 10") and hasClickAction()).performClick()
        compose.onNode(hasText("영상 강의") and hasClickAction()).performClick()
        scroll("선택한 필터에 해당하는 항목 없음").assertIsDisplayed()
        compose.onNodeWithText("조회 범위에서 반환된 항목 없음 (정상 0건)").assertDoesNotExist()
        compose.onNodeWithTag("learning_list").performScrollToNode(hasTestTag("learning_course_filter"))
        compose.onNodeWithTag("learning_course_filter").performClick()
        compose.onNodeWithText("전체 과목").performClick()
        scroll("합성 항목 20-2").assertIsDisplayed()
        compose.runOnIdle { org.junit.Assert.assertEquals(0, refreshes) }
    }

    @Test fun cachedFailureKeepsCardsAndActualSuccessTimeAndPartialIsNotEmpty() {
        var state by mutableStateOf(ui(LearningStatus.FAILED, listOf(row(10, 1)), LearningFailure.NETWORK, true))
        compose.setContent { MaterialTheme { LearningListContent(state, {}) } }
        scroll("네트워크 조회 실패 · 이전 결과가 있으면 유지합니다.").assertIsDisplayed()
        scroll("마지막 전체 조회 성공: 1970-01-01 09:00:00 KST").assertIsDisplayed()
        scroll("저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다.").assertIsDisplayed()
        scroll("합성 항목 10-1").assertIsDisplayed()
        scroll("과목 마지막 조회 성공: 1970-01-01 09:00:00 KST").assertIsDisplayed()
        compose.runOnIdle { state = ui(LearningStatus.PARTIAL, listOf(row(10, 1)), cached = true) }
        scroll("일부 조회 실패 또는 원본 정보 불완전").assertIsDisplayed()
        compose.onNodeWithTag("learning_filter_empty").assertDoesNotExist()
        compose.runOnIdle { state = ui(LearningStatus.FAILED, failure = LearningFailure.STORAGE) }
        scroll("학습 캐시를 읽거나 저장하지 못했습니다. 다시 시도해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("합성 항목 10-1").assertDoesNotExist()
    }

    @Test fun initialNoSemesterExpiredAndWholeFailureDoNotPretendEmpty() {
        var state by mutableStateOf(ui(LearningStatus.NOT_LOADED))
        compose.setContent { MaterialTheme { LearningListContent(state, {}) } }
        scroll("학습 항목 미조회 · 새로고침으로 조회하세요.").assertIsDisplayed()
        compose.runOnIdle { state = ui(LearningStatus.FAILED, failure = LearningFailure.SERVICE) }
        scroll("전체 조회 실패 · 이전 결과가 있으면 유지합니다.").assertIsDisplayed()
        compose.runOnIdle { state = LearningListUiState() }
        scroll("학기를 선택해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("학습 일정 새로고침").assertIsNotEnabled()
        compose.runOnIdle { state = LearningListUiState(expired = true) }
        scroll("인증이 만료되었습니다. 다시 로그인해 주세요.").assertIsDisplayed()
    }

    @Test fun manyRowsScrollAndUnresolvedDeadlineNeverGetsInventedTime() {
        val rows = (1..100).map { row(10, it, due = now.plusSeconds(it.toLong())) } + row(20, 101, due = null)
        compose.setContent { MaterialTheme { LearningListContent(ui(LearningStatus.READY, rows), {}) } }
        scroll("합성 항목 20-101").assertIsDisplayed()
        scroll("마감일 정보 없음 또는 미확정").assertIsDisplayed()
        scroll("2026-11-21 09:00:01 KST").assertIsDisplayed()
    }

    @Test fun compactDarkLargeTextKeepsFiltersCardsAndWarningsReachable() {
        compose.setContent {
            kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Box(Modifier.size(320.dp, 480.dp)) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                        androidx.compose.ui.unit.Density(density.density, 1.5f)) {
                        LearningListContent(ui(LearningStatus.PARTIAL, listOf(row(10, 1)), cached = true), {})
                    }
                }
            }
        }
        scroll("합성 항목 10-1").assertIsDisplayed()
        scroll("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.").assertIsDisplayed()
        compose.onNodeWithTag("learning_list").performScrollToIndex(1)
        compose.onNodeWithTag("learning_course_filter").assertIsDisplayed()
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    @Test fun gatewayConstructionAndRejectedReadKeepMainResponsive() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val callback = CountDownLatch(1)
        val heartbeat = CountDownLatch(1)
        val callbackOffMain = AtomicBoolean()
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val gateway = DefaultLmsGateway(scope)
                // Rejected inside the session boundary: no LMS singleton access or school request.
                gateway.learning(Term(id = 5, start_at = null, end_at = null), false, { false }) {
                    callbackOffMain.set(Looper.myLooper() != Looper.getMainLooper())
                    org.junit.Assert.assertFalse(it.success)
                    callback.countDown()
                }
                Handler(Looper.getMainLooper()).post { heartbeat.countDown() }
            }
            org.junit.Assert.assertTrue(heartbeat.await(15, TimeUnit.SECONDS))
            org.junit.Assert.assertTrue(callback.await(15, TimeUnit.SECONDS))
            org.junit.Assert.assertTrue(callbackOffMain.get())
        } finally { scope.cancel() }
    }
}
