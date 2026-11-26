package kr.ac.ssu.learningschedule.app.navigation

import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassCourseOption
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState

/** Names are labels for a manual choice, never evidence for an automatic timetable match. */
internal fun classCourseOptions(
    timetable: TimetableUiState,
    token: String?,
    learning: LearningListUiState
): List<ClassCourseOption> {
    if (token == null || timetable.detailToken != token || timetable.detail == null ||
        !learning.canQuery || learning.expired) return emptyList()
    val expected = timetable.selection
    val actual = learning.selection
    if (expected.session == null || expected.session != actual.session ||
        expected.selected?.isSelectable != true || expected.isSaving || actual.isSaving ||
        expected.selected.lmsTermId != actual.selected?.lmsTermId ||
        expected.selectionGeneration != actual.selectionGeneration) return emptyList()
    return learning.courses.filter { it.id > 0 }.distinctBy { it.id }
        .map { ClassCourseOption(it.id, it.name) }
}
