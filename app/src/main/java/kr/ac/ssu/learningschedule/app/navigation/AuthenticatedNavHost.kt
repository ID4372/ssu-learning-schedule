package kr.ac.ssu.learningschedule.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kr.ac.ssu.learningschedule.app.SsuScheduleApplication
import kr.ac.ssu.learningschedule.app.home.presentation.HomeScreen
import kr.ac.ssu.learningschedule.app.home.presentation.RecentNoticesViewModel
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsScreen
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionContent
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionViewModel
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassDetailScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.LiveTimetableScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.LiveNoticeListScreen
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.appNoticeViewModel
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeRepository
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LiveLearningListScreen
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.*
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.CourseLink
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.ResolveCourseLinkUseCase

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthenticatedNavHost(
    model: SemesterSelectionViewModel,
    onLogout: () -> Unit,
    timetableViewModel: TimetableViewModel? = null,
    homeClock: java.time.Clock = java.time.Clock.systemUTC(),
    noticeRepository: NoticeRepository? = null,
    learningViewModel: LearningListViewModel? = null,
    learningDetailViewModel: LearningDetailViewModel? = null,
    settingsViewModel: SettingsViewModel? = null,
    pendingWidgetNavigation: PendingWidgetNavigation? = null,
    widgetNotice: String? = null,
    onClearPendingWidgetNavigation: () -> Unit = {},
    onWidgetNoticeChange: (String?) -> Unit = {}
) {
    val uiState by model.uiState.collectAsStateWithLifecycle()
    val state = uiState.selection
    // Session key drops navigation and local pending choices on every new authentication generation.
    key(state.session) {
        LaunchedEffect(pendingWidgetNavigation, state.session) {
            val pending = pendingWidgetNavigation ?: return@LaunchedEffect
            if (WidgetDeepLinkHandler.matchesAccountOwner(pending.request, state) == false) {
                onWidgetNoticeChange(WidgetDeepLinkHandler.ACCOUNT_MISMATCH_NOTICE)
                onClearPendingWidgetNavigation()
            }
        }
        if (state.selected == null) {
            Scaffold { padding ->
                Column(
                    Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("로그인 완료")
                    val gateNotice = widgetNotice ?: if (pendingWidgetNavigation != null) {
                        WidgetDeepLinkHandler.SEMESTER_REQUIRED_NOTICE
                    } else {
                        null
                    }
                    if (gateNotice != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = gateNotice,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (widgetNotice != null) {
                                TextButton(onClick = { onWidgetNoticeChange(null) }) {
                                    Text("닫기")
                                }
                            }
                        }
                    }
                    SemesterSelectionContent(uiState, model::refresh, model::select)
                    TextButton(onClick = onLogout) { Text("로그아웃") }
                }
            }
        } else {
            val timetableModel = timetableViewModel ?: appTimetableViewModel()
            val timetableState by timetableModel.uiState.collectAsStateWithLifecycle()
            val learningModel = learningViewModel ?: appLearningListViewModel()
            val detailModel = learningDetailViewModel ?: appLearningDetailViewModel(learningModel)
            val learningState by learningModel.uiState.collectAsStateWithLifecycle()
            val detailState by detailModel.uiState.collectAsStateWithLifecycle()
            val controller = rememberNavController()
            var selectionFailed by remember { mutableStateOf(false) }
            var cacheWaitTimedOut by remember(pendingWidgetNavigation?.sequence, state.selectionGeneration) {
                mutableStateOf(false)
            }
            var requestedTodoForSequence by remember(pendingWidgetNavigation?.sequence, state.selectionGeneration) {
                mutableStateOf<Long?>(null)
            }
            val openLearning: (kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry, LearningOrigin) -> Unit = { row, origin ->
                if (controller.currentDestination?.route?.startsWith("learning-detail/") != true) {
                    val token = detailModel.select(row, origin)
                    selectionFailed = token == null
                    if (token != null) {
                        onWidgetNoticeChange(null)
                        controller.navigate("learning-detail/$token") { launchSingleTop = true }
                    }
                }
            }
            val openClass: (kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey) -> Unit = { key ->
                timetableModel.selectClass(key)?.let { token ->
                    onWidgetNoticeChange(null)
                    controller.navigate("class-detail/$token")
                }
            }
            val entry by controller.currentBackStackEntryAsState()
            val destination = AppDestination.entries.firstOrNull { it.route == entry?.destination?.route?.substringBefore("/") }
                ?: AppDestination.HOME
            var previousRoute by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(entry) {
                if (previousRoute?.startsWith("learning-detail/") == true && destination in AppDestination.primaryDestinations) detailModel.clear()
                previousRoute = entry?.destination?.route
            }
            LaunchedEffect(pendingWidgetNavigation?.sequence, state.selectionGeneration) {
                if (pendingWidgetNavigation != null) {
                    cacheWaitTimedOut = false
                    delay(1_500L)
                    cacheWaitTimedOut = true
                }
            }
            LaunchedEffect(pendingWidgetNavigation, state, timetableState, learningState, cacheWaitTimedOut) {
                val pending = pendingWidgetNavigation ?: return@LaunchedEffect
                val liveLearningState = learningModel.currentState()
                when (val resolution = WidgetDeepLinkHandler.resolve(
                    request = pending.request,
                    selection = state,
                    timetableState = timetableState,
                    learningState = liveLearningState,
                    cacheWaitTimedOut = cacheWaitTimedOut
                )) {
                    WidgetDeepLinkResolution.Pending -> Unit
                    WidgetDeepLinkResolution.RequestLearningTodoRefresh -> {
                        if (requestedTodoForSequence != pending.sequence) {
                            requestedTodoForSequence = pending.sequence
                            learningModel.refresh(LearningQuery.TODO)
                        }
                    }
                    is WidgetDeepLinkResolution.OpenClassDetail -> {
                        detailModel.clear()
                        val token = timetableModel.selectClass(resolution.key)
                        if (token != null) {
                            selectionFailed = false
                            onWidgetNoticeChange(null)
                            controller.navigate(AppDestination.TIMETABLE.route) {
                                popUpTo(AppDestination.HOME.route) { inclusive = false }
                                launchSingleTop = true
                            }
                            controller.navigate("class-detail/$token") {
                                popUpTo(AppDestination.TIMETABLE.route) { inclusive = false }
                                launchSingleTop = true
                            }
                        } else {
                            onWidgetNoticeChange(WidgetDeepLinkHandler.CLASS_NOT_FOUND_NOTICE)
                            controller.navigate(AppDestination.TIMETABLE.route) {
                                popUpTo(AppDestination.HOME.route) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                        onClearPendingWidgetNavigation()
                    }
                    is WidgetDeepLinkResolution.OpenLearningDetail -> {
                        val token = detailModel.select(resolution.entry, LearningOrigin.LEARNING)
                        if (token != null) {
                            selectionFailed = false
                            onWidgetNoticeChange(null)
                            controller.navigate(AppDestination.LEARNING.route) {
                                popUpTo(AppDestination.HOME.route) { inclusive = false }
                                launchSingleTop = true
                            }
                            controller.navigate("learning-detail/$token") {
                                popUpTo(AppDestination.LEARNING.route) { inclusive = false }
                                launchSingleTop = true
                            }
                        } else {
                            onWidgetNoticeChange(WidgetDeepLinkHandler.LEARNING_NOT_FOUND_NOTICE)
                            controller.navigate(AppDestination.LEARNING.route) {
                                popUpTo(AppDestination.HOME.route) { inclusive = false }
                                launchSingleTop = true
                            }
                        }
                        onClearPendingWidgetNavigation()
                    }
                    WidgetDeepLinkResolution.OpenLearningList -> {
                        detailModel.clear()
                        selectionFailed = false
                        onWidgetNoticeChange(null)
                        controller.navigate(AppDestination.LEARNING.route) {
                            popUpTo(AppDestination.HOME.route) { inclusive = false }
                            launchSingleTop = true
                        }
                        onClearPendingWidgetNavigation()
                    }
                    WidgetDeepLinkResolution.OpenTimetable -> {
                        detailModel.clear()
                        selectionFailed = false
                        onWidgetNoticeChange(null)
                        controller.navigate(AppDestination.TIMETABLE.route) {
                            popUpTo(AppDestination.HOME.route) { inclusive = false }
                            launchSingleTop = true
                        }
                        onClearPendingWidgetNavigation()
                    }
                    is WidgetDeepLinkResolution.FallbackToTimetable -> {
                        detailModel.clear()
                        onWidgetNoticeChange(resolution.message)
                        controller.navigate(AppDestination.TIMETABLE.route) {
                            popUpTo(AppDestination.HOME.route) { inclusive = false }
                            launchSingleTop = true
                        }
                        onClearPendingWidgetNavigation()
                    }
                    is WidgetDeepLinkResolution.FallbackToLearning -> {
                        detailModel.clear()
                        onWidgetNoticeChange(resolution.message)
                        controller.navigate(AppDestination.LEARNING.route) {
                            popUpTo(AppDestination.HOME.route) { inclusive = false }
                            launchSingleTop = true
                        }
                        onClearPendingWidgetNavigation()
                    }
                    is WidgetDeepLinkResolution.Rejected -> {
                        onWidgetNoticeChange(resolution.message)
                        onClearPendingWidgetNavigation()
                    }
                }
            }
            LaunchedEffect(learningState, pendingWidgetNavigation) {
                if (pendingWidgetNavigation != null) return@LaunchedEffect
                detailModel.restore()?.let { token ->
                    val origin = detailModel.currentState(token).selection?.origin
                    controller.navigate(AppDestination.HOME.route) { popUpTo(AppDestination.HOME.route) { inclusive = true } }
                    if (origin == LearningOrigin.LEARNING) controller.open(AppDestination.LEARNING)
                    controller.navigate("learning-detail/$token")
                }
            }
            Scaffold(
                topBar = {
                    Column {
                        TopAppBar(title = { Text(destination.title) }, navigationIcon = {
                            if (destination == AppDestination.SETTINGS || destination == AppDestination.CLASS_DETAIL || destination == AppDestination.LEARNING_DETAIL) {
                                TextButton(onClick = {
                                    if (!controller.popBackStack()) controller.open(AppDestination.HOME)
                                }) { Text("뒤로") }
                            }
                        }, actions = {
                            if (destination != AppDestination.SETTINGS) {
                                SettingsNavigationButton(onClick = { controller.open(AppDestination.SETTINGS) })
                            }
                        })
                        if (selectionFailed) Text("항목이 변경되었거나 식별할 수 없습니다. 다시 조회한 뒤 선택해 주세요.")
                        if (widgetNotice != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = widgetNotice,
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                TextButton(onClick = { onWidgetNoticeChange(null) }) {
                                    Text("닫기")
                                }
                            }
                        }
                    }
                },
                bottomBar = {
                    if (destination != AppDestination.SETTINGS) PrimaryNavigation(destination,
                        if (destination == AppDestination.LEARNING_DETAIL) {
                            if (detailState.selection?.origin == LearningOrigin.HOME) AppDestination.HOME else AppDestination.LEARNING
                        } else AppDestination.TIMETABLE, controller)
                }
            ) { padding ->
                NavHost(controller, startDestination = AppDestination.HOME.route, modifier = Modifier.padding(padding)) {
                    composable(AppDestination.HOME.route) {
                        val recentModel = appRecentNoticesViewModel(noticeRepository)
                        val recentState by recentModel.uiState.collectAsStateWithLifecycle()
                        HomeScreen(selectedSemester = state.selected.displayName, timetable = timetableState,
                            onTimetable = { controller.open(AppDestination.TIMETABLE) }, onClass = openClass, clock = homeClock,
                            recentNotices = recentState, onRefreshNotices = recentModel::refresh,
                            onAllNotices = { controller.open(AppDestination.NOTICE) },
                            onAllLearning = { controller.open(AppDestination.LEARNING) },
                            learning = learningState.let { learningModel.currentState() },
                            onLearningItem = { openLearning(it, LearningOrigin.HOME) },
                            onRestoreLearning = if (detailModel.pendingQuery()?.let { it != learningState.snapshot.query } == true) {
                                { detailModel.refreshPending() }
                            } else null)
                    }
                    composable(AppDestination.SETTINGS.route) {
                        val widgetSettingsModel = settingsViewModel ?: appSettingsViewModel()
                        val widgetSettingsState by widgetSettingsModel.uiState.collectAsStateWithLifecycle()
                        val appPreferencesState by widgetSettingsModel.appPreferencesUiState.collectAsStateWithLifecycle()
                        SettingsScreen(
                            uiState = uiState,
                            onRefresh = model::refresh,
                            onApply = model::select,
                            appPreferencesState = appPreferencesState,
                            onSelectTheme = widgetSettingsModel::onThemeSelected,
                            onSelectUrgentHours = widgetSettingsModel::onUrgentThresholdSelected,
                            onSelectWarningHours = widgetSettingsModel::onWarningThresholdSelected,
                            onSelectMaxDurationHours = widgetSettingsModel::onMaxDurationSelected,
                            onResetDeadlinePolicy = widgetSettingsModel::onResetDeadlinePolicy,
                            widgetSettingsState = widgetSettingsState,
                            onToggleWidgetClasses = widgetSettingsModel::onShowClassesChanged,
                            onToggleWidgetLearning = widgetSettingsModel::onShowLearningChanged,
                            onLogout = onLogout
                        )
                    }
                    composable(AppDestination.TIMETABLE.route) {
                        LiveTimetableScreen(timetableModel, openClass)
                    }
                    composable("class-detail/{selectionToken}") { detailEntry ->
                        val token = detailEntry.arguments?.getString("selectionToken")
                        val context = LocalContext.current
                        ClassDetailScreen(
                            timetableState, token,
                            launchLink = { link -> timetableModel.isCurrentDetail(token) &&
                                ExternalLinkLauncher(context).open(link.url) },
                            courseOptions = classCourseOptions(timetableState, token, learningState),
                            refreshCourses = { learningModel.refresh() },
                            openCourse = { courseId ->
                                val current = learningModel.currentState()
                                val options = classCourseOptions(timetableState, token, current)
                                if (!timetableModel.isCurrentDetail(token) ||
                                    current.selection.session != timetableState.selection.session ||
                                    current.selection.selected?.lmsTermId != timetableState.selection.selected?.lmsTermId ||
                                    current.selection.selectionGeneration != timetableState.selection.selectionGeneration ||
                                    !current.canQuery || current.expired) false
                                else if (courseId == null) {
                                    ExternalLinkLauncher(context).open("https://canvas.ssu.ac.kr/")
                                } else if (options.none { it.id == courseId }) false
                                else {
                                    val link = ResolveCourseLinkUseCase().selectedCourse(courseId)
                                    link is CourseLink.Available && ExternalLinkLauncher(context).open(link.url)
                                }
                            }
                        )
                    }
                    composable(AppDestination.NOTICE.route) { LiveNoticeListScreen(appNoticeViewModel(noticeRepository)) }
                    composable(AppDestination.LEARNING.route) {
                        LiveLearningListScreen(learningModel, onItem = { openLearning(it, LearningOrigin.LEARNING) })
                    }
                    composable("learning-detail/{selectionToken}") { detailEntry ->
                        LearningDetailScreen(detailModel, detailEntry.arguments?.getString("selectionToken"), onList = {
                            detailModel.clear()
                            if (!controller.popBackStack(AppDestination.LEARNING.route, false)) {
                                controller.navigate(AppDestination.LEARNING.route) {
                                    popUpTo(AppDestination.HOME.route)
                                    launchSingleTop = true
                                }
                            }
                        })
                    }
                }
            }
        }
    }
}

