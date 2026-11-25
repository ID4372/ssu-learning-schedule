package kr.ac.ssu.learningschedule.verification

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningDeadlineResolver
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.FilterAndSortLearningItemsUseCase
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningDeadlineStatus
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.LearningItemLink
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.ResolveLearningItemLinkUseCase
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.learningDeadlineStatus
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.GetCurrentClassesUseCase
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.GetNextClassesUseCase
import org.junit.Assert.*
import org.junit.Test

/** Synthetic acceptance regressions; these do not certify school data or device behavior. */
class NonDeviceAcceptanceBoundaryTest {
    private val subject = Subject("Synthetic acceptance course")

    private fun session(start: String, end: String, day: DayOfWeek = DayOfWeek.MONDAY) =
        ClassSession(subject, day, "Synthetic room", LocalTime.parse(start), LocalTime.parse(end))

    @Test fun nextOverlapStartsBeforeCurrentEndsAndAllSimultaneousRowsSurvive() {
        val current = session("09:00", "11:00")
        val nextA = session("09:30", "10:00")
        val nextB = session("09:30", "10:30")
        val later = session("10:30", "12:00")
        val rows = listOf(later, nextB, null, current, nextA)
        val before = Instant.parse("2026-11-23T00:29:59.999999999Z")
        val boundary = before.plusNanos(1)

        assertEquals(listOf(current), GetCurrentClassesUseCase()(rows, before))
        assertEquals(listOf(nextB, nextA), GetNextClassesUseCase()(rows, before))
        assertEquals(listOf(nextB, current, nextA), GetCurrentClassesUseCase()(rows, boundary))
        assertEquals(listOf(later), GetNextClassesUseCase()(rows, boundary))
    }

    @Test fun kstNewYearDoesNotReusePreviousDayOrExtendNextIntoTomorrow() {
        val thursday = session("23:00", "23:59:59.999999999", DayOfWeek.THURSDAY)
        val friday = session("00:00", "01:00", DayOfWeek.FRIDAY)
        val rows = listOf(thursday, friday)
        val midnight = Instant.parse("2026-12-31T15:00:00Z")

        assertEquals(listOf(thursday), GetCurrentClassesUseCase()(rows, midnight.minusNanos(2)))
        assertTrue(GetNextClassesUseCase()(rows, midnight.minusNanos(2)).isEmpty())
        assertEquals(listOf(friday), GetCurrentClassesUseCase()(rows, midnight))
        assertTrue(GetNextClassesUseCase()(rows, midnight).isEmpty())
    }

    @Test fun offsetDeadlineMovesFromUpcomingToExpiredWithoutChangingSourceIdentity() {
        val due = requireNotNull(LearningDeadlineResolver.resolve(LearningDeadlineCandidates(
            dueAt = "2027-01-01T00:00:00+09:00", dueDate = "2026-12-31T10:00:00-05:00")))
        val atBoundary = learning("assignment:7", LearningItemType.ASSIGNMENT, due)
        val later = learning("assignment:8", LearningItemType.ASSIGNMENT, due.plusSeconds(1))
        val unknown = learning("assignment:9", LearningItemType.ASSIGNMENT, null)
        val rows = listOf(unknown, atBoundary, later)
        val sorter = FilterAndSortLearningItemsUseCase()

        assertEquals(Instant.parse("2026-12-31T15:00:00Z"), due)
        assertEquals(LearningDeadlineStatus.UPCOMING, learningDeadlineStatus(due, due))
        assertEquals(listOf(atBoundary, later, unknown), sorter(rows, due))
        assertEquals(LearningDeadlineStatus.EXPIRED, learningDeadlineStatus(due, due.plusNanos(1)))
        assertEquals(listOf(later, atBoundary, unknown), sorter(rows, due.plusNanos(1)))
        assertSame(atBoundary, sorter(rows, due.plusNanos(1))[1])
        assertEquals(listOf(unknown, atBoundary, later), rows)
    }

    @Test fun invalidNormalDeadlineNeverUsesLateLockOrSubmissionBounds() {
        val bound = "2027-01-01T00:00:00+09:00"
        for (normal in listOf(null, "2027-01-01T00:00:00", "2027-02-30T00:00:00+09:00")) {
            val due = LearningDeadlineResolver.resolve(LearningDeadlineCandidates(
                dueAt = normal, submissionDeadline = bound, lateAt = bound, lockAt = bound))
            assertNull(due)
            assertEquals(LearningDeadlineStatus.UNKNOWN,
                learningDeadlineStatus(due, Instant.parse("2026-12-31T15:00:00Z")))
        }
    }

    @Test fun videoLinkMustMatchBothModuleNamespaceAndCourseAndItemIdentifiers() {
        val url = "https://canvas.ssu.ac.kr/courses/10/modules/items/7"
        val resolver = ResolveLearningItemLinkUseCase()
        val video = learning("module-item:7", LearningItemType.VIDEO_LECTURE, url = url)
        assertEquals(url, (resolver(video) as LearningItemLink.Available).url)
        val wrongIdentities = listOf(
            LearningEntry(20, video.sourceKey, video.item),
            LearningEntry(10, "module-item:8", video.item),
            LearningEntry(10, "component:7", video.item),
            LearningEntry(10, "assignment:7", video.item),
            LearningEntry(10, video.sourceKey, video.item.copy(itemType = LearningItemType.ASSIGNMENT)))
        for (row in wrongIdentities) assertTrue(resolver(row) is LearningItemLink.Unavailable)
    }

    @Test fun videoLinkRejectsEncodedPathsCredentialsAndBrowserNavigationSuffixes() {
        val prefix = "https://canvas.ssu.ac.kr"
        val path = "/courses/10/modules/items/7"
        val resolver = ResolveLearningItemLinkUseCase()
        val urls = listOf(
            "$prefix/courses/10/modules/items/%37", "$prefix/courses/10/modules/../modules/items/7",
            "$prefix$path/", "$prefix$path?redirect=https://example.test", "$prefix$path#synthetic",
            "https://synthetic@canvas.ssu.ac.kr$path", "https://canvas.ssu.ac.kr.example.test$path")
        for (url in urls) {
            assertTrue(resolver(learning("module-item:7", LearningItemType.VIDEO_LECTURE, url = url))
                is LearningItemLink.Unavailable)
        }
    }

    private fun learning(key: String, type: LearningItemType, due: Instant? = null, url: String? = null) =
        LearningEntry(10, key, LearningItem(subject, "Synthetic item", type, due, url))
}
