package kr.ac.ssu.learningschedule.feature.notice.domain.repository

import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** Shared S07/S02 read contract; only a committed snapshot supplies notices/success time. */
data class NoticeSnapshot(val scope: NoticeScope, val notices: List<IdentifiedNotice> = emptyList(),
    val page: NoticePage? = null, val succeededAt: Instant? = null, val attemptedAt: Instant? = null,
    val status: NoticeStatus? = null, val isRefreshing: Boolean = false)

/** Storage port, also allows deterministic fault/race testing without Android. */
interface NoticeCache {
    fun observe(scope: NoticeScope): Flow<NoticeSnapshot?>
    suspend fun read(scope: NoticeScope): NoticeSnapshot?
    suspend fun replace(result: NoticeResult, attemptedAt: Instant, succeededAt: Instant)
    suspend fun recordFailure(scope: NoticeScope, status: NoticeStatus, attemptedAt: Instant)
}

internal fun encodeNoticeKey(vararg fields: String): String = fields.joinToString("") { "${it.length}:$it" }
internal val NoticeScope.cacheKey: String get() = if (keyword == null) {
    encodeNoticeKey("public-notice-v1", source, if (category == null) "all" else "category", category.orEmpty(), page.toString())
} else {
    encodeNoticeKey("public-notice-v1", source, if (category == null) "all" else "category", category.orEmpty(), page.toString(), "keyword", keyword)
}
internal val NoticeKey.cacheKey: String get() = encodeNoticeKey(origin, department, originalUrl)
