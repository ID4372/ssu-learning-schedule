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
        detail = TimetableEntry(TimetableObservation(null, "과목", null, null, null, null, null, null), null))
    private val learning = LearningListUiState(selection = selection, canQuery = true,
        courses = listOf(LearningCourseOption(1001, "동명 과목"), LearningCourseOption(1002, "동명 과목")))

    @Test fun sameNamedCoursesRemainSeparateManualChoices() {
        assertEquals(listOf(1001, 1002), classCourseOptions(timetable, "opaque", learning).map { it.id })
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
            LearningCourseOption(-1, "잘못된 강좌") + LearningCourseOption(1001, "중복 응답")
        assertEquals(listOf(1001, 1002),
            classCourseOptions(timetable, "opaque", learning.copy(courses = courses)).map { it.id })
    }
}
