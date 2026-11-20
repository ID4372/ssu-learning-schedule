package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.noticeMessage
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.noticeTime
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.NoticeLinkCard

@Composable
internal fun RecentNotices(state: NoticeSnapshot, onRefresh: () -> Unit,
    onAllNotices: () -> Unit, launch: ((String) -> Boolean)? = null) {
    Text("최근 학교 공지", style = MaterialTheme.typography.titleLarge)
    Text("SCATCH · 전체 분야 1페이지 중 최신 3건")
    Text("마지막 원본 조회 성공: ${state.succeededAt?.let(::noticeTime) ?: "기록 없음"}")
    if (state.isRefreshing) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("학교 공지를 조회하고 있습니다.")
    }
    noticeMessage(state)?.let { Text(it) }
    state.notices.take(3).forEach { row ->
        key(row.key) {
            NoticeLinkCard(row.notice.originalUrl, Modifier.fillMaxWidth(), launch) {
                Text(row.notice.title, style = MaterialTheme.typography.titleMedium)
                Text("출처: SCATCH · ${row.notice.source}")
                Text("게시일: ${row.notice.postedDate}")
            }
        }
    }
    OutlinedButton(onClick = onRefresh, enabled = !state.isRefreshing) { Text("최근 공지 새로고침") }
    TextButton(onClick = onAllNotices) { Text("학교 공지 전체 보기") }
}
