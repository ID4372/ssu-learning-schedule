package kr.ac.ssu.learningschedule.core.datastore

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.preferencesOf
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
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings

sealed interface WidgetPreferencesReadResult {
    data class Loaded(
        val settings: WidgetDisplaySettings
    ) : WidgetPreferencesReadResult

    data class CorruptedRecovered(
        val fallbackSettings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT
    ) : WidgetPreferencesReadResult

    data class ReadFailed(
        val fallbackSettings: WidgetDisplaySettings = WidgetDisplaySettings.DEFAULT
    ) : WidgetPreferencesReadResult
}

sealed interface WidgetPreferencesWriteResult {
    data class Saved(
        val settings: WidgetDisplaySettings
    ) : WidgetPreferencesWriteResult

    data class MinimumOneRequired(
        val currentSettings: WidgetDisplaySettings
    ) : WidgetPreferencesWriteResult

    data object WriteFailed : WidgetPreferencesWriteResult
}

interface WidgetPreferencesStore {
    val data: Flow<WidgetPreferencesReadResult>

    suspend fun read(): WidgetPreferencesReadResult

    suspend fun write(settings: WidgetDisplaySettings): WidgetPreferencesWriteResult

    suspend fun updateOption(
        option: WidgetDisplayOption,
        enabled: Boolean
    ): WidgetPreferencesWriteResult
}

/**
 * `ReplaceFileCorruptionHandler`가 손상된 파일을 기본값으로 교체했을 때
 * 해당 복구 이벤트를 숨기지 않고 UI·호출자에 전달하기 위한 프로세스 내 상태 추적기.
 */
class WidgetPreferencesCorruptionTracker {
    private val corrupted = MutableStateFlow(false)

    val isCorrupted: StateFlow<Boolean> = corrupted.asStateFlow()

    fun markCorrupted() {
        corrupted.value = true
    }

    fun clear() {
        corrupted.value = false
    }
}

fun widgetDefaultPreferences(): Preferences {
    return preferencesOf(
        DataStoreWidgetPreferencesStore.SHOW_CLASSES_KEY to WidgetDisplaySettings.DEFAULT.showClasses,
        DataStoreWidgetPreferencesStore.SHOW_LEARNING_KEY to WidgetDisplaySettings.DEFAULT.showLearning
    )
}

fun widgetPreferencesCorruptionHandler(
    tracker: WidgetPreferencesCorruptionTracker
): ReplaceFileCorruptionHandler<Preferences> {
    return ReplaceFileCorruptionHandler {
        tracker.markCorrupted()
        widgetDefaultPreferences()
    }
}

/**
 * 홈 화면 위젯 표시 항목 설정 전용 Preferences DataStore 저장소.
 *
 * `DataStoreSelectedSemesterStore`는 학기 저장·로그아웃 과정에서 `preferences.clear()`를
 * 호출하므로, 반드시 독립된 DataStore 파일(`widget_display_settings`)을 사용한다.
 *
 * 비민감 표시 설정(`show_classes`, `show_learning`) 두 키만 저장하며,
 * 학번·계정·쿠키·학습 원문 등 개인정보는 절대 저장하지 않는다.
 */
