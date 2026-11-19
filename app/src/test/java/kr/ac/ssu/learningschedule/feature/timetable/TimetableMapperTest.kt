package kr.ac.ssu.learningschedule.feature.timetable

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalTime
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*

class TimetableMapperTest {
    private val semester = Semester(2026, "2학기")
    private val cell = RemoteTimetableCell("MONDAY", "2교시", "(09:00-09:50)",
        "합성 과목", "합성 교수", "09:00-10:15", "합성 강의실")
    private fun map(vararg cells: RemoteTimetableCell) = TimetableMapper.map(
        RemoteTimetable("2026학년도", "2학기", cells.toList()), semester)

    @Test fun multipleWeeklySessionsAndOverlapsRemainWithoutLmsMatching() {
        val result = map(cell, cell.copy(day = "WEDNESDAY"), cell.copy(name = "다른 합성 과목"), cell)
        assertEquals(4, result.observations.size)
        assertEquals(2, result.semester.subjects.size)
        assertSame(result.observations[0].subject, result.observations[1].session!!.subject)
        assertEquals(LocalTime.of(10, 15), result.observations[0].session!!.endTime)
        assertTrue(result.semester.subjects.all { it.lmsCourseUrl == null })
        assertEquals(3, result.observations.count { it.session!!.dayOfWeek.name == "MONDAY" })
    }

    @Test fun missingOrInvalidTimesNeverUsePeriodTableOrProduceSlots() {
        for (time in listOf(null, "", "미정", "25:00-26:00", "10:00-09:00", "09:00-09:00")) {
            val row = map(cell.copy(time = time)).observations.single()
            assertNull(row.session)
            assertEquals(time, row.sourceTime)
            assertEquals("(09:00-09:50)", row.periodTime)
            assertNotNull(row.subject)
        }
    }

    @Test fun missingDayNameAndRoomArePreservedAsUnknown() {
        assertNull(map(cell.copy(day = null)).observations.single().session)
        assertNull(map(cell.copy(day = "UNKNOWN")).observations.single().day)
        val unnamed = map(cell.copy(name = " ")).observations.single()
        assertNull(unnamed.subject); assertNull(unnamed.session)
        val room = map(cell.copy(classroom = "")).observations.single()
        assertNull(room.classroom)
        assertEquals("정보 없음", room.session!!.classroom)
    }

    @Test fun unknownSectionIdentityDoesNotBecomeStableIdOrMergeDifferentProfessors() {
        assertEquals(2, map(cell, cell.copy(professor = "또 다른 합성 교수")).semester.subjects.size)
        val first = map(cell).observations.single().subject
        val second = map(cell).observations.single().subject
        assertNotSame(first, second)
    }

    @Test fun scopeMustBeExplicitAndMatchEvenForEmptyResults() {
        assertTrue(TimetableMapper.matches(RemoteTimetable("2026", "2학기", emptyList()), semester))
        for (raw in listOf(RemoteTimetable(null, "2학기", emptyList()),
            RemoteTimetable("2025", "2학기", emptyList()), RemoteTimetable("2026", "1학기", emptyList()))) {
            assertFalse(TimetableMapper.matches(raw, semester))
        }
        assertTrue(map().observations.isEmpty())
    }
}
