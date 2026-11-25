package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.LmsApi
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** No real server is contacted: the engine counts every attempted request. */
@OptIn(ExperimentalTime::class)
class TodoSnapshotPrivacyTest {
    @Test fun explicitIdentifierAndForcedSamplingCannotSendLearningData() = runBlocking {
        val engine = RecordingEngine()
        val client = HttpClient(engine) { install(ContentNegotiation) { json() } }
        val job = SupervisorJob()
        val scope = CoroutineScope(coroutineContext + job)
        val history = mutableMapOf<String, String>()
        try {
            val tracker = TodoSnapshotTracker(client, scope, history,
                shouldSend = { true }, currentTime = { Instant.parse("2026-11-25T00:00:00Z") })
            tracker.track(LmsApi.UnsubmittedStats(1, 1), listOf(TodoSnapshotItem(
                "synthetic:7", "assignment", JsonPrimitive(10), "2026-11-30T00:00:00Z", false, true
            )), "synthetic-analytics-id")
            yield()
            assertEquals("Learning data must never reach an analytics request", 0, engine.requests)
            assertTrue("No analytics identity history should be retained", history.isEmpty())
            assertTrue("No analytics work should be scheduled", job.children.none())
        } finally {
            scope.cancel()
            client.close()
        }
    }

    @Test fun trackerDoesNotReadSamplingClockOrChangeExistingHistory() {
        val engine = RecordingEngine()
        val client = HttpClient(engine)
        val scope = CoroutineScope(SupervisorJob())
        val history = mutableMapOf("synthetic-existing" to "2026-11-24")
        try {
            val tracker = TodoSnapshotTracker(client, scope, history, eventSuffix = "_cyber",
                shouldSend = { error("Sampling must not run") },
                currentTime = { error("Clock must not be read") })
            for (identity in listOf(null, "", "synthetic-analytics-id")) {
                tracker.track(LmsApi.UnsubmittedStats(0, 0), emptyList(), identity)
            }
            assertEquals(mapOf("synthetic-existing" to "2026-11-24"), history)
            assertEquals(0, engine.requests)
        } finally {
            scope.cancel()
            client.close()
        }
    }

    @OptIn(io.ktor.utils.io.InternalAPI::class)
    private class RecordingEngine : HttpClientEngineBase("analytics-denial-test") {
        override val config = HttpClientEngineConfig()
        var requests = 0
        override suspend fun execute(data: HttpRequestData): HttpResponseData {
            requests += 1
            error("An analytics request was attempted; no external server was contacted")
        }
    }
}
