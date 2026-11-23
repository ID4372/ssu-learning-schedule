package kr.ac.ssu.learningschedule.core.preferences.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSnapshot
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy

interface AppPreferencesRepository {
    fun observePreferences(): Flow<AppPreferencesSnapshot>

    suspend fun readPreferences(): AppPreferencesSnapshot

    suspend fun updateTheme(theme: AppThemePreference): AppPreferencesSaveResult

    suspend fun updateDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesSaveResult

    suspend fun resetDeadlinePolicy(): AppPreferencesSaveResult
}

/**
 * 미리보기 및 기존 위젯 전용 테스트 호환을 위한 프로세스 내 메모리 기본 저장소.
 */
class InMemoryAppPreferencesRepository(
    initial: AppPreferencesSnapshot = AppPreferencesSnapshot()
) : AppPreferencesRepository {
    private val state = MutableStateFlow(initial)

    override fun observePreferences(): Flow<AppPreferencesSnapshot> = state.asStateFlow()

    override suspend fun readPreferences(): AppPreferencesSnapshot = state.value

    override suspend fun updateTheme(theme: AppThemePreference): AppPreferencesSaveResult {
        val next = state.value.preferences.copy(themePreference = theme)
        state.value = AppPreferencesSnapshot(preferences = next, readError = null)
        return AppPreferencesSaveResult.Saved(next)
    }

    override suspend fun updateDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesSaveResult {
        val error = DeadlineHealthBarPolicy.validate(
            urgentThresholdHours = urgentThresholdHours,
            warningThresholdHours = warningThresholdHours,
            maxDurationHours = maxDurationHours
        )
        if (error != null) {
            return AppPreferencesSaveResult.InvalidPolicy(error, state.value.preferences)
        }
        val nextPolicy = DeadlineHealthBarPolicy(
            urgentThresholdHours = urgentThresholdHours,
            warningThresholdHours = warningThresholdHours,
            maxDurationHours = maxDurationHours
        )
        val next = state.value.preferences.copy(deadlineHealthBarPolicy = nextPolicy)
        state.value = AppPreferencesSnapshot(preferences = next, readError = null)
        return AppPreferencesSaveResult.Saved(next)
    }

    override suspend fun resetDeadlinePolicy(): AppPreferencesSaveResult {
        val next = state.value.preferences.copy(deadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT)
        state.value = AppPreferencesSnapshot(preferences = next, readError = null)
        return AppPreferencesSaveResult.Saved(next)
    }
}
