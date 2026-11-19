package kr.ac.ssu.learningschedule.feature.timetable

import java.time.*
import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*

class CurrentNextClassesTest {
    private val subject = Subject("합성 수업")
    private fun session(start: String, end: String, day: DayOfWeek = DayOfWeek.MONDAY) =
        ClassSession(subject, day, "R", LocalTime.parse(start), LocalTime.parse(end))
    private val a = session("09:00", "11:00")
    private val b = session("11:00", "12:00")
    private val c = session("11:00", "13:00")
    private val rows = listOf(a, b, c, null)
    private fun now(time: String, date: String = "2026-11-16") =
        LocalDate.parse(date).atTime(LocalTime.parse(time)).atZone(TIMETABLE_ZONE).toInstant()
    private fun check(time: String, current: List<ClassSession>, next: List<ClassSession>) {
        assertEquals(current, GetCurrentClassesUseCase()(rows, now(time)))
        assertEquals(next, GetNextClassesUseCase()(rows, now(time)))
    }
    @Test fun beforeFirst() = check("08:59:59.999999999", emptyList(), listOf(a))
    @Test fun exactStart() = check("09:00", listOf(a), listOf(b, c))
    @Test fun during() = check("10:00", listOf(a), listOf(b, c))
    @Test fun exactEndAndSimultaneousStart() = check("11:00", listOf(b, c), emptyList())
    @Test fun afterEnd() = check("11:00:00.000000001", listOf(b, c), emptyList())
    @Test fun afterLast() = check("13:00", emptyList(), emptyList())
    @Test fun lateNightDoesNotExtendTomorrow() = check("23:59:59", emptyList(), emptyList())
    @Test fun noClassesToday() {
        assertTrue(GetCurrentClassesUseCase()(rows, now("10:00", "2026-11-17")).isEmpty())
        assertTrue(GetNextClassesUseCase()(rows, now("08:00", "2026-11-17")).isEmpty())
    }
    @Test fun emptyAndIncomplete() {
        assertTrue(GetCurrentClassesUseCase()(listOf(null), now("10:00")).isEmpty())
        assertTrue(GetNextClassesUseCase()(emptyList(), now("08:00")).isEmpty())
    }
    @Test fun weekendsAndKstDateRollover() {
        val sunday = session("23:00", "23:59:59", DayOfWeek.SUNDAY)
        val monday = session("00:00", "01:00")
        val sessions = listOf(sunday, monday)
        assertEquals(listOf(sunday), GetCurrentClassesUseCase()(sessions, Instant.parse("2026-11-15T14:59:58Z")))
        assertEquals(listOf(monday), GetCurrentClassesUseCase()(sessions, Instant.parse("2026-11-15T15:00:00Z")))
        assertTrue(GetNextClassesUseCase()(sessions, Instant.parse("2026-11-15T14:59:58Z")).isEmpty())
        val saturday = session("09:00", "10:00", DayOfWeek.SATURDAY)
        assertEquals(listOf(saturday), GetNextClassesUseCase()(listOf(saturday), now("08:00", "2026-11-21")))
    }
    @Test fun independentOfDeviceTimezone() {
        val previous = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            check("09:00", listOf(a), listOf(b, c))
        } finally { TimeZone.setDefault(previous) }
    }
    @Test fun allOverlapsAndDuplicateObservationsSurvive() {
        val overlap = session("10:00", "12:00")
        assertEquals(listOf(a, overlap, a), GetCurrentClassesUseCase()(listOf(a, overlap, a), now("10:30")))
    }
    private fun entry(session: ClassSession?) = TimetableEntry(TimetableObservation(subject, "합성", null,
        "3", null, null, "R", session), null)
    @Test fun presentationUsesOnlyRestoredSessionsAndKeepsExactObservation() {
        val entries = listOf(entry(a), entry(b), entry(c), entry(null))
        val result = currentNextClasses(entries, now("09:00"))
        assertSame(entries[0], result.current.single())
        assertEquals(entries.subList(1, 3), result.next)
    }
    @Test fun schedulerUsesNextStartEndOrMidnight() {
        val entries = listOf(entry(a), entry(b), entry(c))
        assertEquals(now("09:00"), nextClassBoundary(entries, now("08:59")))
        assertEquals(now("11:00"), nextClassBoundary(entries, now("09:00")))
        assertEquals(now("12:00"), nextClassBoundary(entries, now("11:00")))
        assertEquals(now("00:00", "2026-11-17"), nextClassBoundary(entries, now("13:00")))
        assertEquals(now("00:00", "2026-11-17"), nextClassBoundary(emptyList(), now("23:59")))
    }
}
