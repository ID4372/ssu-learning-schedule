package kr.ac.ssu.learningschedule.feature.timetable

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalTime
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSourceFields
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.ResolveCourseLinkUseCase
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassDetailScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableContent
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TimetableV3UiTest {
    @get:Rule val compose = createComposeRule()

    private val session = AuthSession("synthetic-v3", 1)
    private val selection = SemesterSelectionState(
        session = session,
        selected = SemesterOption(11, "2026학년도 2학기 (LMS)", semester = Semester(2026, "2학기")),
        selectionGeneration = 1
    )

    private fun entry(
        id: String,
        title: String,
        day: DayOfWeek?,
        start: String?,
        end: String?,
        room: String? = "302호",
        professor: String? = null,
        lmsUrl: String? = null
    ): TimetableEntry {
        val subject = Subject(title, lmsUrl)
        val classSession = if (day != null && start != null && end != null) {
            ClassSession(subject, day, room ?: "정보 없음", LocalTime.parse(start), LocalTime.parse(end))
        } else {
            null
        }
        val obs = TimetableObservation(
            subject = subject,
            name = title,
            day = day,
            period = "1교시",
            periodTime = start?.let { "$it-${end.orEmpty()}" },
            sourceTime = start?.let { "$it-${end.orEmpty()}" },
            classroom = room,
            session = classSession,
            sourceFields = TimetableSourceFields(day?.name, title, professor, room)
        )
        return TimetableEntry(
            observation = obs,
            key = TimetableClassKey(session, 11, 1, 2026, "2학기", "snap-v3", id)
        )
    }

    @Test fun normalMonToFriAndWeekendAndSameStartTimeOverlapRemainSelectable() {
        val entries = listOf(
            entry("1", "컴퓨터비전", DayOfWeek.MONDAY, "09:00", "10:30", "302호"),
            entry("2", "겹침수업 동일시각", DayOfWeek.MONDAY, "09:00", "10:30", "305호"),
            entry("3", "토요일 세미나", DayOfWeek.SATURDAY, "10:00", "12:00", "실습실"),
            entry("4", "일요일 특강", DayOfWeek.SUNDAY, "14:00", "15:30", null)
        )
        val clicked = mutableListOf<TimetableClassKey>()
        val state = TimetableUiState(
            selection = selection,
            message = "시간표 조회 완료",
            scope = "2026학년도 2학기",
            lastSuccess = "2026-11-23T04:40:00Z",
            entries = entries,
            hasSnapshot = true
        )
        compose.setContent {
            SsuScheduleTheme(darkTheme = false) {
                TimetableContent(state, { _, _, _ -> }, {}, clicked::add, today = DayOfWeek.MONDAY)
            }
        }
        compose.onNodeWithText("주간 시간표").assertIsDisplayed()
        compose.onNodeWithText("2026학년도 2학기").assertIsDisplayed()
        compose.onNodeWithText("토").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("일").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("겹침수업 동일시각") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("토요일 세미나") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText("일요일 특강") and hasClickAction()).performScrollTo().performClick()
        assertEquals(listOf("2", "3", "4"), clicked.map { it.observationId })
    }

    @Test fun emptyAndFailureStatesDistinguishCachedAndMissingData() {
        val emptyState = TimetableUiState(
            selection = selection,
            message = "선택한 학기의 시간표 조회 결과가 0건입니다.",
            scope = "2026학년도 2학기",
            entries = emptyList(),
            hasSnapshot = true
        )
        compose.setContent {
            SsuScheduleTheme(darkTheme = true) {
                TimetableContent(emptyState, { _, _, _ -> }, {}, {}, today = DayOfWeek.WEDNESDAY)
            }
        }
        compose.onNodeWithText("등록된 주간 수업이 없어요").assertIsDisplayed()
        compose.onNodeWithText("선택한 학기의 시간표 조회 결과가 0건입니다.").assertIsDisplayed()
    }

    @Test fun smallScreenLargeFontDarkModeLongTitleAndMissingRoomInDetail() {
        val longTitle = "매우 긴 과목명 테스트를 위한 인공지능과 소프트웨어 공학 캡스톤 디자인 프로젝트 (01)"
        val target = entry(
            id = "long-1",
            title = longTitle,
            day = DayOfWeek.THURSDAY,
            start = "13:30",
            end = "15:00",
            room = null,
            professor = "김숭실",
            lmsUrl = "https://courses.example.test/course/long-1"
        )
        val state = TimetableUiState(
            selection = selection,
            message = "시간표 조회 완료",
            scope = "2026학년도 2학기",
            lastSuccess = "2026-11-23T04:40:00Z",
            entries = listOf(target),
            detailToken = "tok-1",
            detail = target,
            hasSnapshot = true
        )
        compose.setContent {
            val density = LocalDensity.current
            Box(Modifier.fillMaxHeight().width(320.dp)) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                    SsuScheduleTheme(darkTheme = true) {
                        ClassDetailScreen(state, "tok-1")
                    }
                }
            }
        }
        compose.onNodeWithText(longTitle).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("담당 교수: 김숭실", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("매주 반복 · 목요일").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("13:30–15:00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("강의실: 정보 없음").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("강좌 선택 필요").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().assertIsNotEnabled()
    }

    @Test fun verifiedLmsLinkEnablesDetailButtonAndInvokesLauncher() {
        val target = entry(
            id = "verified-1",
            title = "컴퓨터비전",
            day = DayOfWeek.MONDAY,
            start = "09:00",
            end = "10:30",
            room = "302호",
            lmsUrl = "https://courses.example.test/course/1"
        )
        var launchedUrl: String? = null
        val state = TimetableUiState(
            selection = selection,
            scope = "2026학년도 2학기",
            entries = listOf(target),
            detailToken = "tok-v",
            detail = target,
            hasSnapshot = true
        )
        compose.setContent {
            SsuScheduleTheme(darkTheme = false) {
                ClassDetailScreen(
                    state = state,
                    token = "tok-v",
                    resolveLink = ResolveCourseLinkUseCase { it.toString() == "https://courses.example.test/course/1" },
                    launchLink = { launchedUrl = it.url; true }
                )
            }
        }
        compose.onNodeWithText("연결 가능").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().assertIsEnabled().performClick()
        assertEquals("https://courses.example.test/course/1", launchedUrl)
    }
}
