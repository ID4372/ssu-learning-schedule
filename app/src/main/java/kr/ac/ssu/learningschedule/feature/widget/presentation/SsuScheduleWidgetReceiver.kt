package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Android 홈 화면 런처의 위젯 추가·업데이트·삭제 브로드캐스트를 수신해
 * `SsuScheduleWidget`과 WorkManager 주기 재평가 생명주기를 연결한다.
 *
 * - 최초 위젯 추가(`onEnabled`) 및 업데이트(`onUpdate`) 시 고유 15분 주기 작업을 중복 없이 보장한다.
 * - 마지막 위젯 제거(`onDisabled`) 시 불필요한 주기 작업을 해제한다.
 */
class SsuScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SsuScheduleWidget()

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
