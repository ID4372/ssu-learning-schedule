package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.*

@Composable
internal fun LiveLearningListScreen(model: LearningListViewModel, clock: Clock = Clock.systemUTC(),
    onItem: (LearningEntry) -> Unit = {}) {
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

@Composable
internal fun LearningListContent(
    state: LearningListUiState,
    refresh: (LearningQuery) -> Unit,
    selectCourse: (Int?) -> Unit = {},
    selectType: (LearningItemType?) -> Unit = {},
    onItem: (LearningEntry) -> Unit = {}
) {
    val snapshot = state.snapshot
    LazyColumn(Modifier.fillMaxSize().testTag("learning_list"),
        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("현재 선택 학기: ${state.selection.selected?.displayName ?: "학기 미선택"}")
                Text(learningStatusMessage(state), Modifier.testTag("learning_status"))
                if (snapshot.status == LearningStatus.LOADING || state.pendingQuery != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("마지막 전체 조회 성공: ${snapshot.succeededAt?.let { formatLearningDeadlineKst(Instant.ofEpochMilli(it)) } ?: "기록 없음"}")
                Text("조회 이후 변경·누락이 있을 수 있습니다. 정확한 일정은 LMS에서 확인해 주세요.",
                    style = MaterialTheme.typography.bodySmall)
                if (snapshot.isFromCache || snapshot.status == LearningStatus.LOADING && snapshot.succeededAt != null ||
                    snapshot.status == LearningStatus.FAILED && (snapshot.entries.isNotEmpty() || snapshot.succeededAt != null)) {
                    Text("저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다.")
                }
                if (snapshot.status == LearningStatus.PARTIAL) {
                    Text("일부 과목 조회 실패 또는 원본 정보 불완전 · 성공한 결과와 이전 캐시를 함께 표시합니다. 전체 성공 시각은 갱신하지 않습니다.")
                }
                OutlinedButton(onClick = { refresh(snapshot.query) },
                    enabled = state.canQuery && snapshot.status != LearningStatus.LOADING) { Text("학습 일정 새로고침") }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LearningCourseFilter(state, selectCourse)
                LearningTypeFilter(state.type, selectType)
                Text("정렬: 예정 마감 가까운 순 → 지난 마감 → 마감 미확정", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (state.entries.isEmpty() && snapshot.entries.isNotEmpty()) {
            item { Text("선택한 필터에 해당하는 항목 없음", Modifier.testTag("learning_filter_empty")) }
        }
        itemsIndexed(state.entries, key = { index, entry ->
            entry.sourceKey?.let { "${entry.courseId}:$it" } ?: "unidentified:$index"
        }) { _, entry ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(entry.item.subject.nameAndSection, style = MaterialTheme.typography.titleSmall)
                    Text(learningTypeLabel(entry.item.itemType), style = MaterialTheme.typography.labelMedium)
                    Text(entry.item.title, style = MaterialTheme.typography.titleMedium)
                    Text(when (learningDeadlineStatus(entry.item.dueAt, state.now)) {
                        LearningDeadlineStatus.EXPIRED -> "지난 마감"
                        LearningDeadlineStatus.UNKNOWN -> "마감일 정보 없음 또는 미확정"
                        else -> "마감 예정"
                    })
                    entry.item.dueAt?.let { Text(formatLearningDeadlineKst(it)) }
                    if (kr.ac.ssu.learningschedule.feature.learning.presentation.detail.validLearningIdentity(entry)) {
                        TextButton(onClick = { onItem(entry) }) { Text("학습 항목 상세 보기") }
                    } else {
                        Text("항목 식별 정보가 없어 상세를 열 수 없습니다. 다시 조회해 주세요.")
                    }
                    snapshot.courseSucceededAt[entry.courseId]?.let {
                        Text("과목 마지막 조회 성공: ${formatLearningDeadlineKst(Instant.ofEpochMilli(it))}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.")
                Text("조회 결과는 LMS가 반환한 범위입니다. 완료·지난·마감 없는 항목이 제외될 수 있으며 실시간 정보나 제출·출석 가능 여부를 보장하지 않습니다.")
                Text("일반 마감의 명시된 시간대만 KST로 표시합니다. 지각 제출·접근 잠금 시각은 일반 마감으로 사용하지 않습니다.")
                Text("전체 강좌 비교는 출석·공지·점수도 추가 조회하며 전체 영상 수집을 보장하지 않습니다.")
                OutlinedButton(onClick = { refresh(LearningQuery.SUBJECTS_COMPARISON) },
                    enabled = state.canQuery && snapshot.status != LearningStatus.LOADING) { Text("추가 강좌 조회로 비교") }
                Text(if (snapshot.query == LearningQuery.TODO) "조회 경로: 할 일" else "조회 경로: 추가 강좌 비교")
                if (snapshot.query != LearningQuery.TODO) {
                    OutlinedButton(onClick = { refresh(LearningQuery.TODO) },
                        enabled = state.canQuery && snapshot.status != LearningStatus.LOADING) { Text("할 일 조회로 전환") }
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

@Composable
private fun LearningCourseFilter(state: LearningListUiState, select: (Int?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.testTag("learning_course_filter")) {
            Text("과목: ${state.courses.find { it.id == state.courseId }?.name ?: "전체 과목"}")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("전체 과목") }, onClick = { select(null); expanded = false })
            for (course in state.courses) {
                DropdownMenuItem(text = { Text(course.name) }, onClick = { select(course.id); expanded = false })
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LearningTypeFilter(selected: LearningItemType?, select: (LearningItemType?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (type in listOf(null, LearningItemType.ASSIGNMENT, LearningItemType.VIDEO_LECTURE)) {
            FilterChip(selected = selected == type, onClick = { select(type) },
                label = { Text(type?.let(::learningTypeLabel) ?: "전체 유형") })
        }
    }
}

private fun learningTypeLabel(type: LearningItemType) =
    if (type == LearningItemType.ASSIGNMENT) "과제" else "영상 강의"
