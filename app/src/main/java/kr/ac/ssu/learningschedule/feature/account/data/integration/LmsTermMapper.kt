package kr.ac.ssu.learningschedule.feature.account.data.integration

import io.github.chlwhdtn03.data.Lms.Term
import kotlin.time.ExperimentalTime
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption

internal object LmsTermMapper {
    @OptIn(ExperimentalTime::class)
    fun map(term: Term): SemesterOption = SemesterOption(
        lmsTermId = term.id,
        name = term.name,
        startsAt = term.start_at?.toString(),
        endsAt = term.end_at?.toString(),
        // API has no academicYear/semester fields; PoC has no verified name mapping.
        // Dates and the numeric LMS ID must not be used as an academic year either.
        semester = null
    )
}
