package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.compose.material3.Text
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.*

@Composable
internal fun NoticeLinkCard(rawUrl: String?, modifier: Modifier = Modifier,
    launch: ((String) -> Boolean)? = null, content: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    val link = remember(rawUrl) { ResolveNoticeLinkUseCase()(rawUrl) }
    var failed by remember(rawUrl) { mutableStateOf(false) }
    Card(modifier = modifier, onClick = {
        if (link is NoticeLink.Available) {
            failed = !(launch?.invoke(link.url) ?: ExternalLinkLauncher(context).open(link.url))
        }
    }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
            Text("공지 원문 열기")
            if (link is NoticeLink.Unavailable) Text(link.reason)
            if (failed) Text("외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인하고 다시 시도해 주세요.",
                Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
}
