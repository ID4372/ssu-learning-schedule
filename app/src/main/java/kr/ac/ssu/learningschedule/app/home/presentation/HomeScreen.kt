package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

@Composable
internal fun HomeScreen(onPreviewClass: () -> Unit, onPreviewLearning: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 현재·다음 수업과 마감 임박 학습 일정은 아직 조회하지 않았습니다.") {
        Text("최근 학교 공지와 새로고침 기능도 준비 중입니다.")
        OutlinedButton(onClick = onPreviewClass) { Text("수업 상세 미리보기") }
        OutlinedButton(onClick = onPreviewLearning) { Text("학습 항목 상세 미리보기") }
    }
}
