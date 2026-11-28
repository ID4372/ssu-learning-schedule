package kr.ac.ssu.learningschedule.feature.timetable

import java.time.DayOfWeek
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*

class WeeklyTimetablePresentationTest {
    private val session = AuthSession("synthetic", 7)
    private val semester = Semester(2026, "second")
    private val selection = SemesterSelectionState(session = session,
        selected = SemesterOption(11, "term", semester = semester), selectionGeneration = 5)
    private val context = SemesterRequestContext(session, 11, 5, "timetable", 2)
    private fun row(day: DayOfWeek? = DayOfWeek.MONDAY, start: String? = "07:15", end: String? = "08:30",
        name: String? = "same course", room: String? = "R") : TimetableObservation {
        val subject = name?.let { Subject(it) }
        val course = if (day != null && start != null && end != null && subject != null)
            ClassSession(subject, day, room ?: "정보 없음", LocalTime.parse(start), LocalTime.parse(end)) else null
        return TimetableObservation(subject, name, day, "3", "period raw", start, room, course)
    }
    private fun state(rows: List<TimetableObservation>, id: String = "snapshot") = TimetableState(context,
        TimetableStatus.READY, TimetableSnapshot(semester, rows,
            TimetableStorageIdentity(id, rows.indices.map { "row-$it" })))
    private fun entries(vararg rows: TimetableObservation) = timetableEntries(state(rows.toList()))

