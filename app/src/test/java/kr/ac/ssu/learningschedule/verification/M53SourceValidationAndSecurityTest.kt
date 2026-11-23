package kr.ac.ssu.learningschedule.verification

import io.github.chlwhdtn03.LmsLoginResult
import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.LmsTermsResult
import io.github.chlwhdtn03.LmsTimetableResult
import io.github.chlwhdtn03.data.Lms.DayOfWeek as ApiDayOfWeek
import io.github.chlwhdtn03.data.Lms.Semester as ApiSemester
import io.github.chlwhdtn03.data.Lms.Term as ApiTerm
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.TimeZone
import kotlin.time.ExperimentalTime
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.integration.lms.LmsErrorClassifier
import kr.ac.ssu.learningschedule.core.integration.lms.LmsFailure
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningDeadlineResolver
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningDeadlines
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LmsLearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningCourse
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningItem
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningItemLink
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.ResolveLearningItemLinkUseCase
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.formatLearningDeadlineKst
import kr.ac.ssu.learningschedule.feature.notice.data.mapper.NoticeMapper
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.NoticeLink
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.ResolveNoticeLinkUseCase
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.LmsTimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetableCell
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.CourseLink
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.ResolveCourseLinkUseCase
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M5.3 학교 원본 일치·링크·보안·접근 조건 검증용 JVM 단위 테스트.
 *
 * 합성 데이터만 사용하며 실제 학교 서버 접근이나 실계정 인증을 수행하지 않는다.
 */
class M53SourceValidationAndSecurityTest {

    // 1. 요일 파서 및 시간표 필드 변환

    @Test
    fun patchedLmsApiFixesEmptyDayNameFallbackDefectD2() {
        // 패치된 로컬 :lms-api 모듈(Apache-2.0 io.github.chlwhdtn03:lms:1.6.13 기반)에서
        // D2 결함(빈 문자열/공백의 MONDAY 오변환)과 복수 요일 오인식이 해소되었음을 검증한다.
        assertNull(ApiDayOfWeek.fromKoreanName(""))
        assertNull(ApiDayOfWeek.fromKoreanName("   "))
        assertEquals(ApiDayOfWeek.FRIDAY, ApiDayOfWeek.fromKoreanName("금요일"))
        assertEquals(ApiDayOfWeek.FRIDAY, ApiDayOfWeek.fromKoreanName("금"))
        assertNull(ApiDayOfWeek.fromKoreanName("Friday"))
        assertNull(ApiDayOfWeek.fromKoreanName("금(Fri)"))
        assertNull(ApiDayOfWeek.fromKoreanName("월/수"))
        assertNull(ApiDayOfWeek.fromKoreanName("월요일/수요일"))
    }

    @Test
    fun timetableMapperPreservesOverlappingAndRepeatedSessionsAndIsolatesInvalidFields() {
        val semester = Semester(2026, "2학기")
        val remote = RemoteTimetable(
            year = "2026학년도",
            term = "2학기",
            cells = listOf(
                // 동일 과목의 반복 수업(월/수)
                RemoteTimetableCell("MONDAY", "2교시", "10:00-10:50", "합성과목A-01", "교수갑", "10:30-11:45", "정보관 101"),
                RemoteTimetableCell("WEDNESDAY", "2교시", "10:00-10:50", "합성과목A-01", "교수갑", "10:30-11:45", "정보관 101"),
                // 겹치는 수업(월 10:30-11:45)
                RemoteTimetableCell("MONDAY", "2교시", "10:00-10:50", "합성과목B-02", "교수을", "10:30-11:45", ""),
                // 요일 누락/미상 셀 -> ClassSession 생성 금지, 관찰값 보존
                RemoteTimetableCell("UNKNOWN_DAY", "3교시", "11:00-11:50", "합성과목C-01", "교수병", "12:00-13:15", "형남관 202"),
                // 실제 수업 시각 역전/형식 오류 -> periodTime으로 대체 금지
                RemoteTimetableCell("FRIDAY", "4교시", "13:00-13:50", "합성과목D-01", "교수정", "14:00-13:00", "베어드홀 301")
            )
        )

        val snapshot = TimetableMapper.map(remote, semester)
        assertEquals(5, snapshot.observations.size)

        val validSessions = snapshot.observations.mapNotNull { it.session }
        assertEquals(3, validSessions.size)
        assertEquals(DayOfWeek.MONDAY, validSessions[0].dayOfWeek)
        assertEquals(LocalTime.of(10, 30), validSessions[0].startTime)
        assertEquals(LocalTime.of(11, 45), validSessions[0].endTime)
        assertEquals("정보 없음", validSessions[2].classroom)
        assertTrue(validSessions[0].subject === validSessions[1].subject)
        assertFalse(validSessions[0].subject === validSessions[2].subject)

        // 요일 오류 및 시각 역전 관찰값은 session=null로 안전 격리
        assertNull(snapshot.observations[3].session)
        assertNull(snapshot.observations[3].day)
        assertNull(snapshot.observations[4].session)
        assertEquals(DayOfWeek.FRIDAY, snapshot.observations[4].day)
    }

