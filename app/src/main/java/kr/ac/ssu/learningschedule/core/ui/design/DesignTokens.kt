package kr.ac.ssu.learningschedule.core.ui.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Typography
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy

object PlannerSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    val touchTarget = 48.dp
}

object PlannerShapes {
    val badge = RoundedCornerShape(7.dp)
    val timetable = RoundedCornerShape(8.dp)
    val selector = RoundedCornerShape(11.dp)
    val control = RoundedCornerShape(12.dp)
    val card = RoundedCornerShape(16.dp)
    val emphasis = RoundedCornerShape(20.dp)
}

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = size.sp,
        lineHeight = line.sp,
        fontWeight = weight,
        letterSpacing = 0.sp
    )

val PlannerTypography = Typography(
    headlineSmall = text(28, 36, FontWeight.SemiBold),
    titleLarge = text(22, 30, FontWeight.SemiBold),
    titleMedium = text(18, 26, FontWeight.Bold),
    titleSmall = text(16, 24, FontWeight.Medium),
    bodyLarge = text(16, 24),
    bodyMedium = text(14, 22),
    bodySmall = text(12, 18),
    labelLarge = text(14, 20, FontWeight.Medium),
    labelMedium = text(12, 18, FontWeight.Medium),
    labelSmall = text(11, 16, FontWeight.Normal)
)

data class SemanticColors(
    val foreground: Color,
    val container: Color,
    val onContainer: Color
)

data class DeadlineBarColors(
    val urgent: SemanticColors,
    val warning: SemanticColors,
    val safe: SemanticColors,
    val track: Color
)

data class PlannerColors(
    val warning: SemanticColors,
    val success: SemanticColors,
    val info: SemanticColors,
    val subjects: List<SemanticColors>,
    val cardSurface: Color,
    val cardBorder: Color,
    val dangerCardContainer: Color,
    val deadlineBar: DeadlineBarColors
)

private fun pair(fg: Long, bg: Long, on: Long) = SemanticColors(Color(fg), Color(bg), Color(on))

fun plannerColors(dark: Boolean): PlannerColors = if (dark) {
    val warning = pair(0xFFF0C36A, 0xFF42340F, 0xFFFFE4A5)
    val success = pair(0xFF9BD8B5, 0xFF173D2B, 0xFFC0EED2)
    val info = pair(0xFFA6CDFF, 0xFF173C60, 0xFFD0E4FF)
    val urgent = pair(0xFFFFB4AB, 0xFF321D1D, 0xFFFFB4AB)
    PlannerColors(
        warning = warning,
        success = success,
        info = info,
        subjects = subjectColors(true),
        cardSurface = Color(0xFF182123),
        cardBorder = Color(0xFF334044),
        dangerCardContainer = Color(0xFF321D1D),
        deadlineBar = DeadlineBarColors(
            urgent = urgent,
            warning = warning,
            safe = success,
            track = Color(0xFF334044)
        )
    )
} else {
    val warning = pair(0xFFCB8500, 0xFFFFF2D9, 0xFF875400)
    val success = pair(0xFF236747, 0xFFD8F2E2, 0xFF123C29)
    val info = pair(0xFF245C8E, 0xFFDFEEFF, 0xFF123D63)
    val urgent = pair(0xFFBA1A1A, 0xFFFFDAD6, 0xFF410002)
    PlannerColors(
        warning = warning,
        success = success,
        info = info,
        subjects = subjectColors(false),
        cardSurface = Color(0xFFFFFFFF),
        cardBorder = Color(0xFFDAE3E6),
        dangerCardContainer = Color(0xFFFFF6F5),
        deadlineBar = DeadlineBarColors(
            urgent = urgent,
            warning = warning,
            safe = success,
            track = Color(0xFFE9EFF1)
        )
    )
}

private fun subjectColors(dark: Boolean): List<SemanticColors> = listOf(
    0xFFD4F3F5 to 0xFF00363D,
    0xFFDCEBFF to 0xFF163E70,
    0xFFEAE2FF to 0xFF493178,
    0xFFF9E0EA to 0xFF71334E,
    0xFFFAEDCD to 0xFF644B0B,
    0xFFDFEEDB to 0xFF304D2A
).map { (light, ink) -> if (dark) pair(light, ink, light) else pair(ink, light, ink) }

val LocalPlannerColors = staticCompositionLocalOf { plannerColors(false) }

val LocalDeadlineHealthBarPolicy = staticCompositionLocalOf { DeadlineHealthBarPolicy.DEFAULT }