    @Test fun weekdaysAndActualEarlyLateBounds() {
        val grid = weeklyTimetable(entries(row(), row(DayOfWeek.FRIDAY, "20:20", "22:10")))!!
        assertEquals(DayOfWeek.entries.take(5), grid.days.map { it.day })
        assertEquals(420, grid.startMinute)
        assertEquals(1440, grid.endMinute)
        assertEquals(435f, grid.days[0].classes.single().start)
    }
    @Test fun weekendAndEveryRepeatedObservationSurvive() {
        val same = row(DayOfWeek.SATURDAY)
        val grid = weeklyTimetable(entries(same, same, row(DayOfWeek.SUNDAY)))!!
        assertEquals(7, grid.days.size)
        assertEquals(3, grid.days.sumOf { it.classes.size })
        assertEquals(2, grid.days[5].lanes)
    }
    @Test fun overlapsAndShortTouchTargetsNeverCoverEachOther() {
        val grid = weeklyTimetable(entries(row(start = "07:15", end = "07:20"),
            row(start = "07:18", end = "07:40"), row(start = "07:30", end = "08:30"),
            row(start = "09:00", end = "10:00")))!!
        val monday = grid.days.first()
        assertEquals(2, monday.lanes)
        for (left in monday.classes) for (right in monday.classes) {
            if (left !== right && left.lane == right.lane) assertTrue(left.end <= right.start || right.end <= left.start)
        }
    }
    @Test fun missingDayTimeAndNameStayOutsideGridWhileMissingRoomStillPlaces() {
        val rows = entries(row(day = null), row(start = null), row(end = null), row(name = null), row(room = null))
        assertEquals(5, rows.size)
        assertEquals(4, rows.count { it.observation.session == null })
        assertEquals(1, weeklyTimetable(rows)!!.days.sumOf { it.classes.size })
        assertEquals("정보 없음", rows.last().roomLabel)
    }
    @Test fun consecutiveSameClassWithTenMinuteBreakUsesOneBlockAndKeepsSourceKeys() {
        val first = row(start = "09:00", end = "09:50")
        val second = row(start = "10:00", end = "10:50").let {
            it.copy(subject = first.subject, session = it.session!!.copy(subject = first.subject!!))
        }
        val rows = entries(first, second)
        val monday = weeklyTimetable(rows, rows.associateWith { 90f })!!.days.first()
        assertEquals(1, monday.lanes)
        val block = monday.classes.single()
        assertEquals(540f, block.start)
        assertEquals(650f, block.end)
        assertEquals(rows.map { it.key }, block.sourceEntries.map { it.key })
    }
    @Test fun consecutiveDifferentRoomsAndSubjectsNeverMergeOrGainFalseOverlap() {
        val rows = entries(row(start = "09:00", end = "10:00"),
            row(start = "10:00", end = "11:00", room = "Other"),
            row(start = "11:00", end = "12:00", name = "Another"))
        val monday = weeklyTimetable(rows, rows.associateWith { 100f })!!.days.first()
        assertEquals(1, monday.lanes)
        assertEquals(3, monday.classes.size)
        assertEquals(600f, monday.classes[0].end)
        assertEquals(660f, monday.classes[1].end)
    }
    @Test fun sameClassWithLongGapDoesNotMerge() {
        val first = row(start = "09:00", end = "10:00")
        val second = row(start = "11:00", end = "12:00").let {
            it.copy(subject = first.subject, session = it.session!!.copy(subject = first.subject!!))
        }
        val rows = entries(first, second)
        assertEquals(2, weeklyTimetable(rows)!!.days.first().classes.size)
    }
    @Test fun identicalNamesWithDistinctSourceSubjectsRemainSeparate() {
        val rows = entries(row(start = "09:00", end = "10:00"), row(start = "10:00", end = "11:00"))
        assertEquals(2, weeklyTimetable(rows)!!.days.first().classes.size)
    }
    @Test fun emptyHasNoInventedAxisOrClasses() { assertNull(weeklyTimetable(emptyList())) }
    @Test fun emptyEveningHoursRemainVisibleAfterTheLastDaytimeClass() {
        val grid = weeklyTimetable(entries(row(start = "10:00", end = "11:00")))!!
        assertEquals(9 * 60, grid.startMinute)
        assertEquals(24 * 60, grid.endMinute)
        assertEquals(1, grid.days.sumOf { it.classes.size })
    }
    @Test fun shortLateNightClassKeepsRealDayBoundary() {
        val grid = weeklyTimetable(entries(row(start = "23:50", end = "23:59")))!!
        assertEquals(1440, grid.endMinute)
        assertTrue(grid.days.first().classes.single().end > grid.endMinute)
    }
    @Test fun sameNamesAndDifferentSessionsSelectExactStorageRow() {
        val state = state(listOf(row(), row(DayOfWeek.TUESDAY), row(name = "same course (02)")))
        val keys = timetableEntries(state).map { it.key!! }
        assertEquals(3, keys.toSet().size)
        assertEquals(DayOfWeek.TUESDAY, resolveTimetableEntry(keys[1], state, selection, session)!!.observation.session!!.dayOfWeek)
        assertEquals("same course (02)", resolveTimetableEntry(keys[2], state, selection, session)!!.title)
        assertNull(resolveTimetableEntry(keys[0].copy(observationId = "bad"), state, selection, session))
    }
    @Test fun replacedSnapshotCannotRetargetOldSelectionEvenWithSameOrderAndNames() {
        val old = state(listOf(row()))
        val key = timetableEntries(old).single().key!!
        assertNull(resolveTimetableEntry(key, state(listOf(row()), "new"), selection, session))
    }
    @Test fun logoutDifferentUserAndSameUserReloginBlockDetail() {
        val state = state(listOf(row()))
        val key = timetableEntries(state).single().key!!
        assertNull(resolveTimetableEntry(key, state, selection, null))
        assertNull(resolveTimetableEntry(key, state, selection, AuthSession("different", 7)))
        assertNull(resolveTimetableEntry(key, state, selection, session.copy(generation = 8)))
    }
    @Test fun semesterRoundTripCannotResurrectPriorSelection() {
        val state = state(listOf(row()))
        val key = timetableEntries(state).single().key!!
        assertNull(resolveTimetableEntry(key, state, selection.copy(selectionGeneration = 7), session))
        assertNull(resolveTimetableEntry(key, state, selection.copy(selected = SemesterOption(12, "B", semester = semester)), session))
        assertNull(resolveTimetableEntry(key, state, selection.copy(selected = selection.selected!!.copy(semester = Semester(2025, "first"))), session))
    }
    @Test fun cachedDetailSurvivesLoadingAndNetworkFailureButEmptyInvalidates() {
        val state = state(listOf(row()))
        val key = timetableEntries(state).single().key!!
        assertNotNull(resolveTimetableEntry(key, state.copy(status = TimetableStatus.LOADING), selection, session))
        assertNotNull(resolveTimetableEntry(key, state.copy(status = TimetableStatus.FAILED, failure = TimetableFailure.NETWORK), selection, session))
        assertNull(resolveTimetableEntry(key, state(emptyList(), "empty"), selection, session))
    }
    @Test fun absentOrAmbiguousStorageIdentityCannotOpenDetails() {
        val state = state(listOf(row(), row()))
        val invalid = state.copy(snapshot = state.snapshot!!.copy(storageIdentity = TimetableStorageIdentity("s", listOf("duplicate", "duplicate"))))
        assertTrue(timetableEntries(invalid).all { it.key == null })
        assertTrue(timetableEntries(state.copy(snapshot = state.snapshot.copy(storageIdentity = null))).all { it.key == null })
    }
    @Test fun syntheticFifteenSessionsPreserveEverySelection() {
        val state = state((0 until 15).map { row(DayOfWeek.of(it % 7 + 1)) })
        val rows = timetableEntries(state)
        assertEquals(15, weeklyTimetable(rows)!!.days.sumOf { it.classes.size })
        rows.forEach { assertSame(it.observation, resolveTimetableEntry(it.key!!, state, selection, session)!!.observation) }
    }
    @Test fun subjectColorIndexIsConsistentAcrossRepeatedSessionsAndWrapsPalette() {
        val rows = entries(
            row(DayOfWeek.MONDAY, "09:00", "10:30", "컴퓨터비전", "302호"),
            row(DayOfWeek.TUESDAY, "10:30", "12:00", "HCI", "201호"),
            row(DayOfWeek.WEDNESDAY, "09:00", "10:30", "Unity VR", "실습실"),
            row(DayOfWeek.THURSDAY, "11:00", "12:30", "컴퓨터비전", "302호"),
            row(DayOfWeek.FRIDAY, "13:00", "14:30", "소프트웨어공학", "301호"),
            row(DayOfWeek.MONDAY, "15:00", "16:30", "미디어제작", "작업실"),
            row(DayOfWeek.TUESDAY, "15:00", "16:30", "미디어아트", "실습실"),
            row(DayOfWeek.WEDNESDAY, "15:00", "16:30", "알고리즘", "401호")
        )
        assertEquals(0, subjectColorIndex(rows, rows[0]))
        assertEquals(0, subjectColorIndex(rows, rows[3])) // same subject on Mon & Thu
        assertEquals(1, subjectColorIndex(rows, rows[1]))
        assertEquals(2, subjectColorIndex(rows, rows[2]))
        assertEquals(3, subjectColorIndex(rows, rows[4]))
        assertEquals(4, subjectColorIndex(rows, rows[5]))
        assertEquals(5, subjectColorIndex(rows, rows[6]))
        assertEquals(0, subjectColorIndex(rows, rows[7])) // wraps mod 6
        assertEquals(0, subjectColorIndex(emptyList(), rows[0]))
    }
    @Test fun identicalStartTimesAllocateDistinctLanes() {
        val rows = entries(
            row(DayOfWeek.MONDAY, "09:00", "10:30", "과목 A", "101호"),
            row(DayOfWeek.MONDAY, "09:00", "10:30", "과목 B", "102호"),
            row(DayOfWeek.MONDAY, "09:00", "10:00", "과목 C", "103호")
        )
        val grid = weeklyTimetable(rows)!!
        val monday = grid.days.first()
        assertEquals(3, monday.lanes)
        assertEquals(setOf(0, 1, 2), monday.classes.map { it.lane }.toSet())
    }
    @Test fun shortKoreanDayAndProfessorLabelPreserveOriginalFields() {
        assertEquals(listOf("월", "화", "수", "목", "금", "토", "일"), DayOfWeek.entries.map { it.koreanShortDay() })
        val withProfessor = TimetableEntry(
            row(name = "컴퓨터비전").copy(sourceFields = TimetableSourceFields("월", "컴퓨터비전", "홍길동", "302호")),
            null
        )
        val blankProfessor = TimetableEntry(
            row(name = "컴퓨터비전").copy(sourceFields = TimetableSourceFields("월", "컴퓨터비전", "  ", "302호")),
            null
        )
        assertEquals("홍길동", withProfessor.professorLabel)
        assertNull(blankProfessor.professorLabel)
    }
    @Test fun lastSuccessTimestampFormatsKstForIsoAndFallsBackForRaw() {
        val formatted = formatTimetableLastSuccess("2026-11-23T04:40:00Z")
        assertTrue(formatted.contains("11/23 13:40 KST"))
        assertTrue(formatted.contains("2026-11-23T04:40:00Z"))
        val raw = formatTimetableLastSuccess("unparsed-time")
        assertTrue(raw.contains("unparsed-time"))
    }
}
