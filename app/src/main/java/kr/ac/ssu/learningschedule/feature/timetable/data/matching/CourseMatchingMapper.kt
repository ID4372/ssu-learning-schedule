package kr.ac.ssu.learningschedule.feature.timetable.data.matching

import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchResult
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchReason
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchStatus

object CourseMatchingMapper {
    /** Never use provisional name/professor grouping to spread a verified link to another row. */
    fun apply(snapshot: TimetableSnapshot, identities: List<TimetableCourseIdentity>,
        context: SemesterRequestContext, catalog: CourseCatalog): TimetableSnapshot {
        require(snapshot.observations.size == identities.size)
        val linkedSubjects = mutableMapOf<Int, Subject>()
        val observations = snapshot.observations.mapIndexed { index, observation ->
            val resolution = if (observation.name != identities[index].name) {
                CourseMatcher.Resolution(CourseMatchResult(CourseMatchStatus.INVALID,
                    setOf(CourseMatchReason.CONFLICTING_ATTRIBUTES)))
            } else CourseMatcher.match(context, identities[index], catalog)
            val course = resolution.course
            val subject = if (course != null && observation.subject != null) {
                linkedSubjects.getOrPut(requireNotNull(course.id)) {
                    Subject(observation.subject.nameAndSection, resolution.courseUrl)
                }
            } else if (observation.subject?.lmsCourseUrl != null) {
                Subject(observation.subject.nameAndSection)
            } else observation.subject
            observation.copy(subject = subject,
                session = observation.session?.copy(subject = requireNotNull(subject)),
                courseMatch = resolution.result)
        }
        val subjects = observations.mapNotNull { it.subject }.distinct()
        return TimetableSnapshot(snapshot.semester.copy(subjects = subjects), observations)
    }
}
