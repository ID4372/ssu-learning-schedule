package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context

/**
 * 설치된 S09 홈 위젯(요약 위젯·주간 시간표 위젯)의 존재 여부를 통합 확인한다.
 *
 * 두 종류의 위젯이 동시에 설치된 상태에서 한 종류만 모두 삭제되어도
 * 다른 종류의 위젯이 남아 있으면 WorkManager 주기 재평가 작업을 해제하지 않도록 보장한다.
 */
object WidgetInstanceChecker {
    private val receiverClasses: List<Class<*>> = listOf(
        SsuScheduleWidgetReceiver::class.java,
        SsuWeeklyTimetableWidgetReceiver::class.java
    )

    fun hasAnyInstalledWidgets(
        context: Context,
        installedIdsProvider: (Context, Class<*>) -> IntArray = ::defaultInstalledIds
    ): Boolean {
        return receiverClasses.any { receiverClass ->
            installedIdsProvider(context, receiverClass).isNotEmpty()
        }
    }

    private fun defaultInstalledIds(context: Context, receiverClass: Class<*>): IntArray {
        return try {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, receiverClass)
            manager.getAppWidgetIds(component)
        } catch (_: Exception) {
            IntArray(0)
        }
    }
}
