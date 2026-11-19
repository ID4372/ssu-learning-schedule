package kr.ac.ssu.learningschedule.app.settings.presentation

import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionContent
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionUiState

@Composable
internal fun SettingsScreen(
    uiState: SemesterSelectionUiState,
    onRefresh: () -> Unit,
    onApply: (SemesterOption) -> Unit,
    onLogout: () -> Unit
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp)) {
        SemesterSelectionContent(uiState, onRefresh, onApply)
        Text("홈 화면 위젯과 표시 설정은 후속 모듈에서 구현합니다.")
        TextButton(onClick = onLogout) { Text("로그아웃") }
    }
}

@Composable
internal fun SettingsScreen() {
    PreparationContent("조회 학기 선택·저장과 로그아웃 기능은 준비 중입니다. 현재 인증 세션은 없습니다. 홈 화면 위젯(S09)과 표시 설정은 이번 구현 범위에 포함하지 않습니다.")
}
