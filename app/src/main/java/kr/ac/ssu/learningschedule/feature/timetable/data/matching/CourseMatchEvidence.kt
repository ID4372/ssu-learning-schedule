package kr.ac.ssu.learningschedule.feature.timetable.data.matching

import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext

/**
 * Only a source-verified cross-system identifier may enter this envelope. Never derive it
 * from a name, professor, URL, array index or the mapper's provisional Subject grouping.
 * The deployed TimetableCell adapter supplies null: it has no such identifier.
 */
data class CourseMatchEvidence(val namespace: String, val value: String) {
    val isValid: Boolean get() = namespace.isNotBlank() && value.isNotBlank()
    override fun toString(): String = "CourseMatchEvidence(redacted)"
}

data class TimetableCourseIdentity(
    val name: String?,
    val professor: String?,
    val section: String? = null,
    val evidence: CourseMatchEvidence? = null
) {
    override fun toString(): String = "TimetableCourseIdentity(redacted)"
}

/** Optional fields are reserved for verified sources; absent API fields stay null. */
data class LmsCourseIdentity(
    val id: Int?,
    val termId: Int?,
    val name: String?,
    val professor: String?,
    val section: String? = null,
    val evidence: CourseMatchEvidence? = null,
    val courseUrl: String? = null
) {
    override fun toString(): String = "LmsCourseIdentity(redacted)"
}

enum class CourseCatalogAvailability { AVAILABLE, UNAVAILABLE, FAILED, EXPIRED }

data class CourseCatalog(
    val context: SemesterRequestContext,
    val courses: List<LmsCourseIdentity> = emptyList(),
    val availability: CourseCatalogAvailability = CourseCatalogAvailability.AVAILABLE
) {
    override fun toString(): String = "CourseCatalog(redacted)"
}
