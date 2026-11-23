package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * S09 신규 주간 시간표 홈 위젯(V3.1)의 독립 `GlanceAppWidgetReceiver`.
 *
 * 기존 요약 위젯([SsuScheduleWidgetReceiver])과 별도로 설치·삭제되며,
 * 마지막 주간 시간표 위젯이 삭제되더라도 요약 위젯이 아직 설치되어 있으면
 * WorkManager 주기 재평가 작업을 해제하지 않는다.
 */
class SsuWeeklyTimetableWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SsuWeeklyTimetableWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        resolveCoordinator(context)?.onWidgetsActive()
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        if (appWidgetIds.isNotEmpty()) {
            resolveCoordinator(context)?.onWidgetsActive()
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        if (!WidgetInstanceChecker.hasAnyInstalledWidgets(context)) {
            resolveCoordinator(context)?.onAllWidgetsRemoved()
        }
    }

    private fun resolveCoordinator(context: Context) =
        (context.applicationContext as? WidgetDependencyProvider)?.widgetRefreshCoordinator
}
