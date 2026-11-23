package kr.ac.ssu.learningschedule.feature.notice.domain.repository

import kotlinx.coroutines.flow.Flow
import kr.ac.ssu.learningschedule.core.domain.model.Notice
import kr.ac.ssu.learningschedule.core.domain.model.NoticeCategory

/** Technical query/identity envelopes keep the seven confirmed business models unchanged. */
data class NoticeScope(val page: Int = 1, val category: String? = null, val keyword: String? = null) {
    init {
        require(page >= 1)
        require(category == null || category.isNotBlank())
        require(keyword == null || keyword.isNotBlank())
    }
    val source: String get() = "scatch.ssu.ac.kr"
}

// REST has no numeric/opaque ID. Preserve its exact link, without normalization or title matching.
data class NoticeKey(val origin: String, val department: String, val originalUrl: String)
data class IdentifiedNotice(val key: NoticeKey, val notice: Notice)
/** Server-reported pagination only; its scraper counts visible page links, not all school history. */
data class NoticePage(val currentPage: Int, val totalPages: Int) {
    val isSingleReportedPage: Boolean get() = currentPage == 1 && totalPages == 1
}
enum class NoticeStatus { LOADING, SUCCESS, EMPTY, NETWORK_ERROR, SERVICE_ERROR, INVALID_RESPONSE, STORAGE_ERROR }
enum class NoticeProblem { MALFORMED_JSON, ENVELOPE, PAGINATION, REQUIRED_FIELD, URL, DATE, UNVERIFIED_DEADLINE, CONFLICTING_DUPLICATE }
data class NoticeIssue(val row: Int?, val problem: NoticeProblem)
data class NoticeResult(
    val scope: NoticeScope,
    val status: NoticeStatus,
    val notices: List<IdentifiedNotice> = emptyList(),
    val page: NoticePage? = null,
    val issues: List<NoticeIssue> = emptyList(),
    val httpStatus: Int? = null,
    val retryAfter: String? = null
)
data class AvailableNoticeCategory(val slug: String, val category: NoticeCategory)
data class NoticeCategoriesResult(
    val status: NoticeStatus,
    val categories: List<AvailableNoticeCategory> = emptyList(),
    val httpStatus: Int? = null,
    val retryAfter: String? = null
)

interface NoticeRepository {
    /** Cold, request-local flow: concurrent/reversed responses cannot overwrite another scope. No cache. */
    fun fetch(scope: NoticeScope = NoticeScope()): Flow<NoticeResult>
    suspend fun fetchCategories(): NoticeCategoriesResult
    /** Independent of LMS authentication/semester. S02 may observe the same scope as S07. */
    fun observe(scope: NoticeScope = NoticeScope()): Flow<NoticeSnapshot>
    suspend fun refresh(scope: NoticeScope = NoticeScope())
}
