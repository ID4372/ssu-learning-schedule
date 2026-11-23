package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.TIMETABLE_ZONE

@Immutable
internal data class TimetableSubjectTone(
    val container: Color,
    val border: Color,
    val title: Color,
    val meta: Color,
    val badgeContainer: Color,
    val badgeText: Color
)

@Immutable
internal data class TimetablePalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceMuted: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val todayColumnBackground: Color,
    val todayHeaderText: Color,
    val disabledContainer: Color,
    val disabledText: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val subjectTones: List<TimetableSubjectTone>
) {
    fun subjectTone(slot: Int): TimetableSubjectTone =
        subjectTones[Math.floorMod(slot, subjectTones.size)]
}

private val LightTimetablePalette = TimetablePalette(
    isDark = false,
    background = Color(0xFFF6F8F9),
    surface = Color(0xFFFFFFFF),
    surfaceMuted = Color(0xFFF0F4F5),
    border = Color(0xFFDAE3E6),
    textPrimary = Color(0xFF182124),
    textSecondary = Color(0xFF46565C),
    accent = Color(0xFF006874),
    onAccent = Color(0xFFFFFFFF),
    accentContainer = Color(0xFFD4F3F5),
    onAccentContainer = Color(0xFF00363D),
    todayColumnBackground = Color(0xFFE4F5F5),
    todayHeaderText = Color(0xFF006874),
    disabledContainer = Color(0xFFE9EFF1),
    disabledText = Color(0xFF65777D),
    warningContainer = Color(0xFFFFF0CE),
    onWarningContainer = Color(0xFF3E2B00),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    infoContainer = Color(0xFFDFEEFF),
    onInfoContainer = Color(0xFF123D63),
    subjectTones = listOf(
        // 0: Teal (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFBDECEB),
            border = Color(0xFF94CFD0),
            title = Color(0xFF00363D),
            meta = Color(0xFF2E565B),
            badgeContainer = Color(0xFFD4F3F5),
            badgeText = Color(0xFF00363D)
        ),
        // 1: Violet (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFEAE1FF),
            border = Color(0xFFC9B8F5),
            title = Color(0xFF2C1B52),
            meta = Color(0xFF4C3C73),
            badgeContainer = Color(0xFFF3EEFF),
            badgeText = Color(0xFF2C1B52)
        ),
        // 2: Sage (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFDDF1D8),
            border = Color(0xFFB3D9AA),
            title = Color(0xFF1E381A),
            meta = Color(0xFF3C5737),
            badgeContainer = Color(0xFFEAF7E7),
            badgeText = Color(0xFF1E381A)
        ),
        // 3: Blue (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFD4E8FF),
            border = Color(0xFFA5CCF5),
            title = Color(0xFF10325A),
            meta = Color(0xFF345275),
            badgeContainer = Color(0xFFE6F2FF),
            badgeText = Color(0xFF10325A)
        ),
        // 4: Amber / Peach (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFFBE5CF),
            border = Color(0xFFE8C4A0),
            title = Color(0xFF4A2E10),
            meta = Color(0xFF6B4E30),
            badgeContainer = Color(0xFFFDF1E4),
            badgeText = Color(0xFF4A2E10)
        ),
        // 5: Rose (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFFF9DBE7),
            border = Color(0xFFE6B5C8),
            title = Color(0xFF541F35),
            meta = Color(0xFF733D53),
            badgeContainer = Color(0xFFFCEBF2),
            badgeText = Color(0xFF541F35)
        )
    )
)

