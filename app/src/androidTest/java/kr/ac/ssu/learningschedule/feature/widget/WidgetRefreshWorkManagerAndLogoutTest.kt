package kr.ac.ssu.learningschedule.feature.widget

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.database.AppDatabase
import kr.ac.ssu.learningschedule.core.database.SubjectStorageCoordinator
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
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
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.data.LearningCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.data.TimetableCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.presentation.GlanceWidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.presentation.SsuScheduleWidget
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.worker.WidgetRefreshWorker
import kr.ac.ssu.learningschedule.feature.widget.worker.WorkManagerWidgetPeriodicScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetRefreshWorkManagerAndLogoutTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private val kst = ZoneId.of("Asia/Seoul")

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun uniquePeriodicWorkDeduplicatesRegistrationUsesOfflineConstraintsAndCancelsOnDisable() {
        val workManager = WorkManager.getInstance(context)
        val scheduler = WorkManagerWidgetPeriodicScheduler(
            appContext = context,
            workManagerProvider = { workManager }
        )

        // 여러 번 호출해도 고유 PeriodicWork가 중복 누적되지 않는다.
        scheduler.ensureScheduled()
        scheduler.ensureScheduled()
        scheduler.ensureScheduled()

        val infos = workManager.getWorkInfosForUniqueWork(
            WorkManagerWidgetPeriodicScheduler.UNIQUE_WORK_NAME
        ).get()
        assertEquals(1, infos.size)
        val workInfo = infos.single()
        assertEquals(WorkInfo.State.ENQUEUED, workInfo.state)
        assertTrue(workInfo.tags.contains(WorkManagerWidgetPeriodicScheduler.WORK_TAG))
        assertEquals(NetworkType.NOT_REQUIRED, workInfo.constraints.requiredNetworkType)

        // 모든 위젯이 제거되면 고유 주기 작업이 취소된다.
        scheduler.cancelIfUnused()
        val afterCancel = workManager.getWorkInfosForUniqueWork(
            WorkManagerWidgetPeriodicScheduler.UNIQUE_WORK_NAME
        ).get()
        assertTrue(afterCancel.all { info -> info.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun periodicWorkerExecutesLocalRefreshWithoutNetworkCalls() = runBlocking {
        val worker = TestListenableWorkerBuilder<WidgetRefreshWorker>(context).build()
        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }

    @Test
    fun logoutImmediatelyClearsRoomAndTransitionsAllWidgetSizesToLoginRequired() = runBlocking {
        val storageCoordinator = SubjectStorageCoordinator(database)
        val timetableCache = RoomTimetableCache(database, storageCoordinator)
        val learningCache = RoomLearningCache(database)

        val ownerA = CacheScope.ownerKey("20240001")
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z")
        val evalNow = ZonedDateTime.of(2026, 11, 24, 9, 30, 0, 0, kst).toInstant() // 화요일 09:30 KST
        val dueAt = ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, kst).toInstant()
        val subject = Subject("데이터베이스-01")
        val session = ClassSession(
            subject = subject,
            dayOfWeek = DayOfWeek.TUESDAY,
            classroom = "정보과학관 21201",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(10, 15)
        )
        timetableCache.replace(
            scope = CacheScope(ownerA, 20262, 2026, "2학기", "timetable"),
            snapshot = TimetableSnapshot(
                semester = Semester(2026, "2학기", listOf(subject)),
                observations = listOf(
                    TimetableObservation(
                        subject = subject,
                        name = subject.nameAndSection,
                        day = DayOfWeek.TUESDAY,
                        period = "1",
                        periodTime = "09:00~10:15",
                        sourceTime = "화 09:00-10:15",
                        classroom = "정보과학관 21201",
                        session = session
                    )
                )
            ),
            attemptedAt = syncedAt,
            succeededAt = syncedAt
        )
        learningCache.save(
            scope = LearningIdentity.scope(ownerA, 20262, LearningQuery.TODO),
            state = LearningState(
                query = LearningQuery.TODO,
                status = LearningStatus.READY,
                entries = listOf(
                    LearningEntry(
                        courseId = 501,
                        sourceKey = "assignment:900",
                        item = LearningItem(
                            subject = subject,
                            title = "정규화 리포트",
                            itemType = LearningItemType.ASSIGNMENT,
                            dueAt = dueAt
                        ),
                        deadlines = LearningDeadlineCandidates(dueAt = dueAt.toString())
                    )
                ),
                succeededAt = syncedAt.toEpochMilli(),
                attemptedAt = syncedAt.toEpochMilli()
            ),
            completeCourses = setOf(501),
            courseIds = setOf(501),
            attemptedAt = syncedAt.toEpochMilli(),
            succeededAt = syncedAt.toEpochMilli()
        )

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val logoutRefreshCount = AtomicInteger(0)
        val semesterRepo = FakeSemesterRepository(SemesterSelectionState())
        val settingsRepo = FakeSettingsRepository(WidgetDisplaySettings.DEFAULT)
        lateinit var authRepo: AuthRepositoryImpl
        lateinit var widget: SsuScheduleWidget
        val refreshCoordinator = WidgetRefreshCoordinator(
            executeRefresh = { reason ->
                if (reason == WidgetRefreshReason.LOGOUT) {
                    logoutRefreshCount.incrementAndGet()
                }
                GlanceWidgetRefreshRequester(context, widget).refreshAllWidgets()
            },
            periodicScheduler = object : WidgetPeriodicRefreshScheduler {
                override fun ensureScheduled() = Unit
                override fun cancelIfUnused() = Unit
            },
            coordinatorScope = scope
        )

        authRepo = AuthRepositoryImpl(
            object : AuthDataSource {
                override fun login(
                    studentNumber: String,
                    password: String,
                    completion: (AuthFailure?) -> Unit
                ) = completion(null)

                override fun logout(completion: (Boolean) -> Unit) = completion(true)
            }
        ) { completion ->
            scope.launch {
                storageCoordinator.clearPersonalData()
                semesterRepo.mutableState.value = SemesterSelectionState()
                refreshCoordinator.requestImmediateLogoutCleanup()
                completion(true)
            }
        }

        val reader = RoomWidgetCacheReader(
            authRepository = authRepo,
            semesterRepository = semesterRepo,
            timetableSource = TimetableCacheReadOnlyAdapter(timetableCache),
            learningSource = LearningCacheReadOnlyAdapter(learningCache)
        )
        widget = SsuScheduleWidget(
            readerProvider = { reader },
            settingsProvider = { settingsRepo },
            nowProvider = { evalNow }
        )

        try {
            // 1. 로그인 후 복수 위젯 크기(소형·중형·대형) 모두 개인 수업·학습 요약 표시 확인
            authRepo.login("20240001", "synthetic-password")
            val activeSession = requireNotNull(authRepo.state.value.session)
            val term20262 = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
            semesterRepo.mutableState.value = SemesterSelectionState(
                session = activeSession,
                selected = term20262,
                selectionGeneration = 1L
            )

            for (tier in WidgetSizeTier.entries) {
                val summary = widget.loadWidgetUiState(context, sizeTier = tier, now = evalNow) as WidgetUiState.Summary
                assertEquals("데이터베이스-01", summary.classSection?.currentClasses?.single()?.subjectName)
                if (tier != WidgetSizeTier.SMALL) {
                    assertEquals("정규화 리포트", summary.learningSection?.items?.single()?.title)
                }
            }

            // 2. 로그아웃 시 즉시 개인정보 정리 및 위젯 갱신 요청이 수행되고, 모든 위젯 크기가 LoginRequired로 전환된다.
            authRepo.logout()
            // cleanup이 Main.immediate + IO를 거쳐 완료될 때까지 대기
            var waited = 0
            while ((authRepo.state.value.isCleaningUp || logoutRefreshCount.get() == 0) && waited < 100) {
                kotlinx.coroutines.delay(50)
                waited += 1
            }

            assertTrue("로그아웃 즉시 위젯 갱신 요청이 호출되어야 합니다.", logoutRefreshCount.get() >= 1)
            for (tier in WidgetSizeTier.entries) {
                val afterLogout = widget.loadWidgetUiState(context, sizeTier = tier, now = evalNow)
                assertEquals(WidgetUiState.LoginRequired, afterLogout)
                assertFalse(afterLogout.statusHeadline.contains("데이터베이스"))
                assertFalse(afterLogout.guidanceText.contains("정규화 리포트"))
            }

            // 3. 다른 계정 B 로그인 후에도 삭제된 A의 Room 캐시는 노출되지 않는다.
            authRepo.login("20240002", "synthetic-password")
            val sessionB = requireNotNull(authRepo.state.value.session)
            semesterRepo.mutableState.value = SemesterSelectionState(
                session = sessionB,
                selected = term20262,
                selectionGeneration = 2L
            )
            val stateForB = widget.loadWidgetUiState(context, sizeTier = WidgetSizeTier.LARGE, now = evalNow)
            assertTrue(stateForB is WidgetUiState.NoData)
        } finally {
            scope.cancel()
        }
    }

    private class FakeSemesterRepository(initial: SemesterSelectionState) : SemesterRepository {
        val mutableState = MutableStateFlow(initial)
        override val state: StateFlow<SemesterSelectionState> = mutableState
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) = Unit
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun beginRequest(scope: String): SemesterRequestContext? = null
        override suspend fun commitIfCurrent(
            context: SemesterRequestContext,
            commit: suspend () -> Unit
        ): Boolean = false
    }

    private class FakeSettingsRepository(initial: WidgetDisplaySettings) : WidgetSettingsRepository {
        private val snapshot = MutableStateFlow(WidgetDisplaySettingsSnapshot(initial))
        override fun observeSettings() = snapshot
        override suspend fun readSettings() = snapshot.value
        override suspend fun save(showClasses: Boolean, showLearning: Boolean): WidgetSettingsSaveResult {
            val next = WidgetDisplaySettings(showClasses, showLearning)
            snapshot.value = WidgetDisplaySettingsSnapshot(next)
            return WidgetSettingsSaveResult.Saved(next)
        }

        override suspend fun setOptionEnabled(
            option: WidgetDisplayOption,
            enabled: Boolean
        ): WidgetSettingsSaveResult {
            val current = snapshot.value.settings
            return save(
                showClasses = if (option == WidgetDisplayOption.CLASSES) enabled else current.showClasses,
                showLearning = if (option == WidgetDisplayOption.LEARNING) enabled else current.showLearning
            )
        }
    }
}
