package kr.ac.ssu.learningschedule.app.navigation

/**
 * S01~S08의 내부 진입 계약. 상세 화면은 데이터 연결 전까지 인자 없이 안내만 표시한다.
 * 실제 저장소 식별자와 사용자·학기 검증은 데이터 연동 단계에서 확정하며,
 * 도메인 객체·자격 증명·임의 식별자를 경로에 전달하지 않는다. 외부 딥링크는 제공하지 않는다.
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
