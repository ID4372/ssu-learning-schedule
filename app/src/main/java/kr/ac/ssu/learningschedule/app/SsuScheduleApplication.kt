package kr.ac.ssu.learningschedule.app

import android.app.Application
import android.content.Intent
import androidx.room.Room
import kr.ac.ssu.learningschedule.core.database.AppDatabase
import kr.ac.ssu.learningschedule.core.database.MIGRATION_2_3
import kr.ac.ssu.learningschedule.core.database.MIGRATION_5_6
import kr.ac.ssu.learningschedule.core.database.MIGRATION_4_5
import kr.ac.ssu.learningschedule.core.database.MIGRATION_3_4
import kr.ac.ssu.learningschedule.core.database.MIGRATION_1_2
import kr.ac.ssu.learningschedule.core.integration.notice.PublicNoticeClient
import kr.ac.ssu.learningschedule.feature.notice.data.cache.RoomNoticeCache
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeRepository
import kr.ac.ssu.learningschedule.core.database.SubjectStorageCoordinator
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.datastore.AppPreferencesCorruptionTracker
import kr.ac.ssu.learningschedule.core.datastore.DataStoreAppPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreWidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesCorruptionTracker
import kr.ac.ssu.learningschedule.core.datastore.appPreferencesCorruptionHandler
import kr.ac.ssu.learningschedule.core.datastore.widgetPreferencesCorruptionHandler
import kr.ac.ssu.learningschedule.core.preferences.data.repository.AppPreferencesRepositoryImpl
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.core.preferences.domain.usecase.SaveAppPreferencesUseCase
import kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway
import kr.ac.ssu.learningschedule.feature.account.data.integration.LmsAuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.data.repository.SharedPreferencesPendingLogoutCheckpoint
import kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.learning.data.cache.RoomLearningCache
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.LmsTimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshEventObserver
import kr.ac.ssu.learningschedule.feature.widget.data.LearningCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.data.RoomWidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.data.TimetableCacheReadOnlyAdapter
import kr.ac.ssu.learningschedule.feature.widget.data.repository.WidgetSettingsRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import kr.ac.ssu.learningschedule.feature.widget.presentation.GlanceWidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetActionFactory
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetDependencyProvider
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetInstanceChecker
import kr.ac.ssu.learningschedule.feature.widget.worker.WorkManagerWidgetPeriodicScheduler

private val Application.selectedSemesterDataStore by preferencesDataStore(name = "selected_semester")
private val widgetSettingsCorruptionTracker = WidgetPreferencesCorruptionTracker()
// `DataStoreSelectedSemesterStore`는 학기 저장·로그아웃 시 clear()를 호출하므로
// 비민감 위젯 표시 설정은 별도 Preferences DataStore 파일로 분리한다.
private val Application.widgetDisplaySettingsDataStore by preferencesDataStore(
    name = DataStoreWidgetPreferencesStore.DATASTORE_NAME,
    corruptionHandler = widgetPreferencesCorruptionHandler(widgetSettingsCorruptionTracker)
)
private val appPreferencesCorruptionTracker = AppPreferencesCorruptionTracker()
// 테마 및 마감 체력바 기준 등 비민감 공통 UI 설정을 학기/위젯 설정과 독립된 DataStore 파일로 분리한다.
private val Application.appUserPreferencesDataStore by preferencesDataStore(
    name = DataStoreAppPreferencesStore.DATASTORE_NAME,
    corruptionHandler = appPreferencesCorruptionHandler(appPreferencesCorruptionTracker)
)

