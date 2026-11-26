package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeScope
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState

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
    val planner = LocalPlannerColors.current
    val headerDate = formatHomeHeaderDateKst(clock.instant())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PlannerSpacing.lg, vertical = PlannerSpacing.lg)
            .testTag("home_screen"),
        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xl)
    ) {
        // 1. 홈 헤더 및 선택 학기
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
            Text(
                text = headerDate,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "오늘의 학습 일정",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "현재 선택 학기: $selectedSemester",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2~3. 오늘의 수업 (현재 수업 + 다음 수업)
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
            HomeSectionHeader(
                title = "오늘의 수업",
                actionLabel = "주간 시간표 보기",
                onAction = onTimetable
            )
            if (timetable.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            HomeClasses(timetable, onClass, clock)
            TimetableStatusFooter(timetable)
        }

        // 4. 가까운 학습 마감 (S08 마감 체력바 연동)
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
            HomeSectionHeader(
                title = "다가오는 마감",
                subtitle = "과제별 남은 시간 · 가장 가까운 마감부터",
                actionLabel = "학습 일정 전체 보기",
                onAction = onAllLearning
            )
            onRestoreLearning?.let { restore ->
                HomeCard(containerColor = planner.info.container) {
                    Text(
                        text = "이전에 선택한 항목은 추가 강좌 비교 조회가 필요합니다.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = planner.info.onContainer
                    )
                    OutlinedButton(
                        onClick = restore,
                        modifier = Modifier.heightIn(min = PlannerSpacing.touchTarget)
                    ) {
                        Text("선택한 항목 조회 후 복구")
                    }
                }
            }
            learning?.let { HomeLearning(it, clock, onLearningItem) }
        }

        // 5. 최근 학교 공지
        RecentNotices(recentNotices, onRefreshNotices, onAllNotices)
    }
}

@Composable
private fun TimetableStatusFooter(timetable: TimetableUiState) {
    val hasFailureMessage = timetable.message.contains("실패") ||
        timetable.message.contains("네트워크") ||
        timetable.message.contains("다르거나")
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
        Text(
            text = timetable.message,
            style = MaterialTheme.typography.labelSmall,
            color = if (hasFailureMessage) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "u-SAINT 조회 범위: ${timetable.scope ?: "연결 필요"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        timetable.lastSuccess?.let {
            Text(
                text = "시간표 마지막 원본 조회 성공: ${formatHomeRefreshTime(it)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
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

private val homeRefreshTimeFormat = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")
    .withZone(ZoneId.of("Asia/Seoul"))

private fun formatHomeRefreshTime(raw: String): String = runCatching {
    homeRefreshTimeFormat.format(Instant.parse(raw))
}.getOrDefault(raw)
