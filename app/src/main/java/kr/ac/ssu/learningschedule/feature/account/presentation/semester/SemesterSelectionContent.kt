package kr.ac.ssu.learningschedule.feature.account.presentation.semester

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterListStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption

/** Embedded in S01's post-login flow and S08; pending choice is not the active semester. */
@Composable
internal fun SemesterSelectionContent(
    uiState: SemesterSelectionUiState,
    onRefresh: () -> Unit,
    onApply: (SemesterOption) -> Unit,
    showSectionHeading: Boolean = true
) {
    val state = uiState.selection
    var pendingId by remember(state.session, state.selected?.lmsTermId) {
        mutableStateOf(state.selected?.lmsTermId)
    }
    val busy = state.isSaving || state.isRestoring
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.md)) {
        if (showSectionHeading) {
            Text(
                text = "조회 학기 선택",
                style = MaterialTheme.typography.titleMedium
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
            Text(
                text = "현재 적용된 학기",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "현재 선택 학기: ${state.selected?.displayName ?: "미선택"}",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        uiState.message?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (busy || state.listStatus == SemesterListStatus.LOADING) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.md)
            ) {
                CircularProgressIndicator()
                Text(
                    text = if (state.isSaving) "학기 저장 중" else "학기 확인 중",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state.listStatus == SemesterListStatus.EMPTY) {
            Text(
                text = "조회 가능한 학기가 없습니다.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (state.options.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        for (option in state.options) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = option.isSelectable && pendingId == option.lmsTermId,
                    enabled = option.isSelectable && !busy,
                    onClick = { pendingId = option.lmsTermId }
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = option.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${formatSemesterDate(option.startsAt)} ~ ${formatSemesterDate(option.endsAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!option.isSelectable) {
                        Text(
                            text = "학기 식별 정보가 없거나 중복되어 선택할 수 없습니다.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (state.options.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        val pending = state.options.firstOrNull { it.isSelectable && it.lmsTermId == pendingId }
        Button(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = PlannerSpacing.touchTarget),
            shape = PlannerShapes.control,
            enabled = !busy && pending != null,
            onClick = { pending?.let(onApply) }
        ) {
            Text("학기 적용")
        }
        TextButton(
            modifier = Modifier.align(Alignment.CenterHorizontally),
            enabled = !busy && state.listStatus != SemesterListStatus.LOADING,
            onClick = onRefresh
        ) {
            Text("학기 목록 다시 조회")
        }
    }
}

private val semesterDateFormat = DateTimeFormatter.ofPattern("yyyy.MM.dd")

private fun formatSemesterDate(raw: String?): String {
    val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return "정보 없음"
    // Semester boundaries are calendar dates; keep the source date without a time-zone shift.
    return runCatching {
        LocalDate.parse(value.take(10)).format(semesterDateFormat)
    }.getOrDefault(value)
}
