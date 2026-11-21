package kr.ac.ssu.learningschedule.feature.widget.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshReason
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetDependencyProvider

/**
 * 약 15분 간격으로 저장된 Room 캐시와 S08 표시 설정을 현재 시각 기준으로 재평가해
 * Glance 위젯 갱신을 요청하는 WorkManager Worker(모듈 16).
 *
 * 중요 제약:
 * - 학교 서버(LMS/u-SAINT/공지)에 네트워크 요청을 보내지 않는다.
 * - 자동 로그인이나 인증정보 영구 저장을 수행하지 않는다.
 * - Room 캐시 본문이나 원본 마지막 성공 시각(`succeededAt`)을 변경하지 않는다.
 * - 프로세스가 재시작되어 미인증 상태인 경우 `RoomWidgetCacheReader`가 `Unauthenticated`를 반환해
 *   `LoginRequired` 화면만 안전하게 유지한다.
 */
class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val provider = applicationContext as? WidgetDependencyProvider
            ?: return Result.failure()

        return try {
            val outcome = provider.widgetRefreshCoordinator.requestRefresh(
                WidgetRefreshReason.PERIODIC_RECONCILE
            )
            when (outcome) {
                WidgetRefreshOutcome.SUCCEEDED -> Result.success()
                WidgetRefreshOutcome.FAILED -> Result.retry()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
