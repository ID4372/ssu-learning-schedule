package kr.ac.ssu.learningschedule.feature.timetable.data.mapper

import java.time.DayOfWeek
import java.time.LocalTime
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSourceFields

object TimetableMapper {
    /** Missing/mismatched response scope is an error, even if items is empty. */
    fun matches(source: RemoteTimetable, requested: Semester): Boolean =
        source.year?.trim() in listOf(requested.academicYear.toString(), "${requested.academicYear}학년도") &&
            source.term?.trim() == requested.term

    fun map(source: RemoteTimetable, requested: Semester): TimetableSnapshot {
        require(matches(source, requested))
        // Provisional grouping only within this response. No stable ID, LMS link, or cross-fetch identity.
        // Same name/professor may still represent different sections; the UI discloses uncertainty.
        val subjects = linkedMapOf<Pair<String, String?>, Subject>()
        val observations = source.cells.map { cell ->
            val name = cell.name?.takeIf { it.isNotBlank() }
            val subject = name?.let { subjects.getOrPut(it to cell.professor) { Subject(it) } }
            val day = DayOfWeek.entries.singleOrNull { it.name == cell.day }
            val times = parseTime(cell.time)
            val classroom = cell.classroom?.takeIf { it.isNotBlank() }
            val session = if (subject != null && day != null && times != null) {
                ClassSession(subject, day, classroom ?: "정보 없음", times.first, times.second)
            } else null
            TimetableObservation(subject, name, day, cell.period, cell.periodTime, cell.time, classroom, session,
                sourceFields = TimetableSourceFields(cell.day, cell.name, cell.professor, cell.classroom))
        }
        return TimetableSnapshot(requested.copy(subjects = subjects.values.toList()), observations)
    }

    // Only actual class-time text is accepted. No numeric-period lookup or periodTime substitution.
    private fun parseTime(text: String?): Pair<LocalTime, LocalTime>? {
        val match = Regex("""\s*(\d{2}:\d{2})\s*-\s*(\d{2}:\d{2})\s*""").matchEntire(text ?: "") ?: return null
        return try {
            val start = LocalTime.parse(match.groupValues[1])
            val end = LocalTime.parse(match.groupValues[2])
            if (start < end) start to end else null
        } catch (_: Exception) { null }
    }
}
