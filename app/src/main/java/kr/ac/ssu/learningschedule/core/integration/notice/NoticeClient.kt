package kr.ac.ssu.learningschedule.core.integration.notice

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import java.io.Closeable
import java.net.URLEncoder

/** Only verified public operations are expressible. No arbitrary URL, headers or credentials. */
sealed interface NoticeRequest {
    data class ListPage(val page: Int = 1, val category: String? = null) : NoticeRequest {
        init {
            require(page >= 1)
            require(category == null || category.isNotBlank())
        }
    }
    data class Search(val keyword: String, val page: Int = 1, val category: String? = null) : NoticeRequest {
        init {
            require(keyword.isNotBlank())
            require(page >= 1)
            require(category == null || category.isNotBlank())
        }
    }
    data object Categories : NoticeRequest
}

data class NoticeHttpResponse(val status: Int, val body: String, val retryAfter: String? = null)

fun interface NoticeClient {
    suspend fun execute(request: NoticeRequest): NoticeHttpResponse
}

/** A dedicated CIO instance never installs LMS auth, cookies, logging or automatic retries. */
class PublicNoticeClient internal constructor(engine: HttpClientEngine) : NoticeClient, Closeable {
    constructor() : this(CIO.create())

    private val client = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 8_000
            socketTimeoutMillis = 25_000
            requestTimeoutMillis = 30_000
        }
    }

    override suspend fun execute(request: NoticeRequest): NoticeHttpResponse {
        val response = client.get(urlFor(request)) {
            header("Accept", "application/json")
            header("User-Agent", "ssu-learning-schedule/0.1")
        }
        return NoticeHttpResponse(response.status.value, response.bodyAsText(), response.headers["Retry-After"])
    }

    override fun close() {
        client.close()
    }

    internal fun urlFor(request: NoticeRequest): String {
        val base = "https://ssumcp.duckdns.org/api/notices"
        return when (request) {
            NoticeRequest.Categories -> "$base/categories"
            is NoticeRequest.ListPage -> {
                val category = request.category
                val suffix = if (category == null) {
                    ""
                } else {
                    "&category=" + URLEncoder.encode(category, "UTF-8")
                }
                "$base?page=${request.page}$suffix"
            }
            is NoticeRequest.Search -> {
                val keyword = URLEncoder.encode(request.keyword, "UTF-8")
                val category = request.category
                val suffix = if (category == null) {
                    ""
                } else {
                    "&category=" + URLEncoder.encode(category, "UTF-8")
                }
                "$base/search?keyword=$keyword&page=${request.page}$suffix"
            }
        }
    }
}
