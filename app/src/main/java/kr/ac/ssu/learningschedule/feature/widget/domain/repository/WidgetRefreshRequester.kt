package kr.ac.ssu.learningschedule.feature.widget.domain.repository

/**
 * S09 홈 위젯 재평가를 유발한 이벤트 원인.
 */
enum class WidgetRefreshReason {
    APP_START,
    LOGIN_OR_SCOPE_READY,
    LOGOUT,
    ACCOUNT_CHANGED,
    SEMESTER_CHANGED,
    TIMETABLE_CACHE_UPDATED,
    LEARNING_CACHE_UPDATED,
    DISPLAY_SETTINGS_CHANGED,
    PERIODIC_RECONCILE,
    WIDGET_LIFECYCLE
}

/**
 * 설정 변경 등 앱 이벤트 이후 S09 홈 위젯 재평가를 요청하기 위한 경계.
 *
 * 학교 서버 재조회나 Room 수정 없이 로컬 캐시 기반 Glance 위젯 재렌더링만 요청한다.
 */
fun interface WidgetRefreshRequester {
    suspend fun requestRefresh()
}
