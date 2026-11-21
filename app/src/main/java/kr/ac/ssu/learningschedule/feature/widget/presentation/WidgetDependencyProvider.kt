package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

/**
 * `feature/widget`이 `app/` 구체 클래스(`SsuScheduleApplication`)를 역참조하지 않고
 * 위젯 의존성을 조회하기 위한 경계 인터페이스.
 *
 * M4.2 표시 설정 저장소(`widgetSettingsRepository`)와
 * M4.4 위젯 갱신 조정자(`widgetRefreshCoordinator`)를 이 경계로 연결한다.
 */
interface WidgetDependencyProvider {
    val widgetCacheReader: WidgetCacheReader
    val widgetSettingsRepository: WidgetSettingsRepository
    val widgetRefreshCoordinator: WidgetRefreshCoordinator
}