    // 2. 마감 시각·KST 경계

    @Test
    fun deadlineResolverNeverSubstitutesLateLockOrSubmissionDeadlineForDueAt() {
        // late_at / lock_at / submission_deadline만 존재하면 일반 마감(dueAt)은 null 유지
        val onlyLateAndLock = LearningDeadlineCandidates(
            dueDate = "",
            dueAt = null,
            submissionDeadline = "2026-11-30T14:59:59Z",
            lateAt = "2026-11-30T14:59:59Z",
            lockAt = "2026-12-01T14:59:59Z"
        )
        assertNull(LearningDeadlineResolver.resolve(onlyLateAndLock))

        // 날짜 단독 및 오프셋 없는 로컬 시각은 KST 추정 금지
        assertNull(LearningDeadlineResolver.resolve(LearningDeadlineCandidates(dueAt = "2026-11-30")))
        assertNull(LearningDeadlineResolver.resolve(LearningDeadlineCandidates(dueAt = "2026-11-30T23:59:59")))

        // due_at과 due_date 충돌 시 미확정(null)
        val conflicting = LearningDeadlineCandidates(
            dueAt = "2026-11-29T14:59:59Z",
            dueDate = "2026-11-30T14:59:59Z"
        )
        assertNull(LearningDeadlineResolver.resolve(conflicting))

        // 명시적 offset 일치 시 정상 Instant 반환
        val valid = LearningDeadlineCandidates(
            dueAt = "2026-11-29T14:59:59Z",
            dueDate = "2026-11-29T23:59:59+09:00",
            lateAt = "2026-12-02T14:59:59Z",
            lockAt = "2026-12-03T14:59:59Z"
        )
        assertEquals(Instant.parse("2026-11-29T14:59:59Z"), LearningDeadlineResolver.resolve(valid))
    }

    @Test
    fun kstFormattingCrossesDateBoundaryIndependentlyOfDeviceTimeZone() {
        val originalTz = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            val beforeMidnightKst = Instant.parse("2026-11-29T14:59:59Z")
            val atMidnightKst = Instant.parse("2026-11-29T15:00:00Z")
            assertEquals("2026-11-29 23:59:59 KST", formatLearningDeadlineKst(beforeMidnightKst))
            assertEquals("2026-11-30 00:00:00 KST", formatLearningDeadlineKst(atMidnightKst))
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }

    // 3. 과제·영상 ID 및 중복

    @Test
    fun learningMapperSeparatesCourseAndNamespaceIdsAndFlagsConflictingDuplicates() {
        val deadlines = LearningDeadlines(null, "2026-11-30T14:59:59Z", null, null, null)
        val courses = listOf(
            RemoteLearningCourse(
                id = 1001,
                termId = 50,
                name = "합성강좌1",
                permissionFailed = false,
                items = listOf(
                    // 동일 숫자 ID 77이지만 과제 vs 영상(module-item) namespace 분리
                    RemoteLearningItem("assignment", 77, 0, 0, "과제 1", null, deadlines),
                    RemoteLearningItem("commons", -1, 0, 77, "영상 1", null, deadlines),
                    // 동일 과제 키 중복 + 제목 충돌 -> duplicateItems & rejectedItems 모두 증가
                    RemoteLearningItem("assignment", 77, 0, 0, "과제 1 (충돌)", null, deadlines),
                    // 퀴즈는 요구사항 범위 외 제외 (rejectedItems 미증가)
                    RemoteLearningItem("quiz", 88, 0, 0, "퀴즈 1", null, deadlines),
                    // ID 누락/센티널(-1/0) -> 항목은 보존하되 sourceKey=null 및 rejectedItems 증가
                    RemoteLearningItem("commons", -1, 0, 0, "식별자 없는 영상", null, deadlines)
                )
            ),
            RemoteLearningCourse(
                id = 1002,
                termId = 50,
                name = "합성강좌2",
                permissionFailed = false,
                items = listOf(
                    // 다른 강좌의 동일 숫자 ID 77 -> 별개 항목으로 유지
                    RemoteLearningItem("assignment", 77, 0, 0, "과제 1", null, deadlines)
                )
            )
        )

        val mapped = LearningMapper.map(courses)
        assertEquals(4, mapped.entries.size)
        assertEquals(1, mapped.duplicateItems)
        assertEquals(2, mapped.rejectedItems) // 충돌 중복 1 + ID 누락 1
        assertEquals("assignment:77", mapped.entries[0].sourceKey)
        assertEquals("module-item:77", mapped.entries[1].sourceKey)
        assertNull(mapped.entries[2].sourceKey)
        assertEquals(1002, mapped.entries[3].courseId)
        assertEquals("assignment:77", mapped.entries[3].sourceKey)
    }

