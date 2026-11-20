package kr.ac.ssu.learningschedule.feature.learning.data.mapper

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates

/**
 * LMS 1.6.13 emits the normal due time as due_at and its compatibility alias due_date
 * for assignments and commons videos. late_at/submission_deadline describe a different
 * end bound; lock_at describes access. None is a fallback for a normal due time.
 * See the M2.3 report in docs/verification for source evidence and limits.
 */
object LearningDeadlineResolver {
    fun resolve(raw: LearningDeadlineCandidates): Instant? {
        val primary = raw.dueAt?.takeIf { it.isNotBlank() }
        val alias = raw.dueDate?.takeIf { it.isNotBlank() }
        if (primary == null) return parseExplicitOffset(alias)
        val due = parseExplicitOffset(primary) ?: return null
        // A conflicting or malformed nonempty alias violates this adapter's source contract.
        if (alias != null && parseExplicitOffset(alias) != due) return null
        return due
    }

    private fun parseExplicitOffset(value: String?): Instant? {
        if (value == null) return null
        return try {
            OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant()
        } catch (_: DateTimeParseException) {
            // Date-only, local time, invalid dates and unknown formats remain unresolved.
            null
        }
    }
}
