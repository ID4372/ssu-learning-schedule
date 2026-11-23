package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kr.ac.ssu.learningschedule.app.SsuScheduleApplication
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.NoticeLink
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.ResolveNoticeLinkUseCase

@Composable
internal fun NoticeListScreen() {
    // Unauthenticated debug navigation remains an explicitly data-free preview.
    PreparationContent("학교 공지는 아직 조회하지 않았습니다. 분야 필터·정렬·원문 연결은 준비 중입니다.")
}

@Composable
internal fun LiveNoticeListScreen(model: NoticeListViewModel = appNoticeViewModel()) {
    val state by model.uiState.collectAsStateWithLifecycle()
    NoticeListContent(
        ui = state,
        onRefresh = model::refresh,
        onCategory = model::selectCategory,
        onRetryCategories = model::retryCategories,
        onSearchInputChange = model::onSearchInputChange,
        onSearchSubmit = model::submitSearch,
        onSearchClear = model::clearSearch,
        onLoadMore = model::loadNextPage
    )
}

private data class NoticePalette(
    val screenBackground: Color,
    val cardBackground: Color,
    val cardBorder: Color,
    val chipSelectedBackground: Color,
    val chipSelectedContent: Color,
    val accent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val error: Color
)

@Composable
private fun rememberNoticePalette(): NoticePalette {
    val scheme = MaterialTheme.colorScheme
    val isLight = scheme.background.luminance() > 0.5f
    return if (isLight) {
        NoticePalette(
            screenBackground = Color(0xFFF6F8F9),
            cardBackground = Color.White,
            cardBorder = Color(0xFFDAE3E6),
            chipSelectedBackground = Color(0xFFD4F3F5),
            chipSelectedContent = Color(0xFF00363D),
            accent = scheme.primary,
            textPrimary = Color(0xFF182124),
            textSecondary = Color(0xFF46565C),
            error = scheme.error
        )
    } else {
        NoticePalette(
            screenBackground = Color(0xFF101719),
            cardBackground = Color(0xFF182123),
            cardBorder = Color(0xFF334044),
            chipSelectedBackground = Color(0xFF004F58),
            chipSelectedContent = Color(0xFFD4F3F5),
            accent = Color(0xFF80D5DD),
            textPrimary = Color(0xFFE0E8EA),
            textSecondary = Color(0xFFB9C9CF),
            error = scheme.error
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun NoticeListContent(
    ui: NoticeListUiState,
    onRefresh: () -> Unit,
    onCategory: (String?) -> Unit,
    onRetryCategories: () -> Unit,
    launch: ((String) -> Boolean)? = null,
    onSearchInputChange: (String) -> Unit = {},
    onSearchSubmit: () -> Unit = {},
    onSearchClear: () -> Unit = {},
    onLoadMore: () -> Unit = {}
) {
    val palette = rememberNoticePalette()
    val state = ui.snapshot
    val keyboard = LocalSoftwareKeyboardController.current
    var categoryMenu by remember { mutableStateOf(false) }
    val quickCategories = remember(ui.categories, ui.selectedCategory) {
        val base = ui.categories.take(5)
        val selected = ui.selectedCategory
        if (selected != null && base.none { it.slug == selected.slug }) {
            base.take(4) + selected
        } else {
            base
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.screenBackground)
            .testTag("notice_list"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Header: Title + Subtitle + Refresh button
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "학교 공지",
                        fontSize = 25.sp,
                        lineHeight = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        modifier = Modifier.semantics { heading() }
                    )
                    Text(
                        text = "숭실대학교 SCATCH",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary
                    )
                }
                Spacer(Modifier.width(12.dp))
                Surface(
                    onClick = onRefresh,
                    enabled = !state.isRefreshing,
                    shape = RoundedCornerShape(10.dp),
                    color = palette.cardBackground,
                    border = BorderStroke(1.dp, palette.cardBorder),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("notice_refresh_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RefreshIcon(
                            color = if (state.isRefreshing) palette.textSecondary else palette.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "새로고침",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (state.isRefreshing) palette.textSecondary else palette.accent
                        )
                    }
                }
            }
        }

        // 2. Search Bar
        item(key = "search") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = ui.searchInput,
                    onValueChange = onSearchInputChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("notice_search_input"),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "제목·내용 키워드 검색",
                            fontSize = 14.sp,
                            color = palette.textSecondary
                        )
                    },
                    leadingIcon = {
                        SearchIcon(
                            color = palette.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (ui.searchInput.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        keyboard?.hide()
                                        onSearchClear()
                                    },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("notice_search_clear")
                                ) {
                                    CloseIcon(
                                        color = palette.textSecondary,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .semantics { contentDescription = "검색어 지우기" }
                                    )
                                }
                            }
                            if (ui.searchInput.isNotBlank()) {
                                TextButton(
                                    onClick = {
                                        keyboard?.hide()
                                        onSearchSubmit()
                                    },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("notice_search_submit")
                                ) {
                                    Text(
                                        text = "검색",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.accent
                                    )
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = palette.cardBackground,
                        unfocusedContainerColor = palette.cardBackground,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.cardBorder,
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        cursorColor = palette.accent
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboard?.hide()
                            onSearchSubmit()
                        }
                    )
                )
                if (ui.activeKeyword != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "검색어: '${ui.activeKeyword}'",
                            fontSize = 12.sp,
                            color = palette.accent,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onSearchClear,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("검색 초기화", fontSize = 12.sp, color = palette.textSecondary)
                        }
                    }
                }
            }
        }

        // 3. Category Filter Section
        item(key = "categories") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "분야별 보기",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                        modifier = Modifier.semantics { heading() }
                    )
                    if (ui.categories.isNotEmpty()) {
                        Text(
                            text = "${ui.categories.size}개 분류",
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NoticeCategoryChip(
                        label = "전체",
                        selected = ui.selectedCategory == null,
                        palette = palette,
                        onClick = { onCategory(null) }
                    )
                    quickCategories.forEach { category ->
                        NoticeCategoryChip(
                            label = category.category.name,
                            selected = ui.selectedCategory?.slug == category.slug,
                            palette = palette,
                            onClick = { onCategory(category.slug) }
                        )
                    }
                    Box {
                        Surface(
                            onClick = { categoryMenu = true },
                            shape = RoundedCornerShape(17.dp),
                            color = palette.cardBackground,
                            border = BorderStroke(1.dp, palette.cardBorder),
                            modifier = Modifier
                                .heightIn(min = 36.dp)
                                .testTag("notice_category_dropdown")
                                .semantics { stateDescription = "선택된 분야: ${ui.categoryName}" }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "전체 분야",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.accent
                                )
                                ChevronDownIcon(
                                    color = palette.accent,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = categoryMenu,
                            onDismissRequest = { categoryMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("전체 분야") },
                                modifier = Modifier.semantics { selected = ui.selectedCategory == null },
                                onClick = {
                                    categoryMenu = false
                                    onCategory(null)
                                }
                            )
                            ui.categories.forEach { category ->
                                DropdownMenuItem(
                                    text = { Text(category.category.name) },
                                    modifier = Modifier.semantics {
                                        selected = ui.selectedCategory?.slug == category.slug
                                    },
                                    onClick = {
                                        categoryMenu = false
                                        onCategory(category.slug)
                                    }
                                )
                            }
                        }
                    }
                }

                if (ui.categoriesLoading) {
                    Text(
                        text = "분야 목록 조회 중 · 전체 분야 조회는 계속 사용할 수 있습니다.",
                        fontSize = 12.sp,
                        color = palette.textSecondary
                    )
                } else if (ui.categoriesStatus !in setOf(NoticeStatus.SUCCESS, NoticeStatus.EMPTY)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "분야 목록 조회 실패 · 공지 목록 조회와 별개입니다.",
                            fontSize = 12.sp,
                            color = palette.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onRetryCategories,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("분야 목록 재시도", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // 4. List Section Header + Sort Badge + Status Banner
        item(key = "section_header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (ui.activeKeyword != null) "검색 결과" else "최신 공지",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            modifier = Modifier.semantics { heading() }
                        )
                        val summary = if (state.succeededAt != null) {
                            "${ui.categoryName} · ${ui.loadedPageCount}페이지 표시 · ${ui.notices.size}건"
                        } else {
                            "${ui.categoryName} · 현재 범위 확인 전"
                        }
                        Text(
                            text = summary,
                            fontSize = 11.sp,
                            color = palette.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = palette.chipSelectedBackground,
                        modifier = Modifier.semantics {
                            selected = true
                            stateDescription = "선택됨"
                        }
                    ) {
                        Text(
                            text = "게시일 최신순",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.chipSelectedContent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }

                if (state.isRefreshing) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "학교 공지 조회 중" },
                        color = palette.accent
                    )
                    Text(
                        text = "학교 공지를 조회하고 있습니다.",
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }

                noticeMessage(state)?.let { message ->
                    val isError = state.status in noticeFailures
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = palette.cardBackground,
                        border = BorderStroke(
                            1.dp,
                            if (isError) palette.error.copy(alpha = 0.45f) else palette.cardBorder
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = message,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = if (isError) palette.error else palette.textSecondary,
                            modifier = Modifier
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                        )
                    }
                }
            }
        }

        // 5. Compact 92dp Notice Cards
        items(ui.notices, key = { it.key.cacheKey }) { identified ->
            CompactNoticeCard(
                identified = identified,
                palette = palette,
                launch = launch
            )
        }

        // 6. Load More Button / Error / End-of-list caption
        if (ui.hasNextPage || ui.isLoadingMore || ui.loadMoreError != null) {
            item(key = "load_more") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onLoadMore,
                        enabled = !ui.isLoadingMore && !state.isRefreshing,
                        shape = RoundedCornerShape(12.dp),
                        color = palette.cardBackground,
                        border = BorderStroke(
                            1.dp,
                            if (ui.loadMoreError != null) palette.error.copy(alpha = 0.5f) else palette.cardBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("notice_load_more")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (ui.isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = palette.accent
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "이전 공지 불러오는 중...",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textSecondary
                                )
                            } else {
                                ChevronDownIcon(
                                    color = if (ui.loadMoreError != null) palette.error else palette.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (ui.loadMoreError != null) "이전 공지 다시 불러오기" else "이전 공지 더 보기",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (ui.loadMoreError != null) palette.error else palette.accent
                                )
                            }
                        }
                    }

                    val caption = if (ui.loadMoreError != null) {
                        "추가 페이지 조회에 실패했습니다. 이전 공지는 유지됩니다. 다시 시도해 주세요."
                    } else {
                        "다음 페이지가 있으면 이어서 불러옵니다."
                    }
                    Text(
                        text = caption,
                        fontSize = 11.sp,
                        color = if (ui.loadMoreError != null) palette.error else palette.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                if (ui.loadMoreError != null) liveRegion = LiveRegionMode.Polite
                            }
                    )
                }
            }
        } else if (state.succeededAt != null && ui.notices.isNotEmpty()) {
            item(key = "end_of_pages") {
                Text(
                    text = "서버가 보고한 마지막 페이지까지 표시했습니다.",
                    fontSize = 11.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                )
            }
        }

        // 7. Footer Info Card
        item(key = "footer") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = palette.cardBackground,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, bottom = 8.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "지원 출처 · SCATCH (scatch.ssu.ac.kr)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary
                    )
                    val pageNote = ui.totalPages?.let { total ->
                        "현재 조회한 페이지의 공지만 표시합니다. (${ui.loadedPageCount} / ${total}페이지)"
                    } ?: "현재 조회한 페이지의 공지만 표시합니다."
                    Text(
                        text = pageNote,
                        fontSize = 11.sp,
                        color = palette.textSecondary
                    )
                    Text(
                        text = "마지막 성공 조회 · ${state.succeededAt?.let(::noticeTime) ?: "기록 없음"}",
                        fontSize = 11.sp,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun NoticeCategoryChip(
    label: String,
    selected: Boolean,
    palette: NoticePalette,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(17.dp),
        color = if (selected) palette.chipSelectedBackground else palette.cardBackground,
        border = if (selected) null else BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .semantics { this.selected = selected }
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) palette.chipSelectedContent else palette.textSecondary
            )
        }
    }
}