class DataStoreWidgetPreferencesStore(
    private val dataStore: DataStore<Preferences>,
    private val corruptionTracker: WidgetPreferencesCorruptionTracker = WidgetPreferencesCorruptionTracker()
) : WidgetPreferencesStore {

    override val data: Flow<WidgetPreferencesReadResult> = combine(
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
            RawRead.Corrupted -> WidgetPreferencesReadResult.CorruptedRecovered(
                fallbackSettings = WidgetDisplaySettings.DEFAULT
            )
            RawRead.Failed -> WidgetPreferencesReadResult.ReadFailed(
                fallbackSettings = WidgetDisplaySettings.DEFAULT
            )
            is RawRead.Success -> parsePreferences(
                preferences = rawRead.preferences,
                recoveredByHandler = recoveredByHandler
            )
        }
    }

    override suspend fun read(): WidgetPreferencesReadResult {
        return try {
            val preferences = dataStore.data.first()
            parsePreferences(
                preferences = preferences,
                recoveredByHandler = corruptionTracker.isCorrupted.value
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: CorruptionException) {
            WidgetPreferencesReadResult.CorruptedRecovered(WidgetDisplaySettings.DEFAULT)
        } catch (_: IOException) {
            WidgetPreferencesReadResult.ReadFailed(WidgetDisplaySettings.DEFAULT)
        } catch (_: Exception) {
            WidgetPreferencesReadResult.ReadFailed(WidgetDisplaySettings.DEFAULT)
        }
    }

    override suspend fun write(settings: WidgetDisplaySettings): WidgetPreferencesWriteResult {
        return try {
            dataStore.edit { preferences ->
                preferences[SHOW_CLASSES_KEY] = settings.showClasses
                preferences[SHOW_LEARNING_KEY] = settings.showLearning
            }
            corruptionTracker.clear()
            WidgetPreferencesWriteResult.Saved(settings)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            WidgetPreferencesWriteResult.WriteFailed
        } catch (_: Exception) {
            WidgetPreferencesWriteResult.WriteFailed
        }
    }

    override suspend fun updateOption(
        option: WidgetDisplayOption,
        enabled: Boolean
    ): WidgetPreferencesWriteResult {
        return try {
            var outcome: WidgetPreferencesWriteResult = WidgetPreferencesWriteResult.WriteFailed
            dataStore.edit { preferences ->
                val current = parseSafeSettingsForEdit(preferences)
                val nextShowClasses = if (option == WidgetDisplayOption.CLASSES) {
                    enabled
                } else {
                    current.showClasses
                }
                val nextShowLearning = if (option == WidgetDisplayOption.LEARNING) {
                    enabled
                } else {
                    current.showLearning
                }

                // 두 항목이 모두 비활성화되는 상태는 원자적 edit 트랜잭션 내부에서 차단한다.
                if (!nextShowClasses && !nextShowLearning) {
                    outcome = WidgetPreferencesWriteResult.MinimumOneRequired(current)
                    return@edit
                }

                val nextSettings = WidgetDisplaySettings(
                    showClasses = nextShowClasses,
                    showLearning = nextShowLearning
                )
                preferences[SHOW_CLASSES_KEY] = nextSettings.showClasses
                preferences[SHOW_LEARNING_KEY] = nextSettings.showLearning
                outcome = WidgetPreferencesWriteResult.Saved(nextSettings)
            }
            if (outcome is WidgetPreferencesWriteResult.Saved) {
                corruptionTracker.clear()
            }
            outcome
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            WidgetPreferencesWriteResult.WriteFailed
        } catch (_: Exception) {
            WidgetPreferencesWriteResult.WriteFailed
        }
    }

    private fun parsePreferences(
        preferences: Preferences,
        recoveredByHandler: Boolean
    ): WidgetPreferencesReadResult {
        if (recoveredByHandler) {
            return WidgetPreferencesReadResult.CorruptedRecovered(WidgetDisplaySettings.DEFAULT)
        }

        val showClasses = preferences[SHOW_CLASSES_KEY] ?: WidgetDisplaySettings.DEFAULT.showClasses
        val showLearning = preferences[SHOW_LEARNING_KEY] ?: WidgetDisplaySettings.DEFAULT.showLearning

        // 저장된 파일이 논리적 불변 조건(최소 1개 활성화)을 깨고 있으면 기본값으로 복구하되 오류를 숨기지 않는다.
        if (!showClasses && !showLearning) {
            return WidgetPreferencesReadResult.CorruptedRecovered(WidgetDisplaySettings.DEFAULT)
        }

        return WidgetPreferencesReadResult.Loaded(
            WidgetDisplaySettings(
                showClasses = showClasses,
                showLearning = showLearning
            )
        )
    }

    private fun parseSafeSettingsForEdit(preferences: Preferences): WidgetDisplaySettings {
        val showClasses = preferences[SHOW_CLASSES_KEY] ?: WidgetDisplaySettings.DEFAULT.showClasses
        val showLearning = preferences[SHOW_LEARNING_KEY] ?: WidgetDisplaySettings.DEFAULT.showLearning
        if (!showClasses && !showLearning) {
            return WidgetDisplaySettings.DEFAULT
        }
        return WidgetDisplaySettings(
            showClasses = showClasses,
            showLearning = showLearning
        )
    }

    private sealed interface RawRead {
        data class Success(val preferences: Preferences) : RawRead
        data object Corrupted : RawRead
        data object Failed : RawRead
    }

    companion object {
        const val DATASTORE_NAME: String = "widget_display_settings"
        val SHOW_CLASSES_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("show_classes")
        val SHOW_LEARNING_KEY: Preferences.Key<Boolean> = booleanPreferencesKey("show_learning")
    }
}
