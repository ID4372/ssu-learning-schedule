package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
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
internal fun HomeLearning(state: LearningListUiState, clock: Clock, onItem: (LearningEntry) -> Unit) {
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
    Text("예정 마감 가까운 학습 일정 · 최대 3건", style = MaterialTheme.typography.titleMedium)
    Text(learningStatusMessage(state))
    val entries = homeLearningEntries(state, now)
    for (row in entries) {
        Text("${row.item.subject.nameAndSection} · ${row.item.title}")
        Text(if (row.item.itemType == LearningItemType.ASSIGNMENT) "과제" else "영상 강의")
        row.item.dueAt?.let { Text(formatLearningDeadlineKst(it)) }
        if (validLearningIdentity(row)) {
            OutlinedButton(onClick = { onItem(row) }) { Text("학습 항목 상세 보기") }
        } else Text("항목 식별 정보가 없어 상세를 열 수 없습니다.")
    }
    if (entries.isEmpty() && state.snapshot.status in setOf(LearningStatus.READY, LearningStatus.EMPTY)) {
        Text("현재 조회 범위의 예정 마감 항목 없음")
    }
    state.snapshot.succeededAt?.let { Text("학습 마지막 전체 조회 성공: ${formatLearningDeadlineKst(Instant.ofEpochMilli(it))}") }
    Text("LMS가 반환한 범위의 요약이며 영상 전체 수집이나 제출·출석 가능 여부를 보장하지 않습니다.")
}
