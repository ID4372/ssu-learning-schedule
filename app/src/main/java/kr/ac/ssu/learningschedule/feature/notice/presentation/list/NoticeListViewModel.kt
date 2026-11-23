package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.util.TreeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.*

data class NoticeListUiState(
    val selectedCategory: AvailableNoticeCategory? = null,
    val categories: List<AvailableNoticeCategory> = emptyList(),
    val categoriesLoading: Boolean = true,
    val categoriesStatus: NoticeStatus? = null,
    val sort: NoticeSort = NoticeSort.POSTED_DATE,
    val snapshot: NoticeSnapshot = NoticeSnapshot(NoticeScope()),
    val notices: List<IdentifiedNotice> = emptyList(),
    val searchInput: String = "",
    val activeKeyword: String? = null,
    val loadedPageCount: Int = 1,
    val reportedTotalPages: Int? = null,
    val isLoadingMore: Boolean = false,
    val loadMoreError: NoticeStatus? = null,
    val reachedEnd: Boolean = false
) {
    val categoryName: String get() = selectedCategory?.category?.name ?: "전체 분야"
    val totalPages: Int? get() = reportedTotalPages ?: snapshot.page?.totalPages
    val hasNextPage: Boolean
        get() {
            val total = totalPages ?: return false
            return !reachedEnd && snapshot.succeededAt != null && loadedPageCount < total
        }
}

class NoticeListViewModel(private val repository: NoticeRepository) : ViewModel() {
    private val sorter = FilterAndSortNoticesUseCase()
    private val mutableState = MutableStateFlow(NoticeListUiState())
    val uiState = mutableState.asStateFlow()
    private var observation: Job? = null
    private var selectionGeneration = 0L
    private val refreshJobs = mutableMapOf<NoticeScope, Job>()
    private var categoriesJob: Job? = null
    private var loadMoreJob: Job? = null
    private val extraPages = TreeMap<Int, NoticeSnapshot>()
    private var lastPage1SucceededAt: Instant? = null

    init {
        observeSelection()
        refresh()
        retryCategories()
    }

    // No SavedStateHandle or preference storage. Selection lasts only as long as this nav-entry VM.
    fun selectCategory(slug: String?) {
        val category = if (slug == null) null else uiState.value.categories.find { it.slug == slug } ?: return
        if (category == uiState.value.selectedCategory) return
        switchScope(category = category, keyword = uiState.value.activeKeyword)
    }

    fun onSearchInputChange(value: String) {
        mutableState.update { it.copy(searchInput = value) }
        if (value.isBlank() && uiState.value.activeKeyword != null) {
            switchScope(category = uiState.value.selectedCategory, keyword = null)
        }
    }

    fun submitSearch() {
        val normalized = uiState.value.searchInput.trim().ifBlank { null }
        if (normalized == uiState.value.activeKeyword) return
        switchScope(category = uiState.value.selectedCategory, keyword = normalized)
    }

    fun clearSearch() {
        mutableState.update { it.copy(searchInput = "") }
        if (uiState.value.activeKeyword != null) {
            switchScope(category = uiState.value.selectedCategory, keyword = null)
        }
    }

    private fun switchScope(category: AvailableNoticeCategory?, keyword: String?) {
        loadMoreJob?.cancel()
        loadMoreJob = null
        extraPages.clear()
        lastPage1SucceededAt = null
        val scope = NoticeScope(page = 1, category = category?.slug, keyword = keyword)
        // Clear old scope synchronously, before the new Room flow can emit.
        mutableState.update {
            it.copy(
                selectedCategory = category,
                activeKeyword = keyword,
                snapshot = NoticeSnapshot(scope),
                notices = emptyList(),
                loadedPageCount = 1,
                reportedTotalPages = null,
                isLoadingMore = false,
                loadMoreError = null,
                reachedEnd = false
            )
        }
        observeSelection()
        refresh()
    }

