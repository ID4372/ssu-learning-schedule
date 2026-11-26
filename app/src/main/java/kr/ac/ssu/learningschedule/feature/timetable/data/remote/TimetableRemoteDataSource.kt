package kr.ac.ssu.learningschedule.feature.timetable.data.remote

import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.Semester as ApiSemester
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.core.integration.lms.LmsErrorClassifier
import kr.ac.ssu.learningschedule.core.integration.lms.LmsFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.safeTimetableDiagnostic

// Feature-owned DTOs isolate Domain/UI from the third-party LMS payload.
// Never print remote timetable fields in diagnostics: they may contain private course details.
// Keep data-class copy/equality behavior for callers; redact only the display representation.
data class RemoteTimetableCell(val day: String?, val period: String?, val periodTime: String?,
    val name: String?, val professor: String?, val time: String?, val classroom: String?) {
    override fun toString(): String = "RemoteTimetableCell(redacted)"
}
data class RemoteTimetable(val year: String?, val term: String?, val cells: List<RemoteTimetableCell>) {
    override fun toString(): String = "RemoteTimetable(redacted)"
}
data class TimetableRemoteResult(val timetable: RemoteTimetable? = null, val failure: TimetableFailure? = null,
    val diagnosticCode: String? = null) {
    override fun toString(): String = "TimetableRemoteResult(redacted)"
}
fun interface TimetableRemoteDataSource {
    fun fetch(semester: Semester, isAuthorized: () -> Boolean, completion: (TimetableRemoteResult) -> Unit)
}
class LmsTimetableRemoteDataSource(
    private val gateway: LmsGateway, private val isNetworkAvailable: () -> Boolean
) : TimetableRemoteDataSource {
    override fun fetch(semester: Semester, isAuthorized: () -> Boolean, completion: (TimetableRemoteResult) -> Unit) {
        val term = ApiSemester.entries.singleOrNull { it.nameKor == semester.term }
        if (term == null || semester.academicYear !in 1000..9999) {
            completion(TimetableRemoteResult(failure = TimetableFailure.SCOPE_MISMATCH)); return
        }
        if (!isNetworkAvailable()) {
            completion(TimetableRemoteResult(failure = TimetableFailure.NETWORK)); return
        }
        gateway.timetable(semester.academicYear.toString(), term, isAuthorized) { completion(fromApi(it)) }
    }

    internal fun fromApi(result: LmsTimetableResult): TimetableRemoteResult {
        if (!result.success) return TimetableRemoteResult(failure = failure(result.errorMessage?.substringBefore('|')),
            diagnosticCode = safeTimetableDiagnostic(result.errorMessage?.substringAfter('|', "")))
        val value = result.timetable ?: return TimetableRemoteResult(failure = TimetableFailure.SERVICE)
        return TimetableRemoteResult(RemoteTimetable(value.year, value.semester, value.items.map {
            RemoteTimetableCell(it.dayOfWeek.name, it.period, it.periodTime, it.subject,
                it.professor, it.time, it.classroom)
        }))
    }

    internal fun failure(message: String?): TimetableFailure = when {
        message == "TIMETABLE_PARSE_MISSING_HEADER" -> TimetableFailure.PARSE_MISSING_HEADER
        message == "TIMETABLE_PARSE_UNSUPPORTED_HEADER" -> TimetableFailure.PARSE_UNSUPPORTED_HEADER
        message == "TIMETABLE_PARSE_DUPLICATE_HEADER" -> TimetableFailure.PARSE_DUPLICATE_HEADER
        message == "TIMETABLE_PARSE_HEADER_COLUMN_MISMATCH" -> TimetableFailure.PARSE_HEADER_COLUMN_MISMATCH
        message?.startsWith("TIMETABLE_PARSE_") == true -> TimetableFailure.PARSE
        message == "TIMETABLE_SESSION" -> TimetableFailure.SESSION
        message == "TIMETABLE_TIMEOUT" -> TimetableFailure.TIMEOUT
        message == "TIMETABLE_NETWORK" -> TimetableFailure.NETWORK
        message == "ZCMW2102 Web Dynpro 로그인 세션이 유효하지 않습니다." -> TimetableFailure.EXPIRED
        LmsErrorClassifier.fromMessage(message) == LmsFailure.EXPIRED -> TimetableFailure.EXPIRED
        LmsErrorClassifier.fromMessage(message) == LmsFailure.NETWORK -> TimetableFailure.NETWORK
        else -> TimetableFailure.SERVICE
    }
}
