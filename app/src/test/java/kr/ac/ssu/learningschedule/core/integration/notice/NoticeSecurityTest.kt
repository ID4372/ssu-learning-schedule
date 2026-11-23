package kr.ac.ssu.learningschedule.core.integration.notice

import java.io.File
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class NoticeSecurityTest {
    @Test fun actualRequestHasOnlyPublicHeadersAndQuery() = runTest {
        val engine = RecordingEngine()
        PublicNoticeClient(engine).use { client ->
            client.execute(NoticeRequest.ListPage(2, "학사"))
        }
        val request = requireNotNull(engine.request)
        assertEquals("GET", request.method.value)
        assertEquals("ssumcp.duckdns.org", request.url.host)
        assertEquals(setOf("page", "category"), request.url.parameters.names())
        assertNull(request.headers["Authorization"])
        assertNull(request.headers["Cookie"])
        assertNull(request.headers["X-API-Key"])
    }

    @Test fun onlyVerifiedPublicRequestsCanBeBuilt() {
        PublicNoticeClient().use { client ->
            assertEquals("https://ssumcp.duckdns.org/api/notices?page=1", client.urlFor(NoticeRequest.ListPage()))
            assertEquals("https://ssumcp.duckdns.org/api/notices/categories", client.urlFor(NoticeRequest.Categories))
            val value = client.urlFor(NoticeRequest.ListPage(2, "학사&token=secret"))
            assertTrue(value.endsWith("category=%ED%95%99%EC%82%AC%26token%3Dsecret"))
            assertFalse(value.contains("&token="))
        }
        assertEquals(setOf("page", "category"), NoticeRequest.ListPage::class.java.declaredFields
            .filterNot { it.isSynthetic || java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet())
    }

    @Test fun productionClientHasNoSchoolAuthenticationOrCookieIntegration() {
        var root = File("src/main/java/kr/ac/ssu/learningschedule/core/integration/notice")
        if (!root.exists()) root = File("app", root.path)
        val source = root.resolve("NoticeClient.kt").readText()
        for (forbidden in listOf("LmsGateway", "Authorization", "CookieHandler", "HttpCookies", "Bearer", "studentNumber", "password")) {
            assertFalse(forbidden, source.contains(forbidden))
        }
        assertTrue(source.contains("followRedirects = false"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidPageBeforeNetwork() {
        NoticeRequest.ListPage(0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsBlankSearchKeywordBeforeNetwork() {
        NoticeRequest.Search("   ")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidSearchPageBeforeNetwork() {
        NoticeRequest.Search("장학", page = 0)
    }

    @Test fun searchRequestEncodesKeywordAndCategoryWithoutAuthHeaders() = runTest {
        val engine = RecordingEngine()
        PublicNoticeClient(engine).use { client ->
            val url = client.urlFor(NoticeRequest.Search("장학&token=secret", 2, "학사"))
            assertTrue(url.startsWith("https://ssumcp.duckdns.org/api/notices/search?keyword="))
            assertTrue(url.contains("&page=2&category="))
            assertFalse(url.contains("&token="))
            client.execute(NoticeRequest.Search("장학", 2, "학사"))
        }
        val request = requireNotNull(engine.request)
        assertEquals("GET", request.method.value)
        assertEquals("ssumcp.duckdns.org", request.url.host)
        assertEquals(setOf("keyword", "page", "category"), request.url.parameters.names())
        assertNull(request.headers["Authorization"])
        assertNull(request.headers["Cookie"])
        assertNull(request.headers["X-API-Key"])
    }

    @OptIn(io.ktor.utils.io.InternalAPI::class)
    private class RecordingEngine : HttpClientEngineBase("notice-recording-test") {
        override val config = HttpClientEngineConfig()
        override val supportedCapabilities = setOf(HttpTimeoutCapability)
        var request: HttpRequestData? = null
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            request = data
            return HttpResponseData(HttpStatusCode.OK, GMTDate(), headersOf("Content-Type", "application/json"),
                HttpProtocolVersion.HTTP_1_1, ByteReadChannel("{}"), callContext())
        }
    }
}
