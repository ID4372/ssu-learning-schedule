package kr.ac.ssu.learningschedule.app.navigation

import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*

class ClassCourseLinksTest {
    private val selection = SemesterSelectionState(
        session = AuthSession("synthetic", 1), selected = SemesterOption(11, "학기"), selectionGeneration = 3)
    private val timetable = TimetableUiState(selection = selection, detailToken = "opaque",
        detail = TimetableEntry(TimetableObservation(null, "동명 과목", null, null, null, null, null, null), null))
    private val learning = LearningListUiState(selection = selection, canQuery = true,
        courses = listOf(LearningCourseOption(1001, "동명 과목"), LearningCourseOption(1002, "동명 과목")))

    @Test fun sameNamedCoursesRemainSeparateManualChoices() {
        assertEquals(listOf(1001, 1002), classCourseOptions(timetable, "opaque", learning).map { it.id })
    }
    @Test fun documentedLmsCodeSuffixMatchesPlainTimetableTitleAndRetainsCanvasId() {
        val actual = learning.copy(courses = listOf(
            LearningCourseOption(45446, "동명 과목 (2150652502)"),
            LearningCourseOption(45447, "관계없는 과목 (2150652503)")))
        assertEquals(listOf(45446), classCourseOptions(timetable, "opaque", actual).map { it.id })
        assertEquals("리눅스시스템프로그래밍" to null, courseTitleParts("리눅스시스템프로그래밍 (2150652502)"))
        assertEquals("영어(1)" to null, courseTitleParts("영어(1)"))
    }
    @Test fun explicitDifferentCodesAreNotCollapsedIntoOneCourse() {
        val detail = timetable.detail!!
        val coded = timetable.copy(detail = detail.copy(observation = detail.observation.copy(name = "동명 과목 (2150652502)")))
        val actual = learning.copy(courses = listOf(
            LearningCourseOption(1, "동명 과목 (2150652501)"),
            LearningCourseOption(2, "동명 과목 (2150652502)")))
        assertEquals(listOf(2), classCourseOptions(coded, "opaque", actual).map { it.id })
    }
    @Test fun unrelatedCoursesAreNeverOfferedAndSpacingDoesNotBreakExactMatch() {
        val actual = learning.copy(courses = listOf(LearningCourseOption(7, "다른 과목"),
            LearningCourseOption(8, "동명과목")))
        assertEquals(listOf(8), classCourseOptions(timetable, "opaque", actual).map { it.id })
    }
    @Test fun explicitSectionsAreRespectedWithoutTreatingCourseNumbersAsSections() {
        assertEquals("소프트웨어공학" to "1", courseTitleParts("소프트웨어공학 (01분반)"))
        assertEquals("영어(1)" to null, courseTitleParts("영어(1)"))
        val detail = timetable.detail!!
        val scoped = timetable.copy(detail = detail.copy(observation = detail.observation.copy(name = "동명 과목 (02분반)")))
        val catalog = learning.copy(courses = listOf(LearningCourseOption(1, "동명과목(01분반)"),
            LearningCourseOption(2, "동명과목(02분반)")))
        assertEquals(listOf(2), classCourseOptions(scoped, "opaque", catalog).map { it.id })
    }
    @Test fun conflictingProfessorIsNotOfferedForTheSameCourseName() {
        val detail = timetable.detail!!
        val target = timetable.copy(detail = detail.copy(observation = detail.observation.copy(
            sourceFields = kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSourceFields(
                null, "동명 과목", "합성 A", null))))
        val catalog = learning.copy(snapshot = kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState(
            courseCatalog = listOf(
                kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningCourseSummary(1001, "동명 과목", "합성 A"),
                kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningCourseSummary(1002, "동명 과목", "합성 B"))))
        assertEquals(listOf(1001), classCourseOptions(target, "opaque", catalog).map { it.id })
    }
    @Test fun invalidDetailTokenAndRemovedDetailHaveNoChoices() {
        assertTrue(classCourseOptions(timetable, null, learning).isEmpty())
        assertTrue(classCourseOptions(timetable, "old", learning).isEmpty())
        assertTrue(classCourseOptions(timetable.copy(detail = null), "opaque", learning).isEmpty())
    }
    @Test fun accountTermGenerationAndSaveTransitionsRejectStaleChoices() {
        listOf(
            selection.copy(session = null),
            selection.copy(session = AuthSession("other", 1)),
            selection.copy(session = AuthSession("synthetic", 2)),
            selection.copy(selected = SemesterOption(12, "다른 학기")),
            selection.copy(selectionGeneration = 4),
            selection.copy(isSaving = true)
        ).forEach {
            assertTrue(classCourseOptions(timetable, "opaque", learning.copy(selection = it)).isEmpty())
        }
        assertTrue(classCourseOptions(timetable.copy(selection = selection.copy(isSaving = true)),
            "opaque", learning).isEmpty())
    }
    @Test fun unavailableAndExpiredLearningCannotSupplyCourses() {
        assertTrue(classCourseOptions(timetable, "opaque", learning.copy(canQuery = false)).isEmpty())
        assertTrue(classCourseOptions(timetable, "opaque", learning.copy(expired = true)).isEmpty())
        assertTrue(classCourseOptions(timetable, "opaque", learning.copy(courses = emptyList())).isEmpty())
    }
    @Test fun invalidIdsAndDuplicateRowsAreExcludedWithoutCollapsingNames() {
        val courses = learning.courses + LearningCourseOption(0, "잘못된 강좌") +
            LearningCourseOption(-1, "잘못된 강좌") + LearningCourseOption(1001, "동명 과목")
        assertEquals(listOf(1001, 1002),
            classCourseOptions(timetable, "opaque", learning.copy(courses = courses)).map { it.id })
    }
}
