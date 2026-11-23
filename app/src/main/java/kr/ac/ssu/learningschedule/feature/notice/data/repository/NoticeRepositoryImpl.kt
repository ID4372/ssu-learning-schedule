package kr.ac.ssu.learningschedule.feature.notice.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import kr.ac.ssu.learningschedule.core.integration.notice.NoticeRequest
import kr.ac.ssu.learningschedule.feature.notice.data.mapper.NoticeMapper
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class NoticeRepositoryImpl(
    private val remote: NoticeRemoteDataSource,
    private val mapper: NoticeMapper = NoticeMapper(),
    private val cache: NoticeCache? = null,
    private val now: () -> Instant = Instant::now
) : NoticeRepository {
    // Begin and commit use the same barrier: a new request linearizes before or after a
    // transaction, never in its middle. Remote I/O runs outside it; distinct scopes stay independent.
    private val writes = Mutex()
    private val generations = mutableMapOf<NoticeScope, Long>()
    private data class Activity(val loading: Boolean = false, val failure: NoticeStatus? = null)
    private val activity = MutableStateFlow<Map<NoticeScope, Activity>>(emptyMap())

    override fun observe(scope: NoticeScope): Flow<NoticeSnapshot> = flow {
        val storage = requireNotNull(cache) { "Notice cache must be configured for observation" }
        var previous = NoticeSnapshot(scope)
        combine(storage.observe(scope).map { Unit }.catch { emit(Unit) }, activity) { _, _ -> Unit }.collect {
            // Read the current committed state under the write barrier, not a delayed Room emission.
            val value = writes.withLock {
                try {
                    val saved = storage.read(scope) ?: NoticeSnapshot(scope)
                    val pending = activity.value[scope]
                    saved.copy(status = pending?.failure ?: saved.status, isRefreshing = pending?.loading == true)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    previous.copy(status = NoticeStatus.STORAGE_ERROR, isRefreshing = false)
                }
            }
            previous = value
            emit(value)
        }
    }

    override suspend fun refresh(scope: NoticeScope) {
        val storage = requireNotNull(cache) { "Notice cache must be configured for refresh" }
        val started = now()
        val generation = writes.withLock {
            val next = (generations[scope] ?: 0) + 1
            generations[scope] = next
            activity.value = activity.value + (scope to Activity(loading = true))
            next
        }
        try {
            val result = fetch(scope).last()
            writes.withLock {
                if (generations[scope] != generation) return@withLock
                try {
                    if (result.scope != scope) {
                        storage.recordFailure(scope, NoticeStatus.INVALID_RESPONSE, started)
                    } else if (result.status == NoticeStatus.SUCCESS || result.status == NoticeStatus.EMPTY) {
                        storage.replace(result, started, now())
                    } else {
                        // INVALID_RESPONSE may contain valid rows. They are not a complete snapshot.
                        storage.recordFailure(scope, result.status, started)
                    }
                    activity.value = activity.value + (scope to Activity())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // The original transaction rolled back. Persist the failed attempt if the
                    // metadata table is still writable; a broken DB may reject this as well.
                    try {
                        storage.recordFailure(scope, NoticeStatus.STORAGE_ERROR, started)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) { /* keep the safe in-memory failure below */ }
                    activity.value = activity.value + (scope to Activity(failure = NoticeStatus.STORAGE_ERROR))
                }
            }
        } finally {
            withContext(NonCancellable) {
                writes.withLock {
                    if (generations[scope] == generation) {
                        val old = activity.value[scope] ?: Activity()
                        activity.value = activity.value + (scope to old.copy(loading = false))
                    }
                }
            }
        }
    }

    override fun fetch(scope: NoticeScope): Flow<NoticeResult> = flow {
        emit(NoticeResult(scope, NoticeStatus.LOADING))
        val request = if (scope.keyword == null) {
            NoticeRequest.ListPage(scope.page, scope.category)
        } else {
            NoticeRequest.Search(scope.keyword, scope.page, scope.category)
        }
        val response = remote.fetch(request)
        val data = response.data
        val result = if (data == null) {
            NoticeResult(scope, requireNotNull(response.failure))
        } else {
            mapper.map(data, scope)
        }
        emit(result.copy(httpStatus = response.httpStatus, retryAfter = response.retryAfter))
    }

    override suspend fun fetchCategories(): NoticeCategoriesResult {
        val response = remote.fetch(NoticeRequest.Categories)
        val data = response.data
        val result = if (data == null) {
            NoticeCategoriesResult(requireNotNull(response.failure))
        } else {
            mapper.mapCategories(data)
        }
        return result.copy(httpStatus = response.httpStatus, retryAfter = response.retryAfter)
    }
}