    // 4. 원문 URL 유효성

    @Test
    fun originalUrlResolversStrictlyValidateHostSchemeAndBoundIdentifiers() {
        // S04 강좌 링크: 운영 기본 계약은 공식 계약 검증 전까지 차단
        val courseResolver = ResolveCourseLinkUseCase()
        assertTrue(courseResolver(Subject("합성과목", "https://canvas.ssu.ac.kr/courses/1001")) is CourseLink.Unavailable)

        // S06 학습 원문 링크: 강좌 ID + sourceKey 일치 HTTPS canvas.ssu.ac.kr만 허용
        val learningResolver = ResolveLearningItemLinkUseCase()
        val subject = Subject("합성강좌")
        val validAssignment = LearningEntry(
            courseId = 1001,
            sourceKey = "assignment:77",
            item = LearningItem(
                subject, "과제", LearningItemType.ASSIGNMENT, null,
                "https://canvas.ssu.ac.kr/courses/1001/assignments/77"
            )
        )
        assertTrue(learningResolver(validAssignment) is LearningItemLink.Available)

        // 다른 강좌 ID, 쿼리 토큰, 미검증 Commons 호스트, URL 없음은 모두 차단
        val invalidUrls = listOf(
            null,
            "http://canvas.ssu.ac.kr/courses/1001/assignments/77",
            "https://canvas.ssu.ac.kr/courses/9999/assignments/77",
            "https://canvas.ssu.ac.kr/courses/1001/assignments/77?access_token=synthetic",
            "https://canvas.ssu.ac.kr.evil.test/courses/1001/assignments/77",
            "https://commons.ssu.ac.kr/em/unverified"
        )
        invalidUrls.forEach { badUrl ->
            val entry = LearningEntry(
                courseId = 1001,
                sourceKey = "assignment:77",
                item = LearningItem(subject, "과제", LearningItemType.ASSIGNMENT, null, badUrl)
            )
            assertTrue("Expected unavailable for $badUrl", learningResolver(entry) is LearningItemLink.Unavailable)
        }

        // S07/S02 공지 원문 링크: HTTPS scatch.ssu.ac.kr만 허용, HTTP 업그레이드 금지
        val noticeResolver = ResolveNoticeLinkUseCase()
        assertTrue(noticeResolver("https://scatch.ssu.ac.kr/공지사항/?slug=sample&page=1") is NoticeLink.Available)
        assertTrue(noticeResolver(null) is NoticeLink.Unavailable)
        assertTrue(noticeResolver("") is NoticeLink.Unavailable)
        assertTrue(noticeResolver("http://scatch.ssu.ac.kr/공지사항/?slug=sample") is NoticeLink.Unavailable)
        assertTrue(noticeResolver("https://user:pass@scatch.ssu.ac.kr/공지사항/") is NoticeLink.Unavailable)
        assertTrue(noticeResolver("https://scatch.ssu.ac.kr.evil.test/공지사항/") is NoticeLink.Unavailable)
        assertFalse(NoticeMapper().isSafeOriginalUrl("javascript:alert(1)"))
    }

    // 5. 인증정보 로그 유출 방지

