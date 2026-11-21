package kr.ac.ssu.learningschedule.feature.widget.presentation

import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader

/**
 * `feature/widget`이 `app/` 구체 클래스(`SsuScheduleApplication`)를 역참조하지 않고
 * 읽기 전용 위젯 의존성을 조회하기 위한 경계 인터페이스.
 *
 * M4.2~M4.5에서 표시 설정 저장소나 갱신 조정자가 추가될 때 이 경계로 확장할 수 있다.
 */
interface WidgetDependencyProvider {
    val widgetCacheReader: WidgetCacheReader
}
