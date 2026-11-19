package kr.ac.ssu.learningschedule.app.navigation

/** Internal destinations. Live S04 takes only an opaque, process-local selection token.
 * Authentication and semester/snapshot checks run independently of navigation arguments.
 * External deep links are not registered.
 */
internal enum class AppDestination(val route: String, val title: String) {
    LOGIN("login", "로그인"),
    HOME("home", "홈"),
    TIMETABLE("timetable", "시간표"),
    CLASS_DETAIL("class-detail", "수업 상세"),
    LEARNING("learning", "학습 일정"),
    LEARNING_DETAIL("learning-detail", "학습 항목 상세"),
    NOTICE("notice", "학교 공지"),
    SETTINGS("settings", "설정");

    companion object {
        val primaryDestinations = listOf(HOME, TIMETABLE, LEARNING, NOTICE)
    }
}
