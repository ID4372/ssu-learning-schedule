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
import kr.ac.ssu.learningschedule.app.settings.presentation.SettingsViewModel
import kr.ac.ssu.learningschedule.app.settings.presentation.WidgetSettingsFeedback
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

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
    fun togglesSaveImmediatelyTriggerRefreshAndRestoreOnScreenReentry() = runTest {
        val repository = FakeWidgetSettingsRepository()
        var refreshRequests = 0
        val useCase = SaveWidgetDisplaySettingsUseCase(
            repository = repository,
            refreshRequester = WidgetRefreshRequester { refreshRequests += 1 }
        )

        val firstViewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()

        assertTrue(firstViewModel.uiState.value.isLoaded)
        assertTrue(firstViewModel.uiState.value.showClasses)
        assertTrue(firstViewModel.uiState.value.showLearning)

        firstViewModel.onShowClassesChanged(false)
        advanceUntilIdle()

        assertFalse(firstViewModel.uiState.value.showClasses)
        assertTrue(firstViewModel.uiState.value.showLearning)
        assertEquals(WidgetSettingsFeedback.SAVED, firstViewModel.uiState.value.feedback)
        assertEquals(1, refreshRequests)

        // 화면 재진입(새 ViewModel 생성) 시 저장된 설정이 그대로 복원된다.
        val reenteredViewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()
        assertFalse(reenteredViewModel.uiState.value.showClasses)
        assertTrue(reenteredViewModel.uiState.value.showLearning)
        assertTrue(reenteredViewModel.uiState.value.isLearningLastEnabled)
    }

    @Test
    fun disablingLastActiveToggleIsBlockedInUiWithoutCallingRepositoryOrRefresh() = runTest {
        val repository = FakeWidgetSettingsRepository(
            initial = WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings(showClasses = true, showLearning = false)
            )
        )
        var refreshRequests = 0
        val useCase = SaveWidgetDisplaySettingsUseCase(
            repository = repository,
            refreshRequester = WidgetRefreshRequester { refreshRequests += 1 }
        )

        val viewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()

        viewModel.onShowClassesChanged(false)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showClasses)
        assertFalse(viewModel.uiState.value.showLearning)
        assertEquals(WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED, viewModel.uiState.value.feedback)
        assertEquals(0, repository.writeAttempts)
        assertEquals(0, refreshRequests)
    }

    @Test
    fun rapidInputDuringInFlightSaveIsIgnoredSafely() = runTest {
        val repository = FakeWidgetSettingsRepository()
        val gate = CompletableDeferred<Unit>()
        repository.saveGate = gate

        var refreshRequests = 0
        val useCase = SaveWidgetDisplaySettingsUseCase(
            repository = repository,
            refreshRequester = WidgetRefreshRequester { refreshRequests += 1 }
        )

        val viewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()

        viewModel.onShowClassesChanged(false)
        runCurrent()
        assertTrue(viewModel.uiState.value.isSaving)
        assertFalse(viewModel.uiState.value.isToggleInteractive)

        // 저장 진행 중에 반대 토글을 비활성화하려는 빠른 연속 입력은 무시된다.
        viewModel.onShowLearningChanged(false)
        runCurrent()

        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSaving)
        assertFalse(viewModel.uiState.value.showClasses)
        assertTrue(viewModel.uiState.value.showLearning)
        assertEquals(1, repository.writeAttempts)
        assertEquals(1, refreshRequests)
    }

    @Test
    fun readErrorAndSaveFailureAreSurfacedWithoutHidingAndClearAfterRecoverySave() = runTest {
        val repository = FakeWidgetSettingsRepository(
            initial = WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings.DEFAULT,
                readError = WidgetSettingsReadError.CORRUPTED_RECOVERED
            )
        )
        var refreshRequests = 0
        val useCase = SaveWidgetDisplaySettingsUseCase(
            repository = repository,
            refreshRequester = WidgetRefreshRequester { refreshRequests += 1 }
        )

        val viewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()

        assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, viewModel.uiState.value.readError)
        assertNotNull(viewModel.uiState.value.readWarningMessage)

        repository.failWrites = true
        viewModel.onShowLearningChanged(false)
        advanceUntilIdle()

        assertEquals(WidgetSettingsFeedback.SAVE_FAILED, viewModel.uiState.value.feedback)
        assertTrue(viewModel.uiState.value.showClasses)
        assertTrue(viewModel.uiState.value.showLearning)
        assertEquals(0, refreshRequests)

        repository.failWrites = false
        viewModel.onShowLearningChanged(false)
        advanceUntilIdle()

        assertEquals(WidgetSettingsFeedback.SAVED, viewModel.uiState.value.feedback)
        assertNull(viewModel.uiState.value.readError)
        assertTrue(viewModel.uiState.value.showClasses)
        assertFalse(viewModel.uiState.value.showLearning)
        assertEquals(1, refreshRequests)
    }

    @Test
    fun saveFailureWithReadFailurePreservesLastVerifiedStateAndSurfacesReadError() = runTest {
        val repository = FakeWidgetSettingsRepository(
            initial = WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings(showClasses = true, showLearning = false)
            )
        )
        var refreshRequests = 0
        val useCase = SaveWidgetDisplaySettingsUseCase(
            repository = repository,
            refreshRequester = WidgetRefreshRequester { refreshRequests += 1 }
        )

        val viewModel = SettingsViewModel(repository, useCase)
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.showClasses)
        assertFalse(viewModel.uiState.value.showLearning)

        // 저장 실패 직후 재조회마저 IO 오류(READ_FAILED)로 실패해도 기본값(true, true)으로
        // 몰래 바뀌지 않고 마지막 확인 상태(true, false)를 유지하며 저장·읽기 오류를 모두 알린다.
        repository.failWrites = true
        repository.failWriteReadError = WidgetSettingsReadError.READ_FAILED
        viewModel.onShowLearningChanged(true)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showClasses)
        assertFalse(viewModel.uiState.value.showLearning)
        assertEquals(WidgetSettingsFeedback.SAVE_FAILED, viewModel.uiState.value.feedback)
        assertEquals(WidgetSettingsReadError.READ_FAILED, viewModel.uiState.value.readError)
        assertEquals(0, refreshRequests)
    }

    private class FakeWidgetSettingsRepository(
        initial: WidgetDisplaySettingsSnapshot = WidgetDisplaySettingsSnapshot()
    ) : WidgetSettingsRepository {
        private val flow = MutableStateFlow(initial)
        var saveGate: CompletableDeferred<Unit>? = null
        var failWrites: Boolean = false
        var failWriteReadError: WidgetSettingsReadError? = null
        var writeAttempts: Int = 0

        override fun observeSettings(): Flow<WidgetDisplaySettingsSnapshot> = flow

        override suspend fun readSettings(): WidgetDisplaySettingsSnapshot = flow.value

        override suspend fun save(
            showClasses: Boolean,
            showLearning: Boolean
        ): WidgetSettingsSaveResult {
            writeAttempts += 1
            saveGate?.await()
            if (!showClasses && !showLearning) {
                return WidgetSettingsSaveResult.MinimumOneRequired(flow.value.settings)
            }
            if (failWrites) {
                val fallback = if (failWriteReadError != null) WidgetDisplaySettings.DEFAULT else flow.value.settings
                return WidgetSettingsSaveResult.SaveFailed(fallback, failWriteReadError)
            }
            val next = WidgetDisplaySettings(showClasses, showLearning)
            flow.value = WidgetDisplaySettingsSnapshot(settings = next, readError = null)
            return WidgetSettingsSaveResult.Saved(next)
        }

        override suspend fun setOptionEnabled(
            option: WidgetDisplayOption,
            enabled: Boolean
        ): WidgetSettingsSaveResult {
            writeAttempts += 1
            saveGate?.await()
            val current = flow.value.settings
            val nextClasses = if (option == WidgetDisplayOption.CLASSES) enabled else current.showClasses
            val nextLearning = if (option == WidgetDisplayOption.LEARNING) enabled else current.showLearning
            if (!nextClasses && !nextLearning) {
                return WidgetSettingsSaveResult.MinimumOneRequired(current)
            }
            if (failWrites) {
                val fallback = if (failWriteReadError != null) WidgetDisplaySettings.DEFAULT else current
                return WidgetSettingsSaveResult.SaveFailed(fallback, failWriteReadError)
            }
            val next = WidgetDisplaySettings(nextClasses, nextLearning)
            flow.value = WidgetDisplaySettingsSnapshot(settings = next, readError = null)
            return WidgetSettingsSaveResult.Saved(next)
        }
    }
}
