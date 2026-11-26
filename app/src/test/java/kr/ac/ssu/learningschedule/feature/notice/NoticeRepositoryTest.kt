package kr.ac.ssu.learningschedule.feature.notice

import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.channels.UnresolvedAddressException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.integration.notice.*
import kr.ac.ssu.learningschedule.feature.notice.data.mapper.NoticeMapper
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class NoticeRepositoryTest {
    private fun row(
        title: String = "공지 11/30 마감", source: String = "학생팀", category: String = "학사",
        link: String = "https://scatch.ssu.ac.kr/notice?slug=123", date: String = "2026-11-19",
        deadline: String = "null"
    ): String = """{"title":"$title","department":"$source","category":"$category","link":"$link","date":"$date","deadlineAt":$deadline}"""

    private fun envelope(items: String = row(), page: Int = 1, total: Int = 10, empty: Boolean = items.isEmpty()): String =
        """{"data":{"items":[$items],"currentPage":$page,"totalPages":$total,"empty":$empty,"note":null},"error":null}"""

    private fun repository(client: NoticeClient): NoticeRepository = NoticeRepositoryImpl(NoticeRemoteDataSource(client))
    private suspend fun result(body: String, scope: NoticeScope = NoticeScope(), code: Int = 200): NoticeResult =
        repository { NoticeHttpResponse(code, body) }.fetch(scope).toList().last()

    @Test fun parsesVerifiedContractAndEmitsLoading() = runTest {
        val states = repository { NoticeHttpResponse(200, envelope()) }.fetch().toList()
        assertEquals(listOf(NoticeStatus.LOADING, NoticeStatus.SUCCESS), states.map { it.status })
        val value = states.last()
        assertEquals("2026-11-19", value.notices.single().notice.postedDate.toString())
        assertEquals("학생팀", value.notices.single().notice.source)
        assertEquals("https://scatch.ssu.ac.kr/notice?slug=123", value.notices.single().key.originalUrl)
        assertEquals(NoticePage(1, 10), value.page)
        assertFalse(value.page!!.isSingleReportedPage)
    }

    @Test fun successfulZeroIsEmpty() = runTest {
        assertEquals(NoticeStatus.EMPTY, result(envelope("")).status)
    }

    @Test fun networkAndTimeoutAreNotEmpty() = runTest {
        for (failure in listOf(IOException(), SocketTimeoutException())) {
            val value = repository { throw failure }.fetch().toList().last()
            assertEquals(NoticeStatus.NETWORK_ERROR, value.status)
            assertNull(value.page)
        }
    }

    @Test fun unresolvedDnsIsNetworkFailureForListSearchAndCategories() = runTest {
        val requests = mutableListOf<NoticeRequest>()
        val repo = repository { request ->
            requests.add(request)
            throw UnresolvedAddressException()
        }
        for (scope in listOf(NoticeScope(), NoticeScope(keyword = "합성 검색"))) {
            val states = repo.fetch(scope).toList()
            assertEquals(listOf(NoticeStatus.LOADING, NoticeStatus.NETWORK_ERROR), states.map { it.status })
            assertTrue(states.last().notices.isEmpty())
            assertNull(states.last().page)
        }
        assertEquals(NoticeStatus.NETWORK_ERROR, repo.fetchCategories().status)
        assertEquals(3, requests.size)
        assertTrue(requests[0] is NoticeRequest.ListPage)
        assertTrue(requests[1] is NoticeRequest.Search)
        assertEquals(NoticeRequest.Categories, requests[2])
    }

    @Test fun serviceFailuresKeepHttpAndRetryAfter() = runTest {
        for (code in listOf(301, 400, 401, 429, 500, 503, 504)) {
            val value = repository { NoticeHttpResponse(code, "not json", "60") }.fetch().toList().last()
            assertEquals(NoticeStatus.SERVICE_ERROR, value.status)
            assertEquals(code, value.httpStatus)
            assertEquals("60", value.retryAfter)
        }
    }

    @Test fun errorEnvelopeCannotBecomeEmpty() = runTest {
        assertEquals(NoticeStatus.SERVICE_ERROR, result("""{"data":{"items":[]},"error":{"code":"UNAVAILABLE"}}""").status)
    }

    @Test fun malformedOrIncompleteEnvelopeIsInvalid() = runTest {
        for (body in listOf("{", "null", "[]", "{}", """{"data":{},"error":null}""", envelope().replace("\"error\":null", "\"other\":null"))) {
            assertEquals(body, NoticeStatus.INVALID_RESPONSE, result(body).status)
        }
    }

    @Test fun missingRequiredFieldsPreservesValidRowsAndDiagnostics() = runTest {
        for (field in listOf("title", "department", "category", "link", "date")) {
            val invalid = row().replace("\"$field\":", "\"missing\":")
            val value = result(envelope(row() + "," + invalid))
            assertEquals(NoticeStatus.INVALID_RESPONSE, value.status)
            assertEquals(1, value.notices.size)
            assertEquals(1, value.issues.single().row)
        }
        assertEquals(NoticeStatus.INVALID_RESPONSE, result(envelope("null")).status)
        assertEquals(NoticeStatus.INVALID_RESPONSE, result(envelope(row(category = ""))).status)
    }

    @Test fun differentSourcesAndLinksAreNeverMergedByTitle() = runTest {
        val value = result(envelope(row() + "," + row(source = "다른팀") + "," + row(link = "https://scatch.ssu.ac.kr/notice?slug=456")))
        assertEquals(3, value.notices.size)
        assertEquals(3, value.notices.map { it.key }.toSet().size)
    }

    @Test fun sameLinkPreservesAllCategoriesWithoutDuplicateRows() = runTest {
        val value = result(envelope(row() + "," + row(category = "봉사") + "," + row()))
        assertEquals(NoticeStatus.SUCCESS, value.status)
        assertEquals(setOf("학사", "봉사"), value.notices.single().notice.categories.map { it.name }.toSet())
    }

    @Test fun conflictingDuplicateIsNotSilentSuccess() = runTest {
        val value = result(envelope(row() + "," + row(title = "변경")))
        assertEquals(NoticeStatus.INVALID_RESPONSE, value.status)
        assertEquals(NoticeProblem.CONFLICTING_DUPLICATE, value.issues.single().problem)
    }

    @Test fun deadlineNeverComesFromDateOrTitle() = runTest {
        assertNull(result(envelope()).notices.single().notice.dueAt)
        assertEquals(NoticeStatus.INVALID_RESPONSE, result(envelope(row(deadline = "\"2026-11-30T12:00:00Z\""))).status)
        assertEquals(NoticeStatus.INVALID_RESPONSE, result(envelope(row(date = "2026-02-30"))).status)
    }

    @Test fun unsafeUrlsAreRejectedWithoutRepair() = runTest {
        val mapper = NoticeMapper()
        for (url in listOf("javascript:alert(1)", "file:///etc/passwd", "intent://notice", "/notice/123",
            "https://evil.example/", "https://scatch.ssu.ac.kr.evil.example/", "https://user:pass@scatch.ssu.ac.kr/",
            "https://scatch.ssu.ac.kr:444/", " https://scatch.ssu.ac.kr/", "https://scatch.ssu.ac.kr/%zz")) {
            assertFalse(url, mapper.isSafeOriginalUrl(url))
            assertEquals(url, NoticeStatus.INVALID_RESPONSE, result(envelope(row(link = url))).status)
        }
        for (url in listOf("https://scatch.ssu.ac.kr/notice?slug=123", "http://scatch.ssu.ac.kr/notice")) assertTrue(mapper.isSafeOriginalUrl(url))
    }

    @Test fun pageAndCategoryScopeSurviveAndMismatchIsInvalid() = runTest {
        val scope = NoticeScope(2, "학사")
        val value = result(envelope(page = 2), scope)
        assertEquals(scope, value.scope)
        assertEquals(NoticePage(2, 10), value.page)
        for (body in listOf(envelope(page = 1), envelope(page = 2, total = 1), envelope(page = 2, total = 0), envelope(page = 2, empty = true))) {
            assertEquals(NoticeStatus.INVALID_RESPONSE, result(body, scope).status)
        }
    }

    @Test fun reversedConcurrentRequestsRemainRequestLocal() = runTest {
        val firstGate = CompletableDeferred<Unit>()
        val repo = repository { request ->
            val page = (request as NoticeRequest.ListPage).page
            if (page == 1) firstGate.await()
            NoticeHttpResponse(200, envelope(page = page))
        }
        val first = async { repo.fetch(NoticeScope(1)).toList().last() }
        val second = async { repo.fetch(NoticeScope(2)).toList().last() }
        assertEquals(2, second.await().page!!.currentPage)
        firstGate.complete(Unit)
        assertEquals(1, first.await().page!!.currentPage)
    }

    @Test fun cancellationPropagates() = runTest {
        try {
            repository { throw CancellationException("cancel") }.fetch().toList()
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { /* Structured concurrency retained. */ }
    }

    @Test fun categoryContractAndFailures() = runTest {
        val repo = repository { request ->
            assertEquals(NoticeRequest.Categories, request)
            NoticeHttpResponse(200, """{"data":{"categories":[{"slug":"학사","label":"학사"}]},"error":null}""")
        }
        assertEquals("학사", repo.fetchCategories().categories.single().slug)
        assertEquals(NoticeStatus.INVALID_RESPONSE, repository { NoticeHttpResponse(200, """{"data":{"categories":[{}]},"error":null}""") }.fetchCategories().status)
        assertEquals(NoticeStatus.SERVICE_ERROR, repository { NoticeHttpResponse(503, "") }.fetchCategories().status)
    }

    @Test fun searchScopeDispatchesSearchRequestAndHandlesEmptyResult() = runTest {
        val captured = mutableListOf<NoticeRequest>()
        val repo = repository { request ->
            captured.add(request)
            when (request) {
                is NoticeRequest.Search -> if (request.keyword == "없음") {
                    NoticeHttpResponse(200, envelope("", page = request.page, total = 1, empty = true))
                } else {
                    NoticeHttpResponse(200, envelope(row(title = "장학 공지"), page = request.page, total = 3))
                }
                else -> error("Expected Search request, got $request")
            }
        }
        val matched = repo.fetch(NoticeScope(page = 2, category = "학사", keyword = "장학")).toList().last()
        assertEquals(NoticeStatus.SUCCESS, matched.status)
        assertEquals(NoticePage(2, 3), matched.page)
        assertEquals(NoticeRequest.Search("장학", 2, "학사"), captured.first())

        val empty = repo.fetch(NoticeScope(page = 1, keyword = "없음")).toList().last()
        assertEquals(NoticeStatus.EMPTY, empty.status)
        assertTrue(empty.notices.isEmpty())
        assertEquals(NoticePage(1, 1), empty.page)
    }
}
