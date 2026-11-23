package kr.ac.ssu.learningschedule.core.preferences.domain.usecase

import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester

/**
 * 공통 UI 설정(테마 및 마감 체력바 기준)을 저장하고, 저장 성공 시 위젯 재평가를 요청한다.
 *
 * 영속 저장이 완료된 뒤 위젯 갱신 요청이 실패하더라도 저장 자체를 실패로 되돌리지 않는다.
 */
class SaveAppPreferencesUseCase(
    private val repository: AppPreferencesRepository,
    private val refreshRequester: WidgetRefreshRequester = WidgetRefreshRequester { }
) {
    suspend fun updateTheme(theme: AppThemePreference): AppPreferencesSaveResult {
        return notifyIfSaved(repository.updateTheme(theme))
    }

    suspend fun updateDeadlinePolicy(
        urgentThresholdHours: Int,
        warningThresholdHours: Int,
        maxDurationHours: Int
    ): AppPreferencesSaveResult {
        return notifyIfSaved(
            repository.updateDeadlinePolicy(
                urgentThresholdHours = urgentThresholdHours,
                warningThresholdHours = warningThresholdHours,
                maxDurationHours = maxDurationHours
            )
        )
    }

    suspend fun resetDeadlinePolicy(): AppPreferencesSaveResult {
        return notifyIfSaved(repository.resetDeadlinePolicy())
    }

    private suspend fun notifyIfSaved(result: AppPreferencesSaveResult): AppPreferencesSaveResult {
        if (result is AppPreferencesSaveResult.Saved) {
            try {
                refreshRequester.requestRefresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // 영속 저장 성공을 위젯 갱신 일시 오류로 되돌리지 않는다.
            }
        }
        return result
    }
}
