package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing

internal val HOME_KST_ZONE: ZoneId = ZoneId.of("Asia/Seoul")

private val HOME_HEADER_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN).withZone(HOME_KST_ZONE)

private val HOME_COMPACT_DEADLINE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("M/d(E) HH:mm", Locale.KOREAN).withZone(HOME_KST_ZONE)

internal fun formatHomeHeaderDateKst(instant: Instant): String =
    HOME_HEADER_DATE_FORMATTER.format(instant)

internal fun formatHomeDeadlineKst(instant: Instant): String =
    "${HOME_COMPACT_DEADLINE_FORMATTER.format(instant)} KST"

internal fun formatRemainingDeadlineLabel(remaining: Duration): String {
    if (remaining.isNegative) return "마감 지남"
    val totalMinutes = remaining.toMinutes()
    if (totalMinutes < 1L) return "1분 미만 남음"
    if (totalMinutes < 60L) return "${totalMinutes}분 남음"
    val totalHours = remaining.toHours()
    if (totalHours < 24L) return "${totalHours}시간 남음"
    val totalDays = totalHours / 24L
    return "${totalDays}일 남음"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier.heightIn(min = PlannerSpacing.touchTarget),
                    contentPadding = PaddingValues(horizontal = PlannerSpacing.sm, vertical = PlannerSpacing.xs)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        HomeChevronRightIcon(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun HomeCard(
    modifier: Modifier = Modifier,
    containerColor: Color = LocalPlannerColors.current.cardSurface,
    content: @Composable ColumnScope.() -> Unit
) {
    val planner = LocalPlannerColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = PlannerShapes.card,
        color = containerColor,
        border = BorderStroke(1.dp, planner.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
            content = content
        )
    }
}

@Composable
internal fun HomeChevronRightIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(
            width = (size.minDimension * 0.13f).coerceAtLeast(1.5f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
        val path = Path().apply {
            moveTo(size.width * 0.34f, size.height * 0.2f)
            lineTo(size.width * 0.68f, size.height * 0.5f)
            lineTo(size.width * 0.34f, size.height * 0.8f)
        }
        drawPath(path = path, color = color, style = stroke)
    }
}
