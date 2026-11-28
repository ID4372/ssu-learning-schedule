package kr.ac.ssu.learningschedule.feature.learning.data.cache

import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningDeadlineResolver
import androidx.room.withTransaction
import kotlinx.coroutines.flow.map
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

class RoomLearningCache(private val database: AppDatabase) : LearningCache {
    private val dao = database.learningDao()
    private val coordinator = SubjectStorageCoordinator(database)
    override fun observe(scope: CacheScope) = dao.observe(scope.key).map { read(scope) }

    override suspend fun read(scope: CacheScope): LearningState? = database.withTransaction {
        val stored = dao.read(scope.key) ?: return@withTransaction null
        val subjects = dao.subjects(scope.key).associate { it.id to Subject(it.name) }
        val entries = stored.items.sortedBy { it.id }.map { row ->
            require(row.scopeKey == scope.key)
            val deadlines = LearningDeadlineCandidates(row.dueDate, row.dueAt,
                row.submissionDeadline, row.lateAt, row.lockAt, row.unlockAt)
            val entry = LearningEntry(row.courseId, row.sourceKey,
                LearningItem(subjects.getValue(row.subjectId), row.title, LearningItemType.valueOf(row.itemType),
                    dueAt = LearningDeadlineResolver.resolve(deadlines), lmsItemUrl = row.url),
                deadlines, description = row.description?.takeIf { it.isNotBlank() },
                pointsPossible = row.pointsPossible, submissionMethod = row.submissionMethod)
            require(row.id == LearningIdentity.item(scope, entry))
            require(row.subjectId == LearningIdentity.subject(scope, row.courseId))
            entry
        }
        val metadata = stored.metadata
        LearningState(query = LearningQuery.valueOf(scope.source.removePrefix("learning:")),
            status = when (SyncAttemptResult.valueOf(metadata.result)) {
                SyncAttemptResult.SUCCESS -> LearningStatus.READY
                SyncAttemptResult.EMPTY -> LearningStatus.EMPTY
                SyncAttemptResult.PARTIAL -> LearningStatus.PARTIAL
                SyncAttemptResult.FAILED -> LearningStatus.FAILED
            }, entries = entries,
            failure = metadata.failureCode?.let(LearningFailure::valueOf),
            succeededAt = metadata.succeededAt, attemptedAt = metadata.attemptedAt,
            courseSucceededAt = stored.courses.associate { it.courseId to it.succeededAt },
            courseCatalog = stored.courses.mapNotNull { course -> course.courseName?.takeIf(String::isNotBlank)
                ?.let { LearningCourseSummary(course.courseId, it, course.professor) } })
    }

    override suspend fun save(scope: CacheScope, state: LearningState, completeCourses: Set<Int>,
        courseIds: Set<Int>, attemptedAt: Long, succeededAt: Long) = database.withTransaction {
        require(scope == LearningIdentity.scope(scope.owner, scope.lmsTermId, state.query))
        require(state.status in setOf(LearningStatus.READY, LearningStatus.EMPTY, LearningStatus.PARTIAL, LearningStatus.FAILED))
        require(courseIds.all { it > 0 } && completeCourses.all { it in courseIds })
        require((state.status == LearningStatus.FAILED) == (state.failure != null))
        val old = dao.read(scope.key)
        val full = state.status == LearningStatus.READY || state.status == LearningStatus.EMPTY
        if (full) {
            require(completeCourses == courseIds && state.entries.all { it.sourceKey != null })
            require((state.status == LearningStatus.EMPTY) == state.entries.isEmpty())
        }
        val metadata = SyncMetadataEntity(scope.key, scope.owner, scope.lmsTermId, 0, "", scope.source,
            null, if (full) succeededAt else old?.metadata?.succeededAt, attemptedAt,
            when (state.status) {
                LearningStatus.READY -> SyncAttemptResult.SUCCESS
                LearningStatus.EMPTY -> SyncAttemptResult.EMPTY
                LearningStatus.PARTIAL -> SyncAttemptResult.PARTIAL
                else -> SyncAttemptResult.FAILED
            }.name, state.failure?.name)
        if (state.status == LearningStatus.FAILED) {
            database.syncMetadataDao().put(metadata)
            return@withTransaction
        }
        val subjects = linkedMapOf<String, SubjectEntity>()
        val items = state.entries.filter { it.sourceKey != null }.map { entry ->
            require(entry.courseId in courseIds)
            // Current sources contain no explicit recurring-session identity. Refuse inferred links.
            require(entry.item.classSession == null)
            val subjectId = LearningIdentity.subject(scope, entry.courseId)
            subjects[subjectId] = SubjectEntity(subjectId, LearningIdentity.subjectScope(scope).key,
                entry.item.subject.nameAndSection)
            LearningItemEntity(scope.key, LearningIdentity.item(scope, entry), entry.courseId,
                requireNotNull(entry.sourceKey), subjectId, entry.item.title, entry.item.itemType.name,
                entry.item.lmsItemUrl, entry.deadlines.dueDate, entry.deadlines.dueAt,
                entry.deadlines.submissionDeadline, entry.deadlines.lateAt, entry.deadlines.lockAt,
                entry.deadlines.unlockAt, entry.description, entry.pointsPossible, entry.submissionMethod)
        }
        require(items.map { it.id }.distinct().size == items.size)
        val courses = courseIds.map { id ->
            val prior = old?.courses?.find { it.courseId == id }
            LearningCourseEntity(scope.key, id, if (id in completeCourses) succeededAt else prior?.succeededAt,
                attemptedAt, id in completeCourses,
                state.courseCatalog.singleOrNull { it.id == id }?.name ?: prior?.courseName,
                state.courseCatalog.singleOrNull { it.id == id }?.professor ?: prior?.professor)
        }
        coordinator.replaceLearning(metadata, courses, items, subjects.values.toList(), completeCourses, full)
    }
}
