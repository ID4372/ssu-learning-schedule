package kr.ac.ssu.learningschedule.feature.learning.data.cache

import kotlinx.coroutines.flow.Flow
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

/** A LMS term is authoritative even before a timetable semester has been bound. */
object LearningIdentity {
    private fun encode(parts: List<String>) = parts.joinToString("") { "${it.length}:$it" }
    fun scope(owner: String, termId: Int, query: LearningQuery) =
        CacheScope(owner, termId, 0, "", "learning:${query.name}")
    fun subjectScope(scope: CacheScope) = scope.copy(source = "learning")
    fun subject(scope: CacheScope, courseId: Int): String {
        require(scope.owner.isNotBlank() && scope.lmsTermId > 0 && courseId > 0)
        return encode(listOf("lms-course", scope.owner, scope.lmsTermId.toString(), courseId.toString()))
    }
    fun item(scope: CacheScope, entry: LearningEntry): String {
        val key = requireNotNull(entry.sourceKey)
        val parts = key.split(":")
        require(parts.size == 2 && parts[1].toIntOrNull()?.let { it > 0 } == true)
        val assignment = entry.item.itemType == kr.ac.ssu.learningschedule.core.domain.model.LearningItemType.ASSIGNMENT
        require(if (assignment) parts[0] == "assignment" else parts[0] in setOf("module-item", "component"))
        return encode(listOf(subject(scope, entry.courseId), key))
    }
}

interface LearningCache {
    fun observe(scope: CacheScope): Flow<LearningState?>
    suspend fun read(scope: CacheScope): LearningState?
    /** Successful complete courses replace; incomplete courses only upsert identifiable items. */
    suspend fun save(scope: CacheScope, state: LearningState, completeCourses: Set<Int>,
        courseIds: Set<Int>, attemptedAt: Long, succeededAt: Long = attemptedAt)
}
