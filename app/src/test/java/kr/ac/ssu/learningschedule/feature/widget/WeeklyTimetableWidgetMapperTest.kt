package kr.ac.ssu.learningschedule.feature.widget

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStorageIdentity
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.subjectColorIndex
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.presentation.WeeklyTimetableSizeBuckets
import kr.ac.ssu.learningschedule.feature.widget.presentation.WeeklyTimetableSizeTier
import kr.ac.ssu.learningschedule.feature.widget.presentation.WeeklyTimetableWidgetMapper
import kr.ac.ssu.learningschedule.feature.widget.presentation.WeeklyTimetableWidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetReadFailureKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyTimetableWidgetMapperTest {

    private val kst = ZoneId.of("Asia/Seoul")
    private val defaultScope = WidgetVerifiedScope(
        ownerKey = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
        lmsTermId = 20262,
        academicYear = 2026,
        term = "2학기",
        selectionGeneration = 1L
    )

    @Test
    fun mapsWeekdayGridWithS03ConsistentSubjectColorsProportionalMinutesAndTodayHighlight() {
        val cv = Subject("컴퓨터비전")
        val hci = Subject("HCI")
        val unity = Subject("Unity VR")
        val obs1 = obs(cv, DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 30), "302호")
        val obs2 = obs(hci, DayOfWeek.TUESDAY, LocalTime.of(10, 30), LocalTime.of(12, 0), "201호")
        val obs3 = obs(unity, DayOfWeek.WEDNESDAY, LocalTime.of(9, 0), LocalTime.of(10, 30), "실습실")
        val obs4 = obs(cv, DayOfWeek.THURSDAY, LocalTime.of(11, 0), LocalTime.of(12, 30), "302호")
        val observations = listOf(obs1, obs2, obs3, obs4)

        val snapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(cv, hci, unity)),
            observations = observations,
            storageIdentity = TimetableStorageIdentity(
                snapshotId = "snap-tt-1",
                observationIds = listOf("obs-1", "obs-2", "obs-3", "obs-4")
            )
        )
        val syncedAt = Instant.parse("2026-11-23T04:40:00Z") // KST 13:40
        val mondayNow = ZonedDateTime.of(2026, 11, 23, 13, 40, 0, 0, kst).toInstant()

        val uiState = WeeklyTimetableWidgetMapper.map(
            result = availableResult(snapshot, syncedAt),
            sizeTier = WeeklyTimetableSizeTier.EXPANDED,
            now = mondayNow,
            themePreference = AppThemePreference.DARK
        ) as WeeklyTimetableWidgetUiState.Ready

        assertEquals(AppThemePreference.DARK, uiState.themePreference)
        assertEquals("2026학년도 2학기", uiState.semesterBadgeText)
        assertEquals(DayOfWeek.MONDAY, uiState.todayDayOfWeek)
        assertEquals("오늘 · 월요일 강조", uiState.todayHighlightText)
        assertEquals(5, uiState.weekdayColumns.size)
        assertEquals(9, uiState.startHour)
        assertEquals(24, uiState.endHour) // Empty evening hours stay visible too.
        assertTrue(uiState.weekdayColumns[0].isToday)
        assertFalse(uiState.weekdayColumns[1].isToday)

        // S03 `subjectColorIndex`와 과목색 슬롯 일관성 검증
        val s03Entries = observations.map { TimetableEntry(it, key = null) }
        val monBlock = uiState.weekdayColumns[0].blocks.single()
        val tueBlock = uiState.weekdayColumns[1].blocks.single()
        val thuBlock = uiState.weekdayColumns[3].blocks.single()
        assertEquals(subjectColorIndex(s03Entries, s03Entries[0]), monBlock.colorSlot)
        assertEquals(subjectColorIndex(s03Entries, s03Entries[1]), tueBlock.colorSlot)
        assertEquals(monBlock.colorSlot, thuBlock.colorSlot) // 같은 과목(컴퓨터비전)은 월/목 동일 색

        // 시작·종료 시각 비례 분 계산 및 S04 대상 참조 보존
        assertEquals(540, monBlock.startMinute)
        assertEquals(630, monBlock.endMinute)
        assertEquals(90, monBlock.visualDurationMinutes)
        assertEquals(WidgetClassTargetRef("snap-tt-1", "obs-1"), monBlock.targetRef)
        assertEquals(WidgetClassTargetRef("snap-tt-1", "obs-4"), thuBlock.targetRef)

        // 로그 문자열 마스킹
        val redacted = listOf(uiState.toString(), monBlock.toString()).joinToString(" ")
        assertFalse(redacted.contains("컴퓨터비전"))
        assertFalse(redacted.contains("302호"))
    }

    @Test
    fun preservesWeekendNightAndIncompleteClassesAndAllocatesOverlapLanes() {
        val subA = Subject("알고리즘")
        val subB = Subject("운영체제")
        val subSat = Subject("주말세미나")
        val subNight = Subject("야간특강")
        val overlap1 = obs(subA, DayOfWeek.MONDAY, LocalTime.of(10, 0), LocalTime.of(11, 30), "101호")
        val overlap2 = obs(subB, DayOfWeek.MONDAY, LocalTime.of(10, 30), LocalTime.of(12, 0), "102호")
        val saturday = obs(subSat, DayOfWeek.SATURDAY, LocalTime.of(10, 0), LocalTime.of(12, 0), "501호")
        val night = obs(subNight, DayOfWeek.WEDNESDAY, LocalTime.of(19, 30), LocalTime.of(21, 0), "601호")
        val incomplete = TimetableObservation(
            subject = Subject("시간미정과목"),
            name = "시간미정과목",
            day = null,
            period = null,
            periodTime = null,
            sourceTime = null,
            classroom = null,
            session = null
        )

        val snapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subA, subB, subSat, subNight)),
            observations = listOf(overlap1, overlap2, saturday, night, incomplete)
        )
        val saturdayNow = ZonedDateTime.of(2026, 11, 28, 10, 30, 0, 0, kst).toInstant()

        val uiState = WeeklyTimetableWidgetMapper.map(
            result = availableResult(snapshot, saturdayNow.minusSeconds(300)),
            sizeTier = WeeklyTimetableSizeTier.EXPANDED,
            now = saturdayNow
        ) as WeeklyTimetableWidgetUiState.Ready

        // 겹치는 월요일 수업 2건이 서로 다른 레인에 배치된다.
        val mondayCol = uiState.weekdayColumns[0]
        assertEquals(2, mondayCol.laneCount)
        assertEquals(listOf(0, 1), mondayCol.blocks.map { it.lane })

        // 야간 수업은 격자에 직접 표시하고 토요일·시간미정 수업은 안내도 유지한다.
        assertEquals(1, uiState.weekendClassCount)
        assertEquals(0, uiState.outOfRangeClassCount)
        assertEquals(24, uiState.endHour)
        assertEquals("야간특강", uiState.weekdayColumns[2].blocks.single().subjectName)
        assertEquals(21 * 60, uiState.weekdayColumns[2].blocks.single().clampedEndMinute)
        assertEquals(1, uiState.incompleteObservationCount)
        assertEquals(1, uiState.todayClasses.size) // 토요일인 오늘의 수업에도 보존
        assertNotNull(uiState.extraTimetableNotice)
        assertTrue(uiState.extraTimetableNotice!!.contains("주말 수업 1건"))
    }

    @Test
    fun earlyAndLateClassesKeepTheirRealPositionInsideTheWholeDay() {
        val subject = Subject("하루 경계 수업")
        val rows = listOf(
            obs(subject, DayOfWeek.MONDAY, LocalTime.of(7, 15), LocalTime.of(8, 0), "101호"),
            obs(subject, DayOfWeek.FRIDAY, LocalTime.of(23, 55), LocalTime.of(23, 59), "102호"))
        val state = WeeklyTimetableWidgetMapper.map(availableResult(
            TimetableSnapshot(Semester(2026, "2학기", listOf(subject)), rows), Instant.now()))
            as WeeklyTimetableWidgetUiState.Ready
        assertEquals(7, state.startHour)
        assertEquals(24, state.endHour)
        assertEquals(0, state.outOfRangeClassCount)
        assertEquals(7 * 60 + 15, state.weekdayColumns[0].blocks.single().clampedStartMinute)
        val late = state.weekdayColumns[4].blocks.single()
        assertEquals(23 * 60 + 55, late.clampedStartMinute)
        assertEquals(24 * 60, late.clampedEndMinute)
    }

    @Test
    fun mapsAuthSemesterEmptyStaleCacheAndSizeBucketsCorrectly() {
        val now = ZonedDateTime.of(2026, 11, 24, 10, 0, 0, 0, kst).toInstant()

        assertTrue(
            WeeklyTimetableWidgetMapper.map(
                WidgetCacheReadResult.Unauthenticated,
                now = now,
                themePreference = AppThemePreference.LIGHT
            ) is WeeklyTimetableWidgetUiState.LoginRequired
        )
        assertTrue(
            WeeklyTimetableWidgetMapper.map(
                WidgetCacheReadResult.SemesterRequired,
                now = now
            ) is WeeklyTimetableWidgetUiState.SemesterRequired
        )
        val scopeMismatch = WeeklyTimetableWidgetMapper.map(
            WidgetCacheReadResult.ScopeMismatch,
            now = now
        ) as WeeklyTimetableWidgetUiState.ReadFailed
        assertEquals(WidgetReadFailureKind.SCOPE_MISMATCH, scopeMismatch.kind)

        val storageErr = WeeklyTimetableWidgetMapper.map(
            WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.STORAGE_READ_FAILED),
            now = now
        ) as WeeklyTimetableWidgetUiState.ReadFailed
        assertEquals(WidgetReadFailureKind.STORAGE_ERROR, storageErr.kind)

        // 이전 시간표 캐시가 있는 FAILED 상태는 경고 플래그와 원본 성공 시각을 보존한다.
        val originalSyncedAt = Instant.parse("2026-11-21T01:30:00Z") // KST 11/21 10:30
        val subject = Subject("데이터베이스")
        val snapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subject)),
            observations = listOf(obs(subject, DayOfWeek.TUESDAY, LocalTime.of(13, 0), LocalTime.of(14, 30), "301호"))
        )
        val stale = WeeklyTimetableWidgetMapper.map(
            result = availableResult(snapshot, originalSyncedAt, WidgetTimetableCacheStatus.FAILED),
            now = now
        ) as WeeklyTimetableWidgetUiState.Ready
        assertTrue(stale.hasSyncWarning)
        assertEquals("11/21 10:30", stale.lastSyncedText)

        // 크기 분류 검증
        assertEquals(WeeklyTimetableSizeTier.COMPACT, WeeklyTimetableSizeBuckets.classify(180f, 180f))
        assertEquals(WeeklyTimetableSizeTier.MEDIUM, WeeklyTimetableSizeBuckets.classify(260f, 260f))
        assertEquals(WeeklyTimetableSizeTier.EXPANDED, WeeklyTimetableSizeBuckets.classify(370f, 430f))
    }

    private fun availableResult(
        snapshot: TimetableSnapshot,
        succeededAt: Instant,
        status: WidgetTimetableCacheStatus = WidgetTimetableCacheStatus.READY
    ): WidgetCacheReadResult.Available {
        return WidgetCacheReadResult.Available(
            WidgetCacheSnapshot(
                scope = defaultScope,
                timetable = WidgetTimetableCacheData(
                    status = status,
                    snapshot = snapshot,
                    succeededAt = succeededAt
                ),
                learning = WidgetLearningCacheData(status = WidgetLearningCacheStatus.NOT_CACHED)
            )
        )
    }

    private fun obs(
        subject: Subject,
        day: DayOfWeek,
        start: LocalTime,
        end: LocalTime,
        room: String
    ): TimetableObservation {
        val session = ClassSession(subject, day, room, start, end)
        return TimetableObservation(
            subject = subject,
            name = subject.nameAndSection,
            day = day,
            period = "1",
            periodTime = "$start~$end",
            sourceTime = null,
            classroom = room,
            session = session
        )
    }
}
