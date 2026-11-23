package kr.ac.ssu.learningschedule.core.preferences.domain.model

/**
 * 사용자가 선택한 앱 화면 테마 설정.
 *
 * - [SYSTEM]: 아직 수동으로 테마를 지정하지 않은 기존 사용자의 안전한 초기 상태(시스템 테마 추종).
 * - [LIGHT]: 라이트 모드 수동 고정.
 * - [DARK]: 다크 모드 수동 고정.
 */
enum class AppThemePreference(val storageValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun resolveDarkTheme(isSystemInDarkTheme: Boolean): Boolean = when (this) {
        SYSTEM -> isSystemInDarkTheme
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun fromStorageValue(raw: String?): AppThemePreference? {
            if (raw == null) return SYSTEM
            return entries.firstOrNull { it.storageValue == raw }
        }
    }
}

enum class DeadlineHealthBarValidationError {
    NON_POSITIVE_VALUE,
    URGENT_NOT_LESS_THAN_WARNING,
    WARNING_NOT_LESS_THAN_MAX_DURATION,
    EXCEEDS_MAX_SUPPORTED_DURATION
}

/**
 * S02·S05·S06·S08 미리보기 및 S09 위젯에서 공통 소비하는 마감 체력바 기준 설정.
 *
 * 체력바 최대 기간([maxDurationHours])은 UI 표시 비율 계산 전용이며,
 * 학습 일정 API/위젯 조회 범위(기존 168시간 정책)를 변경하지 않는다.
 *
 * 유효 불변식: `0 < urgentThresholdHours < warningThresholdHours < maxDurationHours <= MAX_SUPPORTED_DURATION_HOURS`
 */
data class DeadlineHealthBarPolicy(
    val urgentThresholdHours: Int = DEFAULT_URGENT_THRESHOLD_HOURS,
    val warningThresholdHours: Int = DEFAULT_WARNING_THRESHOLD_HOURS,
    val maxDurationHours: Int = DEFAULT_MAX_DURATION_HOURS
) {
    init {
        val error = validate(
            urgentThresholdHours = urgentThresholdHours,
            warningThresholdHours = warningThresholdHours,
            maxDurationHours = maxDurationHours
        )
        require(error == null) {
            "Invalid DeadlineHealthBarPolicy($urgentThresholdHours, $warningThresholdHours, $maxDurationHours): $error"
        }
    }

    companion object {
        const val DEFAULT_URGENT_THRESHOLD_HOURS: Int = 24
        const val DEFAULT_WARNING_THRESHOLD_HOURS: Int = 72
        const val DEFAULT_MAX_DURATION_HOURS: Int = 168
        const val MAX_SUPPORTED_DURATION_HOURS: Int = 24 * 365

        val DEFAULT: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy()

        val URGENT_PRESET_HOURS: List<Int> = listOf(6, 12, 24, 36, 48, 72)
        val WARNING_PRESET_HOURS: List<Int> = listOf(24, 48, 72, 96, 120, 144)
        val MAX_DURATION_PRESET_HOURS: List<Int> = listOf(72, 120, 168, 240, 336, 720)

        fun validate(
            urgentThresholdHours: Int,
            warningThresholdHours: Int,
            maxDurationHours: Int
        ): DeadlineHealthBarValidationError? {
            if (urgentThresholdHours <= 0 || warningThresholdHours <= 0 || maxDurationHours <= 0) {
                return DeadlineHealthBarValidationError.NON_POSITIVE_VALUE
            }
            if (maxDurationHours > MAX_SUPPORTED_DURATION_HOURS) {
                return DeadlineHealthBarValidationError.EXCEEDS_MAX_SUPPORTED_DURATION
            }
            if (urgentThresholdHours >= warningThresholdHours) {
                return DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING
            }
            if (warningThresholdHours >= maxDurationHours) {
                return DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION
            }
            return null
        }
    }
}

/**
 * 비민감 앱 공통 UI 설정(테마 및 마감 체력바 기준).
 * 학번·계정·쿠키·학습 원문 등 개인정보를 포함하지 않는다.
 */
data class AppUserPreferences(
    val themePreference: AppThemePreference = AppThemePreference.SYSTEM,
    val deadlineHealthBarPolicy: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
) {
    companion object {
        val DEFAULT: AppUserPreferences = AppUserPreferences()
    }
}

enum class AppPreferencesReadError {
    CORRUPTED_RECOVERED,
    READ_FAILED
}

data class AppPreferencesSnapshot(
    val preferences: AppUserPreferences = AppUserPreferences.DEFAULT,
    val readError: AppPreferencesReadError? = null
)

sealed interface AppPreferencesSaveResult {
    data class Saved(
        val preferences: AppUserPreferences
    ) : AppPreferencesSaveResult

    data class InvalidPolicy(
        val error: DeadlineHealthBarValidationError,
        val currentPreferences: AppUserPreferences
    ) : AppPreferencesSaveResult

    data class SaveFailed(
        val currentPreferences: AppUserPreferences,
        val readError: AppPreferencesReadError?
    ) : AppPreferencesSaveResult
}
