package kr.ac.ssu.learningschedule.feature.widget.domain.model

/**
 * 홈 화면 위젯(S09)에 표시할 일정 종류 설정.
 *
 * 비민감 기기 설정으로 학번·계정·쿠키·학습 원문을 저장하지 않으며,
 * 로그아웃 시에도 유지된다. 두 옵션 중 최소 한 종류 이상 반드시 활성화되어야 한다.
 */
data class WidgetDisplaySettings(
    val showClasses: Boolean = true,
    val showLearning: Boolean = true
) {
    init {
        require(showClasses || showLearning) {
            "At least one widget display option must remain enabled."
        }
    }

    fun isOptionEnabled(option: WidgetDisplayOption): Boolean {
        return when (option) {
            WidgetDisplayOption.CLASSES -> showClasses
            WidgetDisplayOption.LEARNING -> showLearning
        }
    }

    fun isLastEnabledOption(option: WidgetDisplayOption): Boolean {
        return when (option) {
            WidgetDisplayOption.CLASSES -> showClasses && !showLearning
            WidgetDisplayOption.LEARNING -> !showClasses && showLearning
        }
    }

    companion object {
        val DEFAULT = WidgetDisplaySettings(
            showClasses = true,
            showLearning = true
        )
    }
}

enum class WidgetDisplayOption {
    CLASSES,
    LEARNING
}

enum class WidgetSettingsReadError {
    READ_FAILED,
    CORRUPTED_RECOVERED
}

/**
 * 저장소에서 읽은 위젯 표시 설정 스냅샷.
 *
 * 읽기 실패나 데이터 손상이 발생하면 안전한 기본값([WidgetDisplaySettings.DEFAULT])을
 * 적용하되 [readError]를 함께 전달해 오류를 숨기지 않는다.
 */
data class WidgetDisplaySettingsSnapshot(
    val settings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT,
    val readError: WidgetSettingsReadError? = null
) {
    val hasReadError: Boolean
        get() = readError != null
}

sealed interface WidgetSettingsSaveResult {
    data class Saved(
        val settings: WidgetDisplaySettings
    ) : WidgetSettingsSaveResult

    data class MinimumOneRequired(
        val currentSettings: WidgetDisplaySettings
    ) : WidgetSettingsSaveResult

    data class SaveFailed(
        val currentSettings: WidgetDisplaySettings,
        val readError: WidgetSettingsReadError? = null
    ) : WidgetSettingsSaveResult
}
