package kr.ac.ssu.learningschedule.app.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Clock
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kr.ac.ssu.learningschedule.app.home.presentation.HOME_KST_ZONE
import kr.ac.ssu.learningschedule.app.home.presentation.HomeScreen
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Notice
import kr.ac.ssu.learningschedule.core.domain.model.NoticeCategory
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.IdentifiedNotice
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeKey
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeScope
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeSnapshot
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeStatus
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenV3UiTest {

    @get:Rule
    val compose = createComposeRule()

    private val fixedNow: Instant = LocalDate.of(2026, 11, 23)
        .atTime(LocalTime.of(14, 0))
        .atZone(HOME_KST_ZONE)
        .toInstant()

    private val fixedClock: Clock = Clock.fixed(fixedNow, ZoneOffset.UTC)

    private fun classEntry(id: String, title: String, start: String, end: String, room: String?): TimetableEntry {
        val subject = Subject(title)
        val session = ClassSession(subject, DayOfWeek.MONDAY, room ?: "정보 없음", LocalTime.parse(start), LocalTime.parse(end))
        return TimetableEntry(
            observation = TimetableObservation(subject, title, DayOfWeek.MONDAY, null, null, null, room, session),
            key = TimetableClassKey(AuthSession("synthetic", 1), 11, 1, 2026, "2학기", "snap", id)
        )
    }

    private fun learningEntry(
        id: String,
        subject: String,
        title: String,
        dueAt: Instant?,
        sourceKey: String? = "assignment:$id"
    ): LearningEntry = LearningEntry(
        courseId = 10,
        sourceKey = sourceKey,
        item = LearningItem(
            subject = Subject(subject),
            title = title,
            itemType = LearningItemType.ASSIGNMENT,
            dueAt = dueAt
        )
    )

    private fun noticeRow(id: String, title: String, category: String): IdentifiedNotice = IdentifiedNotice(
        key = NoticeKey("scatch.ssu.ac.kr", "합성 팀", "https://scatch.ssu.ac.kr/$id"),
        notice = Notice(
            title = title,
            postedDate = LocalDate.of(2026, 11, 23),
            source = "학생 공지",
            originalUrl = "https://scatch.ssu.ac.kr/$id",
            categories = setOf(NoticeCategory(category))
        )
    )

    @Test
    fun deadlineHealthBarPolicyUpdatesImmediatelyWithoutRefetch() {
        var policy by mutableStateOf(DeadlineHealthBarPolicy.DEFAULT)
        val entries = listOf(
            learningEntry("1", "컴퓨터비전", "합성 보고서 1", fixedNow.plus(Duration.ofHours(8))),
            learningEntry("2", "소프트웨어공학", "합성 설계 2", fixedNow.plus(Duration.ofHours(48))),
            learningEntry("3", "HCI", "합성 평가 3", fixedNow.plus(Duration.ofHours(120))),
            learningEntry("past", "지난과목", "지난 과제", fixedNow.minus(Duration.ofHours(2))),
            learningEntry("nodue", "미정과목", "마감 없는 과제", null)
        )
        val learningState = LearningListUiState(
            snapshot = LearningState(status = LearningStatus.READY, entries = entries, succeededAt = fixedNow.toEpochMilli()),
            now = fixedNow
        )

        compose.setContent {
            SsuScheduleTheme(deadlineHealthBarPolicy = policy) {
                HomeScreen(
                    selectedSemester = "2026학년도 2학기",
                    timetable = TimetableUiState(hasSnapshot = true),
                    onTimetable = {},
                    clock = fixedClock,
                    learning = learningState
                )
            }
        }

        // Default 24h / 72h / 168h -> 8h 임박, 48h 주의, 120h 여유
        compose.onNodeWithText("임박").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("주의").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("여유").performScrollTo().assertIsDisplayed()
        compose.onNode(hasContentDescription("마감 체력바 임박", substring = true)).assertExists()
        compose.onNodeWithText("지난 과제").assertDoesNotExist()
        compose.onNodeWithText("마감 없는 과제").assertDoesNotExist()

        // Change S08 policy: urgent=72h, warning=144h, max=240h -> 8h & 48h become 임박, 120h becomes 주의
        compose.runOnIdle {
            policy = DeadlineHealthBarPolicy(
                urgentThresholdHours = 72,
                warningThresholdHours = 144,
                maxDurationHours = 240
            )
        }
        compose.onAllNodesWithText("임박").assertCountEquals(2)
        compose.onAllNodesWithText("주의").assertCountEquals(1)
        compose.onAllNodesWithText("여유").assertCountEquals(0)
    }

    @Test
    fun dashboardActionsNavigateAndSemesterChangeUpdatesHeader() {
        var semester by mutableStateOf("2026학년도 1학기")
        var timetableClicks = 0
        var learningAllClicks = 0
        var noticeAllClicks = 0
        val clickedClasses = mutableListOf<TimetableClassKey>()
        val clickedLearning = mutableListOf<LearningEntry>()

        val currentClass = classEntry("c1", "컴퓨터비전", "13:30", "14:45", null)
        val nextClass = classEntry("c2", "소프트웨어공학", "15:00", "16:15", "302호")
        val learningItem = learningEntry("l1", "컴퓨터비전", "합성 과제", fixedNow.plus(Duration.ofHours(10)))
        val notice = noticeRow("n1", "장학금 신청 일정 안내", "장학")

        compose.setContent {
            SsuScheduleTheme {
                HomeScreen(
                    selectedSemester = semester,
                    timetable = TimetableUiState(
                        entries = listOf(currentClass, nextClass),
                        hasSnapshot = true,
                        message = "시간표 조회 완료",
                        scope = "2026학년도 1학기"
                    ),
                    onTimetable = { timetableClicks++ },
                    onClass = { clickedClasses.add(it) },
                    clock = fixedClock,
                    recentNotices = NoticeSnapshot(
                        NoticeScope(),
                        listOf(notice),
                        succeededAt = fixedNow,
                        status = NoticeStatus.SUCCESS
                    ),
                    onAllNotices = { noticeAllClicks++ },
                    onAllLearning = { learningAllClicks++ },
                    learning = LearningListUiState(
                        snapshot = LearningState(status = LearningStatus.READY, entries = listOf(learningItem)),
                        now = fixedNow
                    ),
                    onLearningItem = { clickedLearning.add(it) }
                )
            }
        }

        compose.onNodeWithText("현재 선택 학기: 2026학년도 1학기").assertIsDisplayed()
        compose.onNodeWithText("진행 중").assertIsDisplayed()
        compose.onNode(hasText("컴퓨터비전") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("소프트웨어공학") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf(currentClass.key, nextClass.key), clickedClasses)

        compose.onNode(hasText("주간 시간표 보기") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, timetableClicks)

        compose.onNode(hasText("학습 항목 상세 보기") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf(learningItem), clickedLearning)

        compose.onNode(hasText("학습 일정 전체 보기") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, learningAllClicks)

        compose.onNodeWithText("장학금 신청 일정 안내").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("학교 공지 전체 보기") and hasClickAction()).performScrollTo().performClick()
        assertEquals(1, noticeAllClicks)

        compose.runOnIdle { semester = "2026학년도 2학기" }
        compose.onNodeWithText("현재 선택 학기: 2026학년도 2학기").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun compact320dpDarkAnd2xFontScaleWithLongTitlesRemainsScrollableAndReadable() {
        val longTitleClass = classEntry(
            "long",
            "매우 긴 과목명 테스트를 위한 소프트웨어공학 및 분산시스템 설계 실습 심화",
            "13:30",
            "14:45",
            "정보과학관 21302호"
        )
        val longLearning = learningEntry(
            "longL",
            "아주 긴 과목 이름과 분반 정보 (01분반)",
            "매우 긴 과제 제목이 두 줄을 넘어가도 카드와 체력바가 깨지지 않는지 확인하는 과제",
            fixedNow.plus(Duration.ofHours(18))
        )
        val longNotice = noticeRow(
            "longN",
            "2026학년도 2학기 국가장학금 및 교내장학금 신청 일정과 서류 제출 안내 공지사항",
            "장학"
        )

        compose.setContent {
            SsuScheduleTheme(darkTheme = true) {
                Box(Modifier.size(320.dp, 560.dp)) {
                    CompositionLocalProvider(
                        LocalDensity provides Density(LocalDensity.current.density, fontScale = 2.0f)
                    ) {
                        HomeScreen(
                            selectedSemester = "2026학년도 2학기",
                            timetable = TimetableUiState(
                                entries = listOf(longTitleClass),
                                hasSnapshot = true,
                                message = "시간표 조회 완료",
                                scope = "2026학년도 2학기"
                            ),
                            onTimetable = {},
                            clock = fixedClock,
                            recentNotices = NoticeSnapshot(
                                NoticeScope(),
                                listOf(longNotice),
                                succeededAt = fixedNow,
                                status = NoticeStatus.SUCCESS
                            ),
                            learning = LearningListUiState(
                                snapshot = LearningState(status = LearningStatus.READY, entries = listOf(longLearning)),
                                now = fixedNow
                            )
                        )
                    }
                }
            }
        }

        compose.onNodeWithText("오늘의 학습 일정").assertIsDisplayed()
        compose.onNodeWithText("마감까지 남은 시간").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("최근 학교 공지").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("최근 공지 새로고침").performScrollTo().assertIsDisplayed()
    }
}
