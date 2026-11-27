package kr.ac.ssu.learningschedule.feature.widget.presentation

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.background
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.cornerRadius
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.color.ColorProviders as GlanceColorProviders
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import java.time.Duration
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthEvaluation
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus

private val WidgetV3LightScheme = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9F3F5),
    onPrimaryContainer = Color(0xFF00363D),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF182124),
    surfaceVariant = Color(0xFFD9F3F5),
    onSurfaceVariant = Color(0xFF46565C),
    outline = Color(0xFFDAE3E6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private val WidgetV3DarkScheme = darkColorScheme(
    primary = Color(0xFF80D5DD),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFFD4F3F5),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3439),
    surface = Color(0xFF182123),
    onSurface = Color(0xFFE0E8EA),
    surfaceVariant = Color(0xFF004F58),
    onSurfaceVariant = Color(0xFFB9C9CF),
    outline = Color(0xFF334044),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005)
)

internal data class WidgetSubjectToneProviders(
    val container: ColorProvider,
    val title: ColorProvider,
    val meta: ColorProvider,
    val room: ColorProvider = meta
)

/**
 * S09 요약 위젯 V3 및 주간 시간표 위젯 V3.1이 공유하는 Glance 색상 토큰.
 *
 * S08의 [AppThemePreference] (`LIGHT` / `DARK` / `SYSTEM`)에 따라
 * 수동 라이트·다크 고정 또는 시스템 주간/야간 자동 전환(`DayNightColorProvider`)을 생성한다.
 */
internal data class WidgetV3Palette(
    val themePreference: AppThemePreference,
    val surface: ColorProvider,
    val border: ColorProvider,
    val primary: ColorProvider,
    val textPrimary: ColorProvider,
    val textSecondary: ColorProvider,
    val textMuted: ColorProvider,
    val classCardSurface: ColorProvider,
    val classCardTitle: ColorProvider,
    val classCardDivider: ColorProvider,
    val error: ColorProvider,
    val errorContainer: ColorProvider,
    val deadlineUrgent: ColorProvider,
    val deadlineWarning: ColorProvider,
    val deadlineUrgentInk: ColorProvider,
    val deadlineWarningInk: ColorProvider,
    val deadlineSafe: ColorProvider,
    val deadlineTrack: ColorProvider,
    val semesterBadgeBg: ColorProvider,
    val semesterBadgeText: ColorProvider,
    val todayHeaderBg: ColorProvider,
    val todayColumnBg: ColorProvider,
    val todayHeaderText: ColorProvider,
    val gridBorder: ColorProvider,
    val subjectTones: List<WidgetSubjectToneProviders>
) {
    fun deadlineColor(status: DeadlineHealthStatus): ColorProvider = when (status) {
        DeadlineHealthStatus.URGENT -> deadlineUrgent
        DeadlineHealthStatus.WARNING -> deadlineWarning
        DeadlineHealthStatus.SAFE -> deadlineSafe
        DeadlineHealthStatus.PAST_DUE,
        DeadlineHealthStatus.NO_DEADLINE -> textMuted
    }

    fun deadlineTextColor(status: DeadlineHealthStatus): ColorProvider = when (status) {
        DeadlineHealthStatus.URGENT -> deadlineUrgentInk
        DeadlineHealthStatus.WARNING -> deadlineWarningInk
        else -> deadlineColor(status)
    }

    fun subjectTone(slot: Int): WidgetSubjectToneProviders {
        return subjectTones[Math.floorMod(slot, subjectTones.size)]
    }

    fun glanceColorProviders(): GlanceColorProviders = when (themePreference) {
        AppThemePreference.LIGHT -> ColorProviders(light = WidgetV3LightScheme, dark = WidgetV3LightScheme)
        AppThemePreference.DARK -> ColorProviders(light = WidgetV3DarkScheme, dark = WidgetV3DarkScheme)
        AppThemePreference.SYSTEM -> ColorProviders(light = WidgetV3LightScheme, dark = WidgetV3DarkScheme)
    }
}

internal object WidgetThemeResolver {

