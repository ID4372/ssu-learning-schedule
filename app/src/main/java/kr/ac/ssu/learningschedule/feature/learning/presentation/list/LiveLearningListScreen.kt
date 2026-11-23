package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthEvaluation
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthBadge
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthProgressBar
import kr.ac.ssu.learningschedule.core.ui.design.LocalDeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.validLearningIdentity

@Composable
internal fun LiveLearningListScreen(
    model: LearningListViewModel,
    clock: Clock = Clock.systemUTC(),
    onItem: (LearningEntry) -> Unit = {}
) {
    val observed by model.uiState.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(model, lifecycle, clock) {
        lifecycle.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                model.updateTime(clock.instant())
                delay(1_000)
            }
        }
    }
    // Reading observed schedules recomposition; currentState validates against synchronous sources.
    key(observed.selection.session, observed.selection.selectionGeneration) {
        LearningListContent(model.currentState(), model::refresh, model::selectCourse, model::selectType, onItem)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LearningListContent(
    state: LearningListUiState,
    refresh: (LearningQuery) -> Unit,
    selectCourse: (Int?) -> Unit = {},
    selectType: (LearningItemType?) -> Unit = {},
    onItem: (LearningEntry) -> Unit = {}
) {
    val snapshot = state.snapshot
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val deadlinePolicy = LocalDeadlineHealthBarPolicy.current

    val upcomingEntries = remember(state.entries, state.now) {
        state.entries.filter { it.item.dueAt != null && !it.item.dueAt.isBefore(state.now) }
    }
    val pastOrUnknownEntries = remember(state.entries, state.now) {
        state.entries.filter { it.item.dueAt == null || it.item.dueAt.isBefore(state.now) }
    }
    val showCacheBanner = snapshot.isFromCache ||
        (snapshot.status == LearningStatus.LOADING && snapshot.succeededAt != null) ||
        (snapshot.status == LearningStatus.FAILED && (snapshot.entries.isNotEmpty() || snapshot.succeededAt != null))
    val showStatusBanner = state.expired ||
        state.selection.selected == null ||
        !state.canQuery ||
        state.pendingQuery != null ||
        showCacheBanner ||
        snapshot.status != LearningStatus.READY
    val showCourseTimestamp = snapshot.isFromCache ||
        snapshot.status == LearningStatus.PARTIAL ||
        snapshot.status == LearningStatus.FAILED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .testTag("learning_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.md)
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.md)) {
                LearningHeader(
                    semesterName = state.selection.selected?.displayName ?: "학기 미선택",
                    canRefresh = state.canQuery && snapshot.status != LearningStatus.LOADING,
                    onRefresh = { refresh(snapshot.query) }
                )

                if (snapshot.status == LearningStatus.LOADING || state.pendingQuery != null) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(4.dp))
                    )
                }

                if (showStatusBanner) {
                    LearningStatusBanner(
                        state = state,
                        showCacheBanner = showCacheBanner
                    )
                }
            }
        }

        item(key = "filters") {
            Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.md)) {
                LearningCourseFilter(state, selectCourse)
                LearningTypeFilter(state.type, selectType)
                LearningSummaryRow(count = state.entries.size)
            }
        }

        if (state.entries.isEmpty() && snapshot.entries.isNotEmpty()) {
            item(key = "filter_empty") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("learning_filter_empty"),
                    shape = PlannerShapes.card,
                    color = planner.cardSurface,
                    border = BorderStroke(1.dp, planner.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(PlannerSpacing.lg),
                        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
                    ) {
                        Text(
                            text = "선택한 필터에 해당하는 항목 없음",
                            style = MaterialTheme.typography.titleSmall,
                            color = scheme.onSurface
                        )
                        Text(
                            text = "과목 또는 유형 필터를 변경하거나 초기화해 보세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                selectCourse(null)
                                selectType(null)
                            },
                            contentPadding = PaddingValues(horizontal = 0.dp)
                        ) {
                            Text("필터 초기화")
                        }
                    }
                }
            }
        }

        if (upcomingEntries.isNotEmpty()) {
            item(key = "upcoming_header") {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
                ) {
                    Text(
                        text = "예정된 마감",
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = "가까운 마감부터",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(
                items = upcomingEntries,
                key = { index, entry ->
                    entry.sourceKey?.let { "upcoming:${entry.courseId}:$it" } ?: "upcoming:unidentified:$index"
                }
            ) { _, entry ->
                val evaluation = DeadlineHealthBarCalculator.evaluate(
                    dueAt = entry.item.dueAt,
                    now = state.now,
                    policy = deadlinePolicy
                )
                UpcomingLearningCard(
                    entry = entry,
                    evaluation = evaluation,
                    courseSucceededAt = if (showCourseTimestamp) snapshot.courseSucceededAt[entry.courseId] else null,
                    onClick = onItem
                )
            }
        }

        if (pastOrUnknownEntries.isNotEmpty()) {
            item(key = "past_or_unknown_header") {
                Text(
                    text = "지난 마감 · 마감 정보 없음",
                    modifier = Modifier
                        .padding(top = if (upcomingEntries.isNotEmpty()) PlannerSpacing.xs else 0.dp)
                        .semantics { heading() },
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
            }

            itemsIndexed(
                items = pastOrUnknownEntries,
                key = { index, entry ->
                    entry.sourceKey?.let { "other:${entry.courseId}:$it" } ?: "other:unidentified:$index"
                }
            ) { _, entry ->
                val evaluation = DeadlineHealthBarCalculator.evaluate(
                    dueAt = entry.item.dueAt,
                    now = state.now,
                    policy = deadlinePolicy
                )
                PastOrUnknownLearningCard(
                    entry = entry,
                    evaluation = evaluation,
                    courseSucceededAt = if (showCourseTimestamp) snapshot.courseSucceededAt[entry.courseId] else null,
                    onClick = onItem
                )
            }
        }

        item(key = "footer") {
            LearningFooterInfoCard(
                state = state,
                showInlineStatus = !showStatusBanner,
                onRefreshQuery = refresh
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningHeader(
    semesterName: String,
    canRefresh: Boolean,
    onRefresh: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current

    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
        ) {
            Text(
                text = "학습 일정",
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = scheme.onBackground
            )

            Surface(
                onClick = onRefresh,
                enabled = canRefresh,
                modifier = Modifier
                    .heightIn(min = PlannerSpacing.touchTarget)
                    .testTag("learning_refresh_button")
                    .semantics {
                        contentDescription = "학습 일정 새로고침"
                    },
                shape = PlannerShapes.selector,
                color = planner.cardSurface,
                border = BorderStroke(1.dp, planner.cardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (canRefresh) scheme.onSurfaceVariant else scheme.onSurfaceVariant.copy(alpha = 0.4f)
                    )
                    Text(
                        text = "새로고침",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canRefresh) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
            }
        }

        Text(
            text = "$semesterName · 과제와 영상 강의",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LearningStatusBanner(
    state: LearningListUiState,
    showCacheBanner: Boolean
) {
    val snapshot = state.snapshot
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val isWarning = state.expired ||
        snapshot.status == LearningStatus.FAILED ||
        snapshot.status == LearningStatus.PARTIAL
    val containerColor = when {
        state.expired || snapshot.status == LearningStatus.FAILED -> planner.dangerCardContainer
        snapshot.status == LearningStatus.PARTIAL || showCacheBanner -> planner.warning.container
        else -> planner.cardSurface
    }
    val contentColor = when {
        state.expired || snapshot.status == LearningStatus.FAILED -> planner.deadlineBar.urgent.onContainer
        snapshot.status == LearningStatus.PARTIAL || showCacheBanner -> planner.warning.onContainer
        else -> scheme.onSurfaceVariant
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = PlannerShapes.control,
        color = containerColor,
        border = BorderStroke(1.dp, if (isWarning) contentColor.copy(alpha = 0.25f) else planner.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
        ) {
            Text(
                text = learningStatusMessage(state),
                modifier = Modifier.testTag("learning_status"),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = contentColor
            )
            if (showCacheBanner) {
                Text(
                    text = "저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
            if (snapshot.status == LearningStatus.PARTIAL) {
                Text(
                    text = "일부 과목 조회 실패 또는 원본 정보 불완전 · 성공한 결과와 이전 캐시를 함께 표시합니다. 전체 성공 시각은 갱신하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun LearningCourseFilter(state: LearningListUiState, select: (Int?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val selectedName = state.courses.find { it.id == state.courseId }?.name ?: "모든 과목"

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "과목 선택",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                onClick = { expanded = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PlannerSpacing.touchTarget)
                    .testTag("learning_course_filter")
                    .semantics {
                        contentDescription = "과목 선택, 현재 $selectedName"
                    },
                shape = PlannerShapes.control,
                color = planner.cardSurface,
                border = BorderStroke(1.dp, planner.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = selectedName,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(PlannerSpacing.sm))
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = scheme.onSurfaceVariant
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("모든 과목") },
                    onClick = {
                        select(null)
                        expanded = false
                    }
                )
                for (course in state.courses) {
                    DropdownMenuItem(
                        text = { Text(course.name) },
                        onClick = {
                            select(course.id)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningTypeFilter(selected: LearningItemType?, select: (LearningItemType?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "유형",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
        ) {
            for (type in listOf(null, LearningItemType.ASSIGNMENT, LearningItemType.VIDEO_LECTURE)) {
                val isSelected = selected == type
                val label = type?.let(::learningTypeLabel) ?: "전체"
                Surface(
                    onClick = { select(type) },
                    modifier = Modifier
                        .heightIn(min = PlannerSpacing.touchTarget)
                        .semantics {
                            this.selected = isSelected
                            this.role = Role.Tab
                        },
                    shape = RoundedCornerShape(50),
                    color = if (isSelected) scheme.primaryContainer else planner.cardSurface,
                    border = if (isSelected) null else BorderStroke(1.dp, planner.cardBorder)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningSummaryRow(count: Int) {
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current

    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = PlannerSpacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
    ) {
        Text(
            text = "학습 항목 · ${count}건",
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .semantics { heading() },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = scheme.onBackground
        )

        Surface(
            shape = PlannerShapes.selector,
            color = planner.cardSurface,
            border = BorderStroke(1.dp, planner.cardBorder)
        ) {
            Text(
                text = "마감 가까운 순",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.primary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpcomingLearningCard(
    entry: LearningEntry,
    evaluation: DeadlineHealthEvaluation,
    courseSucceededAt: Long?,
    onClick: (LearningEntry) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val canOpenDetail = validLearningIdentity(entry)
    val dueAt = entry.item.dueAt
    val remainingLabel = formatRemainingTimeLabel(evaluation.remainingDuration)
    val remainingColor: Color = when (evaluation.status) {
        DeadlineHealthStatus.URGENT -> planner.deadlineBar.urgent.foreground
        DeadlineHealthStatus.WARNING -> planner.deadlineBar.warning.onContainer
        DeadlineHealthStatus.SAFE -> planner.deadlineBar.safe.onContainer
        DeadlineHealthStatus.PAST_DUE,
        DeadlineHealthStatus.NO_DEADLINE -> scheme.onSurfaceVariant
    }

    val cardModifier = Modifier
        .fillMaxWidth()
        .testTag(entry.sourceKey?.let { "learning_card_${entry.courseId}_$it" } ?: "learning_card_unidentified")

    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = entry.item.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.width(PlannerSpacing.sm))
                DeadlineHealthBadge(status = evaluation.status)
            }

            val duePart = dueAt?.let { " · ${formatLearningDeadlineShortKst(it)}" } ?: ""
            Text(
                text = "${learningTypeLabel(entry.item.itemType)} · ${entry.item.subject.nameAndSection}$duePart",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )

            DeadlineHealthProgressBar(
                evaluation = evaluation,
                height = 9.dp
            )

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
            ) {
                Text(
                    text = remainingLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = remainingColor
                )
                Text(
                    text = "마감까지 남은 시간",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }

            if (!canOpenDetail) {
                Text(
                    text = "항목 식별 정보가 없어 상세를 열 수 없습니다. 다시 조회해 주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            courseSucceededAt?.let {
                Text(
                    text = "과목 마지막 조회 성공: ${formatLearningDeadlineKst(Instant.ofEpochMilli(it))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }

    if (canOpenDetail) {
        Surface(
            onClick = { onClick(entry) },
            modifier = cardModifier,
            shape = PlannerShapes.card,
            color = planner.cardSurface,
            border = BorderStroke(1.dp, planner.cardBorder)
        ) {
            cardContent()
        }
    } else {
        Surface(
            modifier = cardModifier,
            shape = PlannerShapes.card,
            color = planner.cardSurface,
            border = BorderStroke(1.dp, planner.cardBorder)
        ) {
            cardContent()
        }
    }
}

@Composable
private fun PastOrUnknownLearningCard(
    entry: LearningEntry,
    evaluation: DeadlineHealthEvaluation,
    courseSucceededAt: Long?,
    onClick: (LearningEntry) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val canOpenDetail = validLearningIdentity(entry)
    val dueAt = entry.item.dueAt

    val cardModifier = Modifier
        .fillMaxWidth()
        .testTag(entry.sourceKey?.let { "learning_card_${entry.courseId}_$it" } ?: "learning_card_unidentified")

    val cardContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = entry.item.title,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface
                )
                Spacer(modifier = Modifier.width(PlannerSpacing.sm))
                DeadlineHealthBadge(status = evaluation.status)
            }

            Text(
                text = "${learningTypeLabel(entry.item.itemType)} · ${entry.item.subject.nameAndSection}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )

            Text(
                text = if (evaluation.status == DeadlineHealthStatus.PAST_DUE && dueAt != null) {
                    "${formatLearningDeadlineShortKst(dueAt)} · 제출/수강 여부 미확인"
                } else {
                    "LMS에 마감 시각이 제공되지 않았어요"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )

            if (!canOpenDetail) {
                Text(
                    text = "항목 식별 정보가 없어 상세를 열 수 없습니다. 다시 조회해 주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            courseSucceededAt?.let {
                Text(
                    text = "과목 마지막 조회 성공: ${formatLearningDeadlineKst(Instant.ofEpochMilli(it))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }

    if (canOpenDetail) {
        Surface(
            onClick = { onClick(entry) },
            modifier = cardModifier,
            shape = PlannerShapes.card,
            color = planner.cardSurface,
            border = BorderStroke(1.dp, planner.cardBorder)
        ) {
            cardContent()
        }
    } else {
        Surface(
            modifier = cardModifier,
            shape = PlannerShapes.card,
            color = planner.cardSurface,
            border = BorderStroke(1.dp, planner.cardBorder)
        ) {
            cardContent()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningFooterInfoCard(
    state: LearningListUiState,
    showInlineStatus: Boolean,
    onRefreshQuery: (LearningQuery) -> Unit
) {
    val snapshot = state.snapshot
    val scheme = MaterialTheme.colorScheme
    val planner = LocalPlannerColors.current
    val canQueryNow = state.canQuery && snapshot.status != LearningStatus.LOADING

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = PlannerSpacing.xs),
        shape = PlannerShapes.control,
        color = planner.cardSurface,
        border = BorderStroke(1.dp, planner.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
        ) {
            Text(
                text = "LMS에서 조회된 범위만 표시합니다.",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface
            )
            Text(
                text = "조회 실패·부분 수집 시 이전 데이터가 표시될 수 있어요.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "마지막 전체 조회 성공: ${snapshot.succeededAt?.let { formatLearningDeadlineKst(Instant.ofEpochMilli(it)) } ?: "기록 없음"}",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            if (showInlineStatus) {
                Text(
                    text = learningStatusMessage(state),
                    modifier = Modifier.testTag("learning_status"),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }

            HorizontalDivider(thickness = 1.dp, color = planner.cardBorder)

            Text(
                text = "영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "조회 결과는 LMS가 반환한 범위입니다. 완료·지난·마감 없는 항목이 제외될 수 있으며 실시간 정보나 제출·출석 가능 여부를 보장하지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "일반 마감의 명시된 시간대만 KST로 표시합니다. 지각 제출·접근 잠금 시각은 일반 마감으로 사용하지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "전체 강좌 비교는 출석·공지·점수도 추가 조회하며 전체 영상 수집을 보장하지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )

            HorizontalDivider(thickness = 1.dp, color = planner.cardBorder)

            Text(
                text = "조회 경로: ${learningQueryLabel(snapshot.query)}",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
                verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
            ) {
                OutlinedButton(
                    onClick = { onRefreshQuery(LearningQuery.SUBJECTS_COMPARISON) },
                    enabled = canQueryNow
                ) {
                    Text("추가 강좌 조회로 비교")
                }
                if (snapshot.query != LearningQuery.TODO) {
                    OutlinedButton(
                        onClick = { onRefreshQuery(LearningQuery.TODO) },
                        enabled = canQueryNow
                    ) {
                        Text("할 일 조회로 전환")
                    }
                }
            }
        }
    }
}

internal fun learningQueryLabel(query: LearningQuery): String =
    if (query == LearningQuery.TODO) "할 일" else "추가 강좌 비교"

internal fun learningStatusMessage(state: LearningListUiState): String {
    val snapshot = state.snapshot
    val pending = state.pendingQuery
    return when {
        state.expired -> "인증이 만료되었습니다. 다시 로그인해 주세요."
        state.selection.selected == null -> "학기를 선택해 주세요."
        !state.canQuery -> "학기 선택을 적용 중이거나 로그인 확인이 필요합니다."
        snapshot.status == LearningStatus.LOADING && pending != null ->
            "학습 항목 조회 중 · 완료 후 ${learningQueryLabel(pending)} 조회 대기 중"
        pending != null -> "${learningQueryLabel(pending)} 조회 대기 중"
        snapshot.failure == LearningFailure.STORAGE -> "학습 캐시를 읽거나 저장하지 못했습니다. 다시 시도해 주세요."
        snapshot.failure == LearningFailure.NETWORK -> "네트워크 조회 실패 · 이전 결과가 있으면 유지합니다."
        snapshot.failure == LearningFailure.TIMEOUT -> "조회 대기 시간 초과 · 이전 결과가 있으면 유지합니다."
        snapshot.status == LearningStatus.FAILED -> "전체 조회 실패 · 이전 결과가 있으면 유지합니다."
        snapshot.status == LearningStatus.LOADING -> "학습 항목 조회 중"
        snapshot.status == LearningStatus.PARTIAL -> "일부 조회 실패 또는 원본 정보 불완전"
        snapshot.status == LearningStatus.EMPTY -> "조회 범위에서 반환된 항목 없음 (정상 0건)"
        snapshot.status == LearningStatus.READY -> "조회 범위 내 학습 항목"
        else -> "학습 항목 미조회 · 새로고침으로 조회하세요."
    }
}

private fun learningTypeLabel(type: LearningItemType) =
    if (type == LearningItemType.ASSIGNMENT) "과제" else "영상 강의"
