package kr.ac.ssu.learningschedule.core.preferences.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kr.ac.ssu.learningschedule.core.datastore.AppPreferencesReadResult
import kr.ac.ssu.learningschedule.core.datastore.AppPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.AppPreferencesWriteResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesReadError
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSnapshot
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository

/**
 * `AppPreferencesStore` 위에 구현한 공통 앱 설정 저장소.
 *
 * - 쓰기 연산은 [writeMutex]로 직렬화하고, 잘못된 마감 기준은 저장 전에 차단한다.
 * - 저장 실패 시 가짜 성공 상태를 반환하지 않고 실제 저장소 상태를 재조회해 정합성을 유지한다.
 */
class AppPreferencesRepositoryImpl(
    private val store: AppPreferencesStore
) : AppPreferencesRepository {

    private val writeMutex = Mutex()

    override fun observePreferences(): Flow<AppPreferencesSnapshot> {
        return store.data.map(::mapReadResult)
    }

    override suspend fun readPreferences(): AppPreferencesSnapshot {
        return mapReadResult(store.read())
    }

    override suspend fun updateTheme(theme: AppThemePreference): AppPreferencesSaveResult {
        return writeMutex.withLock {
            mapWriteResult(store.writeTheme(theme))
        }
    }

    override suspend fun updateDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesSaveResult {
        return writeMutex.withLock {
            val validationError = DeadlineHealthBarPolicy.validate(
                urgentThresholdHours = urgentThresholdHours,
                warningThresholdHours = warningThresholdHours,
                maxDurationHours = maxDurationHours
            )
            if (validationError != null) {
                val current = mapReadResult(store.read()).preferences
                return@withLock AppPreferencesSaveResult.InvalidPolicy(
                    error = validationError,
                    currentPreferences = current
                )
            }
            mapWriteResult(
                store.writeDeadlinePolicy(
                    urgentThresholdHours = urgentThresholdHours,
                    warningThresholdHours = warningThresholdHours,
                    maxDurationHours = maxDurationHours
                )
            )
        }
    }

    override suspend fun resetDeadlinePolicy(): AppPreferencesSaveResult {
        return updateDeadlinePolicy(
            urgentThresholdHours = DeadlineHealthBarPolicy.DEFAULT_URGENT_THRESHOLD_HOURS,
            warningThresholdHours = DeadlineHealthBarPolicy.DEFAULT_WARNING_THRESHOLD_HOURS,
            maxDurationHours = DeadlineHealthBarPolicy.DEFAULT_MAX_DURATION_HOURS
        )
    }

    private suspend fun mapWriteResult(result: AppPreferencesWriteResult): AppPreferencesSaveResult {
        return when (result) {
            is AppPreferencesWriteResult.Saved -> AppPreferencesSaveResult.Saved(result.preferences)
            is AppPreferencesWriteResult.InvalidPolicy -> AppPreferencesSaveResult.InvalidPolicy(
                error = result.error,
                currentPreferences = result.currentPreferences
            )
            AppPreferencesWriteResult.WriteFailed -> {
                val snapshot = mapReadResult(store.read())
                AppPreferencesSaveResult.SaveFailed(
                    currentPreferences = snapshot.preferences,
                    readError = snapshot.readError
                )
            }
        }
    }

    private fun mapReadResult(result: AppPreferencesReadResult): AppPreferencesSnapshot {
        return when (result) {
            is AppPreferencesReadResult.Loaded -> AppPreferencesSnapshot(
                preferences = result.preferences,
                readError = null
            )
            is AppPreferencesReadResult.CorruptedRecovered -> AppPreferencesSnapshot(
                preferences = result.fallbackPreferences,
                readError = AppPreferencesReadError.CORRUPTED_RECOVERED
            )
            is AppPreferencesReadResult.ReadFailed -> AppPreferencesSnapshot(
                preferences = result.fallbackPreferences,
                readError = AppPreferencesReadError.READ_FAILED
            )
        }
    }
}