private val DarkTimetablePalette = TimetablePalette(
    isDark = true,
    background = Color(0xFF101719),
    surface = Color(0xFF182123),
    surfaceMuted = Color(0xFF1D282B),
    border = Color(0xFF334044),
    textPrimary = Color(0xFFE0E8EA),
    textSecondary = Color(0xFFB9C9CF),
    accent = Color(0xFF80D5DD),
    onAccent = Color(0xFF00363D),
    accentContainer = Color(0xFF004F58),
    onAccentContainer = Color(0xFFD4F3F5),
    todayColumnBackground = Color(0xFF1F3D40),
    todayHeaderText = Color(0xFF80D5DD),
    disabledContainer = Color(0xFF2C383C),
    disabledText = Color(0xFF9EB0B6),
    warningContainer = Color(0xFF493500),
    onWarningContainer = Color(0xFFFFE3A3),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    infoContainer = Color(0xFF173C60),
    onInfoContainer = Color(0xFFD0E4FF),
    subjectTones = listOf(
        // 0: Teal Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF16575A),
            border = Color(0xFF356E71),
            title = Color(0xFFE0E8EA),
            meta = Color(0xFFB9C9CF),
            badgeContainer = Color(0xFF004F58),
            badgeText = Color(0xFFD4F3F5)
        ),
        // 1: Violet Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF4B3F75),
            border = Color(0xFF6A5D96),
            title = Color(0xFFECE6FF),
            meta = Color(0xFFD2C7F0),
            badgeContainer = Color(0xFF382E5C),
            badgeText = Color(0xFFEAE1FF)
        ),
        // 2: Sage Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF395B39),
            border = Color(0xFF557A55),
            title = Color(0xFFE3F2E0),
            meta = Color(0xFFC2DAC0),
            badgeContainer = Color(0xFF294529),
            badgeText = Color(0xFFDDF1D8)
        ),
        // 3: Blue Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF264765),
            border = Color(0xFF42688A),
            title = Color(0xFFE0EFFF),
            meta = Color(0xFFBDD5EE),
            badgeContainer = Color(0xFF1B354D),
            badgeText = Color(0xFFD4E8FF)
        ),
        // 4: Amber / Peach Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF634B35),
            border = Color(0xFF85694E),
            title = Color(0xFFFCEEE0),
            meta = Color(0xFFE0CBB6),
            badgeContainer = Color(0xFF4D3927),
            badgeText = Color(0xFFFBE5CF)
        ),
        // 5: Rose Dark (Figma V3)
        TimetableSubjectTone(
            container = Color(0xFF703E58),
            border = Color(0xFF915B77),
            title = Color(0xFFFCE8F0),
            meta = Color(0xFFE2C2D0),
            badgeContainer = Color(0xFF572E44),
            badgeText = Color(0xFFF9DBE7)
        )
    )
)

@Composable
internal fun timetablePalette(): TimetablePalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) DarkTimetablePalette else LightTimetablePalette
}

private val KstTimestampFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")

internal fun formatTimetableLastSuccess(raw: String): String {
    val parsed = runCatching { Instant.parse(raw) }.getOrNull()
    return if (parsed != null) {
        val kst = parsed.atZone(TIMETABLE_ZONE).format(KstTimestampFormatter)
        "마지막 원본 조회 성공: $kst KST ($raw)"
    } else {
        "마지막 원본 조회 성공 (원본 표기): $raw"
    }
}

internal object TimetableIcons {
    val Refresh: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimetableRefresh",
            defaultWidth = 18.dp,
            defaultHeight = 18.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12f)
                arcToRelative(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, -2.64f, -6.36f)
                moveTo(21f, 3f)
                verticalLineToRelative(6f)
                horizontalLineToRelative(-6f)
            }
        }.build()
    }

    val Calendar: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimetableCalendar",
            defaultWidth = 18.dp,
            defaultHeight = 18.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 4f)
                horizontalLineToRelative(14f)
                arcToRelative(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 2f, 2f)
                verticalLineToRelative(13f)
                arcToRelative(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, -2f, 2f)
                horizontalLineToRelative(-14f)
                arcToRelative(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, -2f, -2f)
                verticalLineToRelative(-13f)
                arcToRelative(2f, 2f, 0f, isMoreThanHalf = false, isPositiveArc = true, 2f, -2f)
                close()
                moveTo(8f, 2f)
                verticalLineToRelative(4f)
                moveTo(16f, 2f)
                verticalLineToRelative(4f)
                moveTo(3f, 10f)
                horizontalLineToRelative(18f)
            }
        }.build()
    }

    val Clock: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimetableClock",
            defaultWidth = 18.dp,
            defaultHeight = 18.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21f, 12f)
                arcToRelative(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, -18f, 0f)
                arcToRelative(9f, 9f, 0f, isMoreThanHalf = true, isPositiveArc = true, 18f, 0f)
                close()
                moveTo(12f, 7f)
                verticalLineToRelative(5f)
                lineToRelative(3f, 2f)
            }
        }.build()
    }

    val Location: ImageVector by lazy {
        ImageVector.Builder(
            name = "TimetableLocation",
            defaultWidth = 18.dp,
            defaultHeight = 18.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 21f)
                reflectiveCurveToRelative(7f, -5.8f, 7f, -11f)
                arcToRelative(7f, 7f, 0f, isMoreThanHalf = true, isPositiveArc = false, -14f, 0f)
                curveToRelative(0f, 5.2f, 7f, 11f, 7f, 11f)
                close()
                moveTo(14.5f, 10f)
                arcToRelative(2.5f, 2.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, -5f, 0f)
                arcToRelative(2.5f, 2.5f, 0f, isMoreThanHalf = true, isPositiveArc = true, 5f, 0f)
                close()
            }
        }.build()
    }
}
