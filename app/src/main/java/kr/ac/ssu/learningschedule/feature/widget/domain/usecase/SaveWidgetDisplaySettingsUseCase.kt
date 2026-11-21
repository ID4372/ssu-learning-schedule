package kr.ac.ssu.learningschedule.feature.widget.domain.usecase

import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

/**
 * 위젯 표시 항목 설정을 검증·저장하고, 저장 성공 시 위젯 재평가를 요청한다.
 *
 * - 수업·학습 두 항목이 모두 비활성화되는 요청은 저장 전 단계에서 거부한다.
 * - 저장에 성공한 경우에만 S09 위젯 갱신을 요청한다.
 * - 설정 변경은 표시 조건 변경일 뿐이며 학교 원본 동기화나 Room 캐시 수정을 유발하지 않는다.
 */
class SaveWidgetDisplaySettingsUseCase(
    private val repository: WidgetSettingsRepository,
    private val refreshRequester: WidgetRefreshRequester = WidgetRefreshRequester { }
) {
    suspend operator fun invoke(
        showClasses: Boolean,
        showLearning: Boolean
    ): WidgetSettingsSaveResult {
        if (!showClasses && !showLearning) {
            val current = repository.readSettings().settings
            return WidgetSettingsSaveResult.MinimumOneRequired(current)
        }

        val result = repository.save(
            showClasses = showClasses,
            showLearning = showLearning
        )
        if (result is WidgetSettingsSaveResult.Saved) {
            requestWidgetRefreshSafely()
        }
        return result
    }

    suspend fun setOptionEnabled(
        option: WidgetDisplayOption,
        enabled: Boolean
    ): WidgetSettingsSaveResult {
        val result = repository.setOptionEnabled(
            option = option,
            enabled = enabled
        )
        if (result is WidgetSettingsSaveResult.Saved) {
            requestWidgetRefreshSafely()
        }
        return result
    }

    private suspend fun requestWidgetRefreshSafely() {
        try {
            refreshRequester.requestRefresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // DataStore 저장 성공 이후의 위젯 갱신 실패는 이미 영속화된 설정을 되돌리지 않는다.
        }
    }
}
