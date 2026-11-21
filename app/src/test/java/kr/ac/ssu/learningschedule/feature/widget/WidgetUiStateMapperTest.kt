package kr.ac.ssu.learningschedule.feature.widget

import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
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
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheData
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetTimetableCacheStatus
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetReadFailureKind
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiState
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetUiStateMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetUiStateMapperTest {

    @Test
    fun mapsAllFiveBasicWidgetStatesAndFormatsKstTimestamp() {
        val scope = WidgetVerifiedScope(
            ownerKey = "hashed-owner",
            lmsTermId = 20262,
            academicYear = 2026,
            term = "2학기",
            selectionGeneration = 1L
        )
        val syncedAt = Instant.parse("2026-11-21T01:30:00Z") // KST 11/21 10:30

        assertEquals(
            WidgetUiState.LoginRequired,
            WidgetUiStateMapper.map(WidgetCacheReadResult.Unauthenticated)
        )
        assertEquals(
            WidgetUiState.SemesterRequired,
            WidgetUiStateMapper.map(WidgetCacheReadResult.SemesterRequired)
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.SCOPE_MISMATCH),
            WidgetUiStateMapper.map(WidgetCacheReadResult.ScopeMismatch)
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.STORAGE_ERROR),
            WidgetUiStateMapper.map(
                WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.STORAGE_READ_FAILED)
            )
        )
        assertEquals(
            WidgetUiState.ReadFailed(WidgetReadFailureKind.SYNC_FAILED_NO_CACHE),
            WidgetUiStateMapper.map(
                WidgetCacheReadResult.ReadFailure(WidgetCacheFailureReason.SYNC_FAILED_NO_CACHE)
            )
        )

        val emptyState = WidgetUiStateMapper.map(
            WidgetCacheReadResult.Empty(
                scope = scope,
                isSyncedEmpty = true,
                lastSucceededAt = syncedAt
            )
        ) as WidgetUiState.NoData
        assertTrue(emptyState.isSyncedEmpty)
        assertEquals("마지막 갱신 11/21 10:30", emptyState.footerText)

        val subject = Subject("비밀과목명-01")
        val session = ClassSession(subject, DayOfWeek.TUESDAY, "비밀강의실 301", LocalTime.of(9, 0), LocalTime.of(10, 15))
        val timetableSnapshot = TimetableSnapshot(
            semester = Semester(2026, "2학기", listOf(subject)),
            observations = listOf(
                TimetableObservation(subject, subject.nameAndSection, DayOfWeek.TUESDAY, "1", null, null, "비밀강의실 301", session)
            )
        )
        val learningState = LearningState(
            query = LearningQuery.TODO,
            status = LearningStatus.READY,
            entries = listOf(
                LearningEntry(
                    courseId = 1,
                    sourceKey = "assignment:10",
                    item = LearningItem(subject, "비밀과제제목", LearningItemType.ASSIGNMENT)
                )
            ),
            succeededAt = syncedAt.toEpochMilli()
        )
        val availableState = WidgetUiStateMapper.map(
            WidgetCacheReadResult.Available(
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
            )
        ) as WidgetUiState.CacheAvailable

        assertEquals(1, availableState.timetableSessionCount)
        assertEquals(1, availableState.learningItemCount)
        assertEquals("마지막 갱신 11/21 10:30", availableState.footerText)

        // M4.1 기본 화면은 개인 과목명·강의실·과제 제목을 노출하지 않는다.
        val renderedText = "${availableState.statusHeadline} ${availableState.guidanceText} ${availableState.footerText}"
        assertFalse(renderedText.contains("비밀과목명"))
        assertFalse(renderedText.contains("비밀강의실"))
        assertFalse(renderedText.contains("비밀과제제목"))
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

        // 미인증 상태는 설정값과 무관하게 LoginRequired만 반환한다.
        val unauthenticated = WidgetUiStateMapper.map(
            result = WidgetCacheReadResult.Unauthenticated,
            settingsSnapshot = classesOnlySnapshot
        )
        assertEquals(WidgetUiState.LoginRequired, unauthenticated)
        assertEquals(null, unauthenticated.displaySettingsSummaryText)

        // 정상 빈 상태 및 캐시 준비 상태에는 비민감 표시 설정과 읽기 오류가 전달된다.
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
