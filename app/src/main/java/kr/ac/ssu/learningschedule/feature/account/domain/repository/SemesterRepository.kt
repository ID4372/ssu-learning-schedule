package kr.ac.ssu.learningschedule.feature.account.domain.repository

import kotlinx.coroutines.flow.StateFlow
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterRequestContext
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState

interface SemesterRepository {
    val state: StateFlow<SemesterSelectionState>
    suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester)
    suspend fun refresh()
    suspend fun select(option: SemesterOption)
    suspend fun beginRequest(scope: String): SemesterRequestContext?
    /** Validation and the supplied local commit run inside the same logout/write barrier. */
    suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean
}