@Composable
private fun CompactNoticeCard(
    identified: IdentifiedNotice,
    palette: NoticePalette,
    launch: ((String) -> Boolean)?
) {
    val notice = identified.notice
    val context = LocalContext.current
    val link = remember(notice.originalUrl) { ResolveNoticeLinkUseCase()(notice.originalUrl) }
    var failed by remember(notice.originalUrl) { mutableStateOf(false) }

    Surface(
        onClick = {
            if (link is NoticeLink.Available) {
                failed = !(launch?.invoke(link.url) ?: ExternalLinkLauncher(context).open(link.url))
            }
        },
        shape = RoundedCornerShape(14.dp),
        color = palette.cardBackground,
        border = BorderStroke(1.dp, palette.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 92.dp)
            .semantics {
                onClick(label = "공지 원문 열기", action = null)
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = palette.chipSelectedBackground,
                    modifier = Modifier.heightIn(min = 24.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = notice.categories.joinToString(" · ") { it.name },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.chipSelectedContent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                ExternalLinkIcon(
                    color = if (link is NoticeLink.Available) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Text(
                text = notice.title,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "게시 ${notice.postedDate} · SCATCH · ${notice.source}",
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (link is NoticeLink.Unavailable) {
                Text(
                    text = link.reason,
                    fontSize = 11.sp,
                    color = palette.error
                )
            }
            if (failed) {
                Text(
                    text = "외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인하고 다시 시도해 주세요.",
                    fontSize = 11.sp,
                    color = palette.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun RefreshIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val inset = size.minDimension * 0.14f
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        drawArc(
            color = color,
            startAngle = -50f,
            sweepAngle = -285f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = stroke
        )
        val tipX = size.width - inset
        val tipY = size.height * 0.44f
        val arrow = Path().apply {
            moveTo(tipX - size.width * 0.24f, tipY)
            lineTo(tipX, tipY)
            lineTo(tipX, tipY - size.height * 0.24f)
        }
        drawPath(path = arrow, color = color, style = stroke)
    }
}

@Composable
private fun SearchIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round)
        val radius = size.minDimension * 0.31f
        val center = Offset(size.width * 0.43f, size.height * 0.43f)
        drawCircle(color = color, radius = radius, center = center, style = stroke)
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun CloseIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.12f
        val pad = size.minDimension * 0.22f
        drawLine(color, Offset(pad, pad), Offset(size.width - pad, size.height - pad), strokeWidth, StrokeCap.Round)
        drawLine(color, Offset(size.width - pad, pad), Offset(pad, size.height - pad), strokeWidth, StrokeCap.Round)
    }
}

@Composable
private fun ChevronDownIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.35f)
            lineTo(size.width * 0.5f, size.height * 0.68f)
            lineTo(size.width * 0.8f, size.height * 0.35f)
        }
        drawPath(path = path, color = color, style = stroke)
    }
}

