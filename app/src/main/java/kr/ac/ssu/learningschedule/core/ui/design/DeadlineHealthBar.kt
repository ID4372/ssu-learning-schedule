package kr.ac.ssu.learningschedule.core.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthEvaluation
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus

fun DeadlineHealthStatus.displayLabel(): String = when (this) {
    DeadlineHealthStatus.NO_DEADLINE -> "마감 미정"
    DeadlineHealthStatus.PAST_DUE -> "지난 마감"
    DeadlineHealthStatus.URGENT -> "임박"
    DeadlineHealthStatus.WARNING -> "주의"
    DeadlineHealthStatus.SAFE -> "여유"
}

@Composable
fun DeadlineHealthBadge(
    status: DeadlineHealthStatus,
    modifier: Modifier = Modifier
) {
    val planner = LocalPlannerColors.current
    val scheme = MaterialTheme.colorScheme
    val colors = when (status) {
        DeadlineHealthStatus.URGENT -> planner.deadlineBar.urgent
        DeadlineHealthStatus.WARNING -> planner.deadlineBar.warning
        DeadlineHealthStatus.SAFE -> planner.deadlineBar.safe
        DeadlineHealthStatus.NO_DEADLINE,
        DeadlineHealthStatus.PAST_DUE -> SemanticColors(
            foreground = scheme.onSurfaceVariant,
            container = scheme.surfaceContainer,
            onContainer = scheme.onSurfaceVariant
        )
    }

    Surface(
        modifier = modifier,
        color = colors.container,
        contentColor = colors.onContainer,
        shape = PlannerShapes.badge
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 24.dp)
                .padding(horizontal = PlannerSpacing.sm, vertical = PlannerSpacing.xs),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = status.displayLabel(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
            )
        }
    }
}

/**
 * 마감까지 남은 시간 비율을 표현하는 공통 체력바 컴포넌트(S02·S05·S06·S08 미리보기).
 *
 * 마감이 없는 항목([DeadlineHealthStatus.NO_DEADLINE])에는 임의의 진행 막대를 그리지 않는다.
 */
@Composable
fun DeadlineHealthProgressBar(
    evaluation: DeadlineHealthEvaluation,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp
) {
    if (!evaluation.shouldRenderBar) {
        return
    }
    val ratio = evaluation.remainingRatio ?: 0f
    val planner = LocalPlannerColors.current
    val barColor = when (evaluation.status) {
        DeadlineHealthStatus.URGENT -> planner.deadlineBar.urgent.foreground
        DeadlineHealthStatus.WARNING -> planner.deadlineBar.warning.foreground
        DeadlineHealthStatus.SAFE -> planner.deadlineBar.safe.foreground
        DeadlineHealthStatus.PAST_DUE,
        DeadlineHealthStatus.NO_DEADLINE -> MaterialTheme.colorScheme.outlineVariant
    }
    val percent = evaluation.remainingPercentRounded ?: 0
    val barShape = RoundedCornerShape(height / 2)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(barShape)
            .background(planner.deadlineBar.track)
            .semantics {
                contentDescription = "마감 체력바 ${evaluation.status.displayLabel()}, 약 ${percent}% 남음"
            }
    ) {
        if (ratio > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(barShape)
                    .background(barColor)
            )
        }
    }
}
