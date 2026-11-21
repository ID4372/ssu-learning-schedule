package kr.ac.ssu.learningschedule.feature.widget.domain.repository

/**
 * 약 15분 주기의 로컬 캐시 재평가 작업 등록·해제 계약.
 *
 * 구현체(WorkManager)는 고유 주기 작업을 중복 없이 유지하며,
 * Android Doze·배터리 정책으로 인해 실제 실행 시점이 지연될 수 있음을 전제로 한다.
 */
interface WidgetPeriodicRefreshScheduler {
    fun ensureScheduled()

    fun cancelIfUnused()
}
