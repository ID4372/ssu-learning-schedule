package kr.ac.ssu.learningschedule.feature.timetable.domain.repository

import java.time.DayOfWeek
import java.time.Instant
import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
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
    val courseMatch: CourseMatchResult? = null,
    val sourceFields: TimetableSourceFields? = null
)

/** Fields before normalization, including unknown/missing day and blank names. No response body. */
data class TimetableSourceFields(
    val day: String?, val name: String?, val professor: String?, val classroom: String?
)
/** Room-only identity envelope. Keys have meaning only inside this exact snapshot. */
data class TimetableStorageIdentity(val snapshotId: String, val observationIds: List<String>)

data class TimetableSnapshot(
    val semester: Semester,
    val observations: List<TimetableObservation>,
    val storageIdentity: TimetableStorageIdentity? = null
)
enum class TimetableFailure { NETWORK, EXPIRED, SERVICE, SCOPE_MISMATCH, STORAGE, PARSE, SESSION, TIMEOUT, PARSE_MISSING_HEADER, PARSE_UNSUPPORTED_HEADER, PARSE_DUPLICATE_HEADER, PARSE_HEADER_COLUMN_MISMATCH }
enum class TimetableStatus { NOT_LOADED, NEEDS_SCOPE, LOADING, READY, EMPTY, FAILED }
data class TimetableState(
    val context: SemesterRequestContext? = null,
    val status: TimetableStatus = TimetableStatus.NOT_LOADED,
    val snapshot: TimetableSnapshot? = null,
    val failure: TimetableFailure? = null,
    val succeededAt: Instant? = null,
    val attemptedAt: Instant? = null,
    val attemptResult: SyncAttemptResult? = null,
    val diagnosticCode: String? = null
)
interface TimetableRepository {
    val state: StateFlow<TimetableState>
    suspend fun refresh()
}

/** Only the locally generated structural counter format may reach the QA screen. */
internal fun safeTimetableDiagnostic(value: String?): String? = value?.takeIf {
    if (it.length > 4096) return@takeIf false
    val base = """T\d{1,2}-H\d{1,2}-E\d{1,2}-B\d{1,2}-P\d{1,2}-I\d{1,2}-J\d{1,2}-C\d{1,2}"""
    val selected = """-S\d{1,2}-R\d{1,2}-K\d{1,2}-W\d{1,2}-A\d{1,2}"""
    val details = """(?:~t\d{1,2}(?:\.\d{1,2}){6}){0,40}(?:~h\d{1,2}(?:\.\d{1,2}){9}){0,64}"""
    Regex("(?:D1-$base|D2-$base$selected|D3-$base$selected$details)").matches(it)
}
