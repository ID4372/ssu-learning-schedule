package kr.ac.ssu.learningschedule.app.settings

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kr.ac.ssu.learningschedule.app.settings.presentation.DeadlinePolicyFeedback
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel
import kr.ac.ssu.learningschedule.app.settings.presentation.ThemeSettingsFeedback
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesReadError
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSnapshot
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarValidationError
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.core.preferences.domain.usecase.SaveAppPreferencesUseCase
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsAppPreferencesViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun themeAndDeadlinePolicySaveImmediatelyAndRestoreAcrossRecreation() = runTest {
        val prefsRepo = FakeAppPreferencesRepository()
        var refreshCount = 0
        val viewModel = createViewModel(prefsRepo) { refreshCount += 1 }
        advanceUntilIdle()

        assertTrue(viewModel.appPreferencesUiState.value.isLoaded)
        assertEquals(AppThemePreference.SYSTEM, viewModel.appPreferencesUiState.value.themePreference)
        assertEquals(DeadlineHealthBarPolicy.DEFAULT, viewModel.appPreferencesUiState.value.deadlinePolicy)

        viewModel.onThemeSelected(AppThemePreference.DARK)
        advanceUntilIdle()
        assertEquals(AppThemePreference.DARK, viewModel.appPreferencesUiState.value.themePreference)
        assertEquals(ThemeSettingsFeedback.SAVED, viewModel.appPreferencesUiState.value.themeFeedback)
        assertEquals(1, refreshCount)

        viewModel.onUrgentThresholdSelected(12)
        advanceUntilIdle()
        viewModel.onWarningThresholdSelected(48)
        advanceUntilIdle()
        viewModel.onMaxDurationSelected(240)
        advanceUntilIdle()

        assertEquals(DeadlineHealthBarPolicy(12, 48, 240), viewModel.appPreferencesUiState.value.deadlinePolicy)
        assertEquals(DeadlinePolicyFeedback.SAVED, viewModel.appPreferencesUiState.value.deadlineFeedback)
        assertEquals(4, refreshCount)

        // Recreate ViewModel to verify persisted restoration
        val recreated = createViewModel(prefsRepo) { refreshCount += 1 }
        advanceUntilIdle()
        assertEquals(AppThemePreference.DARK, recreated.appPreferencesUiState.value.themePreference)
        assertEquals(DeadlineHealthBarPolicy(12, 48, 240), recreated.appPreferencesUiState.value.deadlinePolicy)

        // Reset to default
        recreated.onResetDeadlinePolicy()
        advanceUntilIdle()
        assertEquals(DeadlineHealthBarPolicy.DEFAULT, recreated.appPreferencesUiState.value.deadlinePolicy)
        assertEquals(DeadlinePolicyFeedback.RESET_TO_DEFAULT, recreated.appPreferencesUiState.value.deadlineFeedback)
    }

    @Test
    fun invalidDeadlineRangeIsBlockedWithoutCallingRepository() = runTest {
        val prefsRepo = FakeAppPreferencesRepository()
        val viewModel = createViewModel(prefsRepo)
        advanceUntilIdle()

        // Default is 24 / 72 / 168. Selecting urgent = 72 violates urgent < warning.
        viewModel.onUrgentThresholdSelected(72)
        advanceUntilIdle()

        assertEquals(DeadlineHealthBarPolicy.DEFAULT, viewModel.appPreferencesUiState.value.deadlinePolicy)
        assertEquals(DeadlinePolicyFeedback.INVALID_RANGE, viewModel.appPreferencesUiState.value.deadlineFeedback)
        assertEquals(
            DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING,
            viewModel.appPreferencesUiState.value.deadlineValidationError
        )
        assertEquals(0, prefsRepo.writeAttempts)

        // Selecting maxDuration = 72 violates warning < maxDuration.
        viewModel.onMaxDurationSelected(72)
        advanceUntilIdle()
        assertEquals(
            DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION,
            viewModel.appPreferencesUiState.value.deadlineValidationError
        )
        assertEquals(0, prefsRepo.writeAttempts)
    }

    @Test
    fun themeAndDeadlineSaveFailuresDoNotShowFakeSuccessAndPreserveLastVerifiedState() = runTest {
        val prefsRepo = FakeAppPreferencesRepository(
            initial = AppPreferencesSnapshot(
                preferences = AppUserPreferences(
                    themePreference = AppThemePreference.LIGHT,
                    deadlineHealthBarPolicy = DeadlineHealthBarPolicy(12, 48, 120)
                )
            )
        )
        val viewModel = createViewModel(prefsRepo)
        advanceUntilIdle()

        prefsRepo.failWrites = true
        prefsRepo.failReadError = AppPreferencesReadError.READ_FAILED

        viewModel.onThemeSelected(AppThemePreference.DARK)
        advanceUntilIdle()
        assertEquals(AppThemePreference.LIGHT, viewModel.appPreferencesUiState.value.themePreference)
        assertEquals(ThemeSettingsFeedback.SAVE_FAILED, viewModel.appPreferencesUiState.value.themeFeedback)
        assertEquals(AppPreferencesReadError.READ_FAILED, viewModel.appPreferencesUiState.value.readError)

        viewModel.onMaxDurationSelected(240)
        advanceUntilIdle()
        assertEquals(DeadlineHealthBarPolicy(12, 48, 120), viewModel.appPreferencesUiState.value.deadlinePolicy)
        assertEquals(DeadlinePolicyFeedback.SAVE_FAILED, viewModel.appPreferencesUiState.value.deadlineFeedback)
    }

    @Test
    fun rapidInputsDuringInFlightSaveAreSafelyIgnored() = runTest {
        val prefsRepo = FakeAppPreferencesRepository()
        val gate = CompletableDeferred<Unit>()
        prefsRepo.saveGate = gate
        val viewModel = createViewModel(prefsRepo)
        advanceUntilIdle()

        viewModel.onThemeSelected(AppThemePreference.DARK)
        runCurrent()
        assertTrue(viewModel.appPreferencesUiState.value.isSavingTheme)
        assertFalse(viewModel.appPreferencesUiState.value.isThemeInteractive)

        viewModel.onThemeSelected(AppThemePreference.LIGHT)
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, prefsRepo.writeAttempts)
        assertEquals(AppThemePreference.DARK, viewModel.appPreferencesUiState.value.themePreference)
    }

    private fun createViewModel(
        prefsRepo: AppPreferencesRepository,
        onRefresh: () -> Unit = {}
    ): SettingsViewModel {
        val widgetRepo = StubWidgetSettingsRepository()
        return SettingsViewModel(
            repository = widgetRepo,
            saveWidgetDisplaySettings = SaveWidgetDisplaySettingsUseCase(widgetRepo, WidgetRefreshRequester { }),
            appPreferencesRepository = prefsRepo,
            saveAppPreferences = SaveAppPreferencesUseCase(prefsRepo, WidgetRefreshRequester { onRefresh() })
        )
    }

    private class StubWidgetSettingsRepository : WidgetSettingsRepository {
        private val flow = MutableStateFlow(WidgetDisplaySettingsSnapshot())
        override fun observeSettings(): Flow<WidgetDisplaySettingsSnapshot> = flow
        override suspend fun readSettings(): WidgetDisplaySettingsSnapshot = flow.value
        override suspend fun save(showClasses: Boolean, showLearning: Boolean): WidgetSettingsSaveResult =
            WidgetSettingsSaveResult.Saved(WidgetDisplaySettings(showClasses, showLearning))
        override suspend fun setOptionEnabled(option: WidgetDisplayOption, enabled: Boolean): WidgetSettingsSaveResult =
            WidgetSettingsSaveResult.Saved(WidgetDisplaySettings.DEFAULT)
    }

    private class FakeAppPreferencesRepository(
        initial: AppPreferencesSnapshot = AppPreferencesSnapshot()
    ) : AppPreferencesRepository {
        private val flow = MutableStateFlow(initial)
        var saveGate: CompletableDeferred<Unit>? = null
        var failWrites: Boolean = false
        var failReadError: AppPreferencesReadError? = null
        var writeAttempts: Int = 0

        override fun observePreferences(): Flow<AppPreferencesSnapshot> = flow
        override suspend fun readPreferences(): AppPreferencesSnapshot = flow.value

        override suspend fun updateTheme(theme: AppThemePreference): AppPreferencesSaveResult {
            writeAttempts += 1
            saveGate?.await()
            if (failWrites) {
                val fallback = if (failReadError != null) AppUserPreferences.DEFAULT else flow.value.preferences
                return AppPreferencesSaveResult.SaveFailed(fallback, failReadError)
            }
            val next = flow.value.preferences.copy(themePreference = theme)
            flow.value = AppPreferencesSnapshot(next, null)
            return AppPreferencesSaveResult.Saved(next)
        }

        override suspend fun updateDeadlinePolicy(
            urgentThresholdHours: Int,
            warningThresholdHours: Int,
            maxDurationHours: Int
        ): AppPreferencesSaveResult {
            writeAttempts += 1
            saveGate?.await()
            val error = DeadlineHealthBarPolicy.validate(urgentThresholdHours, warningThresholdHours, maxDurationHours)
            if (error != null) {
                return AppPreferencesSaveResult.InvalidPolicy(error, flow.value.preferences)
            }
            if (failWrites) {
                val fallback = if (failReadError != null) AppUserPreferences.DEFAULT else flow.value.preferences
                return AppPreferencesSaveResult.SaveFailed(fallback, failReadError)
            }
            val next = flow.value.preferences.copy(
                deadlineHealthBarPolicy = DeadlineHealthBarPolicy(
                    urgentThresholdHours,
                    warningThresholdHours,
                    maxDurationHours
                )
            )
            flow.value = AppPreferencesSnapshot(next, null)
            return AppPreferencesSaveResult.Saved(next)
        }

        override suspend fun resetDeadlinePolicy(): AppPreferencesSaveResult {
            return updateDeadlinePolicy(
                DeadlineHealthBarPolicy.DEFAULT_URGENT_THRESHOLD_HOURS,
                DeadlineHealthBarPolicy.DEFAULT_WARNING_THRESHOLD_HOURS,
                DeadlineHealthBarPolicy.DEFAULT_MAX_DURATION_HOURS
            )
        }
    }
}
