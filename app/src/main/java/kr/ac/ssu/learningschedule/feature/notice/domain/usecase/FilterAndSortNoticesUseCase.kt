package kr.ac.ssu.learningschedule.feature.notice.domain.usecase

import java.time.Instant
import java.time.Clock
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

enum class NoticeSort { POSTED_DATE, DEADLINE }
enum class DeadlineGroup { UPCOMING, EXPIRED, UNKNOWN }

/** Only transform the supplied server scope. Never query/merge pages or write sorted rows. */
class FilterAndSortNoticesUseCase(private val clock: Clock = Clock.systemUTC()) {
    fun deadlineGroup(row: IdentifiedNotice, now: Instant): DeadlineGroup =
        row.notice.dueAt?.let { if (it >= now) DeadlineGroup.UPCOMING else DeadlineGroup.EXPIRED }
            ?: DeadlineGroup.UNKNOWN

    /** Date ties preserve source ordinal; distinctBy retains the first technical identity. */
    operator fun invoke(rows: List<IdentifiedNotice>, sort: NoticeSort = NoticeSort.POSTED_DATE,
        now: Instant = clock.instant()): List<IdentifiedNotice> {
        val unique = rows.distinctBy { it.key }
        val posted = compareByDescending<IdentifiedNotice> { it.notice.postedDate }
        val comparator = when (sort) {
            NoticeSort.POSTED_DATE -> posted
            // Upcoming: nearest first. Expired: most recently expired first. Unknown: posted date.
            // Exact now is still upcoming. Every remaining tie retains source ordinal.
            NoticeSort.DEADLINE -> compareBy<IdentifiedNotice> { deadlineGroup(it, now).ordinal }
                .thenComparator { a, b ->
                    when (deadlineGroup(a, now)) {
                        DeadlineGroup.UPCOMING -> requireNotNull(a.notice.dueAt).compareTo(requireNotNull(b.notice.dueAt))
                        DeadlineGroup.EXPIRED -> requireNotNull(b.notice.dueAt).compareTo(requireNotNull(a.notice.dueAt))
                        DeadlineGroup.UNKNOWN -> 0
                    }
                }.then(posted)
        }
        return unique.sortedWith(comparator)
    }
}
