package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.application.WidgetRefreshOutcome
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester

/**
 * 설치된 모든 `SsuScheduleWidget` 인스턴스의 재평가를 요청하는 Glance 갱신 실행기.
 *
 * 학교 서버 재조회나 Room 변경 없이 로컬 Glance `updateAll()` 호출로
 * 서로 다른 크기·복수 위젯 인스턴스 전체를 일관되게 갱신 요청한다.
 */
class GlanceWidgetRefreshRequester(
    private val appContext: Context,
    private val widget: SsuScheduleWidget = SsuScheduleWidget()
) : WidgetRefreshRequester {

    override suspend fun requestRefresh() {
        refreshAllWidgets()
    }

    suspend fun refreshAllWidgets(): WidgetRefreshOutcome {
        return try {
            widget.updateAll(appContext)
            WidgetRefreshOutcome.SUCCEEDED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // 런처·AppWidgetManager 일시 오류나 위젯 미설치 상태에서도
            // 이미 저장된 설정·로그아웃 정리를 되돌리거나 앱을 종료시키지 않는다.
            WidgetRefreshOutcome.FAILED
        }
    }
}
