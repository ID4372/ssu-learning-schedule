package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.data.Lms.AssignmentDetail
import io.github.chlwhdtn03.data.Lms.Submission
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.*
import io.ktor.http.content.OutgoingContent
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import kotlin.coroutines.coroutineContext
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class RuntimeRegressionTest {
    @Test fun sourceMetadataIsPreservedWithoutAdditionalRequests() {
        val todo = Submission(assignment_id = 7, workflow_state = "unsubmitted")
            .toAssignmentTodo(AssignmentDetail(id = 7, name = "Synthetic", published = true,
                due_at = "2026-12-01T00:00:00Z", points_possible = 0.0,
                submission_types = listOf("online_upload")), Instant.parse("2026-11-26T00:00:00Z"))!!
        assertEquals(0.0, todo.points_possible!!, 0.0)
        assertEquals(listOf("online_upload"), todo.submission_types)
        assertNull(AssignmentDetail().points_possible)
    }

    @Test fun boundedRequestsOverlapKeepOrderAndNeverExceedThreeCourses() = runBlocking {
        var active = 0
        var maximum = 0
        val result = (1..10).toList().mapRequests { number ->
            active++
            maximum = maxOf(maximum, active)
            try { delay((11 - number).toLong()); number } finally { active-- }
        }
        assertEquals((1..10).toList(), result)
        assertEquals(3, maximum)
        assertEquals(0, active)
    }

    @Test fun savedSessionRejectsExpiryFutureVersionAndForeignOrigins() {
        fun snapshot(savedAt: Long = 1000, version: Int = 1, origin: String = SESSION_ORIGINS.first()) =
            StoredLmsSession(version, "synthetic-user", "synthetic-token", savedAt,
                listOf(StoredLmsCookie(origin, "session=synthetic; Path=/; Secure")))
        assertTrue(snapshot().isUsable(1001))
        assertFalse(snapshot().isUsable(1000 + 12 * 60 * 60 * 1000L))
        assertFalse(snapshot(savedAt = 1002).isUsable(1001))
        assertFalse(snapshot(savedAt = Long.MIN_VALUE).isUsable(1001))
        assertFalse(snapshot(version = 2).isUsable(1001))
        assertFalse(snapshot(origin = "https://attacker.invalid/").isUsable(1001))
        assertFalse(StoredLmsSession(identity = "synthetic-user", bearer = "synthetic-token", savedAt = 1000,
            cookies = listOf(StoredLmsCookie(SESSION_ORIGINS.first(), "session=synthetic; Domain=ac.kr"))).isUsable(1001))
        assertFalse(snapshot().toString().contains("synthetic-token"))
    }

    @Test(timeout = 10_000) fun verificationRejectsNonSuccessAndPreservesRetryableServerFailures() = runBlocking {
        for (status in listOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden,
            HttpStatusCode.TooManyRequests, HttpStatusCode.InternalServerError)) {
            val client = HttpClient(FixtureEngine(status = status))
            try {
                val failure = runCatching { LmsAuthService(client, Json).getLoginInfo("synthetic-user") }.exceptionOrNull()
                assertNotNull(failure)
                assertEquals(status.value in listOf(429, 500), failure is kotlinx.io.IOException)
            } finally { client.close() }
        }
    }

    @Test(timeout = 10_000) fun reorderedSingleQuotedControlsAndMultilineLabelsDriveTheActualRequest() = runBlocking {
        val engine = FixtureEngine()
        val client = HttpClient(engine)
        try {
            val table = TimetableService(WebDynproService(client, {})).getTimetable("2026",
                io.github.chlwhdtn03.data.Lms.Semester.entries.first { it.nameKor == "2학기" })
            assertEquals("2026학년도", table.year)
            assertEquals("2학기", table.semester)
            assertEquals(1, table.items.size)
            assertTrue(engine.form.contains("dynamic[1].year".encodeURLParameter()))
            assertTrue(engine.form.contains("dynamic[1].term".encodeURLParameter()))
            assertFalse(engine.form.contains("0DC742680F42DA9747594D1AE51A0C69"))
        } finally { client.close() }
    }

    @Test(timeout = 10_000) fun foreignFormActionIsRejectedBeforeSendingSecureId() = runBlocking {
        val engine = FixtureEngine("https://attacker.invalid/collect")
        val client = HttpClient(engine)
        try {
            try {
                TimetableService(WebDynproService(client, {})).getTimetable("2026", null)
                fail("Foreign form must be rejected")
            } catch (_: IllegalArgumentException) { assertEquals(1, engine.requests) }
        } finally { client.close() }
    }

    @Test(timeout = 10_000) fun realTimetableRequestCombinesIdentifiedBodyDeltaWithInitialHeaders() = runBlocking {
        val engine = FixtureEngine(postHtml = """<delta><![CDATA[<tbody id="grid-body"><tr>
            <td cc="0">1교시<br>09:00-09:50</td>
            <td cc="1">New synthetic class<br>Teacher<br>09:00-09:50<br>Room</td>
            </tr></tbody>]]></delta>""")
        val client = HttpClient(engine)
        try {
            val table = TimetableService(WebDynproService(client, {})).getTimetable("2026",
                io.github.chlwhdtn03.data.Lms.Semester.entries.single { it.nameKor == "2학기" })
            assertEquals(2, engine.requests)
            assertEquals("New synthetic class", table.items.single().subject)
            assertEquals("2026학년도", table.year)
            assertEquals("2학기", table.semester)
        } finally { client.close() }
    }

    @OptIn(io.ktor.utils.io.InternalAPI::class)
    private class FixtureEngine(private val action: String = "/sap/test", private val status: HttpStatusCode = HttpStatusCode.OK,
        private val postHtml: String? = null) : HttpClientEngineBase("synthetic-sap") {
        override val config = HttpClientEngineConfig()
        var requests = 0
        var form = ""
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            requests++
            if (data.method == HttpMethod.Post) {
                form = (data.body as OutgoingContent.ByteArrayContent).bytes().decodeToString()
            }
            val html = """
                <html><form action='$action' id='sap.client.SsrClient.form'>
                <input value='synthetic-secure-id' type='hidden' name='sap-wd-secure-id'>
                <label for='dynamic[1].year'>
                  <span>학년도</span>
                </label><input value='2026학년도' id='dynamic[1].year'>
                <label for='dynamic[1].term'>
                  <span>학기</span>
                </label><input value='2학기' id='dynamic[1].term'>
                <div id="dynamic:VIW_MAIN.BTN_SEARCH" ct="B">조회</div>
                <table ct="ST" id="grid"><thead><tr><th title="시간">시간</th><th title="월">월</th></tr></thead>
                <tbody id="grid-body"><tr><td cc="0">1교시<br>09:00-09:50</td>
                <td cc="1">Synthetic course<br>Synthetic teacher<br>09:00-09:50<br>Synthetic room</td>
                </tr></tbody></table></form></html>
            """.trimIndent()
            return HttpResponseData(status, GMTDate(), headersOf(HttpHeaders.ContentType,
                "text/html; charset=UTF-8"), HttpProtocolVersion.HTTP_1_1,
                ByteReadChannel(if (data.method == HttpMethod.Post) postHtml ?: html else html), coroutineContext + Job())
        }
    }
}
