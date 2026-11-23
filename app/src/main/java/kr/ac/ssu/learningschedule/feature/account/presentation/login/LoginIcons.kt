package kr.ac.ssu.learningschedule.feature.account.presentation.login

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

private val SsuDeepTeal = Color(0xFF006E93)
private val SsuBrightCyan = Color(0xFF00A7CB)
private val SsuSoftTeal = Color(0xFF62C6C6)

/**
 * Official SSU wordmark vector derived from `docs/design/figma-exports/S01-login/light.svg`.
 * Brand colors remain constant across Light and Dark themes.
 */
internal val SsuWordmarkVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "SsuWordmark",
        defaultWidth = 179.dp,
        defaultHeight = 76.dp,
        viewportWidth = 179.2f,
        viewportHeight = 75.7f
    ).apply {
        group(translationX = -105.173f, translationY = -119.081f) {
            addPath(
                pathData = addPathNodes(
                    "M105.173 119.312V175.266H138.468L138.931 174.341L139.162 172.491L139.393 172.26" +
                        "V168.561L139.162 168.329V167.173L138.931 166.942L138.699 165.555L135.694 159.543" +
                        "L132.225 154.457L131.532 153.763L127.832 147.983L125.751 142.896V142.202" +
                        "L125.289 141.277L125.058 139.197L124.827 138.965V137.578L124.595 137.347V132.723" +
                        "L124.827 132.491L125.058 129.254L125.289 129.023V128.098L125.52 127.867" +
                        "L126.214 124.399L126.676 123.705L127.601 120.931L128.526 119.312H105.173Z"
                ),
                fill = SolidColor(SsuDeepTeal)
            )
            addPath(
                pathData = addPathNodes(
                    "M241.358 128.329L241.127 128.561H223.324V185.439L223.555 185.671V187.058" +
                        "L224.017 188.445L225.636 190.988L227.254 192.376L229.567 193.532H230.26" +
                        "L230.491 193.763H234.191L234.422 193.532L235.809 193.301L237.659 192.376" +
                        "L239.046 191.22L239.971 190.064L241.358 187.058V185.671L241.59 185.439" +
                        "V128.561L241.358 128.329Z"
                ),
                fill = SolidColor(SsuDeepTeal)
            )
            addPath(
                pathData = addPathNodes(
                    "M256.85 119.312V166.017L256.618 166.249L256.387 170.179L256.156 170.41V171.335" +
                        "L255.231 173.647L253.613 175.266H253.381H284.364V119.312H256.85Z"
                ),
                fill = SolidColor(SsuBrightCyan)
            )
            addPath(
                pathData = addPathNodes(
                    "M145.867 128.329L144.48 129.948L144.249 130.642L143.324 131.798L141.705 135.266" +
                        "L141.243 136.653V137.347L141.012 137.578V138.272L140.78 138.503V139.428" +
                        "L140.549 139.659L140.318 144.746L140.549 144.977V147.058L140.78 147.289V148.445" +
                        "L141.012 148.676L141.243 150.526L142.399 153.994L143.555 156.306V156.769" +
                        "L146.098 161.393L152.341 170.642L154.191 174.341L154.884 176.422L155.116 178.503" +
                        "L155.347 178.734V183.821L155.116 184.052L154.653 187.058L154.191 188.445" +
                        "L153.497 189.601V190.064L152.572 191.682L150.029 194.688H170.376L171.532 192.838" +
                        "L172.919 189.832L173.613 187.751L173.844 186.133L174.075 185.902L174.306 182.202" +
                        "L174.538 181.971V179.89L174.306 179.659V177.578L174.075 177.347L173.844 175.035" +
                        "L173.613 174.803V174.11L173.15 172.723L171.301 168.561L170.838 168.098" +
                        "L168.757 164.168L163.208 155.844L162.514 154.225L161.59 152.838V152.376" +
                        "L160.896 151.22L160.202 149.139V148.445L159.74 147.289V146.133L159.509 145.902" +
                        "V143.821L159.277 143.59L159.509 139.428L159.74 139.197V138.272L159.971 138.04" +
                        "L160.202 136.422L160.665 135.728L160.896 134.572L163.208 130.642L165.289 128.329" +
                        "H145.867Z"
                ),
                fill = SolidColor(SsuBrightCyan)
            )
            addPath(
                pathData = addPathNodes(
                    "M170.144 119.543L168.526 121.624L167.601 123.474L166.676 126.249V127.173" +
                        "L166.445 127.405V132.723L166.676 132.954V133.879L166.907 134.11V134.803" +
                        "L167.601 136.884L169.22 140.121L171.532 143.59L175.694 148.908L176.156 149.832" +
                        "L178.931 153.532L179.162 154.225L180.318 155.844L182.63 160.931V161.624" +
                        "L183.324 163.705V164.861L183.555 165.092V169.254L183.324 169.486L182.861 172.491" +
                        "L181.705 175.035V175.497H215.462L215.694 175.266V119.081H170.838L170.144 119.543Z"
                ),
                fill = SolidColor(SsuSoftTeal)
            )
        }
    }.build()
}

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
