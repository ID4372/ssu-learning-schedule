package kr.ac.ssu.learningschedule.feature.notice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.Modifier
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
    private var invalid = false
    private var empty = false
    private var pending: CompletableDeferred<Unit>? = null
    private val title = "합성 학교 공지의 아주 긴 제목입니다. 작은 화면에서도 모든 내용을 읽을 수 있도록 줄 수를 제한하지 않습니다. 장학 신청과 학사 안내에 관한 추가 설명입니다."
    private val repo = NoticeRepositoryImpl(NoticeRemoteDataSource(NoticeClient {
        pending?.await()
        if (networkFailure) throw IOException()
        val row = """{"title":"$title","date":"2026-11-19","department":"학생팀","link":"https://scatch.ssu.ac.kr/notice/1","category":"학사"}"""
        val second = row.replace("\"category\":\"학사\"", "\"category\":\"장학\"")
        NoticeHttpResponse(200, if (invalid) "{}" else
            """{"data":{"items":[${if (empty) "" else "$row,$second"}],"currentPage":1,"totalPages":10,"empty":$empty},"error":null}""")
    }), cache = cache)
    private lateinit var model: NoticeListViewModel
    private val state: NoticeSnapshot get() = model.uiState.value
    @After fun close() {
        if (::model.isInitialized) model.viewModelScope.cancel()
        db.close()
    }

    private fun launch(dark: Boolean = false, compact: Boolean = false) {
        compose.setContent {
            model = remember(repo) { NoticeListViewModel(repo) }
            SsuScheduleTheme(darkTheme = dark) {
                Box(if (compact) Modifier.size(320.dp, 480.dp) else Modifier) {
                    Surface { LiveNoticeListScreen(model) }
                }
            }
        }
    }
    private fun refresh() = compose.onNodeWithText("새로고침").performScrollTo().performClick()

    @Test fun actualRoomListShowsLoadingThenPreservesCachedRowsAndSuccessOnFailure() {
        runBlocking { repo.refresh() }
        launch()
        awaitState { it.notices.isNotEmpty() }
        val succeeded = state.succeededAt
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("분야: 학사 · 장학").assertExists()
        compose.onNodeWithText("마감: 정보 없음").assertExists()
        pending = CompletableDeferred()
        refresh()
        compose.waitUntil(10_000) { state.isRefreshing }
        compose.onNodeWithText("새로고침").assertIsNotEnabled()
        compose.runOnIdle { networkFailure = true; pending!!.complete(Unit) }
        compose.waitUntil(10_000) { state.status == NoticeStatus.NETWORK_ERROR && !state.isRefreshing }
        compose.onNodeWithText("공지 조회에 실패했습니다.", substring = true).performScrollTo().assertIsDisplayed()
        assertEquals(succeeded, state.succeededAt)
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
        networkFailure = false; pending = null; empty = true
        refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.EMPTY }
        compose.onNodeWithText("이 조회 범위에 공지가 없습니다. (정상 0건)").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(title).assertDoesNotExist()
    }

    @Test fun noCacheFailureAndIncompleteAreDistinctFromNormalZeroAndRetryWorks() {
        networkFailure = true
        launch(); refresh()
        awaitState { it.status == NoticeStatus.NETWORK_ERROR }
        compose.onNodeWithText("저장된 성공 기록이 없습니다.", substring = true).performScrollTo().assertIsDisplayed()
        assertNull(state.succeededAt)
        networkFailure = false; invalid = true; refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.INVALID_RESPONSE }
        compose.onNodeWithText("불완전한 공지 응답입니다.", substring = true).performScrollTo().assertIsDisplayed()
        assertNull(state.succeededAt)
        invalid = false; refresh()
        compose.waitUntil(10_000) { state.status == NoticeStatus.SUCCESS }
        assertNotNull(state.succeededAt)
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed()
    }

    @Test fun compactDarkScreenKeepsLongTitleMultipleCategoriesAndNoExternalClick() {
        runBlocking { repo.refresh() }
        launch(dark = true, compact = true)
        awaitState { it.notices.isNotEmpty() }
        compose.onNodeWithText(title).performScrollTo().assertIsDisplayed().assertHasNoClickAction()
        val image = compose.onRoot().captureToImage().asAndroidBitmap()
        val output = java.io.File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "m3-2-dark.png")
        output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        compose.onNodeWithText("마감: 정보 없음").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("지원 출처: scatch.ssu.ac.kr").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("현재 페이지의 일부 결과입니다.", substring = true).assertExists()
        compose.onNodeWithText("최신순").assertDoesNotExist()
        compose.onNodeWithText("원문 열기").assertDoesNotExist()
    }

    private fun awaitState(predicate: (NoticeSnapshot) -> Boolean) {
        try { compose.waitUntil(10_000) { predicate(state) } }
        catch (failure: ComposeTimeoutException) {
            throw AssertionError("Observed synthetic state: $state; stored: ${runBlocking { cache.read(NoticeScope()) }}", failure)
        }
    }
}
