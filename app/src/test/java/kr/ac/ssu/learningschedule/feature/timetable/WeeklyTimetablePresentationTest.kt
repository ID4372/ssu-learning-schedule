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
        assertEquals(1380, grid.endMinute)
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
        assertEquals(3, monday.lanes)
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
    @Test fun emptyHasNoInventedAxisOrClasses() { assertNull(weeklyTimetable(emptyList())) }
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
}
