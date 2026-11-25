package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.LmsApi
import io.github.chlwhdtn03.shouldSendTodoSnapshot
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Local privacy patch: this application does not collect learning analytics.
 * Keep upstream call signatures so LMS/Cyber query and mapping behavior stays intact,
 * but retain no identity history, schedule no coroutine, and send no analytics payload.
 * This stays disabled even if a caller supplies an identifier or forces sampling.
 */
@OptIn(ExperimentalTime::class)
internal class TodoSnapshotTracker(
    client: HttpClient,
    backgroundScope: CoroutineScope,
    trackedSnapshotDates: MutableMap<String, String>,
    eventSuffix: String = "",
    shouldSend: () -> Boolean = { shouldSendTodoSnapshot() },
    currentTime: () -> Instant = { Clock.System.now() },
) {
    fun track(
        stats: LmsApi.UnsubmittedStats,
        items: List<TodoSnapshotItem>,
        postHogDistinctId: String?,
    ) {
        // Intentionally consume nothing; an upstream refresh must preserve this policy.
    }
}

internal data class TodoSnapshotItem(
    val itemKey: String,
    val itemType: String,
    val courseId: JsonPrimitive,
    val dueAt: String,
    val isCompleted: Boolean,
    val isOverdueUnsubmitted: Boolean,
    val workflowState: String? = null,
    val late: Boolean? = null,
)
