package kr.ac.ssu.learningschedule.feature.timetable.data.matching

import java.net.URI
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchReason
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchResult
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.CourseMatchStatus

/** Data policy: source contracts and provenance are interpreted here, outside business models. */
object CourseMatcher {
    internal data class Resolution(val result: CourseMatchResult, val course: LmsCourseIdentity? = null,
        val courseUrl: String? = null)

    internal fun match(context: SemesterRequestContext, timetable: TimetableCourseIdentity,
        catalog: CourseCatalog): Resolution {
        fun outcome(status: CourseMatchStatus, reason: CourseMatchReason, count: Int = 0): Resolution =
            Resolution(CourseMatchResult(status, setOf(reason), count))

        if (catalog.context != context || context.termId == null || context.termId <= 0) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.SCOPE_MISMATCH)
        }
        if (timetable.name.isNullOrBlank()) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.MISSING_NAME)
        }
        if (timetable.evidence?.isValid == false) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.INVALID_IDENTITY)
        }
        if (catalog.availability != CourseCatalogAvailability.AVAILABLE) {
            val reason = if (catalog.availability == CourseCatalogAvailability.UNAVAILABLE)
                CourseMatchReason.CATALOG_UNAVAILABLE else CourseMatchReason.CATALOG_FAILED
            return Resolution(CourseMatchResult(CourseMatchStatus.UNMATCHED,
                missingEvidence(timetable) + reason))
        }
        // Reject a malformed catalog instead of ignoring records that could conceal a collision.
        val courses = catalog.courses
        if (courses.any { it.id == null || it.id <= 0 }) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.MISSING_LMS_ID)
        }
        if (courses.map { it.id }.toSet().size != courses.size) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.DUPLICATE_LMS_ID)
        }
        if (courses.any { it.termId != context.termId }) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.SCOPE_MISMATCH)
        }
        if (courses.any { it.name.isNullOrBlank() }) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.MISSING_NAME)
        }
        if (courses.any { it.evidence?.isValid == false }) {
            return outcome(CourseMatchStatus.INVALID, CourseMatchReason.INVALID_IDENTITY)
        }
        val verified = courses.filter { timetable.evidence != null && it.evidence == timetable.evidence }
        if (verified.size > 1) {
            return outcome(CourseMatchStatus.AMBIGUOUS, CourseMatchReason.MULTIPLE_CANDIDATES, verified.size)
        }
        if (verified.size == 1) {
            val course = verified.single()
            if (conflicts(timetable.name, course.name) || conflicts(timetable.section, course.section) ||
                conflicts(timetable.professor, course.professor)) {
                return outcome(CourseMatchStatus.INVALID, CourseMatchReason.CONFLICTING_ATTRIBUTES, 1)
            }
            val url = acceptedUrl(course.courseUrl, requireNotNull(course.id))
            val reasons = mutableSetOf(CourseMatchReason.VERIFIED_SHARED_ID)
            if (url == null) reasons += if (course.courseUrl == null) CourseMatchReason.URL_UNAVAILABLE
                else CourseMatchReason.URL_REJECTED
            return Resolution(CourseMatchResult(CourseMatchStatus.MATCHED, reasons, 1), course, url)
        }
        // Exact names only propose candidates. Neither a singleton nor all attributes agreeing is proof.
        val candidates = courses.filter { it.name == timetable.name }
        val reasons = missingEvidence(timetable).toMutableSet()
        val status = if (candidates.size > 1) CourseMatchStatus.AMBIGUOUS else CourseMatchStatus.UNMATCHED
        reasons += when {
            candidates.size > 1 -> CourseMatchReason.MULTIPLE_CANDIDATES
            candidates.isEmpty() -> CourseMatchReason.NO_CANDIDATE
            timetable.evidence != null && candidates.single().evidence != null -> CourseMatchReason.IDENTITY_MISMATCH
            else -> CourseMatchReason.INSUFFICIENT_IDENTITY
        }
        for (candidate in candidates) {
            if (candidate.evidence == null) reasons += CourseMatchReason.MISSING_SHARED_ID
            if (candidate.section.isNullOrBlank()) reasons += CourseMatchReason.MISSING_SECTION
            if (candidate.professor.isNullOrBlank()) reasons += CourseMatchReason.MISSING_PROFESSOR
            if (conflicts(timetable.section, candidate.section) || conflicts(timetable.professor, candidate.professor)) {
                reasons += CourseMatchReason.CONFLICTING_ATTRIBUTES
            }
        }
        return Resolution(CourseMatchResult(status, reasons, candidates.size))
    }

    private fun missingEvidence(value: TimetableCourseIdentity): Set<CourseMatchReason> {
        val reasons = mutableSetOf<CourseMatchReason>()
        if (value.evidence == null) reasons += CourseMatchReason.MISSING_SHARED_ID
        if (value.section.isNullOrBlank()) reasons += CourseMatchReason.MISSING_SECTION
        if (value.professor.isNullOrBlank()) reasons += CourseMatchReason.MISSING_PROFESSOR
        return reasons
    }

    private fun conflicts(first: String?, second: String?): Boolean =
        !first.isNullOrBlank() && !second.isNullOrBlank() && first != second

    // Preserve the exact supplied URL. No repair, course-ID URL construction or credential forwarding.
    // Query/fragment URLs await a verified source contract; blocking them also avoids opaque secrets.
    private fun acceptedUrl(value: String?, courseId: Int): String? {
        if (value == null) return null
        return try {
            val uri = URI(value)
            if (uri.scheme == "https" && uri.host == "lms.ssu.ac.kr" && uri.rawUserInfo == null &&
                uri.port == -1 && uri.rawQuery == null && uri.rawFragment == null &&
                uri.rawPath == "/courses/$courseId") value else null
        } catch (_: Exception) { null }
    }
}
