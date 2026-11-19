package kr.ac.ssu.learningschedule.feature.account.data.integration

import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption

data class SemesterListResult(
    val options: List<SemesterOption> = emptyList(),
    val failure: SemesterFailure? = null
)

interface SemesterDataSource {
    fun getTerms(completion: (SemesterListResult) -> Unit)
}
