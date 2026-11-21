package kr.ac.ssu.learningschedule.feature.widget.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesReadResult
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.WidgetPreferencesWriteResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

/**
 * `WidgetPreferencesStore` 위에 구현한 위젯 표시 설정 저장소.
 *
 * - 쓰기 연산은 [writeMutex]로 직렬화하고, 개별 토글 변경은 저장소의 원자적 `edit`에 위임해
 *   동시·연속 입력에서 두 옵션이 모두 꺼지는 경쟁 상태를 방지한다.
 * - 읽기 실패나 손상 복구 시 안전한 기본값과 오류 상태를 함께 반환한다.
 */
class WidgetSettingsRepositoryImpl(
    private val store: WidgetPreferencesStore
) : WidgetSettingsRepository {

    private val writeMutex = Mutex()

    override fun observeSettings(): Flow<WidgetDisplaySettingsSnapshot> {
        return store.data.map(::mapReadResult)
    }

    override suspend fun readSettings(): WidgetDisplaySettingsSnapshot {
        return mapReadResult(store.read())
    }

    override suspend fun save(
        showClasses: Boolean,
        showLearning: Boolean
    ): WidgetSettingsSaveResult {
        return writeMutex.withLock {
            if (!showClasses && !showLearning) {
                val current = mapReadResult(store.read()).settings
                return@withLock WidgetSettingsSaveResult.MinimumOneRequired(current)
            }

            val nextSettings = WidgetDisplaySettings(
                showClasses = showClasses,
                showLearning = showLearning
            )
            mapWriteResult(store.write(nextSettings))
        }
    }

    override suspend fun setOptionEnabled(
        option: WidgetDisplayOption,
        enabled: Boolean
    ): WidgetSettingsSaveResult {
        return writeMutex.withLock {
            mapWriteResult(store.updateOption(option = option, enabled = enabled))
        }
    }

    private suspend fun mapWriteResult(result: WidgetPreferencesWriteResult): WidgetSettingsSaveResult {
        return when (result) {
            is WidgetPreferencesWriteResult.Saved -> WidgetSettingsSaveResult.Saved(result.settings)
            is WidgetPreferencesWriteResult.MinimumOneRequired -> {
                WidgetSettingsSaveResult.MinimumOneRequired(result.currentSettings)
            }
            WidgetPreferencesWriteResult.WriteFailed -> {
                val snapshot = mapReadResult(store.read())
                WidgetSettingsSaveResult.SaveFailed(
                    currentSettings = snapshot.settings,
                    readError = snapshot.readError
                )
            }
        }
    }

    private fun mapReadResult(result: WidgetPreferencesReadResult): WidgetDisplaySettingsSnapshot {
        return when (result) {
            is WidgetPreferencesReadResult.Loaded -> WidgetDisplaySettingsSnapshot(
                settings = result.settings,
                readError = null
            )
            is WidgetPreferencesReadResult.CorruptedRecovered -> WidgetDisplaySettingsSnapshot(
                settings = result.fallbackSettings,
                readError = WidgetSettingsReadError.CORRUPTED_RECOVERED
            )
            is WidgetPreferencesReadResult.ReadFailed -> WidgetDisplaySettingsSnapshot(
                settings = result.fallbackSettings,
                readError = WidgetSettingsReadError.READ_FAILED
            )
        }
    }
}
