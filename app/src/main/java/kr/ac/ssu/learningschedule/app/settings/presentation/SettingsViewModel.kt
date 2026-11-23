package kr.ac.ssu.learningschedule.app.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesReadError
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarValidationError
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.InMemoryAppPreferencesRepository
import kr.ac.ssu.learningschedule.core.preferences.domain.usecase.SaveAppPreferencesUseCase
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

enum class ThemeSettingsFeedback {
    SAVED,
    SAVE_FAILED
}

enum class DeadlinePolicyFeedback {
    SAVED,
    RESET_TO_DEFAULT,
    INVALID_RANGE,
    SAVE_FAILED
}

data class AppPreferencesUiState(
    val isLoaded: Boolean = false,
    val isSavingTheme: Boolean = false,
    val isSavingDeadlinePolicy: Boolean = false,
    val preferences: AppUserPreferences = AppUserPreferences.DEFAULT,
    val readError: AppPreferencesReadError? = null,
    val themeFeedback: ThemeSettingsFeedback? = null,
    val deadlineFeedback: DeadlinePolicyFeedback? = null,
    val deadlineValidationError: DeadlineHealthBarValidationError? = null
) {
    val themePreference: AppThemePreference
        get() = preferences.themePreference

    val deadlinePolicy: DeadlineHealthBarPolicy
        get() = preferences.deadlineHealthBarPolicy

    val isThemeInteractive: Boolean
        get() = isLoaded && !isSavingTheme

    val isDeadlinePolicyInteractive: Boolean
        get() = isLoaded && !isSavingDeadlinePolicy

    val isDefaultDeadlinePolicy: Boolean
        get() = deadlinePolicy == DeadlineHealthBarPolicy.DEFAULT

    val readWarningMessage: String?
        get() = when (readError) {
            AppPreferencesReadError.CORRUPTED_RECOVERED ->
                "저장된 화면·마감 설정이 손상되어 기본값으로 복구했습니다."
            AppPreferencesReadError.READ_FAILED ->
                "화면·마감 설정을 불러오지 못해 기본값을 표시합니다."
            null -> null
        }

    val themeFeedbackMessage: String?
        get() = when (themeFeedback) {
            ThemeSettingsFeedback.SAVED -> "화면 테마를 저장했습니다."
            ThemeSettingsFeedback.SAVE_FAILED -> "화면 테마를 저장하지 못했습니다. 다시 시도해 주세요."
            null -> null
        }

    val deadlineFeedbackMessage: String?
        get() = when (deadlineFeedback) {
            DeadlinePolicyFeedback.SAVED -> "마감 체력바 기준을 저장했습니다."
            DeadlinePolicyFeedback.RESET_TO_DEFAULT -> "마감 체력바 기준을 기본값(24시간 · 72시간 · 7일)으로 되돌렸습니다."
            DeadlinePolicyFeedback.INVALID_RANGE -> when (deadlineValidationError) {
                DeadlineHealthBarValidationError.NON_POSITIVE_VALUE ->
                    "마감 기준은 0보다 큰 값이어야 합니다."
                DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING ->
                    "빨강(임박) 기준은 노랑(주의) 기준보다 작아야 합니다."
                DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION ->
                    "노랑(주의) 기준은 체력바 최대 기간보다 작아야 합니다."
                DeadlineHealthBarValidationError.EXCEEDS_MAX_SUPPORTED_DURATION ->
                    "체력바 최대 기간이 허용 범위를 초과했습니다."
                null -> "0 < 임박 < 주의 < 최대 기간 순서를 만족해야 합니다."
            }
            DeadlinePolicyFeedback.SAVE_FAILED -> "마감 체력바 기준을 저장하지 못했습니다. 마지막 저장 값을 유지합니다."
            null -> null
        }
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
 * S08 설정 화면의 홈 위젯 표시 항목 토글 및 공통 UI 설정(테마·마감 체력바 기준)을 관리한다.
 *
 * - 변경 즉시 DataStore에 저장하고, 저장 성공 시 위젯 재평가를 요청한다.
 * - 마지막 활성 위젯 항목 해제 및 잘못된 마감 기준 범위는 UI와 저장소 양쪽에서 차단한다.
 * - 저장 실패 시 가짜 성공 상태를 노출하지 않고 마지막 확인 상태로 정합성을 유지한다.
 */
class SettingsViewModel(
    private val repository: WidgetSettingsRepository,
    private val saveWidgetDisplaySettings: SaveWidgetDisplaySettingsUseCase,
    private val appPreferencesRepository: AppPreferencesRepository = InMemoryAppPreferencesRepository(),
    private val saveAppPreferences: SaveAppPreferencesUseCase = SaveAppPreferencesUseCase(appPreferencesRepository)
) : ViewModel() {

    private val mutableUiState = MutableStateFlow(WidgetSettingsUiState())
    val uiState: StateFlow<WidgetSettingsUiState> = mutableUiState.asStateFlow()

    private val mutableAppPreferencesUiState = MutableStateFlow(AppPreferencesUiState())
    val appPreferencesUiState: StateFlow<AppPreferencesUiState> = mutableAppPreferencesUiState.asStateFlow()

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
        viewModelScope.launch {
            appPreferencesRepository.observePreferences().collect { snapshot ->
                mutableAppPreferencesUiState.update { current ->
                    current.copy(
                        isLoaded = true,
                        preferences = snapshot.preferences,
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

    fun onThemeSelected(theme: AppThemePreference) {
        val current = mutableAppPreferencesUiState.value
        if (!current.isLoaded || current.isSavingTheme) {
            return
        }
        if (current.themePreference == theme && current.readError == null) {
            return
        }

        mutableAppPreferencesUiState.update { state ->
            state.copy(
                isSavingTheme = true,
                themeFeedback = null
            )
        }

        viewModelScope.launch {
            try {
                val result = saveAppPreferences.updateTheme(theme)
                applyThemeSaveResult(result)
            } finally {
                mutableAppPreferencesUiState.update { state ->
                    if (state.isSavingTheme) state.copy(isSavingTheme = false) else state
                }
            }
        }
    }

    fun onUrgentThresholdSelected(hours: Int) {
        val policy = mutableAppPreferencesUiState.value.deadlinePolicy
        updateDeadlinePolicy(
            urgentThresholdHours = hours,
            warningThresholdHours = policy.warningThresholdHours,
            maxDurationHours = policy.maxDurationHours
        )
    }

    fun onWarningThresholdSelected(hours: Int) {
        val policy = mutableAppPreferencesUiState.value.deadlinePolicy
        updateDeadlinePolicy(
            urgentThresholdHours = policy.urgentThresholdHours,
            warningThresholdHours = hours,
            maxDurationHours = policy.maxDurationHours
        )
    }

    fun onMaxDurationSelected(hours: Int) {
        val policy = mutableAppPreferencesUiState.value.deadlinePolicy
        updateDeadlinePolicy(
            urgentThresholdHours = policy.urgentThresholdHours,
            warningThresholdHours = policy.warningThresholdHours,
            maxDurationHours = hours
        )
    }

    fun updateDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ) {
        val current = mutableAppPreferencesUiState.value
        if (!current.isLoaded || current.isSavingDeadlinePolicy) {
            return
        }

        val validationError = DeadlineHealthBarPolicy.validate(
            urgentThresholdHours = urgentThresholdHours,
            warningThresholdHours = warningThresholdHours,
            maxDurationHours = maxDurationHours
        )
        if (validationError != null) {
            mutableAppPreferencesUiState.update { state ->
                state.copy(
                    deadlineFeedback = DeadlinePolicyFeedback.INVALID_RANGE,
                    deadlineValidationError = validationError
                )
            }
            return
        }

        val currentPolicy = current.deadlinePolicy
        if (currentPolicy.urgentThresholdHours == urgentThresholdHours &&
            currentPolicy.warningThresholdHours == warningThresholdHours &&
            currentPolicy.maxDurationHours == maxDurationHours &&
            current.readError == null
        ) {
            mutableAppPreferencesUiState.update { state ->
                state.copy(
                    deadlineFeedback = null,
                    deadlineValidationError = null
                )
            }
            return
        }

        mutableAppPreferencesUiState.update { state ->
            state.copy(
                isSavingDeadlinePolicy = true,
                deadlineFeedback = null,
                deadlineValidationError = null
            )
        }

        viewModelScope.launch {
            try {
                val result = saveAppPreferences.updateDeadlinePolicy(
                    urgentThresholdHours = urgentThresholdHours,
                    warningThresholdHours = warningThresholdHours,
                    maxDurationHours = maxDurationHours
                )
                applyDeadlineSaveResult(result, isReset = false)
            } finally {
                mutableAppPreferencesUiState.update { state ->
                    if (state.isSavingDeadlinePolicy) state.copy(isSavingDeadlinePolicy = false) else state
                }
            }
        }
    }

    fun onResetDeadlinePolicy() {
        val current = mutableAppPreferencesUiState.value
        if (!current.isLoaded || current.isSavingDeadlinePolicy) {
            return
        }

        mutableAppPreferencesUiState.update { state ->
            state.copy(
                isSavingDeadlinePolicy = true,
                deadlineFeedback = null,
                deadlineValidationError = null
            )
        }

        viewModelScope.launch {
            try {
                val result = saveAppPreferences.resetDeadlinePolicy()
                applyDeadlineSaveResult(result, isReset = true)
            } finally {
                mutableAppPreferencesUiState.update { state ->
                    if (state.isSavingDeadlinePolicy) state.copy(isSavingDeadlinePolicy = false) else state
                }
            }
        }
    }

    private fun applyThemeSaveResult(result: AppPreferencesSaveResult) {
        when (result) {
            is AppPreferencesSaveResult.Saved -> {
                mutableAppPreferencesUiState.update { state ->
                    state.copy(
                        isLoaded = true,
                        isSavingTheme = false,
                        preferences = result.preferences,
                        readError = null,
                        themeFeedback = ThemeSettingsFeedback.SAVED
                    )
                }
            }
            is AppPreferencesSaveResult.InvalidPolicy -> {
                mutableAppPreferencesUiState.update { state ->
                    state.copy(
                        isSavingTheme = false,
                        preferences = result.currentPreferences,
                        themeFeedback = ThemeSettingsFeedback.SAVE_FAILED
                    )
                }
            }
            is AppPreferencesSaveResult.SaveFailed -> {
                mutableAppPreferencesUiState.update { state ->
                    val reconciled = if (result.readError == AppPreferencesReadError.READ_FAILED) {
                        state.preferences
                    } else {
                        result.currentPreferences
                    }
                    state.copy(
                        isSavingTheme = false,
                        preferences = reconciled,
                        readError = result.readError ?: state.readError,
                        themeFeedback = ThemeSettingsFeedback.SAVE_FAILED
                    )
                }
            }
        }
    }

    private fun applyDeadlineSaveResult(
        result: AppPreferencesSaveResult,
        isReset: Boolean
    ) {
        when (result) {
            is AppPreferencesSaveResult.Saved -> {
                mutableAppPreferencesUiState.update { state ->
                    state.copy(
                        isLoaded = true,
                        isSavingDeadlinePolicy = false,
                        preferences = result.preferences,
                        readError = null,
                        deadlineFeedback = if (isReset) {
                            DeadlinePolicyFeedback.RESET_TO_DEFAULT
                        } else {
                            DeadlinePolicyFeedback.SAVED
                        },
                        deadlineValidationError = null
                    )
                }
            }
            is AppPreferencesSaveResult.InvalidPolicy -> {
                mutableAppPreferencesUiState.update { state ->
                    state.copy(
                        isSavingDeadlinePolicy = false,
                        preferences = result.currentPreferences,
                        deadlineFeedback = DeadlinePolicyFeedback.INVALID_RANGE,
                        deadlineValidationError = result.error
                    )
                }
            }
            is AppPreferencesSaveResult.SaveFailed -> {
                mutableAppPreferencesUiState.update { state ->
                    val reconciled = if (result.readError == AppPreferencesReadError.READ_FAILED) {
                        state.preferences
                    } else {
                        result.currentPreferences
                    }
                    state.copy(
                        isSavingDeadlinePolicy = false,
                        preferences = reconciled,
                        readError = result.readError ?: state.readError,
                        deadlineFeedback = DeadlinePolicyFeedback.SAVE_FAILED,
                        deadlineValidationError = null
                    )
                }
            }
        }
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
