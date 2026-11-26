package kr.ac.ssu.learningschedule.feature.timetable

import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.Timetable
import io.github.chlwhdtn03.data.Lms.TimetableCell
import io.github.chlwhdtn03.data.Lms.DayOfWeek
import io.github.chlwhdtn03.data.Lms.Semester as ApiSemester
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.TimetableFailureCodec
import org.junit.Assert.*
import org.junit.Test

class TimetableRemoteDataSourceTest {
    private val gateway = RecordingGateway()
    private val source = LmsTimetableRemoteDataSource(gateway) { true }
    @Test fun diagnosticsAcceptOnlyBoundedStructuralCountersAndNeverResponseText() {
        val code = "D1-T1-H0-E0-B1-P7-I1-J1-C99"
        val result = source.fromApi(LmsTimetableResult(success = false,
            errorMessage = "TIMETABLE_PARSE_MISSING_HEADER|$code"))
        assertEquals(TimetableFailure.PARSE_MISSING_HEADER, result.failure)
        assertEquals(code, result.diagnosticCode)
        val v2 = "D2-T20-H8-E1-B21-P0-I1-J0-C1-S7-R1-K0-W6-A0"
        assertEquals(v2, source.fromApi(LmsTimetableResult(success = false,
            errorMessage = "TIMETABLE_PARSE_MISSING_HEADER|$v2")).diagnosticCode)
        val v3 = v2.replace("D2-", "D3-") + "~t0.99.0.1.0.2.1~h0.0.1.0.98.2.2.2.0.1"
        assertEquals(v3, source.fromApi(LmsTimetableResult(success = false,
            errorMessage = "TIMETABLE_PARSE_MISSING_HEADER|$v3")).diagnosticCode)
        for (bad in listOf("<html>PRIVATE_COURSE</html>", "$code\nPRIVATE", "$code|PRIVATE",
            "D1-T100-H0-E0-B1-P7-I1-J1-C99", "cookie=PRIVATE", "", "$v2-PRIVATE", v2.replace("-W6", "-W100"),
            "$v3~PRIVATE", v3.replace("~t0.", "~t100."), v3.replace("~h0.", "~h-1."),
            v2.replace("D2-", "D3-") + "~t0.99.0.1.0.2.1".repeat(41),
            v2.replace("D2-", "D3-") + "~h0.0.1.0.98.2.2.2.0.1".repeat(65), "x".repeat(4097))) {
            val rejected = source.fromApi(LmsTimetableResult(success = false,
                errorMessage = "TIMETABLE_PARSE_MISSING_HEADER|$bad"))
            assertEquals(TimetableFailure.PARSE_MISSING_HEADER, rejected.failure)
            assertNull(rejected.diagnosticCode)
            assertFalse(rejected.toString().contains("PRIVATE"))
        }
    }
    @Test fun fixedParserReasonsReachPersistenceWithoutResponseTextOrStorageErrors() {
        val cases = mapOf(
            "TIMETABLE_PARSE_MISSING_HEADER" to TimetableFailure.PARSE_MISSING_HEADER,
            "TIMETABLE_PARSE_UNSUPPORTED_HEADER" to TimetableFailure.PARSE_UNSUPPORTED_HEADER,
            "TIMETABLE_PARSE_DUPLICATE_HEADER" to TimetableFailure.PARSE_DUPLICATE_HEADER,
            "TIMETABLE_PARSE_HEADER_COLUMN_MISMATCH" to TimetableFailure.PARSE_HEADER_COLUMN_MISMATCH
        )
        for ((code, expected) in cases) {
            val result = source.fromApi(LmsTimetableResult(success = false, errorMessage = code))
            assertNull(result.timetable)
            assertEquals(expected, result.failure)
            val stored = TimetableFailureCodec.encode(requireNotNull(result.failure)).name
            assertEquals(expected, TimetableFailureCodec.decode(stored))
        }
        assertEquals(TimetableFailure.PARSE, source.failure("TIMETABLE_PARSE_FUTURE_CODE"))
    }
    @Test fun allFourSemesterCodesAndExactYearReachExplicitApiOverload() {
        for (term in ApiSemester.entries) {
            source.fetch(Semester(2024, term.nameKor), { true }) {}
            assertEquals("2024", gateway.year)
            assertEquals(term, gateway.term)
        }
    }
    @Test fun unsupportedScopeAndOfflineNeverCallGateway() {
        var result: TimetableRemoteResult? = null
        source.fetch(Semester(2026, "합성 수업"), { true }) { result = it }
        assertEquals(TimetableFailure.SCOPE_MISMATCH, result!!.failure)
        LmsTimetableRemoteDataSource(gateway) { false }.fetch(Semester(2026, "2학기"), { true }) { result = it }
        assertEquals(TimetableFailure.NETWORK, result!!.failure)
        assertNull(gateway.year)
    }
    @Test fun deployedDtoFieldsCopiedAndSuccessWithNullPayloadIsServiceError() {
        val cell = TimetableCell(DayOfWeek.FRIDAY, "3교시", "(10:30-11:20)",
            "합성 과목(분반)", "합성 수업", "10:30-11:45", "합성 강의실")
        val mapped = source.fromApi(LmsTimetableResult(true, Timetable("2026학년도", "2학기", listOf(cell))))
        val copied = mapped.timetable!!.cells.single()
        assertEquals("FRIDAY", copied.day)
        assertEquals(cell.subject, copied.name)
        assertEquals(cell.period, copied.period)
        assertEquals(cell.periodTime, copied.periodTime)
        assertEquals(cell.time, copied.time)
        assertEquals(cell.classroom, copied.classroom)
        assertEquals(cell.professor, copied.professor)
        assertEquals(TimetableFailure.SERVICE, source.fromApi(LmsTimetableResult(success = true)).failure)
    }
    @Test fun onlyVerifiedExpirationMessagesExpireAndUnknownErrorsAreNotEmpty() {
        for (text in listOf("LMS 로그인이 되어있지 않습니다.", "ZCMW2102 Web Dynpro 로그인 세션이 유효하지 않습니다.")) {
            assertEquals(TimetableFailure.EXPIRED, source.failure(text))
        }
        assertEquals(TimetableFailure.NETWORK, source.failure("Unable to resolve host synthetic.invalid"))
        for (text in listOf(null, "401", "로그인 오류", "ZCMW2102 Web Dynpro 화면 세션을 초기화하지 못했습니다.")) {
            assertEquals(TimetableFailure.SERVICE, source.failure(text))
        }
        val empty = source.fromApi(LmsTimetableResult(true, Timetable("2026", "2학기", emptyList())))
        assertNull(empty.failure); assertTrue(empty.timetable!!.cells.isEmpty())
    }
    @Test fun remoteTimetableDtoToStringNeverPrintsPersonalFields() {
        val sensitiveCourse = "SYNTHETIC_PRIVATE_COURSE_1234"
        val sensitiveTeacher = "SYNTHETIC_PRIVATE_TEACHER_5678"
        val sensitiveRoom = "SYNTHETIC_PRIVATE_ROOM_9012"
        val cell = RemoteTimetableCell(
            "MONDAY", "3교시", "10:30-11:20", sensitiveCourse, sensitiveTeacher, "10:30-11:45", sensitiveRoom
        )
        val timetable = RemoteTimetable("2026학년도", "2학기", listOf(cell))
        val result = TimetableRemoteResult(timetable = timetable)
        val diagnosticText = listOf(cell, timetable, result).joinToString("\n") { it.toString() }

        for (secret in listOf(sensitiveCourse, sensitiveTeacher, sensitiveRoom)) {
            assertFalse("DTO toString exposed synthetic private field", diagnosticText.contains(secret))
        }
        assertEquals("RemoteTimetableCell(redacted)", cell.toString())
        assertEquals("RemoteTimetable(redacted)", timetable.toString())
        assertEquals("TimetableRemoteResult(redacted)", result.toString())

        // Redacting toString must not drop data or break data-class copy/equality semantics.
        assertEquals(cell, cell.copy())
        assertEquals(sensitiveCourse, cell.copy().name)
        assertEquals(sensitiveTeacher, timetable.copy().cells.single().professor)
        assertEquals(sensitiveRoom, result.copy().timetable!!.cells.single().classroom)
    }
    private class RecordingGateway : LmsGateway {
        var year: String? = null
        var term: ApiSemester? = null
        override fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit) = error("No school calls")
        override fun logout(completion: (Boolean) -> Unit) = error("No school calls")
        override fun terms(completion: (LmsTermsResult) -> Unit) = error("No school calls")
        override fun timetable(year: String, term: ApiSemester, isAuthorized: () -> Boolean, completion: (LmsTimetableResult) -> Unit) {
            this.year = year; this.term = term
        }
    }
}
