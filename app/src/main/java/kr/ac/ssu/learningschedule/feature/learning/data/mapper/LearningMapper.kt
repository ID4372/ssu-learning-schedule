package kr.ac.ssu.learningschedule.feature.learning.data.mapper

import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningCourse
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates

class LearningMapping(
    val entries: List<LearningEntry>, val permissionFailedCourses: Int,
    val rejectedItems: Int, val duplicateItems: Int
)

object LearningMapper {
    fun map(courses: List<RemoteLearningCourse>): LearningMapping {
        val entries = mutableListOf<LearningEntry>()
        var rejected = 0
        var duplicates = 0
        // Do not merge same-number IDs from different namespaces or courses.
        val seen = mutableMapOf<Pair<Int, String>, kr.ac.ssu.learningschedule.feature.learning.data.remote.RemoteLearningItem>()
        val subjects = mutableMapOf<Int, Subject>()
        for (course in courses) {
            if (course.id <= 0 || course.name.isBlank()) {
                rejected += maxOf(1, course.items.size)
                continue
            }
            if (subjects[course.id]?.nameAndSection?.let { it != course.name } == true) {
                rejected += maxOf(1, course.items.size)
                continue
            }
            val subject = subjects.getOrPut(course.id) { Subject(course.name) }
            for (item in course.items) {
                val type = when (item.type) {
                    "assignment" -> LearningItemType.ASSIGNMENT
                    "commons" -> LearningItemType.VIDEO_LECTURE
                    "quiz" -> continue // Outside the confirmed two learning types.
                    else -> { rejected++; continue }
                }
                if (item.title.isBlank()) { rejected++; continue }
                val key = when (type) {
                    LearningItemType.ASSIGNMENT ->
                        item.assignmentId?.takeIf { it > 0 }?.let { "assignment:$it" }
                    LearningItemType.VIDEO_LECTURE ->
                        item.moduleItemId?.takeIf { it > 0 }?.let { "module-item:$it" }
                            ?: item.componentId?.takeIf { it > 0 }?.let { "component:$it" }
                }
                if (key != null) {
                    val previous = seen.putIfAbsent(course.id to key, item)
                    if (previous != null) {
                        // A duplicate key with conflicting payload is incomplete, not silently last-wins.
                        if (previous.type != item.type || previous.title != item.title ||
                            previous.url != item.url ||
                            previous.description != item.description ||
                            previous.pointsPossible != item.pointsPossible ||
                            previous.submissionMethod != item.submissionMethod ||
                            previous.deadlines.dueDate != item.deadlines.dueDate ||
                            previous.deadlines.dueAt != item.deadlines.dueAt ||
                            previous.deadlines.submissionDeadline != item.deadlines.submissionDeadline ||
                            previous.deadlines.lateAt != item.deadlines.lateAt ||
                            previous.deadlines.lockAt != item.deadlines.lockAt ||
                            previous.deadlines.unlockAt != item.deadlines.unlockAt) rejected++
                        duplicates++
                        continue
                    }
                } else rejected++ // Keep visible but do not invent a persistent identifier.
                val deadlines = LearningDeadlineCandidates(item.deadlines.dueDate, item.deadlines.dueAt,
                    item.deadlines.submissionDeadline, item.deadlines.lateAt, item.deadlines.lockAt,
                    item.deadlines.unlockAt)
                entries += LearningEntry(course.id, key,
                    LearningItem(subject, item.title, type, dueAt = LearningDeadlineResolver.resolve(deadlines),
                        lmsItemUrl = item.url?.takeIf { it.isNotBlank() }),
                    deadlines,
                    description = item.description?.takeIf { it.isNotBlank() },
                    pointsPossible = item.pointsPossible, submissionMethod = item.submissionMethod)
            }
        }
        return LearningMapping(entries, courses.count { it.permissionFailed }, rejected, duplicates)
    }
}
