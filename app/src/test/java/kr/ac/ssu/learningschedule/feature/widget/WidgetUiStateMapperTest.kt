package kr.ac.ssu.learningschedule.feature.widget

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheFailureReason
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetLearningCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetReadFailureKind
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetSizeBuckets
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetUiStateMapperTest {

    private val kst = ZoneId.of("Asia/Seoul")

    @Test
    fun mapsAllWidgetStatesFormatsKstSummaryAndRedactsToString() {
        val scope = WidgetVerifiedScope(
            ownerKey = "hashed-owner",
            lmsTermId = 20262,
            academicYear = 2026,
            term = "2학기",
            selectionGeneration = 1L
        )
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z") // KST 11/21 10:30
        val now = ZonedDateTime.of(2026, 11, 24, 9, 30, 0, 0, kst).toInstant() // 화요일 09:30

        assertEquals(
            WidgetUiState.LoginRequired,
            WidgetUiStateMapper.map(WidgetCacheReadResult.Unauthenticated, now = now)
        )
        assertEquals(
            WidgetUiState.SemesterRequired,
            WidgetUiStateMapper.map(WidgetCacheReadResult.SemesterRequired, now = now)
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.SCOPE_MISMATCH),
            WidgetUiStateMapper.map(WidgetCacheReadResult.ScopeMismatch, now = now)
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.STORAGE_ERROR),
            WidgetUiStateMapper.map(
                WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.STORAGE_READ_FAILED),
                now = now
            )
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.SYNC_FAILED_NO_CACHE),
            WidgetUiStateMapper.map(
                WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE),
                now = now
            )
        )

        val emptyState = WidgetUiStateMapper.map(
            WidgetCacheReadResult.Empty(
                scope = scope,
                isSyncedEmpty = true,
                lastSucceededAt = syncedAt
            ),
            now = now
        ) as WidgetUiState.NoData
        assertTrue(emptyState.isSyncedEmpty)
        assertEquals("마지막 갱신 11/21 10:30", emptyState.footerText)

        val subject = Subject("소프트웨어공학-01")
        val session = ClassSession(subject, DayOfWeek.TUESDAY, "정보관 301", LocalTime.of(9, 0), LocalTime.of(10, 15))
        val timetableSnapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subject)),
            observations = listOf(
                TimetableObservation(subject, subject.nameAndSection, DayOfWeek.TUESDAY, "1", null, null, "정보관 301", session)
            )
        )
        val due1 = ZonedDateTime.of(2026, 11, 25, 23, 59, 0, 0, kst).toInstant()
        val due2 = ZonedDateTime.of(2026, 11, 26, 18, 0, 0, 0, kst).toInstant()
        val learningState = LearningState(
            query = LearningQuery.TODO,
            status = LearningStatus.READY,
            entries = listOf(
                LearningEntry(
                    courseId = 1,
                    sourceKey = "assignment:10",
                    item = LearningItem(subject, "설계 보고서", LearningItemType.ASSIGNMENT, dueAt = due1)
                ),
                LearningEntry(
                    courseId = 1,
                    sourceKey = "video:11",
                    item = LearningItem(subject, "12주차 강의", LearningItemType.VIDEO_LECTURE, dueAt = due2)
                )
            ),
            succeededAt = syncedAt.toEpochMilli()
        )
        val summaryState = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Available(
                WidgetCacheSnapshot(
                    scope = scope,
                    timetable = WidgetTimetableCacheData(
                        status = WidgetTimetableCacheStatus.READY,
                        snapshot = timetableSnapshot,
                        succeededAt = syncedAt
                    ),
                    learning = WidgetLearningCacheData(
                        status = WidgetLearningCacheStatus.READY,
                        state = learningState,
                        succeededAt = syncedAt
                    )
                )
            ),
            sizeTier = WidgetSizeTier.MEDIUM,
            now = now
        ) as WidgetUiState.Summary

        val classSection = summaryState.classSection!!
        assertEquals(1, classSection.currentClasses.size)
        assertEquals("소프트웨어공학-01", classSection.currentClasses.first().subjectName)
        assertEquals("09:00~10:15", classSection.currentClasses.first().timeRangeText)
        assertEquals("정보관 301", classSection.currentClasses.first().classroom)

        val learningSection = summaryState.learningSection!!
        assertEquals(1, learningSection.items.size)
        assertEquals("설계 보고서", learningSection.items.first().title)
        assertEquals("과제", learningSection.items.first().typeLabel)
        assertEquals("11/25 23:59", learningSection.items.first().dueAtText)
        assertEquals(1, learningSection.hiddenCount)
        assertEquals("그 외 1건", learningSection.hiddenCountText)

        // 원본 성공 시각을 유지하며 로컬 재계산 시각(now)으로 대체하지 않는다.
        assertEquals("마지막 갱신 11/21 10:30", summaryState.footerText)

        // 로그 문자열(toString)에는 개인 과목명·강의실·과제 제목이 노출되지 않는다.
        val redacted = listOf(
            summaryState.toString(),
            classSection.toString(),
            classSection.currentClasses.first().toString(),
            learningSection.toString(),
            learningSection.items.first().toString()
        ).joinToString(" ")
        assertFalse(redacted.contains("소프트웨어공학"))
        assertFalse(redacted.contains("정보관 301"))
        assertFalse(redacted.contains("설계 보고서"))
    }

    @Test
    fun propagatesDisplaySettingsAndReadErrorsWhileKeepingUnauthenticatedStateIsolated() {
        val scope = WidgetVerifiedScope(
            ownerKey = "hashed-owner",
            lmsTermId = 20262,
            academicYear = 2026,
            term = "2학기",
            selectionGeneration = 1L
        )
        val classesOnlySnapshot = WidgetDisplaySettingsSnapshot(
            settings = WidgetDisplaySettings(showClasses = true, showLearning = false),
            readError = null
        )

        val unauthenticated = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Unauthenticated,
            settingsSnapshot = classesOnlySnapshot
        )
        assertEquals(WidgetUiState.LoginRequired, unauthenticated)
        assertNull(unauthenticated.displaySettingsSummaryText)

        val emptyWithClassesOnly = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Empty(
                scope = scope,
                isSyncedEmpty = true,
                lastSucceededAt = null
            ),
            settingsSnapshot = classesOnlySnapshot
        ) as WidgetUiState.NoData
        assertEquals(classesOnlySnapshot.settings, emptyWithClassesOnly.displaySettings)
        assertEquals("표시 항목: 수업", emptyWithClassesOnly.displaySettingsSummaryText)

        val recoveredSnapshot = WidgetDisplaySettingsSnapshot(
            settings = WidgetDisplaySettings.DEFAULT,
            readError = WidgetSettingsReadError.CORRUPTED_RECOVERED
        )
        val emptyWithRecovery = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Empty(
                scope = scope,
                isSyncedEmpty = false,
                lastSucceededAt = null
            ),
            settingsSnapshot = recoveredSnapshot
        ) as WidgetUiState.NoData
        assertEquals(WidgetSettingsReadError.CORRUPTED_RECOVERED, emptyWithRecovery.settingsReadError)
        assertEquals("표시 항목: 수업 · 학습 (설정 복구)", emptyWithRecovery.displaySettingsSummaryText)
    }

    @Test
    fun classifiesWidgetDpBucketsIntoSmallMediumLargeTiers() {
        assertEquals(WidgetSizeTier.SMALL, WidgetSizeBuckets.classify(110f, 110f))
        assertEquals(WidgetSizeTier.SMALL, WidgetSizeBuckets.classify(180f, 110f))
        assertEquals(WidgetSizeTier.MEDIUM, WidgetSizeBuckets.classify(220f, 170f))
        assertEquals(WidgetSizeTier.LARGE, WidgetSizeBuckets.classify(280f, 260f))
    }

    @Test
    fun widgetFeatureDoesNotReverseDependOnAppPackageOrNetworkAdapters() {
        val widgetDir = resolveWidgetSourceDirectory()
        assertTrue("feature/widget 디렉터리를 찾을 수 없습니다: ${widgetDir.absolutePath}", widgetDir.isDirectory)

        val kotlinFiles = widgetDir.walkTopDown().filter { file -> file.isFile && file.name.endsWith(".kt") }.toList()
        assertTrue(kotlinFiles.isNotEmpty())

        val forbiddenInAllWidget = listOf(
            "import kr.ac.ssu.learningschedule.app.",
            "import kr.ac.ssu.learningschedule.core.integration.",
            "import io.github.chlwhdtn03."
        )
        val forbiddenInDomain = listOf(
            "import android.",
            "import androidx."
        )

        for (file in kotlinFiles) {
            val isDomainFile = file.absolutePath.replace('\\', '/').contains("/feature/widget/domain/")
            for (line in file.readLines()) {
                val trimmed = line.trim()
                if (!trimmed.startsWith("import ")) continue
                for (prefix in forbiddenInAllWidget) {
                    assertFalse("${file.name}에 금지된 의존성이 있습니다: $trimmed", trimmed.startsWith(prefix))
                }
                if (isDomainFile) {
                    for (prefix in forbiddenInDomain) {
                        assertFalse("도메인 파일 ${file.name}에 플랫폼 의존성이 있습니다: $trimmed", trimmed.startsWith(prefix))
                    }
                }
            }
        }
    }

    private fun resolveWidgetSourceDirectory(): File {
        val relative = "src/main/java/kr/ac/ssu/learningschedule/feature/widget"
        val fromModule = File(relative)
        return if (fromModule.isDirectory) fromModule else File("app/$relative")
    }
}
