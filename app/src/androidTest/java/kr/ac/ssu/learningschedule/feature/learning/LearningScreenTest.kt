package kr.ac.ssu.learningschedule.feature.learning

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chlwhdtn03.data.Lms.Term
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningFilters
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListContent
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.learningListState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Offline UI contract. No account, school request, screenshot or raw-response artifacts. */
class LearningScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyRetainsVideoCoverageWarningAndComparisonIsExplicit() {
        var selected: LearningQuery? = null
        compose.setContent {
            SsuScheduleTheme { LearningListContent(ui(LearningStatus.EMPTY), refresh = { selected = it }) }
        }
        compose.onNodeWithText("조회 범위에서 반환된 항목 없음 (정상 0건)").assertIsDisplayed()
        scroll("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.").assertIsDisplayed()
        scroll("추가 강좌 조회로 비교").performClick()
        compose.runOnIdle { assertEquals(LearningQuery.SUBJECTS_COMPARISON, selected) }
    }

    @Test fun partialHasDistinctStatus() {
        compose.setContent {
            SsuScheduleTheme { LearningListContent(ui(LearningStatus.PARTIAL), refresh = {}) }
        }
        compose.onNodeWithText("일부 조회 실패 또는 원본 정보 불완전").assertIsDisplayed()
    }

    @Test fun loadingDisablesBothQueries() {
        compose.setContent {
            SsuScheduleTheme { LearningListContent(ui(LearningStatus.LOADING), refresh = {}) }
        }
        compose.onNodeWithTag("learning_refresh_button").assertIsNotEnabled()
        scroll("추가 강좌 조회로 비교").assertIsNotEnabled()
    }

    private val now = Instant.parse("2026-11-21T00:00:00Z")
    private fun row(
        course: Int,
        id: Int,
        type: LearningItemType = LearningItemType.ASSIGNMENT,
        due: Instant? = now,
        title: String = "합성 항목 $course-$id",
        key: String? = "${type.name}:$id"
    ) = LearningEntry(
        course,
        key,
        LearningItem(Subject("합성 과목 $course"), title, type, dueAt = due)
    )

    private fun ui(
        status: LearningStatus,
        entries: List<LearningEntry> = emptyList(),
        failure: LearningFailure? = null,
        cached: Boolean = false
    ): LearningListUiState {
        val session = AuthSession("synthetic", 1)
        val selection = SemesterSelectionState(session, SemesterOption(11, "합성 학기"), selectionGeneration = 1)
        val snapshot = LearningState(
            SemesterRequestContext(session, 11, 1, "learning", 1),
            status = status,
            entries = entries,
            failure = failure,
            succeededAt = if (cached) 0L else null,
            isFromCache = cached,
            courseSucceededAt = if (cached) mapOf(10 to 0L) else emptyMap()
        )
        return learningListState(
            snapshot,
            selection,
            AuthState(session = session),
            LearningFilters(session, 11, 1),
            now
        )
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
            SsuScheduleTheme { LearningListContent(state, { refreshes++ }, { course = it }, { type = it }) }
        }
        compose.onNodeWithTag("learning_course_filter").performClick()
        compose.onNode(hasText("합성 과목 10") and hasClickAction()).performClick()
        compose.onNode(hasText("영상 강의") and hasClickAction()).performClick()
        scroll("선택한 필터에 해당하는 항목 없음").assertIsDisplayed()
        compose.onNodeWithText("조회 범위에서 반환된 항목 없음 (정상 0건)").assertDoesNotExist()
        compose.onNodeWithTag("learning_list").performScrollToNode(hasTestTag("learning_course_filter"))
        compose.onNodeWithTag("learning_course_filter").performClick()
        compose.onNodeWithText("모든 과목").performClick()
        scroll("합성 항목 20-2").assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, refreshes) }
    }

    @Test fun cachedFailureKeepsCardsAndActualSuccessTimeAndPartialIsNotEmpty() {
        var state by mutableStateOf(ui(LearningStatus.FAILED, listOf(row(10, 1)), LearningFailure.NETWORK, true))
        compose.setContent { SsuScheduleTheme { LearningListContent(state, {}) } }
        scroll("네트워크 조회 실패 · 이전 결과가 있으면 유지합니다.").assertIsDisplayed()
        scroll("저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다.").assertIsDisplayed()
        scroll("합성 항목 10-1").assertIsDisplayed()
        scroll("과목 마지막 조회 성공: 1970-01-01 09:00:00 KST").assertIsDisplayed()
        scroll("마지막 전체 조회 성공: 1970-01-01 09:00:00 KST").assertIsDisplayed()
        compose.runOnIdle { state = ui(LearningStatus.PARTIAL, listOf(row(10, 1)), cached = true) }
        scroll("일부 조회 실패 또는 원본 정보 불완전").assertIsDisplayed()
        compose.onNodeWithTag("learning_filter_empty").assertDoesNotExist()
        compose.runOnIdle { state = ui(LearningStatus.FAILED, failure = LearningFailure.STORAGE) }
        scroll("학습 캐시를 읽거나 저장하지 못했습니다. 다시 시도해 주세요.").assertIsDisplayed()
        compose.onNodeWithText("합성 항목 10-1").assertDoesNotExist()
    }

    @Test fun initialNoSemesterExpiredAndWholeFailureDoNotPretendEmpty() {
        var state by mutableStateOf(ui(LearningStatus.NOT_LOADED))
        compose.setContent { SsuScheduleTheme { LearningListContent(state, {}) } }
        scroll("학습 항목 미조회 · 새로고침으로 조회하세요.").assertIsDisplayed()
        compose.runOnIdle { state = ui(LearningStatus.FAILED, failure = LearningFailure.SERVICE) }
        scroll("전체 조회 실패 · 이전 결과가 있으면 유지합니다.").assertIsDisplayed()
        compose.runOnIdle { state = LearningListUiState() }
        scroll("학기를 선택해 주세요.").assertIsDisplayed()
        compose.onNodeWithTag("learning_refresh_button").assertIsNotEnabled()
        compose.runOnIdle { state = LearningListUiState(expired = true) }
        scroll("인증이 만료되었습니다. 다시 로그인해 주세요.").assertIsDisplayed()
    }

    @Test fun deadlineHealthBarReflectsS08PolicyAndSeparatesPastAndUnknownWithoutFakeBar() {
        var policy by mutableStateOf(DeadlineHealthBarPolicy.DEFAULT)
        val rows = listOf(
            row(10, 1, due = now.plus(Duration.ofHours(8)), title = "임박 보고서"),
            row(10, 2, due = now.plus(Duration.ofHours(48)), title = "주의 설계서"),
            row(10, 3, due = now.plus(Duration.ofHours(120)), title = "여유 평가서"),
            row(10, 4, LearningItemType.VIDEO_LECTURE, due = now.minus(Duration.ofHours(12)), title = "지난 영상"),
            row(10, 5, due = null, title = "마감 미정 안내")
        )
        compose.setContent {
            SsuScheduleTheme(deadlineHealthBarPolicy = policy) {
                LearningListContent(ui(LearningStatus.READY, rows), {})
            }
        }
        scroll("예정된 마감").assertIsDisplayed()
        scroll("임박 보고서").assertIsDisplayed()
        scroll("8시간 남음").assertIsDisplayed()
        scroll("주의 설계서").assertIsDisplayed()
        scroll("2일 남음").assertIsDisplayed()
        scroll("여유 평가서").assertIsDisplayed()
        scroll("5일 남음").assertIsDisplayed()
        scroll("지난 마감 · 마감 정보 없음").assertIsDisplayed()
        scroll("지난 영상").assertIsDisplayed()
        scroll("마감 미정 안내").assertIsDisplayed()
        scroll("LMS에 마감 시각이 제공되지 않았어요").assertIsDisplayed()

        // Only 3 upcoming items render progress bars; past-due and no-deadline must never render fake bars.
        val barNodes = compose.onAllNodes(hasContentDescription("마감 체력바", substring = true))
        compose.runOnIdle {
            // Confirm custom S08 policy (urgent <= 48h, warning <= 96h) immediately flips 48h item to URGENT
            policy = DeadlineHealthBarPolicy(urgentThresholdHours = 48, warningThresholdHours = 96, maxDurationHours = 168)
        }
        compose.waitForIdle()
        scroll("주의 설계서").assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("임박").fetchSemanticsNodes().size)
        assertTrue(barNodes.fetchSemanticsNodes().size <= 3)
    }

    @Test fun unidentifiedEntryCannotNavigateWhileValidEntryCallsOnItem() {
        var clickedTitle: String? = null
        val rows = listOf(
            row(10, 1, due = now.plus(Duration.ofHours(10)), title = "정상 식별 과제", key = "assignment:1"),
            row(10, 2, due = now.plus(Duration.ofHours(12)), title = "식별 불가 과제", key = null)
        )
        compose.setContent {
            SsuScheduleTheme {
                LearningListContent(
                    state = ui(LearningStatus.READY, rows),
                    refresh = {},
                    onItem = { clickedTitle = it.item.title }
                )
            }
        }
        scroll("식별 불가 과제").assertIsDisplayed()
        scroll("항목 식별 정보가 없어 상세를 열 수 없습니다. 다시 조회해 주세요.").assertIsDisplayed()
        scroll("정상 식별 과제").performClick()
        compose.runOnIdle { assertEquals("정상 식별 과제", clickedTitle) }
    }

    @Test fun manyRowsScrollAndUnresolvedDeadlineNeverGetsInventedTime() {
        val rows = (1..100).map { row(10, it, due = now.plusSeconds(it.toLong())) } + row(20, 101, due = null)
        compose.setContent { MaterialTheme { LearningListContent(ui(LearningStatus.READY, rows), {}) } }
        scroll("합성 항목 20-101").assertIsDisplayed()
        scroll("LMS에 마감 시각이 제공되지 않았어요").assertIsDisplayed()
        // The V3 card embeds its KST deadline in the subject/type summary text.
        scroll("합성 항목 10-1").assertIsDisplayed()
        compose.onAllNodesWithText("11/21 09:00 KST", substring = true).onFirst().assertIsDisplayed()
    }

    @Test fun compactDarkLargeTextKeepsFiltersCardsAndWarningsReachable() {
        val longTitle = "매우 긴 과제 제목 테스트: 소프트웨어공학 최종 아키텍처 설계 및 검증 보고서 제출 안내"
        compose.setContent {
            SsuScheduleTheme(darkTheme = true) {
                Box(Modifier.size(320.dp, 480.dp)) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(
                        LocalDensity provides Density(density.density, 2.0f)
                    ) {
                        LearningListContent(
                            ui(LearningStatus.PARTIAL, listOf(row(10, 1, due = now.plus(Duration.ofHours(6)), title = longTitle)), cached = true),
                            {}
                        )
                    }
                }
            }
        }
        scroll(longTitle).assertIsDisplayed()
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
                    assertFalse(it.success)
                    callback.countDown()
                }
                Handler(Looper.getMainLooper()).post { heartbeat.countDown() }
            }
            assertTrue(heartbeat.await(15, TimeUnit.SECONDS))
            assertTrue(callback.await(15, TimeUnit.SECONDS))
            assertTrue(callbackOffMain.get())
        } finally { scope.cancel() }
    }
}
