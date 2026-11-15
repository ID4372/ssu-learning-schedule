package poc

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.data.Lms.DayOfWeek
import io.github.chlwhdtn03.data.Lms.LmsLoginResult
import io.github.chlwhdtn03.data.Lms.LmsSubjectsResult
import io.github.chlwhdtn03.data.Lms.LmsTermsResult
import io.github.chlwhdtn03.data.Lms.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.Term
import io.github.chlwhdtn03.data.Lms.TimetableCell
import io.github.chlwhdtn03.data.Lms.TodoList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

/**
 * 인증 없이 실행되는 소비자 측 PoC.
 *
 * API 호출의 실제 결과가 아닌, 배포된 라이브러리가 우리 앱에 필요한
 * 공개 메서드와 필드를 제공하는지를 컴파일 및 합성 데이터로 검사한다.
 * 학교 서버로 네트워크 요청을 보내지 않으며 계정 정보도 사용하지 않는다.
 */
@OptIn(ExperimentalTime::class)
class LmsApiContractTest {

    @Test
    fun publicApiCallbacksCanBeReferencedWithoutCallingNetwork() {
        // 메서드 참조만 획득하므로 로그인이나 네트워크 요청은 발생하지 않는다.
        val loginMethod: (String, String, (LmsLoginResult) -> Unit) -> Unit =
            LmsApi::loginLMS
        val termsMethod: ((LmsTermsResult) -> Unit) -> Unit =
            LmsApi::getTerms
        val todoMethod: (Term, (Float) -> Unit, String?, (LmsSubjectsResult) -> Unit) -> Unit =
            LmsApi::getTodoList
        val timetableMethod: ((LmsTimetableResult) -> Unit) -> Unit =
            LmsApi::getTimetable

        assertNotNull(loginMethod)
        assertNotNull(termsMethod)
        assertNotNull(todoMethod)
        assertNotNull(timetableMethod)
    }

    @Test
    fun todoModelExposesTypeDeadlineLinkAndIdentifiers() {
        val todo = TodoList(
            component_type = "assignment",
            assignment_id = 123,
            moduleItemId = 456,
            title = "합성 데이터 과제",
            due_date = "2026-11-20T23:59:00+09:00",
            submission_deadline = "2026-11-21T00:00:00+09:00",
            url = "https://example.invalid/course/123",
        )

        assertEquals("assignment", todo.component_type)
        assertEquals(123, todo.assignment_id)
        assertEquals(456, todo.moduleItemId)
        assertEquals("2026-11-20T23:59:00+09:00", todo.due_date)
        assertEquals("2026-11-21T00:00:00+09:00", todo.submission_deadline)
        assertTrue(todo.url.orEmpty().startsWith("https://"))
    }

    @Test
    fun timetableModelExposesScheduleWithoutLmsSubjectId() {
        val session = TimetableCell(
            dayOfWeek = DayOfWeek.MONDAY,
            period = "2교시",
            periodTime = "(09:00-10:15)",
            subject = "합성 데이터 강좌",
            professor = "예시 교수",
            time = "09:00-10:15",
            classroom = "예시 강의실",
        )

        assertEquals(DayOfWeek.MONDAY, session.dayOfWeek)
        assertEquals("합성 데이터 강좌", session.subject)
        assertEquals("09:00-10:15", session.time)
        assertEquals("예시 강의실", session.classroom)
        // 시간표와 LMS 과목의 고유 ID 매칭은 이 테스트로 입증되지 않는다.
    }
}
