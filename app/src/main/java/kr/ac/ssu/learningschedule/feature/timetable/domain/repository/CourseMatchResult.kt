package kr.ac.ssu.learningschedule.feature.timetable.domain.repository

/** Technical comparison outcome, not a business domain entity. Contains no raw identifiers. */
enum class CourseMatchStatus { MATCHED, AMBIGUOUS, UNMATCHED, INVALID }

enum class CourseMatchReason {
    VERIFIED_SHARED_ID, MULTIPLE_CANDIDATES, NO_CANDIDATE, INSUFFICIENT_IDENTITY,
    MISSING_NAME, MISSING_LMS_ID, DUPLICATE_LMS_ID, INVALID_IDENTITY,
    SCOPE_MISMATCH, CONFLICTING_ATTRIBUTES, IDENTITY_MISMATCH,
    MISSING_SHARED_ID, MISSING_SECTION, MISSING_PROFESSOR,
    CATALOG_UNAVAILABLE, CATALOG_FAILED, URL_UNAVAILABLE, URL_REJECTED
}

data class CourseMatchResult(
    val status: CourseMatchStatus,
    val reasons: Set<CourseMatchReason>,
    val candidateCount: Int = 0
)
