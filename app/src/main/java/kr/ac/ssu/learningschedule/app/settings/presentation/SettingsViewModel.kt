package kr.ac.ssu.learningschedule.app.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.SaveWidgetDisplaySettingsUseCase

enum class WidgetSettingsFeedback {
    SAVED,
    MINIMUM_ONE_REQUIRED,
    SAVE_FAILED
}

data class WidgetSettingsUiState(
    val isLoaded: Boolean = false,
    val isSaving: Boolean = false,
    val settings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT,
    val readError: WidgetSettingsReadError? = null,
    val feedback: WidgetSettingsFeedback? = null
) {
    val showClasses: Boolean
        get() = settings.showClasses

    val showLearning: Boolean
        get() = settings.showLearning

    val isToggleInteractive: Boolean
        get() = isLoaded && !isSaving

    val isClassesLastEnabled: Boolean
        get() = settings.isLastEnabledOption(WidgetDisplayOption.CLASSES)

    val isLearningLastEnabled: Boolean
        get() = settings.isLastEnabledOption(WidgetDisplayOption.LEARNING)

    val readWarningMessage: String?
        get() = when (readError) {
            WidgetSettingsReadError.CORRUPTED_RECOVERED ->
                "저장된 위젯 설정이 손상되어 기본값(수업·학습 모두 표시)으로 복구했습니다."
            WidgetSettingsReadError.READ_FAILED ->
                "위젯 설정을 불러오지 못해 기본값(수업·학습 모두 표시)을 표시합니다."
            null -> null
        }

    val feedbackMessage: String?
        get() = when (feedback) {
            WidgetSettingsFeedback.SAVED ->
                "위젯 표시 설정을 저장했습니다."
            WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED ->
                "위젯 표시 항목은 최소 한 종류 이상 선택해야 합니다."
            WidgetSettingsFeedback.SAVE_FAILED ->
                "위젯 설정을 저장하지 못했습니다. 다시 시도해 주세요."
            null -> null
        }
}

/**
 * S08 설정 화면의 홈 위젯 표시 항목 토글 상태를 관리한다.
 *
 * - 변경 즉시 DataStore에 저장하고, 저장 성공 시 위젯 재평가를 요청한다.
 * - 마지막 활성 항목을 비활성화하려는 입력은 UI 단계에서 즉시 차단해 검증 안내를 표시하고,
 *   동시·연속 입력은 `isSaving` 가드와 저장소의 원자적 `edit`으로 이중 보호한다.
 */
class SettingsViewModel(
    private val repository: WidgetSettingsRepository,
    private val saveWidgetDisplaySettings: SaveWidgetDisplaySettingsUseCase
) : ViewModel() {

    private val mutableUiState = MutableStateFlow(WidgetSettingsUiState())
    val uiState: StateFlow<WidgetSettingsUiState> = mutableUiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observeSettings().collect { snapshot ->
                mutableUiState.update { current ->
                    current.copy(
                        isLoaded = true,
                        settings = snapshot.settings,
                        readError = snapshot.readError
                    )
                }
            }
        }
    }

    fun onShowClassesChanged(enabled: Boolean) {
        updateOption(
            option = WidgetDisplayOption.CLASSES,
            enabled = enabled
        )
    }

    fun onShowLearningChanged(enabled: Boolean) {
        updateOption(
            option = WidgetDisplayOption.LEARNING,
            enabled = enabled
        )
    }

    private fun updateOption(
        option: WidgetDisplayOption,
        enabled: Boolean
    ) {
        val current = mutableUiState.value
        if (!current.isLoaded || current.isSaving) {
            return
        }

        if (current.settings.isOptionEnabled(option) == enabled) {
            return
        }

        // UI 계층에서도 마지막 활성 항목의 해제를 차단해 두 토글이 모두 꺼진 상태가 되지 않게 한다.
        if (!enabled && current.settings.isLastEnabledOption(option)) {
            mutableUiState.update { state ->
                state.copy(feedback = WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED)
            }
            return
        }

        mutableUiState.update { state ->
            state.copy(
                isSaving = true,
                feedback = null
            )
        }

        viewModelScope.launch {
            try {
                val result = saveWidgetDisplaySettings.setOptionEnabled(
                    option = option,
                    enabled = enabled
                )
                applySaveResult(result)
            } finally {
                mutableUiState.update { state ->
                    if (state.isSaving) {
                        state.copy(isSaving = false)
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun applySaveResult(result: WidgetSettingsSaveResult) {
        when (result) {
            is WidgetSettingsSaveResult.Saved -> {
                mutableUiState.update { state ->
                    state.copy(
                        isLoaded = true,
                        isSaving = false,
                        settings = result.settings,
                        readError = null,
                        feedback = WidgetSettingsFeedback.SAVED
                    )
                }
            }
            is WidgetSettingsSaveResult.MinimumOneRequired -> {
                mutableUiState.update { state ->
                    state.copy(
                        isSaving = false,
                        settings = result.currentSettings,
                        feedback = WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED
                    )
                }
            }
            is WidgetSettingsSaveResult.SaveFailed -> {
                mutableUiState.update { state ->
                    // 저장 실패 직후 DataStore 재조회에 성공하거나 손상 복구된 경우 실제 저장소 값과 일치시킨다.
                    // 재조회마저 IO 오류(READ_FAILED)로 실패하면 마지막으로 확인된 상태를 유지하고 읽기 오류를 함께 표시한다.
                    val reconciledSettings = if (result.readError == WidgetSettingsReadError.READ_FAILED) {
                        state.settings
                    } else {
                        result.currentSettings
                    }
                    state.copy(
                        isSaving = false,
                        settings = reconciledSettings,
                        readError = result.readError ?: state.readError,
                        feedback = WidgetSettingsFeedback.SAVE_FAILED
                    )
                }
            }
        }
    }
}
