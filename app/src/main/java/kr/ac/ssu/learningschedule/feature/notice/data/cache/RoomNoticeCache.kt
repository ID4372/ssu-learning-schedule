package kr.ac.ssu.learningschedule.feature.notice.data.cache

import androidx.room.withTransaction
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.map
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.Notice
import kr.ac.ssu.learningschedule.core.domain.model.NoticeCategory
import kr.ac.ssu.learningschedule.feature.notice.data.mapper.NoticeMapper
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class RoomNoticeCache(private val database: AppDatabase) : NoticeCache {
    private val dao = database.noticeDao()
    override fun observe(scope: NoticeScope) = dao.observe(scope.cacheKey).map { it?.snapshot(scope) }
    override suspend fun read(scope: NoticeScope) = dao.read(scope.cacheKey)?.snapshot(scope)

    override suspend fun replace(result: NoticeResult, attemptedAt: Instant, succeededAt: Instant) {
        require(result.status in setOf(NoticeStatus.SUCCESS, NoticeStatus.EMPTY))
        require(result.issues.isEmpty())
        val page = requireNotNull(result.page)
        require(page.currentPage == result.scope.page && page.totalPages >= result.scope.page)
        require((result.status == NoticeStatus.EMPTY) == result.notices.isEmpty())
        require(result.notices.map { it.key }.distinct().size == result.notices.size)
        result.notices.forEach { (key, notice) ->
            require(key.origin == result.scope.source && key.department == notice.source &&
                key.originalUrl == notice.originalUrl && NoticeMapper().isSafeOriginalUrl(key.originalUrl))
        }
        val scope = result.scope
        database.withTransaction {
            dao.putScope(NoticeScopeEntity(scope.cacheKey, scope.source, scope.category, scope.page,
                page.currentPage, page.totalPages, result.notices.size,
                succeededAt.toEpochMilli(), attemptedAt.toEpochMilli(), result.status.name))
            dao.deleteEntries(scope.cacheKey)
            dao.putNotices(result.notices.map { (key, n) -> NoticeEntity(key.cacheKey, key.origin,
                key.department, key.originalUrl, n.title, n.postedDate.toString(), n.dueAt?.toString()) })
            dao.putCategories(result.notices.flatMap { it.notice.categories }.distinct().map { NoticeCategoryEntity(it.name) })
            dao.putEntries(result.notices.mapIndexed { i, n -> NoticeEntryEntity(scope.cacheKey, n.key.cacheKey, i) })
            dao.putCategoryRefs(result.notices.flatMap { n -> n.notice.categories.map {
                NoticeCategoryCrossRef(scope.cacheKey, n.key.cacheKey, it.name) } })
            dao.pruneNotices()
            dao.pruneCategories()
        }
    }

    override suspend fun recordFailure(scope: NoticeScope, status: NoticeStatus, attemptedAt: Instant) {
        require(status in setOf(NoticeStatus.NETWORK_ERROR, NoticeStatus.SERVICE_ERROR,
            NoticeStatus.INVALID_RESPONSE, NoticeStatus.STORAGE_ERROR))
        database.withTransaction {
            val old = dao.read(scope.cacheKey)?.metadata
            dao.putScope(old?.copy(attemptedAt = attemptedAt.toEpochMilli(), result = status.name)
                ?: NoticeScopeEntity(scope.cacheKey, scope.source, scope.category, scope.page,
                    null, null, null, null, attemptedAt.toEpochMilli(), status.name))
        }
    }

    private fun StoredNoticeScope.snapshot(scope: NoticeScope) = NoticeSnapshot(scope,
        entries.sortedBy { it.entry.ordinal }.map { row ->
            val stored = row.notices.single()
            val n = stored.notice
            IdentifiedNotice(NoticeKey(n.origin, n.department, n.originalUrl), Notice(n.title,
                LocalDate.parse(n.postedDate), n.dueAt?.let(Instant::parse), n.department,
                n.originalUrl, stored.categories.map { NoticeCategory(it.name) }.toSet()))
        }, metadata.currentPage?.let { NoticePage(it, requireNotNull(metadata.totalPages)) },
        metadata.succeededAt?.let(Instant::ofEpochMilli), Instant.ofEpochMilli(metadata.attemptedAt),
        NoticeStatus.valueOf(metadata.result))
}
