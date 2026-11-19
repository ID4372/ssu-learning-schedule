package kr.ac.ssu.learningschedule.feature.account.presentation.semester

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.repository.AuthRepository
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository
import kr.ac.ssu.learningschedule.feature.account.domain.usecase.SelectSemesterUseCase

class SemesterSelectionViewModel(repository: SemesterRepository, auth: AuthRepository) : ViewModel() {
    private val semesters = repository
    private val selectSemester = SelectSemesterUseCase(repository)
    private var saveRequested = false
    val uiState = combine(repository.state, auth.state) { selection, authentication ->
        if (authentication.session == null || selection.session != authentication.session) {
            SemesterSelectionUiState()
        } else SemesterSelectionUiState(selection)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SemesterSelectionUiState())

    fun refresh() { viewModelScope.launch { semesters.refresh() } }

    fun select(option: SemesterOption) {
        if (saveRequested) return
        saveRequested = true
        viewModelScope.launch {
            try { selectSemester(option) } finally { saveRequested = false }
        }
    }
}
