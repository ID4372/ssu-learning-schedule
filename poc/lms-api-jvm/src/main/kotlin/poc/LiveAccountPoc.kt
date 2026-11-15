package poc

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.Semester
import io.github.chlwhdtn03.data.Lms.Subject
import io.github.chlwhdtn03.data.Lms.Term
import io.github.chlwhdtn03.data.Lms.Timetable
import io.github.chlwhdtn03.data.Lms.TodoList
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.time.ExperimentalTime

/**
 * 실제 학교 계정으로 최소한의 조회만 수행하는 로컬 전용 PoC.
 *
 * - 비밀번호를 콘솔의 숨김 입력으로 받고 환경변수·파일·GitHub로 전달하지 않는다.
 * - 필수 조회만 수행하고, 이름·학번·과목명·제목·URL·원본 데이터를 출력하지 않는다.
 * - 외부 분석 식별자를 전달하지 않는다.
 * - 이 결과만으로 학교 포털과 반환 데이터가 완전히 일치한다고 판정하지 않는다.
 *
 * 주의: 인증 값은 LMS-API가 학교 서버와 통신하는 데 사용되며 해당 라이브러리는
 * 외부 개발자의 공개 라이브러리다. 사용자 본인의 자발적인 테스트에만 사용한다.
 */
@OptIn(ExperimentalTime::class)
fun main() {
    val console = System.console()
    if (console == null) {
        println("ERROR=INTERACTIVE_CONSOLE_REQUIRED")
        println("PowerShell 또는 명령 프롬프트에서 실행 파일을 직접 실행해 주세요.")
        return
    }

    println("SSU LMS 실계정 검증 — 로컬 실행")
    println("출력은 개수·상태만 표시합니다. 계정 정보는 저장하지 않습니다.")
    println("이 프로그램은 공식 학교 앱이 아닌, 공개 LMS-API를 사용하는 테스트 도구입니다.")

    val id = console.readLine("LMS 로그인 ID: ")?.trim().orEmpty()
    if (id.isBlank()) {
        println("ERROR=LOGIN_ID_EMPTY")
        return
    }

    val passwordChars = console.readPassword("LMS 비밀번호(입력 표시 안 됨): ")
    if (passwordChars == null || passwordChars.isEmpty()) {
        passwordChars?.fill('\u0000')
        println("ERROR=PASSWORD_EMPTY")
        return
    }

    // String 사본은 로그인 API가 요구하며 로그/파일로 출력하지 않는다.
    val password = String(passwordChars)
    passwordChars.fill('\u0000')

    var didAttemptLogin = false
    try {
        val loginFuture = CompletableFuture<LmsLoginResult>()
        didAttemptLogin = true
        LmsApi.loginLMS(id, password) { result ->
            loginFuture.complete(result)
        }

        val login = loginFuture.get(120, TimeUnit.SECONDS)
        if (!login.success) {
            println("LOGIN=FAIL")
            println("DETAIL=로그인 실패 (원본 오류 메시지는 개인정보 보호를 위해 생략)")
            return
        }

        println("LOGIN=PASS")
        val termsFuture = CompletableFuture<LmsTermsResult>()
        LmsApi.getTerms { result ->
            termsFuture.complete(result)
        }
        val terms = termsFuture.get(120, TimeUnit.SECONDS)
        if (!terms.success) {
            println("TERMS=FAIL")
            return
        }
        println("TERMS=PASS")
        println("TERM_COUNT=" + terms.terms.size)
        if (terms.terms.isEmpty()) {
            println("ERROR=NO_TERMS")
            return
        }

        // 학기명은 계정 식별 정보가 아니며 올바른 학기 선택을 위해 콘솔에서만 표시한다.
        val visibleTerms = terms.terms.takeLast(15)
        println("조회할 LMS 학기를 선택하세요.")
        for (index in visibleTerms.indices) {
            val term = visibleTerms[index]
            println("  " + (index + 1) + ") " + term.name.orEmpty())
        }
        val choiceText = console.readLine("선택 번호: ")?.trim().orEmpty()
        val selectedIndex = choiceText.toIntOrNull()?.minus(1)
        if (selectedIndex == null || selectedIndex !in visibleTerms.indices) {
            println("ERROR=INVALID_TERM_SELECTION")
            return
        }
        val selectedTerm: Term = visibleTerms[selectedIndex]

        val yearText = console.readLine("U-Saint 시간표 조회 학년도 [2026]: ")?.trim().orEmpty()
        val year = if (yearText.isBlank()) "2026" else yearText
        if (!year.matches(Regex("""20\d{2}"""))) {
            println("ERROR=INVALID_YEAR")
            return
        }
        val semesterText = console.readLine("U-Saint 학기 [1 또는 2, 기본값 2]: ")?.trim().orEmpty()
        val semester = if (semesterText == "1") Semester.FIRST else Semester.SECOND
        if (semesterText.isNotBlank() && semesterText != "1" && semesterText != "2") {
            println("ERROR=INVALID_SEMESTER")
            return
        }

        val todoFuture = CompletableFuture<LmsSubjectsResult>()
        LmsApi.getTodoList(
            term = selectedTerm,
            loadingState = { _ -> },
            postHogDistinctId = null,
            completion = { result ->
                todoFuture.complete(result)
            },
        )
        val todosResult = todoFuture.get(300, TimeUnit.SECONDS)

        val timetableFuture = CompletableFuture<LmsTimetableResult>()
        LmsApi.getTimetable(
            year = year,
            semester = semester,
            completion = { result ->
                timetableFuture.complete(result)
            },
        )
        val timetableResult = timetableFuture.get(180, TimeUnit.SECONDS)

        println("=== SHAREABLE_AGGREGATE_RESULT_BEGIN ===")
        println("LOGIN=PASS")
        println("TERMS=PASS")
        println("LMS_TODOS=" + if (todosResult.success) "PASS" else "FAIL")
        println("USAINT_TIMETABLE=" + if (timetableResult.success && timetableResult.timetable != null) "PASS" else "FAIL")

        if (todosResult.success) {
            summarizeLearning(todosResult.subjects, selectedTerm)
        }
        val timetable = timetableResult.timetable
        if (timetableResult.success && timetable != null) {
            summarizeTimetable(timetable, if (todosResult.success) todosResult.subjects else null)
        }
        println("MATCHING_VERDICT=NEEDS_MANUAL_REVIEW")
        println("DEADLINE_SEMANTICS=NEEDS_MANUAL_REVIEW")
        println("=== SHAREABLE_AGGREGATE_RESULT_END ===")
        println("위 구간만 복사해 공유하세요. 다른 로그나 로그인 정보는 공유하지 마세요.")
        println("시간표·마감일은 공식 학교 화면과 직접 비교해야 정확성을 확정할 수 있습니다.")
    } catch (exception: Exception) {
        // 제3자 라이브러리의 예외 메시지/스택에는 사용자 데이터가 있을 수 있다.
        println("ERROR=REQUEST_FAILED_OR_TIMED_OUT")
        println("오류 원문을 복사하지 마세요. 재시도 후 같은 증상이면 단계만 알려주세요.")
    } finally {
        if (didAttemptLogin) {
            try {
                val logoutFuture = CompletableFuture<Boolean>()
                LmsApi.logout {
                    logoutFuture.complete(true)
                }
                logoutFuture.get(30, TimeUnit.SECONDS)
                println("LOGOUT=REQUEST_COMPLETED")
            } catch (exception: Exception) {
                println("LOGOUT=UNCONFIRMED_PROCESS_WILL_EXIT")
            }
        }
    }
}