    fun resolve(themePreference: AppThemePreference): WidgetV3Palette {
        fun color(light: Color, dark: Color): ColorProvider = when (themePreference) {
            AppThemePreference.LIGHT -> ColorProvider(light)
            AppThemePreference.DARK -> ColorProvider(dark)
            AppThemePreference.SYSTEM -> DayNightColorProvider(day = light, night = dark)
        }

        // S03 `TimetablePalette`와 동일한 6색 과목 팔레트를 Light/Dark 일관되게 유지한다.
        val subjectTones = listOf(
            // 0: Teal
            WidgetSubjectToneProviders(
                container = color(Color(0xFFBDECEB), Color(0xFF16575A)),
                title = color(Color(0xFF00363D), Color(0xFFE0E8EA)),
                meta = color(Color(0xFF2E565B), Color(0xFFB9C9CF))
            ),
            // 1: Violet
            WidgetSubjectToneProviders(
                container = color(Color(0xFFEAE1FF), Color(0xFF4B3F75)),
                title = color(Color(0xFF2C1B52), Color(0xFFECE6FF)),
                meta = color(Color(0xFF4C3C73), Color(0xFFD2C7F0))
            ),
            // 2: Sage
            WidgetSubjectToneProviders(
                container = color(Color(0xFFDDF1D8), Color(0xFF395B39)),
                title = color(Color(0xFF1E381A), Color(0xFFE3F2E0)),
                meta = color(Color(0xFF3C5737), Color(0xFFC2DAC0))
            ),
            // 3: Blue
            WidgetSubjectToneProviders(
                container = color(Color(0xFFD4E8FF), Color(0xFF264765)),
                title = color(Color(0xFF10325A), Color(0xFFE0EFFF)),
                meta = color(Color(0xFF345275), Color(0xFFBDD5EE))
            ),
            // 4: Amber / Peach
            WidgetSubjectToneProviders(
                container = color(Color(0xFFFBE5CF), Color(0xFF634B35)),
                title = color(Color(0xFF4A2E10), Color(0xFFFCEEE0)),
                meta = color(Color(0xFF6B4E30), Color(0xFFE0CBB6))
            ),
            // 5: Rose
            WidgetSubjectToneProviders(
                container = color(Color(0xFFF9DBE7), Color(0xFF703E58)),
                title = color(Color(0xFF541F35), Color(0xFFFCE8F0)),
                meta = color(Color(0xFF733D53), Color(0xFFE2C2D0))
            )
        )

        return WidgetV3Palette(
            themePreference = themePreference,
            surface = color(Color(0xFFFFFFFF), Color(0xFF182123)),
            border = color(Color(0xFFDAE3E6), Color(0xFF334044)),
            primary = color(Color(0xFF006874), Color(0xFF80D5DD)),
            textPrimary = color(Color(0xFF182124), Color(0xFFE0E8EA)),
            textSecondary = color(Color(0xFF46565C), Color(0xFFB9C9CF)),
            textMuted = color(Color(0xFF46565C), Color(0xFFB9C9CF)),
            classCardSurface = color(Color(0xFFD4F3F5), Color(0xFF004F58)),
            classCardTitle = color(Color(0xFF00363D), Color(0xFFD4F3F5)),
            classCardDivider = color(Color(0xFFDAE3E6), Color(0xFF334044)),
            error = color(Color(0xFFBA1A1A), Color(0xFFFF8A80)),
            errorContainer = color(Color(0xFFFFDAD6), Color(0xFF93000A)),
            deadlineUrgent = color(Color(0xFFBB343E), Color(0xFFFF8F97)),
            deadlineWarning = color(Color(0xFFCB8500), Color(0xFFF0C36A)),
            deadlineUrgentInk = color(Color(0xFF9A1B27), Color(0xFFFFD3D6)),
            deadlineWarningInk = color(Color(0xFF875400), Color(0xFFFFE4A5)),
            deadlineSafe = color(Color(0xFF236747), Color(0xFF9BD8B5)),
            deadlineTrack = color(Color(0xFFE9EFF1), Color(0xFF334044)),
            semesterBadgeBg = color(Color(0xFFD4F3F5), Color(0xFF1A4B50)),
            semesterBadgeText = color(Color(0xFF006874), Color(0xFF80D5DD)),
            todayHeaderBg = color(Color(0xFFD4F3F5), Color(0xFF1D4D52)),
            todayColumnBg = color(Color(0xFFE8F7F7), Color(0xFF1B3A3E)),
            todayHeaderText = color(Color(0xFF006874), Color(0xFF80D5DD)),
            gridBorder = color(Color(0xFFDAE3E6), Color(0xFF334044)),
            subjectTones = subjectTones
        )
    }

