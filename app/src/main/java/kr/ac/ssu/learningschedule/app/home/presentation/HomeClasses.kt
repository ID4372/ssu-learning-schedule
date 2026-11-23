package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.currentNextClasses
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.nextClassBoundary

/** Lifecycle scoped: re-entry/resume reads the clock, leaving RESUMED cancels the wait.
 * Clock is injectable; no timer writes to Room or drives repository refreshes.
 */
@Composable
internal fun HomeClasses(
    state: TimetableUiState,
    onClass: (TimetableClassKey) -> Unit,
    clock: Clock = Clock.systemUTC()
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(clock.instant(), state.entries, lifecycle, clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val instant = clock.instant()
                value = instant
                delay(Duration.between(instant, nextClassBoundary(state.entries, instant)).toMillis().coerceAtLeast(1))
            }
        }
    }
    HomeClassCards(state, now, onClass)
}

@Composable
internal fun HomeClassCards(
    state: TimetableUiState,
    now: Instant,
    onClass: (TimetableClassKey) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        if (!state.hasSnapshot) {
            HomeCard {
                Text(
                    text = "현재·다음 수업을 판단할 시간표가 없습니다. 시간표 조회 상태를 확인해 주세요.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val classes = currentNextClasses(state.entries, now)
            HomeCard {
                ClassGroupSection(
                    title = "현재 수업",
                    emptyMessage = "현재 수업 없음",
                    entries = classes.current,
                    isCurrent = true,
                    onClass = onClass
                )
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = PlannerSpacing.xs),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                ClassGroupSection(
                    title = "다음 수업",
                    emptyMessage = "오늘 남은 수업 없음",
                    entries = classes.next,
                    isCurrent = false,
                    onClass = onClass
                )
            }
            if (state.entries.any { it.observation.session == null }) {
                Text(
                    text = "요일·시각이 불완전한 원본은 현재·다음 수업 계산에서 제외했습니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = "API 해석 시간표 기준 · 공식 u-SAINT 대조 필요",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ClassGroupSection(
    title: String,
    emptyMessage: String,
    entries: List<TimetableEntry>,
    isCurrent: Boolean,
    onClass: (TimetableClassKey) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isCurrent && entries.isNotEmpty()) {
                Surface(
                    shape = PlannerShapes.badge,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Box(
                        modifier = Modifier
                            .heightIn(min = 24.dp)
                            .padding(horizontal = PlannerSpacing.sm, vertical = PlannerSpacing.xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "진행 중",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium)
                        )
                    }
                }
            }
        }

        if (entries.isEmpty()) {
            Text(
                text = emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = PlannerSpacing.xs)
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
                entries.forEach { entry ->
                    HomeClassRow(
                        entry = entry,
                        isCurrent = isCurrent,
                        onClass = onClass
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeClassRow(
    entry: TimetableEntry,
    isCurrent: Boolean,
    onClass: (TimetableClassKey) -> Unit
) {
    val clickable = entry.key != null
    Surface(
        onClick = { entry.key?.let(onClass) },
        enabled = clickable,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PlannerSpacing.touchTarget)
            .semantics {
                if (clickable) {
                    onClick(label = "수업 상세 보기", action = null)
                }
            },
        shape = PlannerShapes.control,
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = PlannerSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
            ) {
                Text(
                    text = entry.title,
                    style = if (isCurrent) {
                        MaterialTheme.typography.titleLarge
                    } else {
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${entry.timeLabel} · 강의실: ${entry.roomLabel}",
                    style = if (isCurrent) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (clickable) {
                HomeChevronRightIcon(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
