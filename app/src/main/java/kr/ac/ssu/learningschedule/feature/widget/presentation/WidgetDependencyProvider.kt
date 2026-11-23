package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Intent
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.InMemoryAppPreferencesRepository
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshCoordinator
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

/**
 * `feature/widget`이 `app/` 구체 클래스(`SsuScheduleApplication`, `MainActivity`)를 역참조하지 않고
 * 위젯 의존성과 딥링크 진입 Intent를 조회하기 위한 경계 인터페이스.
 */
interface WidgetDependencyProvider {
    val widgetCacheReader: WidgetCacheReader
    val widgetSettingsRepository: WidgetSettingsRepository
    val widgetRefreshCoordinator: WidgetRefreshCoordinator
    val appPreferencesRepository: AppPreferencesRepository
        get() = InMemoryAppPreferencesRepository()

    fun createWidgetDeepLinkIntent(request: WidgetDeepLinkRequest): Intent
}
