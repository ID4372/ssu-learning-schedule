package kr.ac.ssu.learningschedule.app.settings

import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.settings.presentation.DEADLINE_URGENT_DROPDOWN_DESCRIPTION
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsScreen
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel
import kr.ac.ssu.learningschedule.app.settings.presentation.THEME_DARK_OPTION_DESCRIPTION
import kr.ac.ssu.learningschedule.app.settings.presentation.THEME_LIGHT_OPTION_DESCRIPTION
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.datastore.DataStoreAppPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreWidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.preferences.data.repository.AppPreferencesRepositoryImpl
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.usecase.SaveAppPreferencesUseCase
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionUiState
import kr.ac.ssu.learningschedule.feature.widget.data.repository.WidgetSettingsRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsPreferencesUiTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun themeToggleAndDeadlinePolicyPreviewValidationAndResetWorkEndToEnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefsFile = File(context.cacheDir, "ui-app-prefs-${System.nanoTime()}.preferences_pb")
        val widgetFile = File(context.cacheDir, "ui-widget-prefs-${System.nanoTime()}.preferences_pb")
        val dataStoreJob = SupervisorJob()

        val appPrefsRepo = AppPreferencesRepositoryImpl(
            DataStoreAppPreferencesStore(
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(dataStoreJob + Dispatchers.IO),
                    produceFile = { prefsFile }
                )
            )
        )
        val widgetRepo = WidgetSettingsRepositoryImpl(
            DataStoreWidgetPreferencesStore(
                PreferenceDataStoreFactory.create(
                    scope = CoroutineScope(dataStoreJob + Dispatchers.IO),
                    produceFile = { widgetFile }
                )
            )
        )
        val viewModel = SettingsViewModel(
            repository = widgetRepo,
            saveWidgetDisplaySettings = SaveWidgetDisplaySettingsUseCase(widgetRepo, WidgetRefreshRequester { }),
            appPreferencesRepository = appPrefsRepo,
            saveAppPreferences = SaveAppPreferencesUseCase(appPrefsRepo, WidgetRefreshRequester { })
        )

        try {
            compose.setContent {
                val appPrefsState by viewModel.appPreferencesUiState.collectAsStateWithLifecycle()
                val widgetState by viewModel.uiState.collectAsStateWithLifecycle()
                val darkTheme = appPrefsState.themePreference.resolveDarkTheme(false)
                SsuScheduleTheme(
                    darkTheme = darkTheme,
                    deadlineHealthBarPolicy = appPrefsState.deadlinePolicy
                ) {
                    SettingsScreen(
                        uiState = SemesterSelectionUiState(),
                        onRefresh = {},
                        onApply = {},
                        appPreferencesState = appPrefsState,
                        onSelectTheme = viewModel::onThemeSelected,
                        onSelectUrgentHours = viewModel::onUrgentThresholdSelected,
                        onSelectWarningHours = viewModel::onWarningThresholdSelected,
                        onSelectMaxDurationHours = viewModel::onMaxDurationSelected,
                        onResetDeadlinePolicy = viewModel::onResetDeadlinePolicy,
                        widgetSettingsState = widgetState,
                        onToggleWidgetClasses = viewModel::onShowClassesChanged,
                        onToggleWidgetLearning = viewModel::onShowLearningChanged,
                        onLogout = {}
                    )
                }
            }

            compose.waitUntil(5_000) { viewModel.appPreferencesUiState.value.isLoaded }

            // 1. Light -> Dark -> Light switch
            val darkOption = compose.onNodeWithContentDescription(THEME_DARK_OPTION_DESCRIPTION)
            val lightOption = compose.onNodeWithContentDescription(THEME_LIGHT_OPTION_DESCRIPTION)

            darkOption.performScrollTo().performClick()
            compose.waitUntil(5_000) {
                !viewModel.appPreferencesUiState.value.isSavingTheme &&
                    viewModel.appPreferencesUiState.value.themePreference == AppThemePreference.DARK
            }
            darkOption.assertIsSelected()

            lightOption.performScrollTo().performClick()
            compose.waitUntil(5_000) {
                !viewModel.appPreferencesUiState.value.isSavingTheme &&
                    viewModel.appPreferencesUiState.value.themePreference == AppThemePreference.LIGHT
            }
            lightOption.assertIsSelected()

            // 2. Preview shows default 48h / 7일 · 약 29% 남음
            compose.onNodeWithText("48시간 / 7일 기준 · 약 29% 남음").performScrollTo().assertIsDisplayed()

            // 3. Selecting invalid urgent threshold (72h >= warning 72h) is blocked with inline validation error
            compose.onNodeWithContentDescription("$DEADLINE_URGENT_DROPDOWN_DESCRIPTION: 24시간")
                .performScrollTo()
                .performClick()
            // The warning-threshold selector already shows 72h; pick the opened menu item.
            compose.onAllNodesWithText("72시간").onLast().performClick()
            compose.waitForIdle()
            compose.onNodeWithText("빨강(임박) 기준은 노랑(주의) 기준보다 작아야 합니다.")
                .performScrollTo()
                .assertIsDisplayed()
            assertEquals(DeadlineHealthBarPolicy.DEFAULT, viewModel.appPreferencesUiState.value.deadlinePolicy)

            // 4. Selecting valid urgent threshold (48h) turns 48h preview into 임박
            compose.onNodeWithContentDescription("$DEADLINE_URGENT_DROPDOWN_DESCRIPTION: 24시간")
                .performScrollTo()
                .performClick()
            compose.onNodeWithText("48시간").performClick()
            compose.waitUntil(5_000) {
                !viewModel.appPreferencesUiState.value.isSavingDeadlinePolicy &&
                    viewModel.appPreferencesUiState.value.deadlinePolicy.urgentThresholdHours == 48
            }
            compose.onNodeWithText("임박").performScrollTo().assertIsDisplayed()

            // 5. Reset to default
            compose.onNodeWithText("기본 기준으로 되돌리기").performScrollTo().performClick()
            compose.waitUntil(5_000) {
                !viewModel.appPreferencesUiState.value.isSavingDeadlinePolicy &&
                    viewModel.appPreferencesUiState.value.deadlinePolicy == DeadlineHealthBarPolicy.DEFAULT
            }
            compose.onNodeWithText("주의").performScrollTo().assertIsDisplayed()
        } finally {
            viewModel.viewModelScope.cancel()
            runBlocking { dataStoreJob.cancelAndJoin() }
            prefsFile.delete()
            widgetFile.delete()
        }
    }
}
