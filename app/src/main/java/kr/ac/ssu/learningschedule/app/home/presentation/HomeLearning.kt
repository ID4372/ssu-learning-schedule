package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthBadge
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthProgressBar
import kr.ac.ssu.learningschedule.core.ui.design.LocalDeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.FilterAndSortLearningItemsUseCase
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.validLearningIdentity
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.formatLearningDeadlineKst
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.learningStatusMessage

// A home preview cap, not a deadline/attendance or "imminent within N hours" policy.
private const val HOME_LEARNING_PREVIEW_COUNT = 3

internal fun homeLearningEntries(state: LearningListUiState, now: Instant): List<LearningEntry> =
    FilterAndSortLearningItemsUseCase()(state.snapshot.entries.filter {
        it.item.dueAt?.let { due -> due >= now } == true
    }, now).take(HOME_LEARNING_PREVIEW_COUNT)

@Composable
internal fun HomeLearning(
    state: LearningListUiState,
    clock: Clock,
    onItem: (LearningEntry) -> Unit
) {
    var now by remember(clock) { mutableStateOf(clock.instant()) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(clock, lifecycle) {
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = clock.instant()
                delay(1_000)
            }
        }
    }

    val policy = LocalDeadlineHealthBarPolicy.current
    val snapshot = state.snapshot
    val entries = homeLearningEntries(state, now)

    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        if (snapshot.status == LearningStatus.LOADING || state.pendingQuery != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        val statusMessage = learningStatusMessage(state)
        val isErrorStatus = state.expired ||
            snapshot.status == LearningStatus.FAILED ||
            snapshot.status == LearningStatus.PARTIAL ||
            snapshot.failure != null
        val isCacheNotice = snapshot.isFromCache ||
            (snapshot.status == LearningStatus.FAILED && (snapshot.entries.isNotEmpty() || snapshot.succeededAt != null))

        if (isErrorStatus || snapshot.status == LearningStatus.NOT_LOADED || snapshot.status == LearningStatus.LOADING) {
            Text(
                text = statusMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (isErrorStatus) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isCacheNotice) {
            Text(
                text = "저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        for (row in entries) {
            HomeLearningCard(
                entry = row,
                now = now,
                policy = policy,
                onItem = onItem
            )
        }

        if (entries.isEmpty() && snapshot.status in setOf(LearningStatus.READY, LearningStatus.EMPTY)) {
            HomeCard {
                Text(
                    text = "현재 조회 범위의 예정 마감 항목 없음",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
            Text(
                text = "LMS에서 마감 시각이 확인된 항목만 표시됩니다. 일부 항목이 누락될 수 있어요.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "LMS가 반환한 범위의 요약이며 영상 전체 수집이나 제출·출석 가능 여부를 보장하지 않습니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            snapshot.succeededAt?.let {
                Text(
                    text = "학습 마지막 전체 조회 성공: ${formatLearningDeadlineKst(Instant.ofEpochMilli(it))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeLearningCard(
    entry: LearningEntry,
    now: Instant,
    policy: kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy,
    onItem: (LearningEntry) -> Unit
) {
    val planner = LocalPlannerColors.current
    val dueAt = entry.item.dueAt
    val evaluation = DeadlineHealthBarCalculator.evaluate(
        dueAt = dueAt,
        now = now,
        policy = policy
    )
    val canOpenDetail = validLearningIdentity(entry)
    val typeLabel = if (entry.item.itemType == LearningItemType.ASSIGNMENT) "과제" else "영상 강의"
    val showUpcomingHealthBar = evaluation.shouldRenderBar &&
        evaluation.status != DeadlineHealthStatus.NO_DEADLINE &&
        evaluation.status != DeadlineHealthStatus.PAST_DUE

    val remainingTextColor = when (evaluation.status) {
        DeadlineHealthStatus.URGENT -> planner.deadlineBar.urgent.foreground
        DeadlineHealthStatus.WARNING -> planner.deadlineBar.warning.foreground
        DeadlineHealthStatus.SAFE -> planner.deadlineBar.safe.foreground
        DeadlineHealthStatus.NO_DEADLINE,
        DeadlineHealthStatus.PAST_DUE -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        onClick = { if (canOpenDetail) onItem(entry) },
        enabled = canOpenDetail,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PlannerSpacing.touchTarget)
            .semantics {
                if (canOpenDetail) {
                    onClick(label = "학습 항목 상세 보기", action = null)
                }
            },
        shape = PlannerShapes.card,
        color = planner.cardSurface,
        border = BorderStroke(1.dp, planner.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
                ) {
                    Text(
                        text = entry.item.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        append(entry.item.subject.nameAndSection)
                        append(" · ")
                        append(typeLabel)
                        if (dueAt != null) {
                            append(" · ")
                            append(formatHomeDeadlineKst(dueAt))
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (showUpcomingHealthBar) {
                    DeadlineHealthBadge(status = evaluation.status)
                }
            }

            if (showUpcomingHealthBar) {
                DeadlineHealthProgressBar(
                    evaluation = evaluation,
                    height = 8.dp
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
                ) {
                    evaluation.remainingDuration?.let { remaining ->
                        Text(
                            text = formatRemainingDeadlineLabel(remaining),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = remainingTextColor
                        )
                    }
                    Text(
                        text = "마감까지 남은 시간",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (canOpenDetail) {
                Text(
                    text = "학습 항목 상세 보기",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Text(
                    text = "항목 식별 정보가 없어 상세를 열 수 없습니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}
