package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    val notices: List<IdentifiedNotice> = emptyList()
) {
    val categoryName: String get() = selectedCategory?.category?.name ?: "전체 분야"
}

class NoticeListViewModel(private val repository: NoticeRepository) : ViewModel() {
    private val sorter = FilterAndSortNoticesUseCase()
    private val mutableState = MutableStateFlow(NoticeListUiState())
    val uiState = mutableState.asStateFlow()
    private var observation: Job? = null
    private var selectionGeneration = 0L
    private val refreshJobs = mutableMapOf<NoticeScope, Job>()
    private var categoriesJob: Job? = null

    init { observeSelection(); refresh(); retryCategories() }

    // No SavedStateHandle or preference storage. Selection lasts only as long as this nav-entry VM.
    fun selectCategory(slug: String?) {
        val category = if (slug == null) null else uiState.value.categories.find { it.slug == slug } ?: return
        if (category == uiState.value.selectedCategory) return
        val scope = NoticeScope(page = 1, category = category?.slug)
        // Clear old scope synchronously, before the new Room flow can emit.
        mutableState.update { it.copy(selectedCategory = category, snapshot = NoticeSnapshot(scope), notices = emptyList()) }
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
                    mutableState.update { it.copy(snapshot = snapshot, notices = sorter(snapshot.notices, it.sort)) }
                }
            }
        }
    }

    fun refresh() {
        val scope = uiState.value.snapshot.scope
        if (refreshJobs[scope]?.isActive == true) return
        refreshJobs[scope] = viewModelScope.launch { repository.refresh(scope) }
    }

    fun retryCategories() {
        if (categoriesJob?.isActive == true) return
        categoriesJob = viewModelScope.launch {
            mutableState.update { it.copy(categoriesLoading = true) }
            val result = try { repository.fetchCategories() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { NoticeCategoriesResult(NoticeStatus.NETWORK_ERROR) }
            mutableState.update { it.copy(categoriesLoading = false, categoriesStatus = result.status,
                categories = if (result.status in setOf(NoticeStatus.SUCCESS, NoticeStatus.EMPTY)) result.categories else it.categories) }
        }
    }
}
