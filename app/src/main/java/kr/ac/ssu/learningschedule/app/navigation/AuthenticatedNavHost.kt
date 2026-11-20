package kr.ac.ssu.learningschedule.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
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
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionContent
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionViewModel
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassDetailScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.LiveTimetableScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.LiveNoticeListScreen
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.appNoticeViewModel
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeRepository
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LiveLearningListScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuthenticatedNavHost(
    model: SemesterSelectionViewModel,
    onLogout: () -> Unit,
    timetableViewModel: TimetableViewModel? = null,
    homeClock: java.time.Clock = java.time.Clock.systemUTC(),
    noticeRepository: NoticeRepository? = null,
    learningViewModel: LearningListViewModel? = null
) {
    val uiState by model.uiState.collectAsStateWithLifecycle()
    val state = uiState.selection
    // Session key drops navigation and local pending choices on every new authentication generation.
    key(state.session) {
        if (state.selected == null) {
            Scaffold { padding ->
                Column(
                    Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("로그인 완료")
                    SemesterSelectionContent(uiState, model::refresh, model::select)
                    TextButton(onClick = onLogout) { Text("로그아웃") }
                }
            }
        } else {
            val timetableModel = timetableViewModel ?: appTimetableViewModel()
            val timetableState by timetableModel.uiState.collectAsStateWithLifecycle()
            val controller = rememberNavController()
            val openClass: (kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey) -> Unit = { key ->
                timetableModel.selectClass(key)?.let { token -> controller.navigate("class-detail/$token") }
            }
            val entry by controller.currentBackStackEntryAsState()
            val destination = AppDestination.entries.firstOrNull { it.route == entry?.destination?.route?.substringBefore("/") }
                ?: AppDestination.HOME
            Scaffold(
                topBar = {
                    TopAppBar(title = { Text(destination.title) }, navigationIcon = {
                        if (destination == AppDestination.SETTINGS || destination == AppDestination.CLASS_DETAIL) {
                            TextButton(onClick = { controller.popBackStack() }) { Text("뒤로") }
                        }
                    }, actions = {
                        if (destination != AppDestination.SETTINGS) {
                            TextButton(onClick = { controller.open(AppDestination.SETTINGS) }) { Text("설정") }
                        }
                    })
                },
                bottomBar = {
                    if (destination != AppDestination.SETTINGS) PrimaryNavigation(destination, AppDestination.TIMETABLE, controller)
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
                            onAllLearning = { controller.open(AppDestination.LEARNING) })
                    }
                    composable(AppDestination.SETTINGS.route) {
                        SettingsScreen(uiState, model::refresh, model::select, onLogout)
                    }
                    composable(AppDestination.TIMETABLE.route) {
                        LiveTimetableScreen(timetableModel, openClass)
                    }
                    composable("class-detail/{selectionToken}") { detailEntry ->
                        ClassDetailScreen(timetableState, detailEntry.arguments?.getString("selectionToken"))
                    }
                    composable(AppDestination.NOTICE.route) { LiveNoticeListScreen(appNoticeViewModel(noticeRepository)) }
                    composable(AppDestination.LEARNING.route) {
                        LiveLearningListScreen(learningViewModel ?: appLearningListViewModel())
                    }
                }
            }
        }
    }
}

@Composable
private fun appLearningListViewModel(): LearningListViewModel {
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
