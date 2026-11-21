package kr.ac.ssu.learningschedule.feature.widget.presentation

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Android 홈 화면 런처의 위젯 추가·업데이트·삭제 브로드캐스트를 수신해
 * `SsuScheduleWidget`에 연결하는 진입점.
 */
class SsuScheduleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SsuScheduleWidget()
}