@OptIn(ExperimentalTime::class)
private fun summarizeLearning(subjects: List<Subject>, selectedTerm: Term) {
    var invalidTermCount = 0
    var permissionFailed = 0
    var assignmentCount = 0
    var videoCount = 0
    var otherCount = 0
    var dueDatePresent = 0
    var submissionDeadlinePresent = 0
    var bothDeadlinesDiffer = 0
    var missingAnyDeadline = 0
    var urlsPresent = 0
    var noUsableItemId = 0

    for (subject in subjects) {
        if (selectedTerm.id != null && subject.termId != selectedTerm.id) {
            invalidTermCount++
        }
        if (subject.permissionFailed) {
            permissionFailed++
        }
        for (item in subject.todoList) {
            when (item.component_type.lowercase(Locale.ROOT)) {
                "assignment" -> assignmentCount++
                "commons" -> videoCount++
                else -> otherCount++
            }
            val dueDate = item.due_date.trim()
            val submission = item.submission_deadline.orEmpty().trim()
            if (dueDate.isNotEmpty()) dueDatePresent++
            if (submission.isNotEmpty()) submissionDeadlinePresent++
            if (dueDate.isNotEmpty() && submission.isNotEmpty() && dueDate != submission) {
                bothDeadlinesDiffer++
            }
            if (dueDate.isEmpty() && submission.isEmpty()) missingAnyDeadline++
            if (!item.url.isNullOrBlank()) urlsPresent++
            if (!hasUsableIdentifier(item)) noUsableItemId++
        }
    }

    println("LMS_SUBJECT_COUNT=" + subjects.size)
    println("LMS_TERM_MISMATCH_COUNT=" + invalidTermCount)
    println("LMS_PERMISSION_FAILED_SUBJECT_COUNT=" + permissionFailed)
    println("ASSIGNMENT_COUNT=" + assignmentCount)
    println("VIDEO_COUNT=" + videoCount)
    println("OTHER_TODO_COUNT=" + otherCount)
    println("DUE_DATE_PRESENT_COUNT=" + dueDatePresent)
    println("SUBMISSION_DEADLINE_PRESENT_COUNT=" + submissionDeadlinePresent)
    println("BOTH_DEADLINE_VALUES_DIFFER_COUNT=" + bothDeadlinesDiffer)
    println("NO_DUE_OR_SUBMISSION_DEADLINE_COUNT=" + missingAnyDeadline)
    println("TODO_URL_PRESENT_COUNT=" + urlsPresent)
    println("TODO_NO_USABLE_ID_COUNT=" + noUsableItemId)
}

