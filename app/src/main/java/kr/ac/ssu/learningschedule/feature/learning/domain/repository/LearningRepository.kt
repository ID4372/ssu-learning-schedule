package kr.ac.ssu.learningschedule.feature.learning.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext

/** Explicit full-course comparison is heavier and still returns filtered TODOs. */
enum class LearningQuery { TODO, SUBJECTS_COMPARISON }
enum class LearningStatus { NOT_LOADED, LOADING, READY, EMPTY, PARTIAL, FAILED }
enum class LearningFailure { NETWORK, EXPIRED, SERVICE, SCOPE_MISMATCH, TIMEOUT, STORAGE }

/** Uninterpreted source fields; M2.3 must verify their deadline semantics. */
class LearningDeadlineCandidates(val dueDate: String? = null, val dueAt: String? = null,
    val submissionDeadline: String? = null, val lateAt: String? = null, val lockAt: String? = null,
    val unlockAt: String? = null) {
    override fun toString(): String = "LearningDeadlineCandidates(redacted)"
}

/** Source identity is scoped by the containing request, not a timetable subject match. */
class LearningEntry(val courseId: Int, val sourceKey: String?, val item: LearningItem,
    val deadlines: LearningDeadlineCandidates = LearningDeadlineCandidates(),
    val description: String? = null,
    val pointsPossible: Double? = null, val submissionMethod: String? = null) {
    override fun toString(): String = "LearningEntry(redacted)"
}

class LearningCourseSummary(val id: Int, val name: String, val professor: String? = null) {
    override fun toString(): String = "LearningCourseSummary(redacted)"
}

class LearningState(
    val context: SemesterRequestContext? = null,
    val query: LearningQuery = LearningQuery.TODO,
    val status: LearningStatus = LearningStatus.NOT_LOADED,
    val entries: List<LearningEntry> = emptyList(),
    val failure: LearningFailure? = null,
    val permissionFailedCourses: Int = 0,
    val rejectedItems: Int = 0,
    val duplicateItems: Int = 0,
    /** All results remain unverified against official LMS, even nonempty results. */
    val videoCoverageVerified: Boolean = false,
    val succeededAt: Long? = null,
    val attemptedAt: Long? = null,
    val courseSucceededAt: Map<Int, Long?> = emptyMap(),
    /** Presentation provenance only; not persisted as a new business or cache policy. */
    val isFromCache: Boolean = false,
    val courseCatalog: List<LearningCourseSummary> = emptyList()
) {
    override fun toString(): String = "LearningState(status=$status, redacted)"
}

interface LearningRepository {
    val state: StateFlow<LearningState>
    suspend fun refresh(query: LearningQuery = LearningQuery.TODO)
}
