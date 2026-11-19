package kr.ac.ssu.learningschedule.feature.notice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.lifecycle.viewModelScope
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
    private val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
        AppDatabase::class.java).build()
    private val cache = RoomNoticeCache(db)
    private var networkFailure = false
    private var categoriesFailure = false
    private var invalid = false
    private var empty = false
    private var pending: CompletableDeferred<Unit>? = null
    private val title = "합성 학교 공지의 아주 긴 제목입니다. 작은 화면에서도 모든 내용을 읽을 수 있도록 줄 수를 제한하지 않습니다. 장학 신청과 학사 안내에 관한 추가 설명입니다."
    private val repo = NoticeRepositoryImpl(NoticeRemoteDataSource(NoticeClient { request ->
        if (request == NoticeRequest.Categories) return@NoticeClient NoticeHttpResponse(if (categoriesFailure) 503 else 200,
            """{"data":{"categories":[{"slug":"academic-slug","label":"학사 표시명과 아주 긴 분야 이름"}]},"error":null}""")
        pending?.await()
        if (networkFailure) throw IOException()
        val row = """{"title":"$title","date":"2026-11-19","department":"학생팀","link":"https://scatch.ssu.ac.kr/notice/1","category":"학사"}"""
        val second = row.replace("\"category\":\"학사\"", "\"category\":\"장학\"")
        NoticeHttpResponse(200, if (invalid) "{}" else
            """{"data":{"items":[${if (empty) "" else "$row,$second"}],"currentPage":1,"totalPages":10,"empty":$empty},"error":null}""")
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
                Box(if (compact) Modifier.size(width.dp, 480.dp) else Modifier) {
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
        compose.onNodeWithText("분야: 학사 · 장학").assertExists()
        compose.onNodeWithText("마감: 정보 없음").assertExists()
        pending = CompletableDeferred()
        refresh()
        compose.waitUntil(10_000) { state.isRefreshing }
        compose.onNodeWithText("새로고침").assertIsNotEnabled()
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

    @Test fun compactDarkScreenKeepsLongTitleMultipleCategoriesAndNoExternalClick() {
        runBlocking { repo.refresh() }
        launch(dark = true, compact = true)
        awaitState { it.notices.isNotEmpty() }
        scrollToText(title).assertIsDisplayed().assertHasNoClickAction()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "m3-3-dark-list.png")
        output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        scrollToText("마감: 정보 없음").assertIsDisplayed()
        scrollToText("지원 출처: scatch.ssu.ac.kr").assertIsDisplayed()
        compose.onNodeWithText("현재 페이지의 일부 결과입니다.", substring = true).assertExists()
        scrollToText("게시일 최신순").assertIsSelected()
        val controls = compose.onRoot().captureToImage().asAndroidBitmap()
        val controlsFile = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "m3-3-dark-controls.png")
        controlsFile.outputStream().use { controls.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText("원문 열기").assertDoesNotExist()
    }

    @Test fun categoryMenuSelectionAndDeadlineRestrictionAreAccessible() {
        launch()
        compose.waitUntil(10_000) { !model.uiState.value.categoriesLoading }
        scrollToText("분야: 전체 분야").performClick()
        compose.onNodeWithText("전체 분야", substring = false).assertIsSelected()
        compose.onNodeWithText("학사 표시명과 아주 긴 분야 이름").performClick()
        compose.waitUntil(10_000) { state.scope.category == "academic-slug" }
        compose.onNodeWithText("분야: 학사 표시명과 아주 긴 분야 이름").assertExists()
        scrollToText("마감 임박순 · 준비 중").assertIsNotEnabled()
        scrollToText("공식 마감일 정보가 제공되지 않아 마감 임박순을 사용할 수 없습니다.").assertIsDisplayed()
        scrollToText("분야: 학사 표시명과 아주 긴 분야 이름").performClick()
        compose.onNodeWithText("학사 표시명과 아주 긴 분야 이름", substring = false).assertIsSelected()
        compose.onNodeWithText("전체 분야", substring = false).performClick()
        compose.waitUntil(10_000) { state.scope.category == null }
    }

    @Test fun categoryFailureKeepsAllListAvailableAndCanRetryAt360dp() {
        categoriesFailure = true
        launch(compact = true, width = 360)
        awaitState { it.status == NoticeStatus.SUCCESS }
        scrollToText("분야 목록 조회 실패", substring = true).assertIsDisplayed()
        scrollToText("분야: 전체 분야").assertIsDisplayed()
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
