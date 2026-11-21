package kr.ac.ssu.learningschedule.feature.widget.domain.repository

/**
 * 설정 변경 이후 S09 홈 위젯 재평가를 요청하기 위한 최소 경계(M4.2).
 *
 * 학교 서버 재조회나 Room 수정 없이 Glance 위젯 재렌더링만 요청한다.
 * M4.4에서 WorkManager 주기 갱신과 전체 이벤트 조정을 담당하는
 * `WidgetRefreshCoordinator`로 확장할 수 있도록 단순 계약만 유지한다.
 */
fun interface WidgetRefreshRequester {
    suspend fun requestRefresh()
}