private fun hasUsableIdentifier(item: TodoList): Boolean {
    val ids = listOf(item.assignment_id, item.component_id, item.moduleItemId)
    for (id in ids) {
        if (id != null && id > 0) {
            return true
        }
    }
    return false
}

private fun summarizeTimetable(timetable: Timetable, subjects: List<Subject>?) {
    println("TIMETABLE_SESSION_COUNT=" + timetable.items.size)
    if (subjects == null) {
        println("NAME_MATCH_CANDIDATES=NOT_TESTED")
        return
    }

    // 정확한 과목 ID 연결이 아니라 보수적인 이름 후보 비교이다.
    val uniqueNames = mutableMapOf<String, Int>()
    for (subject in subjects) {
        val key = normalizeSubjectName(subject.name)
        uniqueNames[key] = (uniqueNames[key] ?: 0) + 1
    }

    var singleNameCandidate = 0
    var ambiguousNameCandidate = 0
    var noNameCandidate = 0
    for (session in timetable.items) {
        val candidateCount = uniqueNames[normalizeSubjectName(session.subject)] ?: 0
        when {
            candidateCount == 1 -> singleNameCandidate++
            candidateCount > 1 -> ambiguousNameCandidate++
            else -> noNameCandidate++
        }
    }
    println("NAME_MATCH_SINGLE_CANDIDATE_SESSIONS=" + singleNameCandidate)
    println("NAME_MATCH_AMBIGUOUS_SESSIONS=" + ambiguousNameCandidate)
    println("NAME_MATCH_NO_CANDIDATE_SESSIONS=" + noNameCandidate)
    // 교수명·분반·사용자 수강 신청 기록 등 독립 증거 없이 이름 후보를 확정 링크로 쓰지 않는다.
}

private fun normalizeSubjectName(value: String): String {
    return value.lowercase(Locale.ROOT).replace(Regex("""\s+"""), "")
}
