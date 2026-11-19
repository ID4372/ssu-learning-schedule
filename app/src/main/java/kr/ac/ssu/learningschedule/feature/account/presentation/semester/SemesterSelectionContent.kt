package kr.ac.ssu.learningschedule.feature.account.presentation.semester

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterListStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption

/** Embedded in S01's post-login flow and S08; pending choice is not the active semester. */
@Composable
internal fun SemesterSelectionContent(
    uiState: SemesterSelectionUiState,
    onRefresh: () -> Unit,
    onApply: (SemesterOption) -> Unit
) {
    val state = uiState.selection
    var pendingId by remember(state.session, state.selected?.lmsTermId) { mutableStateOf(state.selected?.lmsTermId) }
    val busy = state.isSaving || state.isRestoring
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("조회 학기 선택")
        Text("현재 선택 학기: ${state.selected?.displayName ?: "미선택"}")
        uiState.message?.let { Text(it) }
        if (busy || state.listStatus == SemesterListStatus.LOADING) {
            CircularProgressIndicator()
            Text(if (state.isSaving) "학기 저장 중" else "학기 확인 중")
        }
        if (state.listStatus == SemesterListStatus.EMPTY) Text("조회 가능한 학기가 없습니다.")
        for (option in state.options) {
            Row(Modifier.fillMaxWidth()) {
                RadioButton(
                    selected = option.isSelectable && pendingId == option.lmsTermId,
                    enabled = option.isSelectable && !busy,
                    onClick = { pendingId = option.lmsTermId }
                )
                Column {
                    Text(option.displayName)
                    Text("기간: ${option.startsAt ?: "정보 없음"} ~ ${option.endsAt ?: "정보 없음"}")
                    if (!option.isSelectable) Text("학기 식별 정보가 없거나 중복되어 선택할 수 없습니다.")
                }
            }
        }
        val pending = state.options.firstOrNull { it.isSelectable && it.lmsTermId == pendingId }
        Button(enabled = !busy && pending != null, onClick = { pending?.let(onApply) }) { Text("학기 적용") }
        TextButton(enabled = !busy && state.listStatus != SemesterListStatus.LOADING, onClick = onRefresh) {
            Text("학기 목록 다시 조회")
        }
    }
}
