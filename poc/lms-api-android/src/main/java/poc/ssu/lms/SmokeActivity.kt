package poc.ssu.lms

import android.app.Activity
import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.Term
import kotlin.time.ExperimentalTime

/**
 * Android AAR 의존성·공개 API의 컴파일 가능성을 확인하는 진입점.
 *
 * API 메서드 참조만 보관하며 로그인이나 네트워크 요청은 실행하지 않는다.
 * 사용자의 계정 입력 UI나 민감 정보 저장 기능도 의도적으로 구현하지 않는다.
 */
@OptIn(ExperimentalTime::class)
class SmokeActivity : Activity() {

    private val loginMethod: (String, String, (LmsLoginResult) -> Unit) -> Unit =
        LmsApi::loginLMS

    private val termsMethod: ((LmsTermsResult) -> Unit) -> Unit =
        LmsApi::getTerms

    private val todoMethod: (Term, (Float) -> Unit, String?, (LmsSubjectsResult) -> Unit) -> Unit =
        LmsApi::getTodoList

    private val timetableMethod: ((LmsTimetableResult) -> Unit) -> Unit =
        LmsApi::getTimetable
}
