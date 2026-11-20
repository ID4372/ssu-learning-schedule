package kr.ac.ssu.learningschedule.feature.notice

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import java.time.Instant
import java.time.LocalDate
import java.io.File
import androidx.test.platform.app.InstrumentationRegistry
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.app.home.presentation.RecentNotices
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NoticeLinksHomeUiTest {
    @get:Rule val compose = createComposeRule()
    private fun row(id: String) = IdentifiedNotice(NoticeKey("scatch.ssu.ac.kr", "합성 팀", "https://scatch.ssu.ac.kr/$id"),
        Notice("동일 제목", LocalDate.of(2026,11,20), source = "합성 팀", originalUrl = "https://scatch.ssu.ac.kr/$id",
            categories = setOf(NoticeCategory("학사"))))

    @Test fun homeAndListCardsOpenExactIdentityWithoutNavigationOrRefresh() {
        val rows = listOf(row("one"), row("two"))
        val snapshot = NoticeSnapshot(NoticeScope(), rows, succeededAt = Instant.EPOCH, status = NoticeStatus.SUCCESS)
        val opened = mutableListOf<String>()
        var list by mutableStateOf(false)
        var refreshed = 0
        compose.setContent {
            if (list) NoticeListContent(NoticeListUiState(snapshot = snapshot, notices = rows),
                { refreshed++ }, {}, {}, { opened.add(it); true })
            else Column(Modifier.verticalScroll(rememberScrollState())) {
                RecentNotices(snapshot, { refreshed++ }, { list = true }, { opened.add(it); true })
            }
        }
        compose.onAllNodes(hasText("동일 제목") and hasClickAction())[1].performScrollTo().performClick()
        assertEquals(listOf(rows[1].notice.originalUrl), opened)
        compose.onNodeWithText("최근 학교 공지").assertExists()
        compose.onNodeWithText("학교 공지 전체 보기").performScrollTo().performClick()
        compose.onNodeWithTag("notice_list").performScrollToNode(hasText("동일 제목") and hasClickAction())
        compose.onAllNodes(hasText("동일 제목") and hasClickAction())[0].performClick()
        assertEquals(rows[0].notice.originalUrl, opened.last())
        assertEquals(0, refreshed)
    }

    @Test fun unavailableLinksDoNotLaunchAndFailureCanRetry() {
        var raw by mutableStateOf<String?>(null)
        var calls = 0
        var success = false
        compose.setContent { NoticeLinkCard(raw, launch = { calls++; success }) { Text("선택 카드") } }
        compose.onNodeWithText("선택 카드").performClick()
        compose.onNodeWithText("공지 원문 주소가 없습니다.").assertExists()
        assertEquals(0, calls)
        compose.runOnIdle { raw = "http://scatch.ssu.ac.kr/one" }
        compose.onNodeWithText("선택 카드").performClick()
        compose.onNodeWithText("안전한 HTTPS 공지 원문 주소가 아니어서 연결할 수 없습니다.").assertExists()
        assertEquals(0, calls)
        compose.runOnIdle { raw = row("one").notice.originalUrl }
        compose.onNodeWithText("선택 카드").performClick()
        compose.onNodeWithText("외부 브라우저를 열 수 없습니다.", substring = true).assertExists()
        compose.runOnIdle { success = true }
        compose.onNodeWithText("선택 카드").performClick()
        compose.onNodeWithText("외부 브라우저를 열 수 없습니다.", substring = true).assertDoesNotExist()
        assertEquals(2, calls)
    }

    @Test fun homeSeparatesLoadingEmptyErrorAndKeepsOnlyThreeCards() {
        val rows = (1..4).map { row("$it") }
        var state by mutableStateOf(NoticeSnapshot(NoticeScope(), isRefreshing = true))
        compose.setContent { Column(Modifier.verticalScroll(rememberScrollState())) { RecentNotices(state, {}, {}) } }
        compose.onNodeWithText("학교 공지를 조회하고 있습니다.").assertExists()
        compose.onNodeWithText("이 조회 범위에 공지가 없습니다. (정상 0건)").assertDoesNotExist()
        compose.runOnIdle { state = state.copy(isRefreshing = false, status = NoticeStatus.NETWORK_ERROR) }
        compose.onNodeWithText("공지 조회에 실패했습니다.", substring = true).assertExists()
        compose.runOnIdle { state = state.copy(status = NoticeStatus.EMPTY, succeededAt = Instant.EPOCH) }
        compose.onNodeWithText("이 조회 범위에 공지가 없습니다. (정상 0건)").assertExists()
        compose.runOnIdle { state = state.copy(notices = rows, status = NoticeStatus.NETWORK_ERROR) }
        compose.onAllNodes(hasText("동일 제목") and hasClickAction()).assertCountEquals(3)
        compose.onNodeWithText("공지 조회에 실패했습니다. 이전 성공 캐시", substring = true).assertExists()
    }

    @Test fun commonLauncherPreservesQueryAndContainsMissingAppAndSecurityFailures() {
        val url = "https://scatch.ssu.ac.kr/notice?board=1&id=2"
        var intent: Intent? = null
        assertTrue(ExternalLinkLauncher { intent = it }.open(url))
        val captured = requireNotNull(intent)
        assertEquals(url, captured.dataString)
        assertEquals(Intent.ACTION_VIEW, captured.action)
        assertTrue(captured.hasCategory(Intent.CATEGORY_BROWSABLE))
        assertNull(captured.extras); assertNull(captured.clipData)
        assertFalse(ExternalLinkLauncher { throw ActivityNotFoundException() }.open(url))
        assertFalse(ExternalLinkLauncher { throw SecurityException() }.open(url))
        assertFalse(ExternalLinkLauncher { fail("unsafe URL launched") }.open("http://scatch.ssu.ac.kr/1"))
    }

    @Test fun compactDarkLargeTextCardKeepsSourceAndFailureReachable() {
        val snapshot = NoticeSnapshot(NoticeScope(), listOf(row("one")), succeededAt = Instant.EPOCH,
            status = NoticeStatus.SUCCESS)
        compose.setContent {
            SsuScheduleTheme(darkTheme = true) {
                Box(Modifier.size(320.dp, 480.dp)) {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                        Surface { Column(Modifier.verticalScroll(rememberScrollState())) {
                            RecentNotices(snapshot, {}, {}, { false })
                        } }
                    }
                }
            }
        }
        compose.onNode(hasText("동일 제목") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("외부 브라우저를 열 수 없습니다.", substring = true).performScrollTo().assertIsDisplayed()
        val directory = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
            ?: InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        directory.mkdirs()
        File(directory, "m34-dark-large.png").outputStream().use { stream ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
