package kr.ac.ssu.learningschedule.feature.learning.presentation.list

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

@Composable
internal fun LearningListScreen(onPreviewItem: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 과제·영상 강의는 아직 조회하지 않았습니다. 실제 목록과 필터는 로그인 후 이용할 수 있습니다.") {
        OutlinedButton(onClick = onPreviewItem) { Text("학습 항목 상세 미리보기") }
    }
}