    /** S09 V3.1 has its own grid palette; preserve the S03 color-slot ordering. */
    fun resolveTimetable(themePreference: AppThemePreference): WidgetV3Palette {
        fun color(light: Long, dark: Long): ColorProvider = when (themePreference) {
            AppThemePreference.LIGHT -> ColorProvider(Color(light))
            AppThemePreference.DARK -> ColorProvider(Color(dark))
            AppThemePreference.SYSTEM -> DayNightColorProvider(day = Color(light), night = Color(dark))
        }
        val tones = listOf(
            0xFFBDECEB to 0xFF19585D, 0xFFEAE2FF to 0xFF514279,
            0xFFDDF1D8 to 0xFF375D40, 0xFFD4E8FF to 0xFF264B68,
            0xFFFBE5CF to 0xFF674F38, 0xFFF9DAE8 to 0xFF70405A
        ).map { (light, dark) ->
            WidgetSubjectToneProviders(color(light, dark), color(0xFF182124, 0xFFF5FFFF),
                color(0xFF405158, 0xFFD0E6E8), color(0xFF526169, 0xFFB8D3D6))
        }
        return resolve(themePreference).copy(
            surface = color(0xFFFFFFFF, 0xFF172123),
            border = color(0xFFD9E3E6, 0xFF33464A),
            primary = color(0xFF006875, 0xFF7BE3E0),
            textPrimary = color(0xFF182124, 0xFFF1F6F7),
            textSecondary = color(0xFF526169, 0xFFB8D3D6),
            textMuted = color(0xFF526169, 0xFFAFC3C6),
            semesterBadgeBg = color(0xFFDDF6F5, 0xFF20575B),
            semesterBadgeText = color(0xFF006875, 0xFF7BE3E0),
            todayHeaderBg = color(0xFFD7F1F0, 0xFF22575A),
            todayColumnBg = color(0xFFE4F5F5, 0xFF204448),
            todayHeaderText = color(0xFF006875, 0xFF7BE3E0),
            gridBorder = color(0xFFD9E3E6, 0xFF33464A), subjectTones = tones
        )
    }

    /**
     * S08 마감 체력바 계산 결과에서 위젯용 남은 시간 문구를 생성한다.
     *
     * 마감 미정(`NO_DEADLINE`)이나 지난 마감(`PAST_DUE`)은 예정 마감 문구로 표시하지 않는다.
     */
    fun formatRemainingLabel(evaluation: DeadlineHealthEvaluation, compact: Boolean = false): String? {
        if (evaluation.status == DeadlineHealthStatus.NO_DEADLINE ||
            evaluation.status == DeadlineHealthStatus.PAST_DUE
        ) {
            return null
        }
        val remaining = evaluation.remainingDuration ?: return null
        if (remaining.isNegative) return null

        val totalMinutes = remaining.toMinutes().coerceAtLeast(1L)
        val totalHours = remaining.toHours()
        return if (totalHours >= 24L) {
            val days = totalHours / 24L
            if (compact) "D-$days" else "${days}일 남음"
        } else if (totalHours >= 1L) {
            if (compact) "${totalHours}시간" else "${totalHours}시간 남음"
        } else {
            if (compact) "${totalMinutes}분" else "${totalMinutes}분 남음"
        }
    }
}

/**
 * Glance RemoteViews 제약을 준수하는 전용 마감 체력바 컴포넌트.
 *
 * 일반 Compose의 `DeadlineHealthProgressBar` 대신 Glance 네이티브 [LinearProgressIndicator]를 사용하며,
 * 마감 없음(`NO_DEADLINE`) 및 지난 마감(`PAST_DUE`)은 예정 마감 막대로 렌더링하지 않는다.
 */
@Composable
internal fun WidgetDeadlineHealthBar(
    evaluation: DeadlineHealthEvaluation?,
    palette: WidgetV3Palette,
    height: Dp = 6.dp
) {
    if (evaluation == null ||
        !evaluation.shouldRenderBar ||
        evaluation.status == DeadlineHealthStatus.NO_DEADLINE ||
        evaluation.status == DeadlineHealthStatus.PAST_DUE
    ) {
        return
    }
    val ratio = (evaluation.remainingRatio ?: return).coerceIn(0f, 1f)
    LinearProgressIndicator(
        progress = ratio,
        modifier = GlanceModifier
            .fillMaxWidth()
            .height(height)
            .cornerRadius(height / 2),
        color = palette.deadlineColor(evaluation.status),
        backgroundColor = palette.deadlineTrack
    )
}

/** RemoteViews-compatible 1dp outline; content padding is measured inside this frame. */
@Composable
internal fun WidgetFrame(palette: WidgetV3Palette, radius: Dp, content: @Composable () -> Unit) {
    Box(GlanceModifier.fillMaxSize().background(palette.border).cornerRadius(radius).padding(1.dp)) {
        Box(GlanceModifier.fillMaxSize().background(palette.surface).cornerRadius(radius - 1.dp)) {
            content()
        }
    }
}
