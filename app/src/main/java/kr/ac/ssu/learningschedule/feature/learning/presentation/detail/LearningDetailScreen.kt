package kr.ac.ssu.learningschedule.feature.learning.presentation.detail

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningItemLink
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.formatLearningDeadlineKst
import kr.ac.ssu.learningschedule.core.ui.PreparationContent

@Composable
internal fun LearningDetailScreen() {
    PreparationContent("로그인 후 이용 가능 · 선택된 학습 항목 데이터가 없습니다. 항목명·유형·마감일시 조회는 준비 중입니다. LMS 항목 주소가 없어 연결할 수 없습니다.")
}

@Composable
internal fun LearningDetailScreen(model: LearningDetailViewModel, token: String?,
    onList: () -> Unit, launchLink: ((String) -> Boolean)? = null) {
    val observed by model.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // Observe updates, but resolve from synchronous sources to cover scope changes between frames.
    val state = observed.let { model.currentState(token) }
    var failed by remember(token, state.entry?.item?.lmsItemUrl, state.entry) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)
        .testTag("learning_detail"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(state.message)
        val entry = state.entry
        if (entry != null) {
            Text(entry.item.title, style = MaterialTheme.typography.headlineSmall)
            Text(entry.item.subject.nameAndSection)
            Text(if (entry.item.itemType == LearningItemType.ASSIGNMENT) "과제" else "영상 강의")
            Text(entry.item.dueAt?.let(::formatLearningDeadlineKst) ?: "마감일 정보 없음")
            val success = state.snapshot.courseSucceededAt[entry.courseId]
            Text("과목 마지막 조회 성공: ${success?.let { formatLearningDeadlineKst(Instant.ofEpochMilli(it)) } ?: "기록 없음"}")
            entry.item.classSession?.let { session ->
                Text("연관 반복 수업: ${session.dayOfWeek} ${session.startTime}–${session.endTime}")
            }
            Button(enabled = state.link is LearningItemLink.Available, onClick = {
                val latest = model.linkForClick(token)
                if (latest is LearningItemLink.Available) {
                    failed = !(launchLink?.invoke(latest.url) ?: ExternalLinkLauncher(context).open(latest.url))
                }
            }) { Text("LMS 항목 바로가기") }
            (state.link as? LearningItemLink.Unavailable)?.let { Text(it.reason) }
            if (failed) Text("외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인한 뒤 다시 시도해 주세요.")
            Text("외부 브라우저에서는 LMS 로그인이 다시 필요할 수 있습니다.")
            Text("제출·시청 완료 여부와 출석 인정 여부는 LMS 원본에서 확인해 주세요.")
        }
        OutlinedButton(enabled = state.canRefresh, onClick = { model.refresh(token) }) { Text("학습 항목 다시 조회") }
        TextButton(onClick = onList) { Text("학습 일정 목록으로") }
    }
}
