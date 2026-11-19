package kr.ac.ssu.learningschedule.feature.timetable.domain.repository

import java.time.DayOfWeek
import java.time.Instant
import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext

/** Technical observation envelope, not an additional business domain entity. */
data class TimetableObservation(
    val subject: Subject?,
    val name: String?,
    val day: DayOfWeek?,
    val period: String?,
    val periodTime: String?,
    val sourceTime: String?,
    val classroom: String?,
    val session: ClassSession?,
    val courseMatch: CourseMatchResult? = null
)
data class TimetableSnapshot(val semester: Semester, val observations: List<TimetableObservation>)
enum class TimetableFailure { NETWORK, EXPIRED, SERVICE, SCOPE_MISMATCH }
enum class TimetableStatus { NOT_LOADED, NEEDS_SCOPE, LOADING, READY, EMPTY, FAILED }
data class TimetableState(
    val context: SemesterRequestContext? = null,
    val status: TimetableStatus = TimetableStatus.NOT_LOADED,
    val snapshot: TimetableSnapshot? = null,
    val failure: TimetableFailure? = null,
    val succeededAt: Instant? = null
)
interface TimetableRepository {
    val state: StateFlow<TimetableState>
    suspend fun refresh()
}
