package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

@Composable
internal fun TimetableScreen(onPreviewClass: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 선택 학기의 시간표를 아직 조회하지 않았습니다.") {
        OutlinedButton(onClick = onPreviewClass) { Text("수업 상세 미리보기") }
    }
}