    @Test
    fun sensitiveModelsRedactToStringAndErrorClassifierDropsRawPayload() {
        val fakeStudent = "20269999"
        val fakeUrl = "https://canvas.ssu.ac.kr/courses/1001/assignments/77"
        val fakeTitle = "개인민감과제제목"

        val session = AuthSession(fakeStudent, 1L)
        val option = SemesterOption(50, "2026-2학기", "2026-09-01T00:00:00Z", "2026-12-20T00:00:00Z", Semester(2026, "2학기"))
        val scope = CacheScope(CacheScope.ownerKey(fakeStudent), 50, 2026, "2학기", "timetable")
        val deadlines = LearningDeadlines("2026-11-30", "2026-11-30T14:59:59Z", null, null, null)
        val remoteItem = RemoteLearningItem("assignment", 77, null, null, fakeTitle, fakeUrl, deadlines)
        val remoteCourse = RemoteLearningCourse(1001, 50, "개인수강과목", false, listOf(remoteItem))
        val remoteResult = LearningRemoteResult(listOf(remoteCourse))
        val link = ResolveLearningItemLinkUseCase()(
            LearningEntry(1001, "assignment:77", LearningItem(Subject("과목"), fakeTitle, LearningItemType.ASSIGNMENT, null, fakeUrl))
        )
        val widgetReq = WidgetDeepLinkRequest.LearningDetail(
            ownerKey = CacheScope.ownerKey(fakeStudent),
            lmsTermId = 50,
            courseId = 1001,
            sourceKey = "assignment:77",
            requestId = "req_1"
        )

        val serialized = listOf(
            session.toString(),
            option.toString(),
            scope.toString(),
            deadlines.toString(),
            remoteItem.toString(),
            remoteCourse.toString(),
            remoteResult.toString(),
            LearningState().toString(),
            link.toString(),
            widgetReq.toString()
        ).joinToString("\n")

        assertFalse(serialized.contains(fakeStudent))
        assertFalse(serialized.contains(fakeUrl))
        assertFalse(serialized.contains(fakeTitle))
        assertFalse(serialized.contains("개인수강과목"))

        // 원문 서버 오류·쿠키·토큰 문자열이 enum으로만 축소되고 노출되지 않음
        val rawServerLeak = "HTTP 500 Set-Cookie: JSESSIONID=SYNTHETIC_SECRET Authorization: Bearer SYNTHETIC_TOKEN"
        assertEquals(LmsFailure.SERVICE, LmsErrorClassifier.fromMessage(rawServerLeak))

        // 위젯 딥링크 ownerKey는 원문 학번을 거부하고 64자리 SHA-256 해시만 허용
        assertFalse(WidgetDeepLinkValidation.isValidOwnerKey(fakeStudent))
        assertTrue(WidgetDeepLinkValidation.isValidOwnerKey(CacheScope.ownerKey(fakeStudent)))
    }

    // 6. 계정·학기 범위 검증

    @Test
    fun scopeGuardsRejectInvalidYearTermAndTermIdBeforeGatewayInvocation() {
        val semester = Semester(2026, "2학기")
        assertTrue(TimetableMapper.matches(RemoteTimetable("2026", "2학기", emptyList()), semester))
        assertTrue(TimetableMapper.matches(RemoteTimetable("2026학년도", "2학기", emptyList()), semester))
        assertFalse(TimetableMapper.matches(RemoteTimetable("2025", "2학기", emptyList()), semester))
        assertFalse(TimetableMapper.matches(RemoteTimetable("2026", "1학기", emptyList()), semester))
        assertFalse(TimetableMapper.matches(RemoteTimetable(null, "2학기", emptyList()), semester))

        var gatewayCalled = false
        val fakeGateway = object : LmsGateway {
            override fun login(id: String, password: String, completion: (LmsLoginResult) -> Unit) {
                gatewayCalled = true
            }
            override fun logout(completion: (Boolean) -> Unit) {
                gatewayCalled = true
            }
            override fun terms(completion: (LmsTermsResult) -> Unit) {
                gatewayCalled = true
            }
            override fun timetable(
                year: String,
                term: ApiSemester,
                isAuthorized: () -> Boolean,
                completion: (LmsTimetableResult) -> Unit
            ) {
                gatewayCalled = true
            }
            @OptIn(ExperimentalTime::class)
            override fun learning(
                term: ApiTerm,
                compareSubjects: Boolean,
                isAuthorized: () -> Boolean,
                completion: (LmsSubjectsResult) -> Unit
            ) {
                gatewayCalled = true
            }
        }

        val learningDs = LmsLearningRemoteDataSource(fakeGateway) { true }
        var learningResult: LearningRemoteResult? = null
        learningDs.fetch(0, LearningQuery.TODO, { true }) { learningResult = it }
        assertNotNull(learningResult)
        assertEquals(LearningFailure.SCOPE_MISMATCH, learningResult?.failure)

        val timetableDs = LmsTimetableRemoteDataSource(fakeGateway) { true }
        var timetableFailure: TimetableFailure? = null
        timetableDs.fetch(Semester(999, "2학기"), { true }) { timetableFailure = it.failure }
        assertEquals(TimetableFailure.SCOPE_MISMATCH, timetableFailure)
        assertFalse(gatewayCalled)
    }
}
