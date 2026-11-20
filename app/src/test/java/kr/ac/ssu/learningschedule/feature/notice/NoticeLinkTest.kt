package kr.ac.ssu.learningschedule.feature.notice

import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.*
import org.junit.Assert.*
import org.junit.Test

class NoticeLinkTest {
    private val resolve = ResolveNoticeLinkUseCase()

    @Test fun preservesExactPublicQueryAndFragment() {
        val url = "https://scatch.ssu.ac.kr/공지?board=1&id=2#content"
        assertEquals(url, (resolve(url) as NoticeLink.Available).url)
    }

    @Test fun missingLinkHasAnExplanation() {
        for (value in listOf(null, "", " ")) {
            assertEquals("공지 원문 주소가 없습니다.", (resolve(value) as NoticeLink.Unavailable).reason)
        }
    }

    @Test fun rejectsUnsafeMalformedAndUnobservedOriginsWithoutRepair() {
        val values = listOf("http://scatch.ssu.ac.kr/1", "javascript:alert(1)", "intent://notice",
            "/notice/1", "https://", "https://scatch.ssu.ac.kr.evil.test/1",
            "https://scatch.ssu.ac.kr@evil.test/1", "https://user:pass@scatch.ssu.ac.kr/1",
            "https://scatch.ssu.ac.kr:8443/1", "https://scatch.ssu.ac.kr/a b",
            "https://scatch.ssu.ac.kr/1\n", "https://scatch.ssu.ac.kr/\\evil", "https://[bad")
        for (value in values) assertTrue(value, resolve(value) is NoticeLink.Unavailable)
    }
}