    private fun observeSelection() {
        observation?.cancel()
        val generation = ++selectionGeneration
        val scope = uiState.value.snapshot.scope
        observation = viewModelScope.launch {
            repository.observe(scope).collect { snapshot ->
                if (generation == selectionGeneration && snapshot.scope == scope) {
                    val page1Refreshed = snapshot.succeededAt != null &&
                        lastPage1SucceededAt != null &&
                        snapshot.succeededAt != lastPage1SucceededAt &&
                        extraPages.isNotEmpty()
                    if (page1Refreshed) {
                        loadMoreJob?.cancel()
                        loadMoreJob = null
                        extraPages.clear()
                    }
                    if (snapshot.succeededAt != null) {
                        lastPage1SucceededAt = snapshot.succeededAt
                    }
                    mutableState.update { state ->
                        val combined = snapshot.notices + extraPages.values.flatMap { it.notices }
                        val latestExtra = extraPages.lastEntry()?.value
                        val total = latestExtra?.page?.totalPages ?: snapshot.page?.totalPages
                        val loaded = extraPages.lastEntry()?.key ?: 1
                        state.copy(
                            snapshot = snapshot,
                            notices = sorter(combined, state.sort),
                            loadedPageCount = loaded,
                            reportedTotalPages = total,
                            isLoadingMore = if (page1Refreshed) false else state.isLoadingMore,
                            loadMoreError = if (page1Refreshed) null else state.loadMoreError,
                            reachedEnd = if (page1Refreshed) false else state.reachedEnd
                        )
                    }
                }
            }
        }
    }

    fun refresh() {
        val scope = uiState.value.snapshot.scope
        if (refreshJobs[scope]?.isActive == true) return
        if (loadMoreJob?.isActive == true) {
            loadMoreJob?.cancel()
            loadMoreJob = null
            mutableState.update { it.copy(isLoadingMore = false, loadMoreError = null) }
        }
        refreshJobs[scope] = viewModelScope.launch { repository.refresh(scope) }
    }

    fun loadNextPage() {
        val current = uiState.value
        if (current.isLoadingMore || current.snapshot.isRefreshing || !current.hasNextPage) return
        if (loadMoreJob?.isActive == true) return
        val generation = selectionGeneration
        val nextPage = current.loadedPageCount + 1
        val nextScope = NoticeScope(
            page = nextPage,
            category = current.selectedCategory?.slug,
            keyword = current.activeKeyword
        )
        mutableState.update { it.copy(isLoadingMore = true, loadMoreError = null) }
        loadMoreJob = viewModelScope.launch {
            val (nextSnapshot, status) = try {
                repository.refresh(nextScope)
                val observed = repository.observe(nextScope).first()
                observed to observed.status
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null to NoticeStatus.NETWORK_ERROR
            }
            if (generation != selectionGeneration) return@launch
            val succeeded = nextSnapshot != null &&
                (status == NoticeStatus.SUCCESS || status == NoticeStatus.EMPTY)
            if (succeeded) {
                extraPages[nextPage] = nextSnapshot
                mutableState.update { state ->
                    val combined = state.snapshot.notices + extraPages.values.flatMap { it.notices }
                    val total = nextSnapshot.page?.totalPages ?: state.reportedTotalPages
                    state.copy(
                        notices = sorter(combined, state.sort),
                        loadedPageCount = nextPage,
                        reportedTotalPages = total,
                        isLoadingMore = false,
                        loadMoreError = null,
                        reachedEnd = status == NoticeStatus.EMPTY
                    )
                }
            } else {
                mutableState.update { state ->
                    state.copy(
                        isLoadingMore = false,
                        loadMoreError = status ?: NoticeStatus.NETWORK_ERROR
                    )
                }
            }
        }
    }

    fun retryCategories() {
        if (categoriesJob?.isActive == true) return
        categoriesJob = viewModelScope.launch {
            mutableState.update { it.copy(categoriesLoading = true) }
            val result = try { repository.fetchCategories() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { NoticeCategoriesResult(NoticeStatus.NETWORK_ERROR) }
            mutableState.update {
                it.copy(
                    categoriesLoading = false,
                    categoriesStatus = result.status,
                    categories = if (result.status in setOf(NoticeStatus.SUCCESS, NoticeStatus.EMPTY)) {
                        result.categories
                    } else {
                        it.categories
                    }
                )
            }
        }
    }
}
