package kr.ac.ssu.learningschedule.app.navigation

import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.detail.ClassCourseOption
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState

/** Propose only current scoped, same-name courses for the user's open action.
 * This does not write Subject.lmsCourseUrl or assert a verified cross-system identity.
 */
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
    val entry = requireNotNull(timetable.detail)
    val target = courseTitleParts(entry.title)
    val targetCode = trailingLmsCourseCode(entry.title)
    val professor = entry.observation.sourceFields?.professor?.takeIf(String::isNotBlank)
    val catalog = learning.snapshot.courseCatalog.associateBy { it.id }
    return learning.courses.filter { it.id > 0 }.distinctBy { it.id }.filter { course ->
        val source = courseTitleParts(course.name)
        source.first == target.first && (target.second == null || source.second == target.second) &&
            (targetCode == null || trailingLmsCourseCode(course.name) == targetCode) &&
            (professor == null || catalog[course.id]?.professor.isNullOrBlank() ||
                normalizedCourseLabel(professor) == normalizedCourseLabel(catalog[course.id]!!.professor!!))
    }.map { ClassCourseOption(it.id, it.name) }
}

internal fun normalizedCourseLabel(value: String): String =
    java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
        .lowercase(java.util.Locale.ROOT).filterNot { it.isWhitespace() || it == '\u200B' }

// Lecture.name's documented LMS format is "과목명 (2150652502)". This is a
// course label code, never the Canvas numeric ID used to construct the URL.
private val lmsCodeSuffix = Regex("(?:\\(([0-9]{10})\\)|\\[([0-9]{10})\\])$")
internal fun trailingLmsCourseCode(value: String): String? =
    lmsCodeSuffix.find(normalizedCourseLabel(value))?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }

/** Strip only the documented code suffix and explicit sections; preserve real title numbers. */
internal fun courseTitleParts(value: String): Pair<String, String?> {
    val normalized = normalizedCourseLabel(value).replace(lmsCodeSuffix, "")
    val suffix = Regex("(?:\\(|\\[)?([0-9]{1,3})분반(?:\\)|\\])?$").find(normalized)
        ?: return normalized to null
    return normalized.substring(0, suffix.range.first) to suffix.groupValues[1].toInt().toString()
}