@Composable
internal fun appLearningListViewModel(): LearningListViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(LearningListViewModel::class.java))
                return LearningListViewModel(application.learningRepository,
                    application.semesterRepository, application.authRepository) as T
            }
        }
    }
    return viewModel(factory = factory)
}

@Composable
internal fun appLearningDetailViewModel(list: LearningListViewModel): LearningDetailViewModel =
    viewModel(key = "learning-detail", initializer = {
        LearningDetailViewModel(list, createSavedStateHandle())
    })

@Composable
internal fun appRecentNoticesViewModel(repository: NoticeRepository? = null): RecentNoticesViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val source = repository ?: application.noticeRepository
    val factory = remember(source) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(RecentNoticesViewModel::class.java))
                return RecentNoticesViewModel(source) as T
            }
        }
    }
    return viewModel(factory = factory)
}


@Composable
internal fun appTimetableViewModel(): TimetableViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(TimetableViewModel::class.java))
                return TimetableViewModel(
                    application.timetableRepository, application.semesterRepository, application.authRepository) as T
            }
        }
    }
    return viewModel(factory = factory)
}

@Composable
internal fun appSettingsViewModel(): SettingsViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SettingsViewModel::class.java))
                return SettingsViewModel(
                    repository = application.widgetSettingsRepository,
                    saveWidgetDisplaySettings = application.saveWidgetDisplaySettingsUseCase,
                    appPreferencesRepository = application.appPreferencesRepository,
                    saveAppPreferences = application.saveAppPreferencesUseCase
                ) as T
            }
        }
    }
    return viewModel(factory = factory)
}
