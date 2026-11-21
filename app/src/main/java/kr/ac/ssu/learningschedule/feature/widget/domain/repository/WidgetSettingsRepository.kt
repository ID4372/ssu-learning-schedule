package kr.ac.ssu.learningschedule.feature.widget.domain.repository

import kotlinx.coroutines.flow.Flow
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplayOption
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsSaveResult

/**
 * 홈 화면 위젯 표시 항목 설정의 조회·관찰·원자적 저장 계약.
 *
 * 비민감 기기 설정이므로 로그아웃 정리(`clearForLogout`) 대상에 포함하지 않는다.
 * 두 옵션이 모두 비활성화되는 상태는 저장소 수준에서도 거부한다.
 */
interface WidgetSettingsRepository {
    fun observeSettings(): Flow<WidgetDisplaySettingsSnapshot>

    suspend fun readSettings(): WidgetDisplaySettingsSnapshot

    suspend fun save(
        showClasses: Boolean,
        showLearning: Boolean
    ): WidgetSettingsSaveResult

    suspend fun setOptionEnabled(
        option: WidgetDisplayOption,
        enabled: Boolean
    ): WidgetSettingsSaveResult
}
