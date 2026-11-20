package kr.ac.ssu.learningschedule.feature.learning.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext

/** Explicit full-course comparison is heavier and still returns filtered TODOs. */
enum class LearningQuery { TODO, SUBJECTS_COMPARISON }
enum class LearningStatus { NOT_LOADED, LOADING, READY, EMPTY, PARTIAL, FAILED }
enum class LearningFailure { NETWORK, EXPIRED, SERVICE, SCOPE_MISMATCH, TIMEOUT }

/** Source identity is scoped by the containing request, not a timetable subject match. */
class LearningEntry(val courseId: Int, val sourceKey: String?, val item: LearningItem) {
    override fun toString(): String = "LearningEntry(redacted)"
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
    val videoCoverageVerified: Boolean = false
) {
    override fun toString(): String = "LearningState(status=$status, redacted)"
}

interface LearningRepository {
    val state: StateFlow<LearningState>
    suspend fun refresh(query: LearningQuery = LearningQuery.TODO)
}
