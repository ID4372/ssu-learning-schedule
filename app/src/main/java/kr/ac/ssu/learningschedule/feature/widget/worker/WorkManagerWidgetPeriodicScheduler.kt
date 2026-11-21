package kr.ac.ssu.learningschedule.feature.widget.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetPeriodicRefreshScheduler

/**
 * WorkManager 고유 주기 작업으로 약 15분 간격의 로컬 위젯 캐시 재평가를 등록·해제한다.
 *
 * - `ExistingPeriodicWorkPolicy.KEEP`을 사용해 앱 재실행·위젯 업데이트 시 중복 등록과
 *   기존 주기 타이머 리셋을 방지한다.
 * - 학교 서버 네트워크 호출이 없는 로컬 캐시 재평가이므로 네트워크 제약을 두지 않는다.
 * - Android Doze·배터리 최적화 정책으로 인해 실제 실행 시각은 지연될 수 있으며,
 *   정확한 실시간 수업 전환 시점을 보장하지 않는다.
 */
class WorkManagerWidgetPeriodicScheduler(
    private val appContext: Context,
    private val workManagerProvider: (Context) -> WorkManager? = ::resolveDefaultWorkManager
) : WidgetPeriodicRefreshScheduler {

    override fun ensureScheduled() {
        val workManager = workManagerProvider(appContext) ?: return
        val request = buildPeriodicRequest()
        try {
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Exception) {
            // WorkManager 미초기화 테스트 환경이나 일시적 스케줄러 오류로 앱이 중단되지 않게 한다.
        }
    }

    override fun cancelIfUnused() {
        val workManager = workManagerProvider(appContext) ?: return
        try {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
        } catch (_: Exception) {
            // 해제 중 일시 오류가 발생해도 위젯 제거 흐름을 중단하지 않는다.
        }
    }

    companion object {
        const val UNIQUE_WORK_NAME: String = "ssu_schedule_widget_periodic_refresh"
        const val WORK_TAG: String = "ssu_schedule_widget_periodic"
        const val REPEAT_INTERVAL_MINUTES: Long = 15L

        fun buildPeriodicRequest(): PeriodicWorkRequest {
            return PeriodicWorkRequestBuilder<WidgetRefreshWorker>(
                REPEAT_INTERVAL_MINUTES,
                TimeUnit.MINUTES
            )
                .setConstraints(Constraints.NONE)
                .addTag(WORK_TAG)
                .build()
        }
    }
}

private fun resolveDefaultWorkManager(context: Context): WorkManager? {
    return try {
        WorkManager.getInstance(context)
    } catch (_: IllegalStateException) {
        null
    }
}
