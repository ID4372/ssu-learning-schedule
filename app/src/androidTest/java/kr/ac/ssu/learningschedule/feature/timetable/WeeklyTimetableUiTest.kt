package kr.ac.ssu.learningschedule.feature.timetable

import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.SemesterUiHarness
import kr.ac.ssu.learningschedule.feature.account.data.integration.*
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableStatus
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kr.ac.ssu.learningschedule.core.integration.notice.*
import kr.ac.ssu.learningschedule.feature.notice.data.cache.RoomNoticeCache
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl

/** Synthetic data, real Room and production authenticated NavHost; preview is disabled. */
class WeeklyTimetableUiTest {
    @get:Rule val compose = createComposeRule()
    private val auth = AuthRepositoryImpl(object : AuthDataSource {
        override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) = completion(null)
        override fun logout(completion: (Boolean) -> Unit) = completion(true)
    })
    private val semesters = SemesterUiHarness(auth)
    private val login = LoginViewModel(auth)
    private val database = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, AppDatabase::class.java).build()
    private var completion: ((TimetableRemoteResult) -> Unit)? = null
    private val repository = TimetableRepositoryImpl(auth, semesters.repository,
        TimetableRemoteDataSource { _, _, callback -> completion = callback }, semesters.scope,
        cache = RoomTimetableCache(database, SubjectStorageCoordinator(database)))
    private val model = TimetableViewModel(repository, semesters.repository, auth)
    private val notices = NoticeRepositoryImpl(NoticeRemoteDataSource(NoticeClient { request ->
        if (request == NoticeRequest.Categories) NoticeHttpResponse(200,
            """{"data":{"categories":[]},"error":null}""")
        else NoticeHttpResponse(200,
            """{"data":{"items":[{"title":"합성 최근 공지","date":"2026-11-20","department":"합성 팀","link":"https://scatch.ssu.ac.kr/test-notice","category":"학사"}],"currentPage":1,"totalPages":1,"empty":false},"error":null}""")
    }), cache = RoomNoticeCache(database))
    @After fun close() {
        model.viewModelScope.cancel(); login.viewModelScope.cancel(); semesters.close(); database.close()
    }
    private fun prepare() {
        compose.runOnIdle { auth.login("synthetic-UI", "synthetic") }
        compose.waitUntil { semesters.callback != null }
        val term = SemesterOption(11, "합성 학기", semester = Semester(2026, "2학기"))
        compose.runOnIdle { semesters.callback!!(SemesterListResult(listOf(term,
            SemesterOption(12, "합성 학기 B", semester = Semester(2026, "1학기"))))) }
        compose.runOnIdle { runBlocking { semesters.repository.select(term) } }
        compose.waitUntil { completion != null }
        publish()
    }
    private fun publish() {
        val previousId = model.uiState.value.entries.firstOrNull()?.key?.snapshotId
        compose.runOnIdle {
            completion!!(TimetableRemoteResult(RemoteTimetable("2026", "2학기", (0 until 15).map { index ->
                RemoteTimetableCell(listOf("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY")[index % 7],
                    "원문 교시 $index", null, "합성 수업 $index", null,
                    if (index < 7) "07:15-08:30" else "07:20-08:40", if (index == 0) null else "강의실 $index")
            })))
        }
        compose.waitUntil(10000) {
            val rows = model.uiState.value.entries
            rows.size == 15 && rows.first().key?.snapshotId != previousId
        }
    }
    private fun launch(dark: Boolean = false, fontScale: Float = 1f, mark: (String) -> Unit = {}) {
        compose.setContent {
            val density = LocalDensity.current
            // Exercise a compact viewport without changing the shared emulator's OS settings.
            val compact = InstrumentationRegistry.getArguments().getString("m16Viewport") != "full"
            val width = if (fontScale > 1f && compact) Modifier.width(360.dp) else Modifier.fillMaxWidth()
            Box(Modifier.fillMaxHeight().then(width)) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                    SsuScheduleTheme(darkTheme = dark) {
                        AppNavHost(isPreviewEnabled = false, loginViewModel = login,
                            semesterViewModel = semesters.model, timetableViewModel = model, noticeRepository = notices)
                    }
                }
            }
        }
        mark("contentSubmitted")
        compose.onNode(hasText("주간 시간표 보기") and hasClickAction()).performScrollTo()
        mark("homeScrollComplete")
        compose.onNode(hasText("주간 시간표 보기") and hasClickAction()).performClick()
        mark("navigationClickComplete")
    }
    private fun click(text: String) {
        compose.onNode(hasText(text) and hasClickAction()).performClick()
    }
    private fun openClass(index: Int) {
        compose.onNode(hasText("합성 수업 $index") and hasClickAction()).performScrollTo().performClick()
    }
    @Test fun emptyEveningHoursRemainScrollableThroughMidnight() {
        prepare(); launch()
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "evening-range-review").apply { mkdirs() }
        try {
            // Use a real vertical gesture: performScrollTo chooses the nearer horizontal
            // scroll container inside the grid and cannot scroll the outer vertical page.
            for (hour in listOf("20", "23", "24")) {
                for (attempt in 0 until 6) {
                    if (runCatching { compose.onNodeWithText(hour).assertIsDisplayed() }.isSuccess) break
                    // Start in the content, above the bottom navigation bar.
                    compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
                }
                compose.onNodeWithText(hour).assertIsDisplayed()
            }
        } finally {
            File(folder, "app-semantics.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString())
            val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
            File(folder, "app-midnight.png").outputStream().use {
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
    @Test fun fifteenSessionsAreReachableThroughLiveNavigationAndLmsStaysDisabled() {
        prepare(); launch()
        for (index in 0 until 15) {
            openClass(index)
            compose.onNodeWithText("합성 수업 $index").assertIsDisplayed()
            compose.onNodeWithText("LMS 강좌 바로가기").performScrollTo().assertIsNotEnabled()
            click("뒤로")
            compose.onNodeWithText("시간표 새로고침").assertExists()
        }
    }
    @Test fun homeAndGridSelectSameExactObservationAndRefreshInvalidatesHomeDetail() {
        prepare()
        compose.setContent {
            SsuScheduleTheme {
                kr.ac.ssu.learningschedule.app.navigation.AuthenticatedNavHost(
                    semesters.model, { auth.logout() }, model,
                    java.time.Clock.fixed(java.time.Instant.parse("2026-11-15T22:20:00Z"), java.time.ZoneOffset.UTC), notices)
            }
        }
        val lastSuccess = model.uiState.value.lastSuccess
        compose.runOnIdle { model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        compose.runOnIdle { completion!!(TimetableRemoteResult(failure = kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure.NETWORK)) }
        compose.waitUntil { model.uiState.value.message.contains("네트워크") }
        assertEquals(lastSuccess, model.uiState.value.lastSuccess)
        compose.onNodeWithText("네트워크 연결을 확인한 뒤 다시 시도해 주세요.").assertExists()
        compose.onNode(hasText("합성 수업 14") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("강의실: 강의실 14").assertExists()
        compose.onNodeWithText("매주 반복 · 월요일").assertExists()
        click("뒤로")
        compose.onNode(hasText("주간 시간표 보기") and hasClickAction()).performScrollTo().performClick()
        openClass(14)
        compose.onNodeWithText("강의실: 강의실 14").assertExists()
        compose.onNodeWithText("매주 반복 · 월요일").assertExists()
        compose.runOnIdle { model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        publish()
        compose.onNodeWithText("선택한 수업 데이터가 없거나 변경되었습니다. 시간표로 돌아가 다시 선택해 주세요.").assertExists()
    }
    @Test fun semesterRoundTripDoesNotRestoreOldHomeSelection() {
        prepare()
        val first = model.uiState.value.entries.first().key!!
        compose.runOnIdle { assertNotNull(model.selectClass(first)) }
        val a = semesters.repository.state.value.selected!!
        val b = semesters.repository.state.value.options.single { it.lmsTermId == 12 }
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.waitUntil { model.uiState.value.selection.selected == b && model.uiState.value.entries.isEmpty() }
        assertNull(model.uiState.value.detail)
        compose.runOnIdle { assertNull(model.selectClass(first)); runBlocking { semesters.repository.select(a) } }
        compose.waitUntil { model.uiState.value.selection.selected == a && model.uiState.value.entries.size == 15 }
        compose.runOnIdle { assertNull(model.selectClass(first)) }
        assertNull(model.uiState.value.detail)
        assertNotEquals(first.generation, model.uiState.value.entries.first().key!!.generation)
    }
    @Test fun recentNoticeAllLinkAndBottomTabReachS07AcrossSemesterChangeAndLogout() {
        prepare()
        // Prime the synthetic notice cache before opening S07; the screen also refreshes asynchronously.
        runBlocking { notices.refresh() }
        launch()
        click("홈")
        compose.onNodeWithText("합성 최근 공지").performScrollTo().assertIsDisplayed()
        val a = semesters.repository.state.value.selected!!
        val b = semesters.repository.state.value.options.single { it.lmsTermId == 12 }
        compose.runOnIdle { runBlocking { semesters.repository.select(b) } }
        compose.onNodeWithText("현재 선택 학기: 합성 학기 B").performScrollTo().assertExists()
        compose.onNodeWithText("합성 최근 공지").performScrollTo().assertIsDisplayed()
        compose.runOnIdle { runBlocking { semesters.repository.select(a) } }
        compose.onNodeWithText("학교 공지 전체 보기").performScrollTo().performClick()
        compose.onNodeWithTag("notice_list").assertExists()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("합성 최근 공지").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("notice_list").performScrollToNode(hasText("합성 최근 공지"))
        compose.onNodeWithText("게시 2026-11-20 · SCATCH · 합성 팀").assertExists()
        click("홈"); click("학교 공지")
        compose.onNodeWithTag("notice_list").assertExists()
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithTag("notice_list").assertDoesNotExist()
        compose.onNodeWithText("합성 최근 공지").assertDoesNotExist()
        compose.onNodeWithText("학번").assertIsDisplayed()
    }
    @Test fun newSnapshotInvalidatesOpenDetailAndLogoutReturnsToLogin() {
        prepare(); launch(); openClass(0)
        compose.runOnIdle { model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        compose.onNodeWithText("합성 수업 0").assertExists()
        publish()
        compose.onNodeWithText("선택한 수업 데이터가 없거나 변경되었습니다. 시간표로 돌아가 다시 선택해 주세요.").assertIsDisplayed()
        click("뒤로"); openClass(1)
        compose.runOnIdle { auth.logout() }
        compose.onNodeWithText("합성 수업 1").assertDoesNotExist()
        compose.onNodeWithText("학번").assertIsDisplayed()
        compose.onNodeWithText("화면 이동 미리보기").assertDoesNotExist()
    }
    @Test fun incompleteObservationsRemainSelectableWithoutInventingSessions() {
        prepare()
        compose.runOnIdle { model.refresh() }
        compose.waitUntil { model.uiState.value.loading }
        compose.runOnIdle {
            completion!!(TimetableRemoteResult(RemoteTimetable("2026", "2학기", listOf(
                RemoteTimetableCell(null, "3", null, "요일 없는 합성", null, "10:00-11:00", null),
                RemoteTimetableCell("MONDAY", "4", null, "시각 없는 합성", null, null, null),
                RemoteTimetableCell("MONDAY", "5", null, null, null, "해석 불가", null),
                RemoteTimetableCell("MONDAY", "6", null, "강의실 없는 합성", null, "07:15-08:30", null)
            ))))
        }
        compose.waitUntil { model.uiState.value.entries.size == 4 }
        launch()
        compose.onNodeWithText("그리드에 배치할 수 없는 원본 정보 (3건)").performScrollTo().assertIsDisplayed()
        compose.onNode(hasText("요일 없는 합성") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("매주 반복 · 요일 정보 없음").assertIsDisplayed()
        click("뒤로")
        compose.onNode(hasText("강의실 없는 합성") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("강의실: 정보 없음").assertIsDisplayed()
    }
    /** Data-warm total interval, including test synchronization; this is not frame timing.
     * Default viewport remains 360dp. The full-width argument is diagnostic only.
     * Phase marks are cumulative wall times and do not change the original end assertion.
     */
    @Test fun darkLargeFontGridKeepsOverlappingBlocksAccessibleAndMeasuresWarmDisplay() {
        prepare()
        val started = SystemClock.elapsedRealtimeNanos()
        val phases = linkedMapOf<String, Double>()
        launch(dark = true, fontScale = 1.5f) { phase ->
            phases[phase] = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
        }
        compose.onNodeWithText("합성 수업 0").performScrollTo().assertIsDisplayed()
        val elapsedMs = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000.0
        phases["firstBlockDisplayed"] = elapsedMs
        val viewport = if (InstrumentationRegistry.getArguments().getString("m16Viewport") == "full") "full" else "360dp"
        val report = "model=${Build.MODEL}; OS=${Build.VERSION.RELEASE}; API=${Build.VERSION.SDK_INT}; build=debug instrumentation; appId=${InstrumentationRegistry.getInstrumentation().targetContext.packageName}; viewport=$viewport; dark=true; fontScale=1.5; interval=setContent authenticated HOME + timetable navigation + first block displayed; syntheticSessions=15; elapsedMs=$elapsedMs; phasesMs=$phases\n"
        val outputDir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")?.let { File(it) }
            ?: InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        outputDir.mkdirs()
        File(outputDir, "m16-performance.txt").writeText(report)
        val bitmap = compose.onRoot().captureToImage()
        File(outputDir, "m16-dark-large.png").outputStream().use {
            bitmap.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        android.util.Log.i("M16Performance", report)
        compose.onNode(hasContentDescription("합성 수업 14 · 월요일 · 07:20–08:40 · 강의실 강의실 14"))
            .performScrollTo().performClick()
        compose.onNodeWithText("합성 수업 14").assertIsDisplayed()
    }
}
