package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.app.SsuScheduleApplication
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

@Composable
internal fun NoticeListScreen() {
    // Unauthenticated debug navigation remains an explicitly data-free preview.
    PreparationContent("학교 공지는 아직 조회하지 않았습니다. 분야 필터·정렬·원문 연결은 준비 중입니다.")
}

@Composable
internal fun LiveNoticeListScreen(model: NoticeListViewModel = appNoticeViewModel()) {
    val state by model.uiState.collectAsStateWithLifecycle()
    NoticeListContent(state, model::refresh, model::selectCategory, model::retryCategories)
}

@Composable
internal fun NoticeListContent(ui: NoticeListUiState, onRefresh: () -> Unit,
    onCategory: (String?) -> Unit, onRetryCategories: () -> Unit) {
    val state = ui.snapshot
    var categoryMenu by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().testTag("notice_list"), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("학교 공지 · SCATCH", style = MaterialTheme.typography.titleLarge)
                Box {
                    OutlinedButton(onClick = { categoryMenu = true }, modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp).semantics { stateDescription = "선택된 분야: ${ui.categoryName}" }) {
                        Text("분야: ${ui.categoryName}")
                    }
                    DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                        DropdownMenuItem(text = { Text("전체 분야") },
                            modifier = Modifier.semantics { selected = ui.selectedCategory == null },
                            onClick = { categoryMenu = false; onCategory(null) })
                        ui.categories.forEach { category ->
                            DropdownMenuItem(text = { Text(category.category.name) },
                                modifier = Modifier.semantics { selected = ui.selectedCategory?.slug == category.slug },
                                onClick = { categoryMenu = false; onCategory(category.slug) })
                        }
                    }
                }
                if (ui.categoriesLoading) Text("분야 목록 조회 중 · 전체 분야 조회는 계속 사용할 수 있습니다.")
                else if (ui.categoriesStatus !in setOf(NoticeStatus.SUCCESS, NoticeStatus.EMPTY)) {
                    Text("분야 목록 조회 실패 · 공지 목록 조회와 별개입니다.", color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRetryCategories) { Text("분야 목록 재시도") }
                }
                FilterChip(selected = true, onClick = {}, label = { Text("게시일 최신순") },
                    modifier = Modifier.semantics { stateDescription = "선택됨" })
                FilterChip(selected = false, onClick = {}, enabled = false, label = { Text("마감 임박순 · 준비 중") })
                Text("${ui.categoryName} · ${state.scope.page}페이지 · 서버 기본 페이지 크기")
                Text("마지막 원본 조회 성공: ${state.succeededAt?.let(::noticeTime) ?: "기록 없음"}")
                Button(onClick = onRefresh, enabled = !state.isRefreshing,
                    modifier = Modifier.heightIn(min = 48.dp)) { Text("새로고침") }
                if (state.isRefreshing) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "학교 공지 조회 중" })
                    Text("학교 공지를 조회하고 있습니다.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                noticeMessage(state)?.let {
                    Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = if (state.status in noticeFailures) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                }
                if (state.succeededAt != null) Text("현재 범위 필터 결과 ${ui.notices.size}건")
                else Text("현재 범위 필터 결과: 아직 확인되지 않음")
            }
        }
        items(ui.notices, key = { it.key.cacheKey }) { identified ->
            val notice = identified.notice
            // Non-clickable until M3.4. Text remains selectable by accessibility services.
            Card(Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(notice.title, style = MaterialTheme.typography.titleMedium)
                    Text("출처: SCATCH · ${notice.source}")
                    Text("게시일: ${notice.postedDate}")
                    Text("분야: ${notice.categories.joinToString(" · ") { it.name }}")
                    Text(notice.dueAt?.let { "마감: ${noticeTime(it)}" } ?: "마감: 정보 없음")
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("지원 출처: scatch.ssu.ac.kr")
                state.page?.let { Text("서버가 보고한 페이지: ${it.currentPage} / ${it.totalPages}") }
                Text("현재 페이지의 일부 결과입니다. 전체 공지 이력을 의미하지 않습니다.",
                    style = MaterialTheme.typography.bodySmall)
                Text("공식 마감일 정보가 제공되지 않아 마감 임박순을 사용할 수 없습니다.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private val noticeFailures = setOf(NoticeStatus.NETWORK_ERROR, NoticeStatus.SERVICE_ERROR,
    NoticeStatus.INVALID_RESPONSE, NoticeStatus.STORAGE_ERROR)

internal fun noticeMessage(state: NoticeSnapshot): String? = when {
    state.status == NoticeStatus.STORAGE_ERROR -> "기기 저장소를 읽거나 갱신하지 못했습니다. 새로고침으로 재시도해 주세요."
    state.status == NoticeStatus.INVALID_RESPONSE -> "불완전한 공지 응답입니다. 이전 성공 캐시와 시각을 유지합니다. 새로고침으로 재시도해 주세요."
    state.status == NoticeStatus.NETWORK_ERROR || state.status == NoticeStatus.SERVICE_ERROR ->
        if (state.succeededAt != null) "공지 조회에 실패했습니다. 이전 성공 캐시와 시각을 표시합니다. 새로고침으로 재시도해 주세요."
        else "공지 조회에 실패했습니다. 저장된 성공 기록이 없습니다. 새로고침으로 재시도해 주세요."
    state.succeededAt != null && state.notices.isEmpty() -> "이 조회 범위에 공지가 없습니다. (정상 0건)"
    state.status == null && !state.isRefreshing -> "아직 조회한 공지가 없습니다."
    else -> null
}

private fun noticeTime(time: Instant): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    .withZone(ZoneId.of("Asia/Seoul")).format(time) + " KST"

@Composable
private fun appNoticeViewModel(): NoticeListViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val factory = remember(application) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(NoticeListViewModel::class.java))
                return NoticeListViewModel(application.noticeRepository) as T
            }
        }
    }
    return viewModel(factory = factory)
}
