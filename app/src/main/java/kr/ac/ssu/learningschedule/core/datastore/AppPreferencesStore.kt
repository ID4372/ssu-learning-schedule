package kr.ac.ssu.learningschedule.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarValidationError

sealed interface AppPreferencesReadResult {
    data class Loaded(
        val preferences: AppUserPreferences
    ) : AppPreferencesReadResult

    data class CorruptedRecovered(
        val fallbackPreferences: AppUserPreferences = AppUserPreferences.DEFAULT
    ) : AppPreferencesReadResult

    data class ReadFailed(
        val fallbackPreferences: AppUserPreferences = AppUserPreferences.DEFAULT
    ) : AppPreferencesReadResult
}

sealed interface AppPreferencesWriteResult {
    data class Saved(
        val preferences: AppUserPreferences
    ) : AppPreferencesWriteResult

    data class InvalidPolicy(
        val error: DeadlineHealthBarValidationError,
        val currentPreferences: AppUserPreferences
    ) : AppPreferencesWriteResult

    data object WriteFailed : AppPreferencesWriteResult
}

interface AppPreferencesStore {
    val data: Flow<AppPreferencesReadResult>

    suspend fun read(): AppPreferencesReadResult

    suspend fun writeTheme(theme: AppThemePreference): AppPreferencesWriteResult

    suspend fun writeDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesWriteResult
}

/**
 * `ReplaceFileCorruptionHandler`가 손상 파일을 기본값으로 교체한 사실을
 * UI와 호출자에게 숨기지 않고 전달하기 위한 프로세스 내 상태 추적기.
 */
class AppPreferencesCorruptionTracker {
    private val corrupted = MutableStateFlow(false)

    val isCorrupted: StateFlow<Boolean> = corrupted.asStateFlow()

    fun markCorrupted() {
        corrupted.value = true
    }

    fun clear() {
        corrupted.value = false
    }
}

fun appUserDefaultPreferences(): Preferences {
    return preferencesOf(
        DataStoreAppPreferencesStore.THEME_MODE_KEY to AppThemePreference.SYSTEM.storageValue,
        DataStoreAppPreferencesStore.DEADLINE_URGENT_HOURS_KEY to DeadlineHealthBarPolicy.DEFAULT_URGENT_THRESHOLD_HOURS,
        DataStoreAppPreferencesStore.DEADLINE_WARNING_HOURS_KEY to DeadlineHealthBarPolicy.DEFAULT_WARNING_THRESHOLD_HOURS,
        DataStoreAppPreferencesStore.DEADLINE_MAX_DURATION_HOURS_KEY to DeadlineHealthBarPolicy.DEFAULT_MAX_DURATION_HOURS
    )
}

fun appPreferencesCorruptionHandler(
    tracker: AppPreferencesCorruptionTracker
): ReplaceFileCorruptionHandler<Preferences> {
    return ReplaceFileCorruptionHandler {
        tracker.markCorrupted()
        appUserDefaultPreferences()
    }
}

/**
 * 앱 공통 UI 설정(테마 및 마감 체력바 기준) 전용 Preferences DataStore 저장소.
 *
 * `DataStoreSelectedSemesterStore`는 학기 변경·로그아웃 시 `preferences.clear()`를 호출하고,
 * `DataStoreWidgetPreferencesStore`는 위젯 표시 키 2개 전용 계약을 유지하므로
 * 독립된 DataStore 파일(`app_user_preferences`)로 분리한다.
 *
 * 학번·계정·쿠키·학습 원문 등 개인정보는 절대 저장하지 않는다.
 */
class DataStoreAppPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val corruptionTracker: AppPreferencesCorruptionTracker = AppPreferencesCorruptionTracker()
) : AppPreferencesStore {

    override val data: Flow<AppPreferencesReadResult> = combine(
        dataStore.data
            .map<Preferences, RawRead> { preferences -> RawRead.Success(preferences) }
            .catch { throwable ->
                when (throwable) {
                    is CancellationException -> throw throwable
                    is CorruptionException -> emit(RawRead.Corrupted)
                    is IOException -> emit(RawRead.Failed)
                    else -> emit(RawRead.Failed)
                }
            },
        corruptionTracker.isCorrupted
    ) { rawRead, recoveredByHandler ->
        when (rawRead) {
            RawRead.Corrupted -> AppPreferencesReadResult.CorruptedRecovered(AppUserPreferences.DEFAULT)
            RawRead.Failed -> AppPreferencesReadResult.ReadFailed(AppUserPreferences.DEFAULT)
            is RawRead.Success -> parsePreferences(
                preferences = rawRead.preferences,
                recoveredByHandler = recoveredByHandler
            )
        }
    }

    override suspend fun read(): AppPreferencesReadResult {
        return try {
            val preferences = dataStore.data.first()
            parsePreferences(
                preferences = preferences,
                recoveredByHandler = corruptionTracker.isCorrupted.value
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: CorruptionException) {
            AppPreferencesReadResult.CorruptedRecovered(AppUserPreferences.DEFAULT)
        } catch (_: IOException) {
            AppPreferencesReadResult.ReadFailed(AppUserPreferences.DEFAULT)
        } catch (_: Exception) {
            AppPreferencesReadResult.ReadFailed(AppUserPreferences.DEFAULT)
        }
    }

    override suspend fun writeTheme(theme: AppThemePreference): AppPreferencesWriteResult {
        return try {
            var savedPreferences: AppUserPreferences = AppUserPreferences.DEFAULT
            dataStore.edit { preferences ->
                val current = parseSafePreferencesForEdit(preferences)
                val next = current.copy(themePreference = theme)
                writeFullPreferences(preferences, next)
                savedPreferences = next
            }
            corruptionTracker.clear()
            AppPreferencesWriteResult.Saved(savedPreferences)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            AppPreferencesWriteResult.WriteFailed
        } catch (_: Exception) {
            AppPreferencesWriteResult.WriteFailed
        }
    }

    override suspend fun writeDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesWriteResult {
        return try {
            var outcome: AppPreferencesWriteResult = AppPreferencesWriteResult.WriteFailed
            dataStore.edit { preferences ->
                val current = parseSafePreferencesForEdit(preferences)
                val validationError = DeadlineHealthBarPolicy.validate(
                    urgentThresholdHours = urgentThresholdHours,
                    warningThresholdHours = warningThresholdHours,
                    maxDurationHours = maxDurationHours
                )
                if (validationError != null) {
                    outcome = AppPreferencesWriteResult.InvalidPolicy(
                        error = validationError,
                        currentPreferences = current
                    )
                    return@edit
                }

                val nextPolicy = DeadlineHealthBarPolicy(
                    urgentThresholdHours = urgentThresholdHours,
                    warningThresholdHours = warningThresholdHours,
                    maxDurationHours = maxDurationHours
                )
                val next = current.copy(deadlineHealthBarPolicy = nextPolicy)
                writeFullPreferences(preferences, next)
                outcome = AppPreferencesWriteResult.Saved(next)
            }
            if (outcome is AppPreferencesWriteResult.Saved) {
                corruptionTracker.clear()
            }
            outcome
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            AppPreferencesWriteResult.WriteFailed
        } catch (_: Exception) {
            AppPreferencesWriteResult.WriteFailed
        }
    }

    private fun writeFullPreferences(
        preferences: androidx.datastore.preferences.core.MutablePreferences,
        value: AppUserPreferences
    ) {
        preferences[THEME_MODE_KEY] = value.themePreference.storageValue
        preferences[DEADLINE_URGENT_HOURS_KEY] = value.deadlineHealthBarPolicy.urgentThresholdHours
        preferences[DEADLINE_WARNING_HOURS_KEY] = value.deadlineHealthBarPolicy.warningThresholdHours
        preferences[DEADLINE_MAX_DURATION_HOURS_KEY] = value.deadlineHealthBarPolicy.maxDurationHours
    }

    private fun parsePreferences(
        preferences: Preferences,
        recoveredByHandler: Boolean
    ): AppPreferencesReadResult {
        if (recoveredByHandler) {
            return AppPreferencesReadResult.CorruptedRecovered(AppUserPreferences.DEFAULT)
        }

        val theme = AppThemePreference.fromStorageValue(preferences[THEME_MODE_KEY])
            ?: return AppPreferencesReadResult.CorruptedRecovered(AppUserPreferences.DEFAULT)

        val urgent = preferences[DEADLINE_URGENT_HOURS_KEY]
            ?: DeadlineHealthBarPolicy.DEFAULT_URGENT_THRESHOLD_HOURS
        val warning = preferences[DEADLINE_WARNING_HOURS_KEY]
            ?: DeadlineHealthBarPolicy.DEFAULT_WARNING_THRESHOLD_HOURS
        val maxDuration = preferences[DEADLINE_MAX_DURATION_HOURS_KEY]
            ?: DeadlineHealthBarPolicy.DEFAULT_MAX_DURATION_HOURS

        val policyError = DeadlineHealthBarPolicy.validate(
            urgentThresholdHours = urgent,
            warningThresholdHours = warning,
            maxDurationHours = maxDuration
        )
        if (policyError != null) {
            return AppPreferencesReadResult.CorruptedRecovered(
                AppUserPreferences(
                    themePreference = theme,
                    deadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
                )
            )
        }

        return AppPreferencesReadResult.Loaded(
            AppUserPreferences(
                themePreference = theme,
                deadlineHealthBarPolicy = DeadlineHealthBarPolicy(
                    urgentThresholdHours = urgent,
                    warningThresholdHours = warning,
                    maxDurationHours = maxDuration
                )
            )
        )
    }

    private fun parseSafePreferencesForEdit(preferences: Preferences): AppUserPreferences {
        return when (val parsed = parsePreferences(preferences, recoveredByHandler = false)) {
            is AppPreferencesReadResult.Loaded -> parsed.preferences
            is AppPreferencesReadResult.CorruptedRecovered -> parsed.fallbackPreferences
            is AppPreferencesReadResult.ReadFailed -> parsed.fallbackPreferences
        }
    }

    private sealed interface RawRead {
        data class Success(val preferences: Preferences) : RawRead
        data object Corrupted : RawRead
        data object Failed : RawRead
    }

    companion object {
        const val DATASTORE_NAME: String = "app_user_preferences"
        val THEME_MODE_KEY: Preferences.Key<String> = stringPreferencesKey("theme_mode")
        val DEADLINE_URGENT_HOURS_KEY: Preferences.Key<Int> = intPreferencesKey("deadline_urgent_hours")
        val DEADLINE_WARNING_HOURS_KEY: Preferences.Key<Int> = intPreferencesKey("deadline_warning_hours")
        val DEADLINE_MAX_DURATION_HOURS_KEY: Preferences.Key<Int> = intPreferencesKey("deadline_max_duration_hours")
    }
}
