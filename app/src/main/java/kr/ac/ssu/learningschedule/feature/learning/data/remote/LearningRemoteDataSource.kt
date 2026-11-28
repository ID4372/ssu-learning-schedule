package kr.ac.ssu.learningschedule.feature.learning.data.remote

import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.data.Lms.Term
import kotlin.time.ExperimentalTime
import kr.ac.ssu.learningschedule.core.integration.lms.LmsErrorClassifier
import kr.ac.ssu.learningschedule.core.integration.lms.LmsFailure
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery

/** Keep distinct deadline candidates until M2.3 verifies their meaning. Never log DTOs. */
class LearningDeadlines(
    val dueDate: String?, val dueAt: String?, val submissionDeadline: String?,
    val lateAt: String?, val lockAt: String?, val unlockAt: String? = null
) {
    override fun toString(): String = "LearningDeadlines(redacted)"
}
class RemoteLearningItem(
    val type: String, val assignmentId: Int?, val componentId: Int?, val moduleItemId: Int?,
    val title: String, val url: String?, val deadlines: LearningDeadlines,
    val description: String? = null,
    val pointsPossible: Double? = null, val submissionMethod: String? = null
) {
    override fun toString(): String = "RemoteLearningItem(redacted)"
}
class RemoteLearningCourse(
    val id: Int, val termId: Int, val name: String, val permissionFailed: Boolean,
    val items: List<RemoteLearningItem>, val professor: String? = null
) {
    override fun toString(): String = "RemoteLearningCourse(redacted)"
}
class LearningRemoteResult(
    val courses: List<RemoteLearningCourse> = emptyList(), val failure: LearningFailure? = null
) {
    override fun toString(): String = "LearningRemoteResult(redacted)"
}

fun interface LearningRemoteDataSource {
    fun fetch(termId: Int, query: LearningQuery, isAuthorized: () -> Boolean,
        completion: (LearningRemoteResult) -> Unit)
}

class LmsLearningRemoteDataSource(
    private val gateway: LmsGateway, private val isNetworkAvailable: () -> Boolean
) : LearningRemoteDataSource {
    @OptIn(ExperimentalTime::class)
    override fun fetch(termId: Int, query: LearningQuery, isAuthorized: () -> Boolean,
        completion: (LearningRemoteResult) -> Unit) {
        if (termId <= 0) {
            completion(LearningRemoteResult(failure = LearningFailure.SCOPE_MISMATCH))
            return
        }
        if (!isNetworkAvailable()) {
            completion(LearningRemoteResult(failure = LearningFailure.NETWORK))
            return
        }
        // Only the actual selected LMS term ID is required by 1.6.13, no name/year inference.
        gateway.learning(Term(id = termId, start_at = null, end_at = null), query == LearningQuery.SUBJECTS_COMPARISON,
            isAuthorized) { completion(fromApi(it)) }
    }

    internal fun fromApi(result: LmsSubjectsResult): LearningRemoteResult {
        if (!result.success) return LearningRemoteResult(failure = when (
            LmsErrorClassifier.fromMessage(result.errorMessage)
        ) {
            LmsFailure.EXPIRED -> LearningFailure.EXPIRED
            LmsFailure.NETWORK -> LearningFailure.NETWORK
            else -> LearningFailure.SERVICE
        })
        return LearningRemoteResult(courses = result.subjects.map { course ->
            RemoteLearningCourse(course.id, course.termId, course.name, course.permissionFailed,
                course.todoList.map { item ->
                    RemoteLearningItem(item.component_type, item.assignment_id, item.component_id,
                        item.moduleItemId, item.title, item.url,
                        LearningDeadlines(item.due_date, item.due_at, item.submission_deadline,
                            item.late_at, item.lock_at, item.unlock_at),
                        description = item.description,
                        pointsPossible = item.points_possible?.takeIf { it.isFinite() && it >= 0 },
                        submissionMethod = item.submission_types?.filter { it.isNotBlank() }?.distinct()?.joinToString(", ")?.takeIf { it.isNotBlank() })
                }, professor = course.professor)
        })
    }
}
