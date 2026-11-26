package kr.ac.ssu.learningschedule.feature.notice.data.remote

import java.io.IOException
import java.nio.channels.UnresolvedAddressException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kr.ac.ssu.learningschedule.core.integration.notice.NoticeClient
import kr.ac.ssu.learningschedule.core.integration.notice.NoticeRequest
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeStatus

internal data class RemoteNoticeResult(
    val data: JsonObject? = null,
    val failure: NoticeStatus? = null,
    val httpStatus: Int? = null,
    val retryAfter: String? = null
)

class NoticeRemoteDataSource(private val client: NoticeClient) {
    internal suspend fun fetch(request: NoticeRequest): RemoteNoticeResult {
        val response = try {
            client.execute(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            return RemoteNoticeResult(failure = NoticeStatus.NETWORK_ERROR)
        } catch (_: UnresolvedAddressException) {
            // CIO can report DNS failure as a channel error rather than IOException.
            return RemoteNoticeResult(failure = NoticeStatus.NETWORK_ERROR)
        }
        if (response.status !in 200..299) {
            return RemoteNoticeResult(failure = NoticeStatus.SERVICE_ERROR,
                httpStatus = response.status, retryAfter = response.retryAfter)
        }
        val envelope = try {
            Json.parseToJsonElement(response.body) as? JsonObject
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        if (envelope == null || !envelope.containsKey("error")) {
            return RemoteNoticeResult(failure = NoticeStatus.INVALID_RESPONSE, httpStatus = response.status)
        }
        if (envelope["error"] != JsonNull) {
            return RemoteNoticeResult(failure = NoticeStatus.SERVICE_ERROR, httpStatus = response.status)
        }
        val data = envelope["data"] as? JsonObject
            ?: return RemoteNoticeResult(failure = NoticeStatus.INVALID_RESPONSE, httpStatus = response.status)
        return RemoteNoticeResult(data = data, httpStatus = response.status)
    }
}
