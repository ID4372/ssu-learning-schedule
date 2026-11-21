package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester

/**
 * 설정 변경 후 설치된 모든 `SsuScheduleWidget` 인스턴스의 재평가를 요청하는 최소 Glance 구현(M4.2).
 *
 * 학교 서버 재조회나 Room 변경 없이 로컬 Glance 콘텐츠 갱신만 요청한다.
 * WorkManager 주기 갱신과 전체 이벤트 조정은 M4.4에서 도입한다.
 */
class GlanceWidgetRefreshRequester(
    private val appContext: Context,
    private val widget: SsuScheduleWidget = SsuScheduleWidget()
) : WidgetRefreshRequester {

    override suspend fun requestRefresh() {
        try {
            widget.updateAll(appContext)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 런처·AppWidgetManager 일시 오류나 위젯 미설치 상태에서도
            // 이미 저장된 설정을 되돌리거나 앱을 종료시키지 않는다.
        }
    }
}
