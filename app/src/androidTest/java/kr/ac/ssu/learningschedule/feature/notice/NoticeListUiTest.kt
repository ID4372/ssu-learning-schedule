package kr.ac.ssu.learningschedule.feature.notice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import kotlinx.coroutines.*
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.database.AppDatabase
import kr.ac.ssu.learningschedule.core.integration.notice.*
import kr.ac.ssu.learningschedule.feature.notice.data.cache.RoomNoticeCache
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NoticeListUiTest {
    @get:Rule val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext,
        AppDatabase::class.java
    ).build()
    private val cache = RoomNoticeCache(db)
    private var networkFailure = false
    private var page2Failure = false
    private var categoriesFailure = false
    private var invalid = false
    private var empty = false
    private var pending: CompletableDeferred<Unit>? = null
    private val title = "합성 학교 공지의 아주 긴 제목입니다. 작은 화면과 큰 글씨에서도 두 줄 말줄임으로 깔끔하게 표시되며 전체 카드 터치로 원문으로 이동합니다."
    private val page2Title = "2페이지 이전 학교 공지 안내"
    private val searchTitle = "장학 검색 결과 공지 안내"
    private val repo = NoticeRepositoryImpl(NoticeRemoteDataSource(NoticeClient { request ->
        if (request == NoticeRequest.Categories) {
            return@NoticeClient NoticeHttpResponse(
                if (categoriesFailure) 503 else 200,
                """{"data":{"categories":[{"slug":"academic-slug","label":"학사 표시명과 아주 긴 분야 이름"},{"slug":"scholarship-slug","label":"장학"}]},"error":null}"""
            )
        }
        pending?.await()
        if (networkFailure) throw IOException()
        if (invalid) return@NoticeClient NoticeHttpResponse(200, "{}")
        when (request) {
            is NoticeRequest.ListPage -> {
                if (request.page == 2) {
                    if (page2Failure) throw IOException()
                    val row2 = """{"title":"$page2Title","date":"2026-11-18","department":"교무팀","link":"https://scatch.ssu.ac.kr/notice/2","category":"학사"}"""
                    NoticeHttpResponse(200, """{"data":{"items":[$row2],"currentPage":2,"totalPages":2,"empty":false},"error":null}""")
                } else {
                    val row = """{"title":"$title","date":"2026-11-19","department":"학생팀","link":"https://scatch.ssu.ac.kr/notice/1","category":"학사"}"""
                    val second = row.replace("\"category\":\"학사\"", "\"category\":\"장학\"")
                    NoticeHttpResponse(
                        200,
                        """{"data":{"items":[${if (empty) "" else "$row,$second"}],"currentPage":1,"totalPages":2,"empty":$empty},"error":null}"""
                    )
                }
            }
            is NoticeRequest.Search -> {
                if (request.keyword == "없음") {
                    NoticeHttpResponse(200, """{"data":{"items":[],"currentPage":1,"totalPages":1,"empty":true},"error":null}""")
                } else {
                    val row = """{"title":"$searchTitle","date":"2026-11-20","department":"학생팀","link":"https://scatch.ssu.ac.kr/notice/search-1","category":"장학"}"""
                    NoticeHttpResponse(200, """{"data":{"items":[$row],"currentPage":1,"totalPages":1,"empty":false},"error":null}""")
                }
            }
            NoticeRequest.Categories -> error("handled above")
        }
    }), cache = cache)
    private lateinit var model: NoticeListViewModel
    private val state: NoticeSnapshot get() = model.uiState.value.snapshot

    @After fun close() {
        if (::model.isInitialized) model.viewModelScope.cancel()
        db.close()
    }

    private fun launch(dark: Boolean = false, compact: Boolean = false, width: Int = 320) {
        compose.setContent {
            model = remember(repo) { NoticeListViewModel(repo) }
            SsuScheduleTheme(darkTheme = dark) {
                Box(if (compact) Modifier.size(width.dp, 540.dp) else Modifier) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, if (compact) 1.5f else 1f)) {
                        Surface { LiveNoticeListScreen(model) }
                    }
                }
            }
        }
    }

    private fun refresh() = scrollToText("새로고침").performClick()

    @Test fun actualRoomListShowsLoadingThenPreservesCachedRowsAndSuccessOnFailure() {
        runBlocking { repo.refresh() }
        launch()
        awaitState { it.notices.isNotEmpty() }
        val succeeded = state.succeededAt
        scrollToText(title).assertIsDisplayed()
        compose.onNodeWithText("학사 · 장학").assertExists()
        compose.onNodeWithText("게시 2026-11-19 · SCATCH · 학생팀").assertExists()
        pending = CompletableDeferred()
        refresh()
        compose.waitUntil(10_000) { state.isRefreshing }
        compose.onNodeWithTag("notice_refresh_button").assertIsNotEnabled()
        compose.runOnIdle { networkFailure = true; pending!!.complete(Unit) }
        compose.waitUntil(10_000) { state.status == NoticeStatus.NETWORK_ERROR && !state.isRefreshing }
        scrollToText("공지 조회에 실패했습니다.", substring = true).assertIsDisplayed()
        assertEquals(succeeded, state.succeededAt)
        scrollToText(title).assertIsDisplayed()
        networkFailure = false; pending = null; empty = true
        refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.EMPTY }
        scrollToText("이 조회 범위에 공지가 없습니다. (정상 0건)").assertIsDisplayed()
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    @Test fun noCacheFailureAndIncompleteAreDistinctFromNormalZeroAndRetryWorks() {
        networkFailure = true
        launch(); refresh()
        awaitState { it.status == NoticeStatus.NETWORK_ERROR }
        scrollToText("저장된 성공 기록이 없습니다.", substring = true).assertIsDisplayed()
        assertNull(state.succeededAt)
        networkFailure = false; invalid = true; refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.INVALID_RESPONSE }
        scrollToText("불완전한 공지 응답입니다.", substring = true).assertIsDisplayed()
        assertNull(state.succeededAt)
        invalid = false; refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.SUCCESS }
        assertNotNull(state.succeededAt)
        scrollToText(title).assertIsDisplayed()
    }

    @Test fun compactDarkScreenKeepsLongTitleMultipleCategoriesAndOriginalLink() {
        runBlocking { repo.refresh() }
        launch(dark = true, compact = true)
        awaitState { it.notices.isNotEmpty() }
        scrollToText(title).assertIsDisplayed().assertHasClickAction()
        scrollToText("게시 2026-11-19 · SCATCH · 학생팀").assertIsDisplayed()
        // V3.1 renders a read-only sorting label rather than a selectable option.
        scrollToText("게시일 최신순").assertIsDisplayed()
        scrollToText("지원 출처 · SCATCH (scatch.ssu.ac.kr)").assertIsDisplayed()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "s07-v31-dark-compact.png")
        output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun categoryDropdownSelectionAndChipFilterWork() {
        launch()
        compose.waitUntil(10_000) { !model.uiState.value.categoriesLoading }
        compose.onNodeWithTag("notice_category_dropdown").performScrollTo().performClick()
        compose.onAllNodesWithText("전체 분야").onLast().assertIsSelected()
        compose.onAllNodesWithText("학사 표시명과 아주 긴 분야 이름").onLast().performClick()
        compose.waitUntil(10_000) { state.scope.category == "academic-slug" }
        compose.onNodeWithTag("notice_category_dropdown").performScrollTo().performClick()
        compose.onAllNodesWithText("학사 표시명과 아주 긴 분야 이름").onLast().assertIsSelected()
        compose.onAllNodesWithText("전체 분야").onLast().performClick()
        compose.waitUntil(10_000) { state.scope.category == null }
    }

    @Test fun searchAndLoadMoreFailureRetryWork() {
        launch()
        awaitState { it.status == NoticeStatus.SUCCESS }
        // Load page 2 failure preserves page 1 and retries cleanly
        page2Failure = true
        compose.onNodeWithTag("notice_list").performScrollToNode(hasTestTag("notice_load_more"))
        compose.onNodeWithTag("notice_load_more").performClick()
        compose.waitUntil(10_000) { model.uiState.value.loadMoreError == NoticeStatus.NETWORK_ERROR }
        scrollToText("추가 페이지 조회에 실패했습니다.", substring = true).assertIsDisplayed()
        scrollToText(title).assertIsDisplayed()

        page2Failure = false
        compose.onNodeWithTag("notice_list").performScrollToNode(hasTestTag("notice_load_more"))
        compose.onNodeWithTag("notice_load_more").performClick()
        compose.waitUntil(10_000) { model.uiState.value.loadedPageCount == 2 }
        scrollToText(page2Title).assertIsDisplayed()

        // Search keyword & empty search
        compose.onNodeWithTag("notice_list").performScrollToNode(hasTestTag("notice_search_input"))
        compose.onNodeWithTag("notice_search_input").performTextInput("장학")
        compose.onNodeWithTag("notice_search_submit").performClick()
        compose.waitUntil(10_000) { model.uiState.value.activeKeyword == "장학" && state.status == NoticeStatus.SUCCESS }
        scrollToText(searchTitle).assertIsDisplayed()

        compose.onNodeWithTag("notice_list").performScrollToNode(hasTestTag("notice_search_clear"))
        compose.onNodeWithTag("notice_search_clear").performClick()
        compose.onNodeWithTag("notice_search_input").performTextInput("없음")
        compose.onNodeWithTag("notice_search_submit").performClick()
        compose.waitUntil(10_000) { model.uiState.value.activeKeyword == "없음" && state.status == NoticeStatus.EMPTY }
        scrollToText("검색 조건에 일치하는 공지가 없습니다. (정상 0건)").assertIsDisplayed()
    }

    @Test fun categoryFailureKeepsAllListAvailableAndCanRetryAt360dp() {
        categoriesFailure = true
        launch(compact = true, width = 360)
        awaitState { it.status == NoticeStatus.SUCCESS }
        scrollToText("분야 목록 조회 실패", substring = true).assertIsDisplayed()
        scrollToText(title).assertIsDisplayed()
        categoriesFailure = false
        scrollToText("분야 목록 재시도").performClick()
        compose.waitUntil(10_000) { model.uiState.value.categoriesStatus == NoticeStatus.SUCCESS }
        compose.onNodeWithText("분야 목록 조회 실패", substring = true).assertDoesNotExist()
    }

    private fun scrollToText(text: String, substring: Boolean = false): SemanticsNodeInteraction {
        compose.onNodeWithTag("notice_list").performScrollToNode(hasText(text, substring = substring))
        return compose.onNodeWithText(text, substring = substring).performScrollTo()
    }

    private fun awaitState(predicate: (NoticeSnapshot) -> Boolean) {
        try { compose.waitUntil(10_000) { predicate(state) } }
        catch (failure: ComposeTimeoutException) {
            throw AssertionError("Observed synthetic state: $state; stored: ${runBlocking { cache.read(NoticeScope()) }}", failure)
        }
    }
}
