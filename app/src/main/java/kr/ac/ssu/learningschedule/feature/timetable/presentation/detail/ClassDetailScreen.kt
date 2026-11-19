package kr.ac.ssu.learningschedule.feature.timetable.presentation.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.CourseLink
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.ResolveCourseLinkUseCase
import kr.ac.ssu.learningschedule.feature.timetable.infrastructure.browser.ExternalLinkLauncher

/** Debug-only preview calls this with no authenticated state. Release uses the live overload. */
@Composable
internal fun ClassDetailScreen() {
    PreparationContent("로그인 후 이용 가능 · 선택된 수업 데이터가 없습니다. 과목·요일·시각·강의실 조회는 준비 중입니다. LMS 강좌 주소가 없어 연결할 수 없습니다.")
}

@Composable
internal fun ClassDetailScreen(state: TimetableUiState, token: String?,
    resolveLink: ResolveCourseLinkUseCase = ResolveCourseLinkUseCase(),
    launchLink: ((CourseLink.Available) -> Boolean)? = null) {
    val entry = state.detail.takeIf { token != null && state.detailToken == token }
    val context = LocalContext.current
    var launchFailed by remember(entry?.key, token) { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (entry == null) {
            Text("선택한 수업 데이터가 없거나 변경되었습니다. 시간표로 돌아가 다시 선택해 주세요.")
            return@Column
        }
        Text(entry.title, style = MaterialTheme.typography.headlineSmall)
        Text("${state.scope ?: "학기 정보 없음"} · ${state.selection.selected?.displayName.orEmpty()}")
        Text("매주 반복 · ${entry.dayLabel}")
        Text(entry.timeLabel)
        Text("교시: ${entry.observation.period?.takeIf(String::isNotBlank) ?: "정보 없음"}")
        Text("교시 원문 시각: ${entry.observation.periodTime?.takeIf(String::isNotBlank) ?: "정보 없음"}")
        Text("강의실: ${entry.roomLabel}")
        if (entry.observation.session == null) Text("원본 정보가 불완전해 주간 그리드에 배치하지 못한 관찰값입니다.")
        Text("과목명에 포함된 분반 표기만 표시합니다. 별도 분반·교수 정보는 확인되지 않았습니다.")
        Text("요일은 API 해석값이며 공식 u-SAINT 원본 대조가 필요합니다. 특정 날짜의 휴강·보강을 나타내지 않습니다.")
        Text(state.message)
        state.lastSuccess?.let { Text("마지막 원본 조회 성공 (UTC): $it") }
        val link = resolveLink(entry.observation.session?.subject ?: entry.observation.subject)
        Button(onClick = {
            if (link is CourseLink.Available) {
                launchFailed = !(launchLink?.invoke(link) ?: ExternalLinkLauncher(context).open(link))
            }
        }, enabled = link is CourseLink.Available) { Text("LMS 강좌 바로가기") }
        if (link is CourseLink.Unavailable) Text(link.reason)
        if (launchFailed) Text("외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인해 주세요.")
        Text("외부 브라우저에서는 LMS 로그인이 다시 필요할 수 있습니다.")
    }
}
