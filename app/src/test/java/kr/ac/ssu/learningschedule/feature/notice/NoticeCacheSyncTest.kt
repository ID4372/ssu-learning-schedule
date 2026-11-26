package kr.ac.ssu.learningschedule.feature.notice

import java.io.IOException
import java.nio.channels.UnresolvedAddressException
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.core.integration.notice.*
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoticeCacheSyncTest {
    private class MemoryCache : NoticeCache {
        val values = MutableStateFlow<Map<NoticeScope, NoticeSnapshot>>(emptyMap())
        var fail = false
        var entered: CompletableDeferred<Unit>? = null
        var release: CompletableDeferred<Unit>? = null
        override fun observe(scope: NoticeScope) = values.map { it[scope] }
        override suspend fun read(scope: NoticeScope) = values.value[scope]
        override suspend fun replace(result: NoticeResult, attemptedAt: Instant, succeededAt: Instant) {
            entered?.complete(Unit); release?.await()
            check(!fail)
            values.value = values.value + (result.scope to NoticeSnapshot(result.scope, result.notices,
                result.page, succeededAt, attemptedAt, result.status))
        }
        override suspend fun recordFailure(scope: NoticeScope, status: NoticeStatus, attemptedAt: Instant) {
            check(!fail)
            values.value = values.value + (scope to (values.value[scope] ?: NoticeSnapshot(scope))
                .copy(status = status, attemptedAt = attemptedAt))
        }
    }
    private fun body(title: String = "합성 공지", page: Int = 1, rows: Boolean = true) =
        """{"data":{"items":[${if (rows) """{"title":"$title","department":"학생팀","category":"학사","link":"https://scatch.ssu.ac.kr/notice/1","date":"2026-11-19"}""" else ""}],"currentPage":$page,"totalPages":10,"empty":${!rows}},"error":null}"""
    private fun repository(cache: MemoryCache, client: NoticeClient) =
        NoticeRepositoryImpl(NoticeRemoteDataSource(client), cache = cache, now = { Instant.ofEpochMilli(1000) })

    @Test fun reversedSameScopeResponsesCannotReplaceNewerSuccess() = runTest {
        val cache = MemoryCache()
        val a = CompletableDeferred<NoticeHttpResponse>(); val b = CompletableDeferred<NoticeHttpResponse>()
        var calls = 0
        val repo = repository(cache) { if (++calls == 1) a.await() else b.await() }
        val first = launch { repo.refresh() }; runCurrent()
        val second = launch { repo.refresh() }; runCurrent()
        b.complete(NoticeHttpResponse(200, body("새 공지"))); second.join()
        a.complete(NoticeHttpResponse(200, body("오래된 공지"))); first.join()
        assertEquals("새 공지", cache.read(NoticeScope())!!.notices.single().notice.title)
    }

    @Test fun failureAndIncompletePreserveLastSuccessWhileEmptyReplacesOnlyScope() = runTest {
        val cache = MemoryCache()
        var response = body()
        var network = false
        val repo = repository(cache) { if (network) throw IOException() else NoticeHttpResponse(200, response) }
        val a = NoticeScope(); val b = NoticeScope(category = "학사")
        repo.refresh(a); repo.refresh(b)
        val old = cache.read(a)!!
        network = true; repo.refresh(a)
        assertEquals(NoticeStatus.NETWORK_ERROR, cache.read(a)!!.status)
        assertEquals(old.notices, cache.read(a)!!.notices)
        assertEquals(old.succeededAt, cache.read(a)!!.succeededAt)
        network = false; response = body().replace("https://scatch.ssu.ac.kr/notice/1", "")
        repo.refresh(a)
        assertEquals(NoticeStatus.INVALID_RESPONSE, cache.read(a)!!.status)
        assertEquals(old.notices, cache.read(a)!!.notices)
        response = body(rows = false); repo.refresh(a)
        assertEquals(NoticeStatus.EMPTY, cache.read(a)!!.status)
        assertTrue(cache.read(a)!!.notices.isEmpty())
        assertEquals(old.notices, cache.read(b)!!.notices)
    }

    @Test fun dnsFailureRetainsCachedNoticesAndLastSuccess() = runTest {
        val cache = MemoryCache()
        var offline = false
        val repo = repository(cache) {
            if (offline) throw UnresolvedAddressException()
            NoticeHttpResponse(200, body())
        }
        repo.refresh()
        val previous = cache.read(NoticeScope())!!
        offline = true
        repo.refresh()
        val failed = cache.read(NoticeScope())!!
        assertEquals(NoticeStatus.NETWORK_ERROR, failed.status)
        assertEquals(previous.notices, failed.notices)
        assertEquals(previous.succeededAt, failed.succeededAt)
    }

    @Test fun storageFailureNeverPublishesNetworkSuccessAndRetainsPreviousSnapshot() = runTest {
        val cache = MemoryCache()
        val repo = repository(cache) { NoticeHttpResponse(200, body()) }
        repo.refresh()
        val old = cache.read(NoticeScope())!!
        cache.fail = true
        repo.refresh()
        val state = repo.observe().first()
        assertEquals(NoticeStatus.STORAGE_ERROR, state.status)
        assertEquals(old.notices, state.notices)
        assertEquals(old.succeededAt, state.succeededAt)
        assertFalse(state.isRefreshing)
    }

    @Test fun differentPagesAndCategoriesMayFinishInParallelWithoutChangingObservedScope() = runTest {
        val cache = MemoryCache()
        val delayed = CompletableDeferred<Unit>()
        val repo = repository(cache) { request ->
            val q = request as NoticeRequest.ListPage
            if (q.page == 1 && q.category == null) delayed.await()
            NoticeHttpResponse(200, body("${q.page}:${q.category}", q.page))
        }
        val a = launch { repo.refresh() }; runCurrent()
        val next = NoticeScope(page = 2)
        repo.refresh(next); repo.refresh(NoticeScope(category = "학사"))
        val before = repo.observe(next).first()
        delayed.complete(Unit); a.join()
        assertEquals(before, repo.observe(next).first())
        assertEquals(3, cache.values.value.size)
    }

    @Test fun beginningRequestDuringStorageLinearizesAfterTheExistingTransaction() = runTest {
        val cache = MemoryCache()
        cache.entered = CompletableDeferred(); cache.release = CompletableDeferred()
        var calls = 0
        val repo = repository(cache) { NoticeHttpResponse(200, body("${++calls}")) }
        val a = launch { repo.refresh() }
        cache.entered!!.await()
        val b = launch { repo.refresh() }; runCurrent()
        assertEquals(1, calls) // request registration waits for the transaction barrier
        cache.release!!.complete(Unit)
        joinAll(a, b)
        assertEquals("2", repo.observe().first().notices.single().notice.title)
    }

    @Test fun cancellationOnLeavingScreenDoesNotRecordEmptyOrSuccess() = runTest {
        val cache = MemoryCache()
        val repo = repository(cache) { awaitCancellation() }
        val job = launch { repo.refresh() }; runCurrent()
        assertTrue(repo.observe().first().isRefreshing)
        job.cancelAndJoin()
        val after = repo.observe().first()
        assertNull(after.succeededAt); assertNull(after.status); assertFalse(after.isRefreshing)
        assertTrue(cache.values.value.isEmpty())
    }

    @Test fun scopeAndIdentityEncodingHasNoDelimiterOrAllCategoryCollision() {
        assertNotEquals(NoticeScope().cacheKey, NoticeScope(category = "all").cacheKey)
        assertNotEquals(NoticeScope(page = 1).cacheKey, NoticeScope(page = 2).cacheKey)
        assertNotEquals(NoticeScope(page = 1).cacheKey, NoticeScope(page = 1, keyword = "장학").cacheKey)
        assertNotEquals(NoticeScope(category = "학사", keyword = "장학").cacheKey,
            NoticeScope(category = "장학", keyword = "학사").cacheKey)
        assertNotEquals(NoticeKey("ab", "c", "d").cacheKey, NoticeKey("a", "bc", "d").cacheKey)
        assertNotEquals(NoticeKey("scatch.ssu.ac.kr", "A", "url").cacheKey,
            NoticeKey("scatch.ssu.ac.kr", "B", "url").cacheKey)
    }
}