@Composable
private fun ExternalLinkIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = Stroke(width = size.minDimension * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val pad = size.minDimension * 0.14f
        val box = Path().apply {
            moveTo(size.width * 0.52f, pad)
            lineTo(pad, pad)
            lineTo(pad, size.height - pad)
            lineTo(size.width - pad, size.height - pad)
            lineTo(size.width - pad, size.height * 0.48f)
        }
        drawPath(box, color, style = stroke)
        val arrow = Path().apply {
            moveTo(size.width * 0.58f, pad)
            lineTo(size.width - pad, pad)
            lineTo(size.width - pad, size.height * 0.42f)
        }
        drawPath(arrow, color, style = stroke)
        drawLine(
            color = color,
            start = Offset(size.width * 0.46f, size.height * 0.54f),
            end = Offset(size.width - pad, pad),
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}

private val noticeFailures = setOf(
    NoticeStatus.NETWORK_ERROR,
    NoticeStatus.SERVICE_ERROR,
    NoticeStatus.INVALID_RESPONSE,
    NoticeStatus.STORAGE_ERROR
)

internal fun noticeMessage(state: NoticeSnapshot): String? = when {
    state.status == NoticeStatus.STORAGE_ERROR -> "기기 저장소를 읽거나 갱신하지 못했습니다. 새로고침으로 재시도해 주세요."
    state.status == NoticeStatus.INVALID_RESPONSE -> "불완전한 공지 응답입니다. 이전 성공 캐시와 시각을 유지합니다. 새로고침으로 재시도해 주세요."
    state.status == NoticeStatus.NETWORK_ERROR || state.status == NoticeStatus.SERVICE_ERROR ->
        if (state.succeededAt != null) "공지 조회에 실패했습니다. 이전 성공 캐시와 시각을 표시합니다. 새로고침으로 재시도해 주세요."
        else "공지 조회에 실패했습니다. 저장된 성공 기록이 없습니다. 새로고침으로 재시도해 주세요."
    state.succeededAt != null && state.notices.isEmpty() ->
        if (state.scope.keyword != null) "검색 조건에 일치하는 공지가 없습니다. (정상 0건)"
        else "이 조회 범위에 공지가 없습니다. (정상 0건)"
    state.status == null && !state.isRefreshing -> "아직 조회한 공지가 없습니다."
    else -> null
}

internal fun noticeTime(time: Instant): String = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    .withZone(ZoneId.of("Asia/Seoul")).format(time) + " KST"

@Composable
internal fun appNoticeViewModel(repository: NoticeRepository? = null): NoticeListViewModel {
    val application = LocalContext.current.applicationContext as SsuScheduleApplication
    val source = repository ?: application.noticeRepository
    val factory = remember(source) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(NoticeListViewModel::class.java))
                return NoticeListViewModel(source) as T
            }
        }
    }
    return viewModel(factory = factory)
}
