package kr.ac.ssu.learningschedule.app.navigation

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Shared outline icons; NavigationBarItem supplies selected/unselected colors. */
internal val AppDestination.navigationIcon: ImageVector
    get() = when (this) {
        AppDestination.HOME -> homeIcon
        AppDestination.TIMETABLE -> timetableIcon
        AppDestination.LEARNING -> learningIcon
        AppDestination.NOTICE -> noticeIcon
        else -> error("Destination has no primary navigation icon: $this")
    }

private val homeIcon by lazy {
    navigationIcon("Home", "M3 10.5L12 3L21 10.5", "M5 9V21H10V15H14V21H19V9")
}

private val timetableIcon by lazy {
    navigationIcon("Timetable",
        "M5 5H19Q21 5 21 7V19Q21 21 19 21H5Q3 21 3 19V7Q3 5 5 5Z",
        "M8 3V7M16 3V7M3 11H21M3 16H21M9 11V21M15 11V21")
}

private val learningIcon by lazy {
    navigationIcon("Learning",
        "M9 5H6Q4 5 4 7V20Q4 22 6 22H18Q20 22 20 20V7Q20 5 18 5H15",
        "M10 2H14Q15 2 15 3V6H9V3Q9 2 10 2Z",
        "M8 14L11 17L16 11")
}

private val noticeIcon by lazy {
    navigationIcon("Notices", "M4 9H9L20 4V20L9 15H4Q2 15 2 13V11Q2 9 4 9Z",
        "M9 9V15M5 15L7 21H10L8 15")
}

private fun navigationIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 24f, viewportHeight = 24f).apply {
        paths.forEach { path ->
            addPath(pathData = addPathNodes(path), stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round)
        }
    }.build()

@Composable
internal fun SettingsNavigationButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(imageVector = settingsIcon, contentDescription = "설정", modifier = Modifier.size(26.dp))
    }
}

private val settingsIcon by lazy {
    navigationIcon("Settings",
        "M10 2H14L14.8 4.6L17.2 6L19.9 5.4L21.9 8.8L20 10.8V13.2L21.9 15.2L19.9 18.6L17.2 18L14.8 19.4L14 22H10L9.2 19.4L6.8 18L4.1 18.6L2.1 15.2L4 13.2V10.8L2.1 8.8L4.1 5.4L6.8 6L9.2 4.6Z",
        "M15.5 12A3.5 3.5 0 1 0 8.5 12A3.5 3.5 0 1 0 15.5 12Z")
}
