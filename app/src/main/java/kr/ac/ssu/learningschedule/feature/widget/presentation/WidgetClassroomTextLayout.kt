package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import kotlin.math.ceil

internal data class WidgetClassroomTextLayout(val titleFontSp: Float, val titleHeightDp: Float,
    val roomFontSp: Float, val roomHeightDp: Float, val roomLines: Int)

/** Measure native wrapped text instead of reserving a single clipped classroom line. */
internal fun widgetClassroomTextLayout(context: Context, room: String, widthDp: Float,
    heightDp: Float, expanded: Boolean): WidgetClassroomTextLayout {
    val metrics = context.resources.displayMetrics
    fun measure(text: String, font: Float, bold: Boolean = false): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, font, metrics)
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val builder = StaticLayout.Builder.obtain(text, 0, text.length, paint,
            (widthDp * metrics.density).toInt().coerceAtLeast(1))
            .setIncludePad(true)
        // TextView uses fallback-font line spacing on Android 9+, including Korean glyphs.
        if (Build.VERSION.SDK_INT >= 28) builder.setUseLineSpacingFromFallbacks(true)
        return builder.build()
    }
    val available = (heightDp - 4f).coerceAtLeast(1f)
    var chosen: WidgetClassroomTextLayout? = null
    for (step in 0..30) {
        val roomFont = ((if (expanded) 8.5f else 7.5f) - step * 0.25f).coerceAtLeast(1f)
        val titleFont = if (roomFont >= 7f) if (expanded && heightDp >= 44f) 9.2f else 8f else maxOf(4f, roomFont + 1f)
        val title = measure("수업", titleFont, true)
        val wrapped = measure(room, roomFont)
        val titleHeight = ceil(title.height / metrics.density) + 0.5f
        val roomHeight = ceil(wrapped.height / metrics.density) + 0.5f
        chosen = WidgetClassroomTextLayout(titleFont, titleHeight, roomFont, roomHeight, wrapped.lineCount)
        if (titleHeight + roomHeight <= available) return chosen
    }
    return requireNotNull(chosen)
}

internal fun widgetHourFontSp(context: Context, heightDp: Float, maximum: Float): Float {
    val metrics = context.resources.displayMetrics
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    for (step in 0..32) {
        val font = (maximum - step * 0.25f).coerceAtLeast(1f)
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, font, metrics)
        val bounds = paint.fontMetricsInt
        if ((bounds.bottom - bounds.top) / metrics.density <= heightDp - 1f) return font
    }
    return 1f
}
