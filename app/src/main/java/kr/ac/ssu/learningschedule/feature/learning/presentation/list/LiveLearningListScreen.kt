package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

/** Feature entry point; M3.4 owns navigation integration during parallel development. */
@Composable
internal fun LiveLearningListScreen(repository: LearningRepository) {
    val state by repository.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LearningListContent(state) { query -> scope.launch { repository.refresh(query) } }
}

@Composable
internal fun LearningListContent(state: LearningState, refresh: (LearningQuery) -> Unit) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.")
        Text("조회 결과는 현재 세션에서만 유지합니다. 일부 조회 실패 과목은 이전 결과를 유지합니다. 마감 시각 해석·정렬은 후속 검증 중입니다.")
        Text(if (state.query == LearningQuery.TODO) "조회 경로: 할 일" else "조회 경로: 추가 강좌 비교")
        Text(when (state.status) {
            LearningStatus.NOT_LOADED -> "학습 항목 미조회"
            LearningStatus.LOADING -> "학습 항목 조회 중"
            LearningStatus.READY -> "조회 범위 내 학습 항목"
            LearningStatus.EMPTY -> "조회 범위에서 반환된 항목 없음"
            LearningStatus.PARTIAL -> "일부 조회 실패 또는 원본 정보 불완전"
            LearningStatus.FAILED -> when (state.failure) {
                LearningFailure.NETWORK -> "네트워크 연결을 확인해 주세요."
                LearningFailure.TIMEOUT -> "조회 대기 시간이 지났습니다. 이전 결과를 유지합니다."
                else -> "조회 실패 · 이전 결과를 유지합니다."
            }
        })
        OutlinedButton(onClick = { refresh(LearningQuery.TODO) },
            enabled = state.status != LearningStatus.LOADING) { Text("할 일 조회") }
        Text("전체 강좌 비교는 출석·공지·점수도 추가 조회하며 전체 영상 수집을 보장하지 않습니다.")
        OutlinedButton(onClick = { refresh(LearningQuery.SUBJECTS_COMPARISON) },
            enabled = state.status != LearningStatus.LOADING) { Text("추가 강좌 조회로 비교") }
        LazyColumn(Modifier.weight(1f)) {
            items(state.entries) { entry ->
                Column(Modifier.padding(vertical = 8.dp)) {
                    Text(entry.item.subject.nameAndSection)
                    Text(entry.item.title)
                    Text(if (entry.item.itemType == LearningItemType.ASSIGNMENT) "과제" else "영상 강의")
                }
            }
        }
    }
}
