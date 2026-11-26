package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

internal val VisibilityOnIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VisibilityOn",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = addPathNodes(
                "M2 12C3.8 7.9 7.6 5.5 12 5.5C16.4 5.5 20.2 7.9 22 12C20.2 16.1 16.4 18.5 12 18.5" +
                    "C7.6 18.5 3.8 16.1 2 12Z"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = addPathNodes(
                "M12 9A3 3 0 1 0 12 15A3 3 0 1 0 12 9Z"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()
}

internal val VisibilityOffIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "VisibilityOff",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = addPathNodes(
                "M3 3L21 21"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = addPathNodes(
                "M10.6 5.65C11.06 5.55 11.52 5.5 12 5.5C16.4 5.5 20.2 7.9 22 12" +
                    "C21.25 13.7 20.12 15.13 18.72 16.2"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = addPathNodes(
                "M6.4 7.05C4.55 8.15 3.03 9.85 2 12C3.8 16.1 7.6 18.5 12 18.5" +
                    "C13.45 18.5 14.84 18.23 16.1 17.75"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = addPathNodes(
                "M9.88 9.88A3 3 0 0 0 14.12 14.12"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
    }.build()
}

internal val ErrorOutlineIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ErrorOutline",
        defaultWidth = 20.dp,
        defaultHeight = 20.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        addPath(
            pathData = addPathNodes(
                "M12 2.5A9.5 9.5 0 1 0 12 21.5A9.5 9.5 0 1 0 12 2.5Z"
            ),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        addPath(
            pathData = addPathNodes("M12 7.5V13"),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round
        )
        addPath(
            pathData = addPathNodes("M12 16.3A0.9 0.9 0 1 0 12 18.1A0.9 0.9 0 1 0 12 16.3Z"),
            fill = SolidColor(Color.Black)
        )
    }.build()
}
