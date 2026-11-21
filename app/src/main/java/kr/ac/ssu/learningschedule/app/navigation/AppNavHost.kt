package kr.ac.ssu.learningschedule.app.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kr.ac.ssu.learningschedule.BuildConfig
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kr.ac.ssu.learningschedule.app.SsuScheduleApplication
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginUiState
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionViewModel
import kr.ac.ssu.learningschedule.app.home.presentation.HomeScreen
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsScreen
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginScreen
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.LearningDetailScreen
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListScreen
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.NoticeListScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassDetailScreen
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableScreen

/**
 * Authenticated content is selected by process authentication state, never preview routes.
 * Release never registers the synthetic preview destinations.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AppNavHost(
    navController: NavHostController = rememberNavController(),
    isPreviewEnabled: Boolean = BuildConfig.DEBUG,
    loginViewModel: LoginViewModel = appLoginViewModel(),
    semesterViewModel: SemesterSelectionViewModel? = null,
    timetableViewModel: kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel? = null,
    noticeRepository: kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeRepository? = null,
    learningViewModel: kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel? = null,
    learningDetailViewModel: kr.ac.ssu.learningschedule.feature.learning.presentation.detail.LearningDetailViewModel? = null,
    settingsViewModel: kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel? = null
) {
    val uiState by loginViewModel.uiState.collectAsStateWithLifecycle()
    // Keep only minimal navigation intent outside the authenticated graph for reauthentication.
    val learningModel = learningViewModel ?: appLearningListViewModel()
    val learningDetailModel = learningDetailViewModel ?: appLearningDetailViewModel(learningModel)
    if (uiState.isAuthenticated) {
        AuthenticatedNavHost(semesterViewModel ?: appSemesterViewModel(), {
            learningDetailModel.clear()
            loginViewModel.logout()
        }, timetableViewModel, noticeRepository = noticeRepository, learningViewModel = learningModel,
            learningDetailViewModel = learningDetailModel, settingsViewModel = settingsViewModel)
    } else {
        PreviewNavHost(navController, isPreviewEnabled, uiState, loginViewModel)
    }
}

@Composable
private fun appSemesterViewModel(): SemesterSelectionViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SemesterSelectionViewModel::class.java))
                return SemesterSelectionViewModel(application.semesterRepository, application.authRepository) as T
            }
        }
    }
    return viewModel(factory = factory)
}

@Composable
private fun appLoginViewModel(): LoginViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(LoginViewModel::class.java))
                return LoginViewModel(application.authRepository) as T
            }
        }
    }
    return viewModel(factory = factory)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewNavHost(
    navController: NavHostController,
    isPreviewEnabled: Boolean,
    uiState: LoginUiState,
    loginViewModel: LoginViewModel
) {
    LaunchedEffect(uiState.generation, uiState.isLoading) {
        // Never restore a pre-logout route. Preview content itself contains no private data.
        val currentRoute = navController.currentDestination?.route
        // Recreating LOGIN while its request starts would discard the user's retry identity.
        if (uiState.generation > 0 && !uiState.isLoading &&
            currentRoute != null && currentRoute != AppDestination.LOGIN.route) {
            navController.navigate(AppDestination.LOGIN.route) {
                popUpTo(navController.graph.id) { inclusive = true }
                launchSingleTop = true
            }
        }
    }
    val canPreview = BuildConfig.DEBUG && isPreviewEnabled
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route
    val destination = AppDestination.entries.firstOrNull { entry -> entry.route == route }
        ?: AppDestination.LOGIN
    val isPreview = canPreview && destination != AppDestination.LOGIN
    val isPrimary = destination in AppDestination.primaryDestinations

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(destination.title) },
                    navigationIcon = {
                        if (isPreview && !isPrimary) {
                            TextButton(onClick = { navController.popBackStack() }) { Text("뒤로") }
                        }
                    },
                    actions = {
                        if (isPreview && destination != AppDestination.SETTINGS) {
                            TextButton(onClick = { navController.open(AppDestination.SETTINGS) }) {
                                Text("설정")
                            }
                        }
                    }
                )
                if (isPreview) {
                    Text(
                        "화면 이동 미리보기 · 미인증 · 데이터 미조회",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.labelMedium
                    )
                    TextButton(onClick = {
                        navController.popBackStack(AppDestination.LOGIN.route, inclusive = false)
                    }) { Text("미리보기 종료") }
                }
            }
        },
        bottomBar = {
            if (isPreview && destination != AppDestination.SETTINGS) {
                val parentRoute = navController.previousBackStackEntry?.destination?.route
                val selected = AppDestination.entries.firstOrNull { entry -> entry.route == parentRoute }
                PrimaryNavigation(destination, selected, navController)
            }
        }
    ) { contentPadding ->
        NavHost(
            navController = navController,
            startDestination = AppDestination.LOGIN.route,
            modifier = Modifier.padding(contentPadding)
        ) {
            composable(AppDestination.LOGIN.route) {
                LoginScreen(
                    uiState = uiState,
                    onLogin = loginViewModel::login,
                    onLogout = loginViewModel::logout,
                    onOpenPreview = if (canPreview) {
                        { navController.open(AppDestination.HOME) }
                    } else {
                        null
                    }
                )
            }
            if (canPreview) {
                composable(AppDestination.HOME.route) {
                    HomeScreen(
                        onPreviewClass = { navController.open(AppDestination.CLASS_DETAIL) },
                        onPreviewLearning = { navController.open(AppDestination.LEARNING_DETAIL) }
                    )
                }
                composable(AppDestination.TIMETABLE.route) {
                    TimetableScreen(onPreviewClass = { navController.open(AppDestination.CLASS_DETAIL) })
                }
                composable(AppDestination.CLASS_DETAIL.route) { ClassDetailScreen() }
                composable(AppDestination.LEARNING.route) {
                    LearningListScreen(onPreviewItem = { navController.open(AppDestination.LEARNING_DETAIL) })
                }
                composable(AppDestination.LEARNING_DETAIL.route) { LearningDetailScreen() }
                composable(AppDestination.NOTICE.route) { NoticeListScreen() }
                composable(AppDestination.SETTINGS.route) { SettingsScreen() }
            }
        }
    }
}

@Composable
internal fun PrimaryNavigation(
    destination: AppDestination,
    parent: AppDestination?,
    navController: NavHostController
) {
    val selected = when (destination) {
        AppDestination.CLASS_DETAIL, AppDestination.LEARNING_DETAIL -> parent
        else -> destination
    }
    NavigationBar {
        for (primary in AppDestination.primaryDestinations) {
            NavigationBarItem(
                selected = primary == selected,
                onClick = { navController.openPrimary(primary) },
                icon = { Text(primary.title.take(1)) },
                label = { Text(primary.title) }
            )
        }
    }
}

internal fun NavHostController.open(destination: AppDestination) {
    navigate(destination.route) { launchSingleTop = true }
}

/**
 * 미리보기 스택은 S01 → S02 → 현재 탭 → 상세 순서로 한정한다.
 * 탭 전환 시 상세/이전 탭을 제거해 뒤로 가기가 오래된 탭을 순회하지 않도록 한다.
 * 아직 보존할 탭별 조회 상태가 없어 saveState/restoreState는 사용하지 않는다.
 */
private fun NavHostController.openPrimary(destination: AppDestination) {
    navigate(destination.route) {
        popUpTo(AppDestination.HOME.route) { inclusive = false }
        launchSingleTop = true
    }
}
