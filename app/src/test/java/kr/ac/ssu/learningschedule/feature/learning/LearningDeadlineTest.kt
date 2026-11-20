package kr.ac.ssu.learningschedule.feature.learning

import java.time.Duration
import java.time.Instant
import java.util.TimeZone
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.*
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.formatLearningDeadlineKst
import org.junit.Assert.*
import org.junit.Test

class LearningDeadlineTest {
    private val now = Instant.parse("2026-11-21T15:00:00Z")
    private fun resolve(due: String?, alias: String? = null) =
        LearningDeadlineResolver.resolve(LearningDeadlineCandidates(dueAt = due, dueDate = alias))
    private fun row(course: Int = 10, key: String? = "assignment:1", due: Instant? = now,
        type: LearningItemType = LearningItemType.ASSIGNMENT, title: String = "Synthetic") =
        LearningEntry(course, key, LearningItem(Subject("Synthetic"), title, type, due))

    @Test fun utcAndOffsetsRepresentSameInstant() {
        for (value in listOf("2026-11-21T15:00:00Z", "2026-11-22T00:00:00+09:00",
            "2026-11-21T09:00:00-06:00")) assertEquals(now, resolve(value))
        assertEquals(now.plusNanos(123000000), resolve("2026-11-21T15:00:00.123Z"))
        assertEquals(now, resolve("2026-11-21T15:00:00Z", "2026-11-22T00:00:00+09:00"))
    }

    @Test fun missingLocalDateOnlyAndInvalidTimesRemainUnresolved() {
        for (value in listOf(null, "", " ", "2026-11-22", "2026-11-22T00:00:00",
            "2026-02-30T00:00:00Z", "invalid", "2026-11-21T15:00:00Z garbage")) {
            assertNull(resolve(value))
            assertNull(resolve(null, value))
        }
    }

    @Test fun aliasFallbackDoesNotRepairInvalidOrConflictingPrimary() {
        assertEquals(now, resolve(null, now.toString()))
        assertEquals(now, resolve("", now.toString()))
        assertNull(resolve("invalid", now.toString()))
        assertNull(resolve(now.toString(), "invalid"))
        assertNull(resolve(now.toString(), now.plusSeconds(1).toString()))
    }

    @Test fun endBoundsNeverBecomeNormalDeadline() {
        assertNull(LearningDeadlineResolver.resolve(LearningDeadlineCandidates(
            submissionDeadline = now.toString(), lateAt = now.toString(), lockAt = now.toString())))
    }

    @Test fun assignmentAndVideoUseTheirNormalDueNotLateOrLock() {
        val items = listOf("assignment", "commons").mapIndexed { i, type ->
            val due = now.plusSeconds(i * 3600L).toString()
            RemoteLearningItem(type, 1, 1, 1, "Synthetic", null,
                LearningDeadlines(due, due, now.plusSeconds(86400).toString(),
                    now.plusSeconds(86400).toString(), now.plusSeconds(172800).toString()))
        }
        val rows = LearningMapper.map(listOf(RemoteLearningCourse(10, 11, "Synthetic", false, items))).entries
        assertEquals(now, rows[0].item.dueAt)
        assertEquals(now.plusSeconds(3600), rows[1].item.dueAt)
        assertSame(rows[0].item.subject, rows[1].item.subject)
        assertEquals("assignment:1", rows[0].sourceKey)
        assertEquals("module-item:1", rows[1].sourceKey)
    }

    @Test fun boundariesUseInjectedNowAndExactDeadlineRemainsUpcoming() {
        assertEquals(LearningDeadlineStatus.UPCOMING, learningDeadlineStatus(now, now.minusNanos(1)))
        assertEquals(LearningDeadlineStatus.UPCOMING, learningDeadlineStatus(now, now))
        assertEquals(LearningDeadlineStatus.EXPIRED, learningDeadlineStatus(now, now.plusNanos(1)))
        assertEquals(LearningDeadlineStatus.UNKNOWN, learningDeadlineStatus(null, now))
    }

    @Test fun imminenceRequiresExplicitWindowAndIncludesUpperBoundary() {
        val window = Duration.ofHours(24) // Test input, not an app product default.
        assertEquals(LearningDeadlineStatus.IMMINENT, learningDeadlineStatus(now, now, window))
        assertEquals(LearningDeadlineStatus.IMMINENT, learningDeadlineStatus(now.plus(window), now, window))
        assertEquals(LearningDeadlineStatus.UPCOMING,
            learningDeadlineStatus(now.plus(window).plusNanos(1), now, window))
        assertEquals(LearningDeadlineStatus.UPCOMING, learningDeadlineStatus(now.plusSeconds(1), now))
        assertEquals(LearningDeadlineStatus.EXPIRED, learningDeadlineStatus(now.minusNanos(1), now, window))
    }

    @Test fun invalidWindowsAreRejected() {
        for (window in listOf(Duration.ZERO, Duration.ofSeconds(-1))) {
            assertThrows(IllegalArgumentException::class.java) { learningDeadlineStatus(now, now, window) }
        }
    }

    @Test fun sortsUpcomingThenRecentExpiredThenUnknownWithDeterministicIdentityTies() {
        val rows = listOf(row(key = "assignment:3", due = null),
            row(key = "assignment:2"), row(course = 20), row(),
            row(key = "assignment:4", due = now.plusSeconds(100)),
            row(key = "assignment:5", due = now.minusSeconds(100)),
            row(key = "assignment:6", due = now.minusSeconds(1)))
        val sorter = FilterAndSortLearningItemsUseCase()
        val expected = listOf(rows[3], rows[1], rows[2], rows[4], rows[6], rows[5], rows[0])
        assertEquals(expected, sorter(rows, now))
        assertEquals(expected, sorter(rows.reversed(), now))
    }

    @Test fun intersectsCourseAndTypeWithoutMutatingEntriesOrSubjects() {
        val a = row(type = LearningItemType.VIDEO_LECTURE)
        val rows = listOf(row(), a, row(course = 20, type = LearningItemType.VIDEO_LECTURE))
        val sorted = FilterAndSortLearningItemsUseCase()(rows, now, 10, LearningItemType.VIDEO_LECTURE)
        assertEquals(listOf(a), sorted)
        assertSame(a.item.subject, sorted.single().item.subject)
        assertEquals(3, rows.size)
        assertTrue(FilterAndSortLearningItemsUseCase()(rows, now, 99).isEmpty())
    }

    @Test fun unidentifiedEqualItemsRetainInputOrder() {
        val a = row(key = null, due = null)
        val b = row(key = null, due = null)
        assertEquals(listOf(a, b), FilterAndSortLearningItemsUseCase()(listOf(a, b), now))
    }

    @Test fun kstFormattingCrossesDateBoundaryIndependentOfDeviceZone() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
            assertEquals("2026-11-22 00:00:00 KST", formatLearningDeadlineKst(now))
        } finally { TimeZone.setDefault(original) }
    }
}
