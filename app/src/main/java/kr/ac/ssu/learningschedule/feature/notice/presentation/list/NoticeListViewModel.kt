package kr.ac.ssu.learningschedule.feature.notice.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class NoticeListViewModel(private val repository: NoticeRepository) : ViewModel() {
    // M3.2 deliberately displays only the verified first page; filters/sorting are M3.3.
    private val scope = NoticeScope()
    val uiState = repository.observe(scope).stateIn(viewModelScope,
        SharingStarted.WhileSubscribed(5_000), NoticeSnapshot(scope))
    init { refresh() }
    fun refresh() { viewModelScope.launch { repository.refresh(scope) } }
}
