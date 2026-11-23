package kr.ac.ssu.learningschedule.app.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.ui.design.LocalDeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerTypography
import kr.ac.ssu.learningschedule.core.ui.design.plannerColors

private val LightColors = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD4F3F5),
    onPrimaryContainer = Color(0xFF00363D),
    secondary = Color(0xFF4A6267),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD0E7EB),
    onSecondaryContainer = Color(0xFF102F34),
    tertiary = Color(0xFF525E91),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFE2FF),
    onTertiaryContainer = Color(0xFF111A44),
    background = Color(0xFFF6F8F9),
    onBackground = Color(0xFF182124),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF182124),
    surfaceContainerLow = Color(0xFFF0F4F5),
    surfaceContainer = Color(0xFFE9EFF1),
    surfaceContainerHigh = Color(0xFFE1E9EC),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xFFDAE3E6),
    surfaceVariant = Color(0xFFE1E9EC),
    onSurfaceVariant = Color(0xFF46565C),
    outline = Color(0xFF6B7B81),
    outlineVariant = Color(0xFFDAE3E6),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    inverseSurface = Color(0xFF283438),
    inverseOnSurface = Color(0xFFF0F4F5),
    inversePrimary = Color(0xFF80D5DD),
    surfaceTint = Color(0xFF006874),
    scrim = Color(0xFF000000)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF80D5DD),
    onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58),
    onPrimaryContainer = Color(0xFFD4F3F5),
    secondary = Color(0xFFB1CBD0),
    onSecondary = Color(0xFF1C3439),
    secondaryContainer = Color(0xFF344C51),
    onSecondaryContainer = Color(0xFFD0E7EB),
    tertiary = Color(0xFFBBC5F8),
    onTertiary = Color(0xFF242F60),
    tertiaryContainer = Color(0xFF3B4778),
    onTertiaryContainer = Color(0xFFDFE2FF),
    background = Color(0xFF101719),
    onBackground = Color(0xFFE0E8EA),
    surface = Color(0xFF101719),
    onSurface = Color(0xFFE0E8EA),
    surfaceContainerLow = Color(0xFF182123),
    surfaceContainer = Color(0xFF1D282B),
    surfaceContainerHigh = Color(0xFF283438),
    surfaceContainerLowest = Color(0xFF0B1113),
    surfaceContainerHighest = Color(0xFF334044),
    surfaceVariant = Color(0xFF283438),
    onSurfaceVariant = Color(0xFFB9C9CF),
    outline = Color(0xFF89999F),
    outlineVariant = Color(0xFF334044),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    inverseSurface = Color(0xFFE0E8EA),
    inverseOnSurface = Color(0xFF182124),
    inversePrimary = Color(0xFF006874),
    surfaceTint = Color(0xFF80D5DD),
    scrim = Color(0xFF000000)
)

@Composable
fun SsuScheduleTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    deadlineHealthBarPolicy: DeadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT,
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    CompositionLocalProvider(
        LocalPlannerColors provides plannerColors(darkTheme),
        LocalDeadlineHealthBarPolicy provides deadlineHealthBarPolicy
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = PlannerTypography,
            content = content
        )
    }
}
