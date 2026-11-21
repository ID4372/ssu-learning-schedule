package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

/**
 * `feature/widget`이 `app/` 구체 클래스(`SsuScheduleApplication`)를 역참조하지 않고
 * 읽기 전용 위젯 의존성을 조회하기 위한 경계 인터페이스.
 *
 * M4.2에서 표시 설정 저장소(`widgetSettingsRepository`)를 추가했으며,
 * M4.4~M4.5에서 갱신 조정자 등이 필요할 때 이 경계로 최소 확장한다.
 */
interface WidgetDependencyProvider {
    val widgetCacheReader: WidgetCacheReader
    val widgetSettingsRepository: WidgetSettingsRepository
}
