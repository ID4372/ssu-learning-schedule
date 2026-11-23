package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.IdentifiedNotice
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeSnapshot
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeStatus
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.NoticeLink
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.ResolveNoticeLinkUseCase
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.noticeMessage
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.noticeTime

private const val HOME_RECENT_NOTICE_COUNT = 3

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecentNotices(
    state: NoticeSnapshot,
    onRefresh: () -> Unit,
    onAllNotices: () -> Unit,
    launch: ((String) -> Boolean)? = null
) {
    val isFailure = state.status in setOf(
        NoticeStatus.NETWORK_ERROR,
        NoticeStatus.SERVICE_ERROR,
        NoticeStatus.INVALID_RESPONSE,
        NoticeStatus.STORAGE_ERROR
    )

    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        HomeSectionHeader(
            title = "최근 학교 공지",
            actionLabel = "학교 공지 전체 보기",
            onAction = onAllNotices
        )

        if (state.isRefreshing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                text = "학교 공지를 조회하고 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        noticeMessage(state)?.let { message ->
            HomeCard(
                containerColor = if (isFailure) {
                    LocalPlannerColors.current.dangerCardContainer
                } else {
                    LocalPlannerColors.current.cardSurface
                }
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFailure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        state.notices.take(HOME_RECENT_NOTICE_COUNT).forEach { row ->
            key(row.key) {
                HomeNoticeCard(
                    identified = row,
                    launch = launch
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "마지막 성공 조회 · ${state.succeededAt?.let(::noticeTime) ?: "기록 없음"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onRefresh,
                enabled = !state.isRefreshing,
                modifier = Modifier.heightIn(min = PlannerSpacing.touchTarget)
            ) {
                Text("최근 공지 새로고침")
            }
        }
    }
}

@Composable
private fun HomeNoticeCard(
    identified: IdentifiedNotice,
    launch: ((String) -> Boolean)?
) {
    val planner = LocalPlannerColors.current
    val context = LocalContext.current
    val notice = identified.notice
    val link = remember(notice.originalUrl) { ResolveNoticeLinkUseCase()(notice.originalUrl) }
    var failed by remember(notice.originalUrl) { mutableStateOf(false) }

    val categoriesText = notice.categories
        .map { it.name }
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    val metadataLine = buildList {
        if (categoriesText.isNotBlank()) add(categoriesText)
        add("SCATCH")
        if (notice.source.isNotBlank() && notice.source != categoriesText) add(notice.source)
        add("게시일 ${notice.postedDate}")
    }.joinToString(" · ")

    Surface(
        onClick = {
            if (link is NoticeLink.Available) {
                failed = !(launch?.invoke(link.url) ?: ExternalLinkLauncher(context).open(link.url))
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = PlannerSpacing.touchTarget)
            .semantics {
                onClick(label = "공지 원문 열기", action = null)
            },
        shape = PlannerShapes.card,
        color = planner.cardSurface,
        border = BorderStroke(1.dp, planner.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PlannerSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
            ) {
                Text(
                    text = notice.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = metadataLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (link is NoticeLink.Unavailable) {
                    Text(
                        text = link.reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                if (failed) {
                    Text(
                        text = "외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인하고 다시 시도해 주세요.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            HomeChevronRightIcon(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
