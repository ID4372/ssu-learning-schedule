package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.Clock
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeScope
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState

@Composable
internal fun HomeScreen(
    selectedSemester: String,
    timetable: TimetableUiState,
    onTimetable: () -> Unit,
    onClass: (TimetableClassKey) -> Unit = {},
    clock: Clock = Clock.systemUTC(),
    recentNotices: NoticeSnapshot = NoticeSnapshot(NoticeScope()),
    onRefreshNotices: () -> Unit = {},
    onAllNotices: () -> Unit = {},
    onAllLearning: () -> Unit = {},
    learning: LearningListUiState? = null,
    onLearningItem: (LearningEntry) -> Unit = {},
    onRestoreLearning: (() -> Unit)? = null
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("현재 선택 학기: $selectedSemester")
        Text("시간표 탭에서 선택 학기의 u-SAINT 조회 범위를 연결하고 시간표를 조회하세요.")
        Text("u-SAINT 조회 범위: ${timetable.scope ?: "연결 필요"}")
        Text(timetable.message)
        timetable.lastSuccess?.let { Text("시간표 마지막 원본 조회 성공 (UTC): $it") }
        HomeClasses(timetable, onClass, clock)
        OutlinedButton(onClick = onTimetable) { Text("주간 시간표 보기") }
        OutlinedButton(onClick = onAllLearning) { Text("학습 일정 전체 보기") }
        onRestoreLearning?.let { restore ->
            Text("이전에 선택한 항목은 추가 강좌 비교 조회가 필요합니다.")
            OutlinedButton(onClick = restore) { Text("선택한 항목 조회 후 복구") }
        }
        learning?.let { HomeLearning(it, clock, onLearningItem) }
        RecentNotices(recentNotices, onRefreshNotices, onAllNotices)
    }
}

@Composable
internal fun HomeScreen(onPreviewClass: () -> Unit, onPreviewLearning: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 현재·다음 수업과 마감 임박 학습 일정은 아직 조회하지 않았습니다.") {
        Text("최근 학교 공지와 새로고침 기능도 준비 중입니다.")
        OutlinedButton(onClick = onPreviewClass) { Text("수업 상세 미리보기") }
        OutlinedButton(onClick = onPreviewLearning) { Text("학습 항목 상세 미리보기") }
    }
}
