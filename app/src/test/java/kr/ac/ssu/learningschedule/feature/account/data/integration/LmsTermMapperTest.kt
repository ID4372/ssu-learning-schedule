package kr.ac.ssu.learningschedule.feature.account.data.integration

import io.github.chlwhdtn03.data.Lms.Term
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalTime::class)
class LmsTermMapperTest {
    @Test fun nullableFieldsAndSentinelIdArePreservedWithoutGuessingAcademicYear() {
        val missing = LmsTermMapper.map(Term(start_at = null, end_at = null))
        assertFalse(missing.isSelectable)
        assertNull(missing.semester)
        assertEquals("학기 이름 정보 없음", missing.displayName)
        val named = LmsTermMapper.map(Term(5, "2026년 2학기", null, null))
        assertTrue(named.isSelectable)
        assertNull(named.semester)
        assertNull(named.startsAt)
    }

    @Test fun datesDoNotBecomeAcademicYearAndPrivateFieldsAreRedactedFromToString() {
        val start = Instant.parse("2026-09-01T00:00:00Z")
        val mapped = LmsTermMapper.map(Term(5, "합성 학기", start, null))
        assertEquals(start.toString(), mapped.startsAt)
        assertNull(mapped.endsAt)
        assertNull(mapped.semester)
        assertFalse(mapped.toString().contains("합성 학기"))
    }

    @Test fun termErrorsDistinguishVerifiedExpirationNetworkAndUnknownService() {
        assertEquals(SemesterFailure.EXPIRED, LmsAuthErrorMapper.fromTermsMessage("LMS 학기 조회 실패 (401): synthetic body"))
        assertEquals(SemesterFailure.EXPIRED, LmsAuthErrorMapper.fromTermsMessage("LMS 학기 조회 실패 (403): synthetic body"))
        assertEquals(SemesterFailure.EXPIRED, LmsAuthErrorMapper.fromTermsMessage("LMS 로그인이 되어있지 않습니다."))
        assertEquals(SemesterFailure.NETWORK, LmsAuthErrorMapper.fromTermsMessage("Unable to resolve host synthetic"))
        assertEquals(SemesterFailure.SERVICE, LmsAuthErrorMapper.fromTermsMessage("LMS 학기 파싱 실패. 응답: synthetic"))
        assertEquals(SemesterFailure.SERVICE, LmsAuthErrorMapper.fromTermsMessage("unverified 401 text"))
    }

    @Test fun offlineAdapterDoesNotCallSchoolAndReportsNetworkFailure() {
        var result: SemesterListResult? = null
        LmsAuthDataSource({ false }, kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway(
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))).getTerms { result = it }
        assertEquals(SemesterFailure.NETWORK, result?.failure)
    }
}
