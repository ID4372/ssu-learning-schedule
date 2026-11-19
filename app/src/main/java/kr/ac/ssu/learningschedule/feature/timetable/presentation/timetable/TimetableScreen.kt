package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

@Composable
internal fun TimetableScreen(onPreviewClass: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 선택 학기의 시간표를 아직 조회하지 않았습니다.") {
        OutlinedButton(onClick = onPreviewClass) { Text("수업 상세 미리보기") }
    }
}


@Composable
internal fun LiveTimetableScreen(model: TimetableViewModel, onClass: (TimetableClassKey) -> Unit = {}) {
    val state by model.uiState.collectAsStateWithLifecycle()
    TimetableContent(state, model::bind, model::refresh, onClass)
}

@Composable
internal fun TimetableContent(
    state: TimetableUiState,
    onBind: (kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState, String, String) -> Unit,
    onRefresh: () -> Unit,
    onClass: (TimetableClassKey) -> Unit
) {
    key(state.selection.session, state.selection.selectionGeneration) {
        var year by remember { mutableStateOf("") }
        var term by remember { mutableStateOf("") }
        Column(
            Modifier.verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("현재 선택 학기: ${state.selection.selected?.displayName ?: "미선택"}")
            Text("u-SAINT 조회 범위: ${state.scope ?: "연결 필요"}")
            Text(state.message)
            OutlinedButton(onClick = onRefresh,
                enabled = state.scope != null && !state.loading && !state.selection.isSaving) { Text("시간표 새로고침") }
            state.lastSuccess?.let { Text("마지막 원본 조회 성공 (UTC): $it") }
            Text("원본 식별자·분반이 없어 과목 묶음은 임시입니다. 요일은 API 해석값이며 공식 u-SAINT 대조가 필요합니다.")
            WeeklyTimetableGrid(state.entries, onClass)
            IncompleteTimetableEntries(state.entries, onClass)
            if (state.selection.selected != null) {
                Text("선택한 LMS 학기와 같은 u-SAINT 학년도·학기를 직접 확인해 연결합니다. 자동 추정하지 않습니다.")
                OutlinedTextField(
                    value = year, onValueChange = { year = it }, label = { Text("u-SAINT 학년도 (4자리)") },
                    singleLine = true, enabled = !state.selection.isSaving
                )
                for (choice in listOf("1학기", "여름학기", "2학기", "겨울학기")) {
                    TextButton(onClick = { term = choice }, enabled = !state.selection.isSaving) {
                        Text(if (term == choice) "선택: $choice" else choice)
                    }
                }
                Button(
                    onClick = { onBind(state.selection, year, term) },
                    enabled = year.matches(Regex("[1-9][0-9]{3}")) && term.isNotEmpty() && !state.selection.isSaving
                ) { Text(if (state.selection.isSaving) "조회 학기 저장 중" else "이 학기에 연결해 저장") }
            }
        }
    }
}
