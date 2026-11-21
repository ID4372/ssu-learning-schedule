package kr.ac.ssu.learningschedule.app.settings.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionContent
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionUiState

@Composable
internal fun SettingsScreen(
    uiState: SemesterSelectionUiState,
    onRefresh: () -> Unit,
    onApply: (SemesterOption) -> Unit,
    widgetSettingsState: WidgetSettingsUiState,
    onToggleWidgetClasses: (Boolean) -> Unit,
    onToggleWidgetLearning: (Boolean) -> Unit,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        SemesterSelectionContent(uiState, onRefresh, onApply)
        HorizontalDivider()
        WidgetDisplaySettingsSection(
            state = widgetSettingsState,
            onToggleClasses = onToggleWidgetClasses,
            onToggleLearning = onToggleWidgetLearning
        )
        HorizontalDivider()
        TextButton(onClick = onLogout) {
            Text("로그아웃")
        }
    }
}

@Composable
internal fun WidgetDisplaySettingsSection(
    state: WidgetSettingsUiState,
    onToggleClasses: (Boolean) -> Unit,
    onToggleLearning: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = "홈 위젯 표시 항목",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = "홈 화면 위젯에 표시할 일정 종류를 선택합니다. 두 항목 중 최소 하나는 켜져 있어야 합니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!state.isLoaded) {
            Text(
                text = "위젯 설정 확인 중",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val readWarning = state.readWarningMessage
        if (readWarning != null) {
            Text(
                text = readWarning,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }

        WidgetToggleRow(
            title = "수업 일정 표시",
            description = "현재·다음 수업 일정을 홈 위젯에 표시합니다.",
            accessibilityLabel = WIDGET_CLASSES_SWITCH_DESCRIPTION,
            checked = state.showClasses,
            enabled = state.isToggleInteractive,
            isSaving = state.isSaving,
            isLastEnabled = state.isClassesLastEnabled,
            onCheckedChange = onToggleClasses
        )

        WidgetToggleRow(
            title = "학습 마감 일정 표시",
            description = "마감 임박 과제와 영상 강의를 홈 위젯에 표시합니다.",
            accessibilityLabel = WIDGET_LEARNING_SWITCH_DESCRIPTION,
            checked = state.showLearning,
            enabled = state.isToggleInteractive,
            isSaving = state.isSaving,
            isLastEnabled = state.isLearningLastEnabled,
            onCheckedChange = onToggleLearning
        )

        if (state.isSaving) {
            Text(
                text = "위젯 설정 저장 중",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }

        val feedbackMessage = state.feedbackMessage
        if (feedbackMessage != null) {
            val isError = state.feedback == WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED ||
                state.feedback == WidgetSettingsFeedback.SAVE_FAILED
            Text(
                text = feedbackMessage,
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

@Composable
private fun WidgetToggleRow(
    title: String,
    description: String,
    accessibilityLabel: String,
    checked: Boolean,
    enabled: Boolean,
    isSaving: Boolean,
    isLastEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val toggleStateDescription = buildToggleStateDescription(
        checked = checked,
        isSaving = isSaving,
        isLastEnabled = isLastEnabled
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isLastEnabled) {
                Text(
                    text = "최소 한 항목을 유지하기 위해 현재 켜짐 상태로 고정됩니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics {
                contentDescription = accessibilityLabel
                stateDescription = toggleStateDescription
            }
        )
    }
}

private fun buildToggleStateDescription(
    checked: Boolean,
    isSaving: Boolean,
    isLastEnabled: Boolean
): String {
    if (isSaving) {
        return "저장 중"
    }
    if (!checked) {
        return "꺼짐"
    }
    if (isLastEnabled) {
        return "켜짐, 마지막 활성 항목"
    }
    return "켜짐"
}

@Composable
internal fun SettingsScreen() {
    PreparationContent("조회 학기 선택·저장과 로그아웃 기능은 준비 중입니다. 현재 인증 세션은 없습니다. 홈 화면 위젯(S09)과 표시 설정은 이번 구현 범위에 포함하지 않습니다.")
}

internal const val WIDGET_CLASSES_SWITCH_DESCRIPTION = "위젯 수업 일정 표시"
internal const val WIDGET_LEARNING_SWITCH_DESCRIPTION = "위젯 학습 마감 일정 표시"
