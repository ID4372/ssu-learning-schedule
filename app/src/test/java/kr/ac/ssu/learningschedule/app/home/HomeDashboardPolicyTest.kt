package kr.ac.ssu.learningschedule.app.home

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kr.ac.ssu.learningschedule.app.home.presentation.HOME_KST_ZONE
import kr.ac.ssu.learningschedule.app.home.presentation.formatHomeDeadlineKst
import kr.ac.ssu.learningschedule.app.home.presentation.formatHomeHeaderDateKst
import kr.ac.ssu.learningschedule.app.home.presentation.formatRemainingDeadlineLabel
import kr.ac.ssu.learningschedule.app.home.presentation.homeLearningEntries
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.TIMETABLE_ZONE
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableEntry
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.currentNextClasses
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.nextClassBoundary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeDashboardPolicyTest {

    private val baseNow: Instant = LocalDate.of(2026, 11, 23)
        .atTime(LocalTime.of(14, 0))
        .atZone(HOME_KST_ZONE)
        .toInstant()

    private fun learningEntry(
        id: String,
        dueAt: Instant?,
        type: LearningItemType = LearningItemType.ASSIGNMENT
    ): LearningEntry = LearningEntry(
        courseId = 101,
        sourceKey = "assignment:$id",
        item = LearningItem(
            subject = Subject("합성 과목 $id"),
            title = "합성 과제 $id",
            itemType = type,
            dueAt = dueAt
        )
    )

    private fun timetableEntry(
        id: String,
        start: String?,
        end: String?,
        day: DayOfWeek = DayOfWeek.MONDAY
    ): TimetableEntry {
        val subject = Subject("합성 수업 $id")
        val session = if (start != null && end != null) {
            ClassSession(subject, day, "강의실 $id", LocalTime.parse(start), LocalTime.parse(end))
        } else {
            null
        }
        return TimetableEntry(
            observation = TimetableObservation(
                subject = subject,
                name = subject.nameAndSection,
                day = day,
                period = null,
                periodTime = null,
                sourceTime = null,
                classroom = session?.classroom,
                session = session
            ),
            key = TimetableClassKey(AuthSession("synthetic", 1), 11, 1, 2026, "2학기", "snap", id)
        )
    }

    @Test
    fun homeLearningEntriesCapsAtThreeAndExcludesPastAndNoDeadline() {
        val rows = listOf(
            learningEntry("past", baseNow.minusSeconds(1)),
            learningEntry("nodue", null),
            learningEntry("exact", baseNow),
            learningEntry("h8", baseNow.plus(Duration.ofHours(8))),
            learningEntry("h48", baseNow.plus(Duration.ofHours(48))),
            learningEntry("h120", baseNow.plus(Duration.ofHours(120)))
        )
        val state = LearningListUiState(
            snapshot = LearningState(status = LearningStatus.READY, entries = rows),
            now = baseNow
        )

        val result = homeLearningEntries(state, baseNow)

        assertEquals(listOf("assignment:exact", "assignment:h8", "assignment:h48"), result.map { it.sourceKey })
    }

    @Test
    fun deadlineHealthBarEvaluatesDefault24h72h168hAndCustomPolicy() {
        val defaultPolicy = DeadlineHealthBarPolicy.DEFAULT
        val urgent = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(8)), baseNow, defaultPolicy)
        val boundaryUrgent = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(24)), baseNow, defaultPolicy)
        val warning = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(48)), baseNow, defaultPolicy)
        val boundaryWarning = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(72)), baseNow, defaultPolicy)
        val safe = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(120)), baseNow, defaultPolicy)
        val cappedSafe = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(240)), baseNow, defaultPolicy)
        val noDeadline = DeadlineHealthBarCalculator.evaluate(null, baseNow, defaultPolicy)
        val pastDue = DeadlineHealthBarCalculator.evaluate(baseNow.minus(Duration.ofHours(1)), baseNow, defaultPolicy)

        assertEquals(DeadlineHealthStatus.URGENT, urgent.status)
        assertEquals(DeadlineHealthStatus.URGENT, boundaryUrgent.status)
        assertEquals(DeadlineHealthStatus.WARNING, warning.status)
        assertEquals(DeadlineHealthStatus.WARNING, boundaryWarning.status)
        assertEquals(DeadlineHealthStatus.SAFE, safe.status)
        assertEquals(DeadlineHealthStatus.SAFE, cappedSafe.status)
        assertEquals(1f, cappedSafe.remainingRatio ?: 0f, 0.0001f)
        assertEquals(DeadlineHealthStatus.NO_DEADLINE, noDeadline.status)
        assertFalse(noDeadline.shouldRenderBar)
        assertEquals(DeadlineHealthStatus.PAST_DUE, pastDue.status)

        val customPolicy = DeadlineHealthBarPolicy(
            urgentThresholdHours = 12,
            warningThresholdHours = 48,
            maxDurationHours = 120
        )
        val twentyHours = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(20)), baseNow, customPolicy)
        val sixtyHours = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(60)), baseNow, customPolicy)
        val maxHours = DeadlineHealthBarCalculator.evaluate(baseNow.plus(Duration.ofHours(120)), baseNow, customPolicy)

        assertEquals(DeadlineHealthStatus.WARNING, twentyHours.status)
        assertEquals(DeadlineHealthStatus.SAFE, sixtyHours.status)
        assertEquals(1f, maxHours.remainingRatio ?: 0f, 0.0001f)
    }

    @Test
    fun remainingDurationAndKstDateFormattersMatchHomeExpectations() {
        assertEquals("마감 지남", formatRemainingDeadlineLabel(Duration.ofMinutes(-5)))
        assertEquals("1분 미만 남음", formatRemainingDeadlineLabel(Duration.ofSeconds(30)))
        assertEquals("45분 남음", formatRemainingDeadlineLabel(Duration.ofMinutes(45)))
        assertEquals("8시간 남음", formatRemainingDeadlineLabel(Duration.ofHours(8)))
        assertEquals("2일 남음", formatRemainingDeadlineLabel(Duration.ofHours(48)))
        assertEquals("5일 남음", formatRemainingDeadlineLabel(Duration.ofHours(120)))

        assertTrue(formatHomeHeaderDateKst(baseNow).contains("11월 23일"))
        assertTrue(formatHomeDeadlineKst(baseNow).endsWith("14:00 KST"))
    }

    @Test
    fun currentNextClassesPreservesStartInclusiveEndExclusiveOverlapAndIncompleteExclusion() {
        val t1330 = LocalDate.of(2026, 11, 23).atTime(LocalTime.of(13, 30)).atZone(TIMETABLE_ZONE).toInstant()
        val t1445 = LocalDate.of(2026, 11, 23).atTime(LocalTime.of(14, 45)).atZone(TIMETABLE_ZONE).toInstant()
        val entries = listOf(
            timetableEntry("A", "13:30", "14:45"),
            timetableEntry("B", "13:30", "14:30"),
            timetableEntry("C", "15:00", "16:15"),
            timetableEntry("D", "15:00", "16:00"),
            timetableEntry("incomplete", null, null)
        )

        val atStart = currentNextClasses(entries, t1330)
        assertEquals(listOf("A", "B"), atStart.current.map { it.key?.observationId })
        assertEquals(listOf("C", "D"), atStart.next.map { it.key?.observationId })

        val atEnd = currentNextClasses(entries, t1445)
        assertTrue(atEnd.current.isEmpty())
        assertEquals(listOf("C", "D"), atEnd.next.map { it.key?.observationId })

        val nextBoundary = nextClassBoundary(entries, t1330)
        val expected1430 = LocalDate.of(2026, 11, 23).atTime(LocalTime.of(14, 30)).atZone(TIMETABLE_ZONE).toInstant()
        assertEquals(expected1430, nextBoundary)
    }
}
