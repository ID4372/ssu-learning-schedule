package kr.ac.ssu.learningschedule.feature.learning.domain.usecase

import java.time.Duration
import java.time.Instant
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry

enum class LearningDeadlineStatus { UPCOMING, IMMINENT, EXPIRED, UNKNOWN }

/** Module 09: classification only; this does not imply submission or attendance eligibility. */
fun learningDeadlineStatus(dueAt: Instant?, now: Instant, imminentWithin: Duration? = null): LearningDeadlineStatus {
    require(imminentWithin == null || (!imminentWithin.isNegative && !imminentWithin.isZero))
    if (dueAt == null) return LearningDeadlineStatus.UNKNOWN
    if (dueAt < now) return LearningDeadlineStatus.EXPIRED
    // App-wide imminence is not a fixed product policy. Callers must supply an approved window.
    if (imminentWithin != null && Duration.between(now, dueAt) <= imminentWithin) {
        return LearningDeadlineStatus.IMMINENT
    }
    return LearningDeadlineStatus.UPCOMING
}

/**
 * Scope is already enforced by the repository. Course and type filters intersect.
 * Future/current deadlines ascend, expired deadlines descend, then unresolved entries.
 * Course ID and namespaced source key break ties independently of network arrival order.
 * Entries without an identity retain input order after equal content keys; no ID is invented.
 */
class FilterAndSortLearningItemsUseCase {
    operator fun invoke(entries: List<LearningEntry>, now: Instant, courseId: Int? = null,
        itemType: LearningItemType? = null): List<LearningEntry> {
        val filtered = entries.filter { entry ->
            (courseId == null || entry.courseId == courseId) &&
                (itemType == null || entry.item.itemType == itemType)
        }
        return filtered.sortedWith { a, b ->
            val groupA = group(a, now)
            val groupB = group(b, now)
            var order = groupA.compareTo(groupB)
            if (order == 0 && groupA == 0) {
                order = requireNotNull(a.item.dueAt).compareTo(requireNotNull(b.item.dueAt))
            } else if (order == 0 && groupA == 1) {
                order = requireNotNull(b.item.dueAt).compareTo(requireNotNull(a.item.dueAt))
            }
            if (order == 0) order = a.courseId.compareTo(b.courseId)
            if (order == 0) order = compareValues(a.sourceKey, b.sourceKey)
            if (order == 0) order = a.item.itemType.compareTo(b.item.itemType)
            if (order == 0) order = a.item.title.compareTo(b.item.title)
            order
        }
    }

    private fun group(entry: LearningEntry, now: Instant): Int {
        val due = entry.item.dueAt ?: return 2
        return if (due >= now) 0 else 1
    }
}
