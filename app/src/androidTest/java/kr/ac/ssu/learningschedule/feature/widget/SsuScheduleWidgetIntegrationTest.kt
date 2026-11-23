package kr.ac.ssu.learningschedule.feature.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.database.AppDatabase
import kr.ac.ssu.learningschedule.core.database.SubjectStorageCoordinator
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthState
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningIdentity
import kr.ac.ssu.learningschedule.feature.learning.data.cache.RoomLearningCache
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.data.LearningCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.data.TimetableCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.presentation.GlanceWidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuScheduleWidget
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuScheduleWidgetReceiver
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuWeeklyTimetableWidget
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuWeeklyTimetableWidgetReceiver
import kr.ac.ssu.learningschedule.feature.widget.presentation.WeeklyTimetableWidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SsuScheduleWidgetIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun widgetReceiverIsRegisteredInAppWidgetManagerForHomeScreenOnly() {
        val manager = AppWidgetManager.getInstance(context)
        val providers = manager.getInstalledProvidersForPackage(context.packageName, null)
        val widgetProvider = providers.firstOrNull { info ->
            info.provider.className == SsuScheduleWidgetReceiver::class.java.name
        }

        assertNotNull("SsuScheduleWidgetReceiver가 AppWidgetProvider로 등록되어야 합니다.", widgetProvider)
        val info = requireNotNull(widgetProvider)
        assertEquals(0, info.updatePeriodMillis)
        assertTrue(info.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0)
        assertEquals(0, info.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD)
        assertTrue(info.minWidth > 0)
        assertTrue(info.minHeight > 0)

        val timetableProvider = providers.firstOrNull { providerInfo ->
            providerInfo.provider.className == SsuWeeklyTimetableWidgetReceiver::class.java.name
        }
        assertNotNull("SsuWeeklyTimetableWidgetReceiver가 별도 AppWidgetProvider로 등록되어야 합니다.", timetableProvider)
        val ttInfo = requireNotNull(timetableProvider)
        assertEquals(0, ttInfo.updatePeriodMillis)
        assertTrue(ttInfo.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0)
        assertEquals(0, ttInfo.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_KEYGUARD)
        assertTrue(ttInfo.minWidth > 0)
        assertTrue(ttInfo.minHeight > 0)
    }

    @Test
    fun weeklyTimetableWidgetColdUnauthenticatedLoadsLoginRequired() = runBlocking {
        val widget = SsuWeeklyTimetableWidget()
        val state = widget.loadWeeklyTimetableUiState(context)

        assertTrue(state is WeeklyTimetableWidgetUiState.LoginRequired)
        assertEquals("로그인 필요", state.statusHeadline)
    }

    @Test
    fun coldUnauthenticatedWidgetLoadsLoginRequiredWithoutLaunchingActivity() = runBlocking {
        val widget = SsuScheduleWidget()
        val state = widget.loadWidgetUiState(context)

        assertEquals(WidgetUiState.LoginRequired, state)
        assertEquals("로그인 필요", state.statusHeadline)

        val glanceIds = GlanceAppWidgetManager(context).getGlanceIds(SsuScheduleWidget::class.java)
        assertNotNull(glanceIds)
    }

    @Test
    fun receiverHandlesEmptyUpdateBroadcastWithoutCrashing() {
        val receiver = SsuScheduleWidgetReceiver()
        val intent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, IntArray(0))
        }
        receiver.onReceive(context, intent)
    }

    @Test
    fun realRoomCacheEnforcesAuthAndScopeIsolationInReadOnlyBoundary() = runBlocking {
        val coordinator = SubjectStorageCoordinator(database)
        val timetableCache = RoomTimetableCache(database, coordinator)
        val learningCache = RoomLearningCache(database)

        val ownerA = CacheScope.ownerKey("20240001")
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z")
        val subject = Subject("자료구조-01")
        val session = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.WEDNESDAY,
            classroom = "정보과학관 21201",
            startTime = LocalTime.of(13, 30),
            endTime = LocalTime.of(14, 45)
        )
        val timetableScope = CacheScope(ownerA, 20262, 2026, "2학기", "timetable")
        timetableCache.replace(
            scope = timetableScope,
            snapshot = TimetableSnapshot(
                semester = Semester(2026, "2학기", listOf(subject)),
                observations = listOf(
                    TimetableObservation(
                        subject = subject,
                        name = subject.nameAndSection,
                        day = DayOfWeek.WEDNESDAY,
                        period = "5",
                        periodTime = "13:30~14:45",
                        sourceTime = "수 13:30-14:45",
                        classroom = "정보과학관 21201",
                        session = session
                    )
                )
            ),
            attemptedAt = syncedAt,
            succeededAt = syncedAt
        )

        val learningScope = LearningIdentity.scope(ownerA, 20262, LearningQuery.TODO)
        val learningState = LearningState(
            query = LearningQuery.TODO,
            status = LearningStatus.READY,
            entries = listOf(
                LearningEntry(
                    courseId = 301,
                    sourceKey = "assignment:701",
                    item = LearningItem(
                        subject = subject,
                        title = "그래프 탐색 과제",
                        itemType = LearningItemType.ASSIGNMENT,
                        dueAt = Instant.parse("2026-11-25T14:59:00Z")
                    ),
                    deadlines = LearningDeadlineCandidates(dueAt = "2026-11-25T14:59:00Z")
                )
            ),
            succeededAt = syncedAt.toEpochMilli(),
            attemptedAt = syncedAt.toEpochMilli()
        )
        learningCache.save(
            scope = learningScope,
            state = learningState,
            completeCourses = setOf(301),
            courseIds = setOf(301),
            attemptedAt = syncedAt.toEpochMilli(),
            succeededAt = syncedAt.toEpochMilli()
        )

        val authRepo = TestAuthRepository(AuthState(status = AuthStatus.SIGNED_OUT))
        val semesterRepo = TestSemesterRepository(SemesterSelectionState())
        val reader = RoomWidgetCacheReader(
            authRepository = authRepo,
            semesterRepository = semesterRepo,
            timetableSource = TimetableCacheReadOnlyAdapter(timetableCache),
            learningSource = LearningCacheReadOnlyAdapter(learningCache)
        )
        val evalNow = Instant.parse("2026-11-25T04:45:00Z") // KST 수요일 13:45 (자료구조 진행 중, 과제 마감 당일 23:59)
        val widget = SsuScheduleWidget(
            readerProvider = { reader },
            nowProvider = { evalNow }
        )

        // 1. Room 캐시가 존재하더라도 미인증 상태에서는 반드시 로그인 필요를 반환해야 한다.
        assertEquals(WidgetUiState.LoginRequired, widget.loadWidgetUiState(context))

        // 2. 인증된 동일 계정·동일 학기 범위에서는 실제 수업·학습 요약을 반환한다.
        val sessionA = AuthSession("20240001", 1L)
        val term20262 = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
        authRepo.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA)
        semesterRepo.mutableState.value = SemesterSelectionState(session = sessionA, selected = term20262)

        val summary = widget.loadWidgetUiState(context) as WidgetUiState.Summary
        assertEquals("자료구조-01", summary.classSection?.currentClasses?.single()?.subjectName)
        assertEquals("13:30~14:45", summary.classSection?.currentClasses?.single()?.timeRangeText)
        assertEquals("그래프 탐색 과제", summary.learningSection?.items?.single()?.title)
        assertEquals("마지막 갱신 11/21 10:30", summary.footerText)

        // 3. 다른 학기를 선택하면 기존 학기 Room 캐시를 노출하지 않는다.
        val term20261 = SemesterOption(20261, "2026-1", semester = Semester(2026, "1학기"))
        semesterRepo.mutableState.value = SemesterSelectionState(
            session = sessionA,
            selected = term20261,
            selectionGeneration = 2L
        )
        val otherSemesterState = widget.loadWidgetUiState(context) as WidgetUiState.NoData
        assertFalse(otherSemesterState.isSyncedEmpty)

        // 4. 다른 계정으로 전환하면 기존 계정 Room 캐시를 노출하지 않는다.
        val sessionB = AuthSession("20240002", 2L)
        authRepo.mutableState.value = AuthState(AuthStatus.AUTHENTICATED, 2L, sessionB)
        semesterRepo.mutableState.value = SemesterSelectionState(session = sessionB, selected = term20262)
        val otherUserState = widget.loadWidgetUiState(context) as WidgetUiState.NoData
        assertFalse(otherUserState.isSyncedEmpty)
    }

    @Test
    fun widgetReadsDisplaySettingsReflectsUpdatesAndKeepsUnauthenticatedStateIsolated() = runBlocking {
        val coordinator = SubjectStorageCoordinator(database)
        val timetableCache = RoomTimetableCache(database, coordinator)
        val learningCache = RoomLearningCache(database)

        val ownerA = CacheScope.ownerKey("20240001")
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z")
        val subject = Subject("운영체제-01")
        val session = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.THURSDAY,
            classroom = "정보과학관 21301",
            startTime = LocalTime.of(10, 30),
            endTime = LocalTime.of(11, 45)
        )
        timetableCache.replace(
            scope = CacheScope(ownerA, 20262, 2026, "2학기", "timetable"),
            snapshot = TimetableSnapshot(
                semester = Semester(2026, "2학기", listOf(subject)),
                observations = listOf(
                    TimetableObservation(
                        subject = subject,
                        name = subject.nameAndSection,
                        day = DayOfWeek.THURSDAY,
                        period = "2",
                        periodTime = "10:30~11:45",
                        sourceTime = "목 10:30-11:45",
                        classroom = "정보과학관 21301",
                        session = session
                    )
                )
            ),
            attemptedAt = syncedAt,
            succeededAt = syncedAt
        )

        val sessionA = AuthSession("20240001", 1L)
        val term20262 = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
        val authRepo = TestAuthRepository(AuthState(AuthStatus.AUTHENTICATED, 1L, sessionA))
        val semesterRepo = TestSemesterRepository(SemesterSelectionState(session = sessionA, selected = term20262))
        val reader = RoomWidgetCacheReader(
            authRepository = authRepo,
            semesterRepository = semesterRepo,
            timetableSource = TimetableCacheReadOnlyAdapter(timetableCache),
            learningSource = LearningCacheReadOnlyAdapter(learningCache)
        )
        val settingsRepo = TestWidgetSettingsRepository(
            WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings(showClasses = true, showLearning = false)
            )
        )
        val evalNow = Instant.parse("2026-11-26T02:00:00Z") // KST 목요일 11:00
        val widget = SsuScheduleWidget(
            readerProvider = { reader },
            settingsProvider = { settingsRepo },
            nowProvider = { evalNow }
        )

        val classesOnly = widget.loadWidgetUiState(context) as WidgetUiState.Summary
        assertEquals(WidgetDisplaySettings(showClasses = true, showLearning = false), classesOnly.displaySettings)
        assertEquals("표시 항목: 수업", classesOnly.displaySettingsSummaryText)
        assertNotNull(classesOnly.classSection)
        assertEquals("운영체제-01", classesOnly.classSection?.currentClasses?.single()?.subjectName)
        assertEquals(null, classesOnly.learningSection)

        // 설정 변경 후 위젯 재평가 시 변경된 설정이 위젯 상태에 전달된다(학습만 활성화 + 학습 캐시 미조회).
        settingsRepo.snapshot.value = WidgetDisplaySettingsSnapshot(
            settings = WidgetDisplaySettings(showClasses = false, showLearning = true)
        )
        GlanceWidgetRefreshRequester(context, widget).requestRefresh()
        val learningOnly = widget.loadWidgetUiState(context) as WidgetUiState.NoData
        assertFalse(learningOnly.isSyncedEmpty)
        assertEquals(WidgetDisplaySettings(showClasses = false, showLearning = true), learningOnly.displaySettings)
        assertEquals("표시 항목: 학습", learningOnly.displaySettingsSummaryText)

        // 설정 읽기 실패 시 안전한 기본값을 적용하되 오류를 숨기지 않는다.
        settingsRepo.snapshot.value = WidgetDisplaySettingsSnapshot(
            settings = WidgetDisplaySettings.DEFAULT,
            readError = WidgetSettingsReadError.READ_FAILED
        )
        val withReadError = widget.loadWidgetUiState(context) as WidgetUiState.Summary
        assertEquals(WidgetDisplaySettings.DEFAULT, withReadError.displaySettings)
        assertEquals(WidgetSettingsReadError.READ_FAILED, withReadError.settingsReadError)
        assertEquals("표시 항목: 수업 · 학습 (기본값)", withReadError.displaySettingsSummaryText)

        // 로그아웃(미인증) 상태에서는 위젯 설정과 무관하게 LoginRequired만 반환한다.
        authRepo.mutableState.value = AuthState(status = AuthStatus.SIGNED_OUT, generation = 2L, session = null)
        assertEquals(WidgetUiState.LoginRequired, widget.loadWidgetUiState(context))
    }

    private class TestWidgetSettingsRepository(
        initial: WidgetDisplaySettingsSnapshot
    ) : WidgetSettingsRepository {
        val snapshot = MutableStateFlow(initial)
        override fun observeSettings() = snapshot
        override suspend fun readSettings(): WidgetDisplaySettingsSnapshot = snapshot.value
        override suspend fun save(showClasses: Boolean, showLearning: Boolean): WidgetSettingsSaveResult {
            if (!showClasses && !showLearning) {
                return WidgetSettingsSaveResult.MinimumOneRequired(snapshot.value.settings)
            }
            val next = WidgetDisplaySettings(showClasses, showLearning)
            snapshot.value = WidgetDisplaySettingsSnapshot(next)
            return WidgetSettingsSaveResult.Saved(next)
        }

        override suspend fun setOptionEnabled(
            option: WidgetDisplayOption,
            enabled: Boolean
        ): WidgetSettingsSaveResult {
            val current = snapshot.value.settings
            val nextClasses = if (option == WidgetDisplayOption.CLASSES) enabled else current.showClasses
            val nextLearning = if (option == WidgetDisplayOption.LEARNING) enabled else current.showLearning
            return save(nextClasses, nextLearning)
        }
    }

    private class TestAuthRepository(initial: AuthState) : AuthRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<AuthState> = mutableState
        override fun login(studentNumber: String, password: String) = Unit
        override fun logout() = Unit
        override fun expire(expectedGeneration: Long) = Unit
    }

    private class TestSemesterRepository(initial: SemesterSelectionState) : SemesterRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<SemesterSelectionState> = mutableState
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) = Unit
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun beginRequest(scope: String): SemesterRequestContext? = null
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean = false
    }
}