class SsuScheduleApplication : Application(), WidgetDependencyProvider {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lmsGateway by lazy {
        DefaultLmsGateway(applicationScope, sessionStore)
    }
    private val database by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "school-cache.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
    }
    val noticeRepository: NoticeRepository by lazy {
        NoticeRepositoryImpl(NoticeRemoteDataSource(PublicNoticeClient()), cache = RoomNoticeCache(database))
    }
    private val subjectStorage by lazy { SubjectStorageCoordinator(database) }
    private val timetableCache by lazy { RoomTimetableCache(database, subjectStorage) }
    private val learningCache by lazy { RoomLearningCache(database) }
    val timetableRepository by lazy {
        TimetableRepositoryImpl(
            authRepository, semesterRepository,
            LmsTimetableRemoteDataSource(lmsGateway, ::isNetworkAvailable),
            applicationScope, cache = timetableCache,
            onCacheCommitted = {
                widgetRefreshCoordinator.enqueueRefresh(WidgetRefreshReason.TIMETABLE_CACHE_UPDATED)
            }
        )
    }
    private val lmsSource by lazy { LmsAuthDataSource(::isNetworkAvailable, lmsGateway) }
    val learningRepository: kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningRepository by lazy {
        kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl(
            authRepository, semesterRepository,
            kr.ac.ssu.learningschedule.feature.learning.data.remote.LmsLearningRemoteDataSource(
                lmsGateway, ::isNetworkAvailable),
            applicationScope, cache = learningCache,
            onCacheCommitted = {
                widgetRefreshCoordinator.enqueueRefresh(WidgetRefreshReason.LEARNING_CACHE_UPDATED)
            }
        )
    }
    override val widgetCacheReader: WidgetCacheReader by lazy {
        RoomWidgetCacheReader(
            authRepository = authRepository,
            semesterRepository = semesterRepository,
            timetableSource = TimetableCacheReadOnlyAdapter(timetableCache),
            learningSource = LearningCacheReadOnlyAdapter(learningCache)
        )
    }
    override val widgetSettingsRepository: WidgetSettingsRepository by lazy {
        WidgetSettingsRepositoryImpl(
            DataStoreWidgetPreferencesStore(
                dataStore = widgetDisplaySettingsDataStore,
                corruptionTracker = widgetSettingsCorruptionTracker
            )
        )
    }
    override val appPreferencesRepository: AppPreferencesRepository by lazy {
        AppPreferencesRepositoryImpl(
            DataStoreAppPreferencesStore(
                dataStore = appUserPreferencesDataStore,
                corruptionTracker = appPreferencesCorruptionTracker
            )
        )
    }
    val saveAppPreferencesUseCase: SaveAppPreferencesUseCase by lazy {
        SaveAppPreferencesUseCase(
            repository = appPreferencesRepository,
            refreshRequester = widgetRefreshCoordinator
        )
    }
    private val glanceWidgetRefreshRequester by lazy {
        GlanceWidgetRefreshRequester(applicationContext)
    }
    private val widgetPeriodicRefreshScheduler by lazy {
        WorkManagerWidgetPeriodicScheduler(applicationContext)
    }
    override val widgetRefreshCoordinator: WidgetRefreshCoordinator by lazy {
        WidgetRefreshCoordinator(
            executeRefresh = { glanceWidgetRefreshRequester.refreshAllWidgets() },
            periodicScheduler = widgetPeriodicRefreshScheduler,
            coordinatorScope = applicationScope
        )
    }
    private val widgetRefreshEventObserver by lazy {
        WidgetRefreshEventObserver(
            authRepository = authRepository,
            semesterRepository = semesterRepository,
            coordinator = widgetRefreshCoordinator,
            scope = applicationScope
        )
    }
    val widgetRefreshRequester: WidgetRefreshRequester
        get() = widgetRefreshCoordinator
    val saveWidgetDisplaySettingsUseCase: SaveWidgetDisplaySettingsUseCase by lazy {
        SaveWidgetDisplaySettingsUseCase(
            repository = widgetSettingsRepository,
            refreshRequester = widgetRefreshCoordinator
        )
    }
    // One process-local session owner; recreation never creates a second LMS caller.
    private val sessionStore by lazy { kr.ac.ssu.learningschedule.core.integration.lms.EncryptedSessionStore(this) }

    val authRepository: AuthRepositoryImpl by lazy {
        AuthRepositoryImpl(
            source = lmsSource,
            clearPersonalData = { completion ->
                applicationScope.launch {
                    val success = try {
                        sessionStore.clear()
                        semesterRepository.clearForLogout { subjectStorage.clearPersonalData() }
                        true
                    } catch (_: Exception) {
                        false
                    } finally {
                        // 개인 캐시 삭제 이후 즉시 Glance 위젯을 비개인정보 상태(LoginRequired)로 갱신 요청한다.
                        widgetRefreshCoordinator.requestImmediateLogoutCleanup()
                    }
                    completion(success)
                }
            },
            pendingLogoutCheckpoint = SharedPreferencesPendingLogoutCheckpoint(
                getSharedPreferences(SharedPreferencesPendingLogoutCheckpoint.PREFERENCES_NAME, MODE_PRIVATE)
            )
        )
    }

    val semesterRepository: SemesterRepositoryImpl by lazy {
        SemesterRepositoryImpl(
            authRepository, lmsSource, DataStoreSelectedSemesterStore(selectedSemesterDataStore), applicationScope
        )
    }

    override fun createWidgetDeepLinkIntent(request: WidgetDeepLinkRequest): Intent {
        return WidgetActionFactory.createLaunchIntent(
            context = this,
            targetActivity = MainActivity::class.java,
            request = request
        )
    }

    override fun onCreate() {
        super.onCreate()
        widgetRefreshEventObserver.start()
        // A process can die after Room cleanup but before the selected semester DataStore
        // is erased. Complete the durable pending logout before a new login is possible.
        authRepository.resumeInterruptedCleanup()
        authRepository.restoreSession()
        if (hasInstalledWidgets()) {
            widgetRefreshCoordinator.onWidgetsActive()
        }
    }

    private fun hasInstalledWidgets(): Boolean =
        WidgetInstanceChecker.hasAnyInstalledWidgets(this)

    private fun isNetworkAvailable(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
