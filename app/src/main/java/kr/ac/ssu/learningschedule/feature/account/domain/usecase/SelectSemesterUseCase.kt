package kr.ac.ssu.learningschedule.feature.account.domain.usecase

import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.domain.repository.SemesterRepository

class SelectSemesterUseCase(private val repository: SemesterRepository) {
    suspend operator fun invoke(option: SemesterOption) = repository.select(option)
}
