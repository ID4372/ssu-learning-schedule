package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.FilterAndSortNoticesUseCase

/** Public first-page scope stays independent of semester and S07's temporary category. */
class RecentNoticesViewModel(private val repository: NoticeRepository) : ViewModel() {
    private val scope = NoticeScope()
    private val sorter = FilterAndSortNoticesUseCase()
    private val mutableState = MutableStateFlow(NoticeSnapshot(scope))
    val uiState = mutableState.asStateFlow()
    private var refreshJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            repository.observe(scope).collect { snapshot ->
                mutableState.value = snapshot.copy(notices = sorter(snapshot.notices))
            }
        }
        refresh()
    }

    fun refresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch { repository.refresh(scope) }
    }

}
