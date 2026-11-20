package kr.ac.ssu.learningschedule.core.database

import androidx.room.withTransaction
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.core.sync.SyncAttemptResult
import kr.ac.ssu.learningschedule.core.sync.SyncFailureCode

/** All subject mutations use this coordinator. Caller holds SemesterRepository's write barrier.
 * No REPLACE/cascading subject deletion: M2 references pin subjects independently of timetable.
 */
class SubjectStorageCoordinator(private val database: AppDatabase) {
    private val timetable = database.timetableDao()
    private val metadata = database.syncMetadataDao()

    suspend fun replaceTimetable(value: StoredTimetable) = database.withTransaction {
        require(value.metadata.source == "timetable")
        val key = value.metadata.scopeKey
        require(value.subjects.all { it.scopeKey == key })
        require(value.observations.all { it.scopeKey == key && it.snapshotId == value.metadata.snapshotId })
        val ids = value.subjects.map { it.id }.toSet()
        require(value.observations.all { it.subjectId == null || it.subjectId in ids })
        val rows = value.observations.associateBy { it.id }
        require(value.sessions.all { it.scopeKey == key && it.subjectId in ids &&
            rows[it.observationId]?.subjectId == it.subjectId })
        timetable.deleteObservations(key) // sessions cascade only from observations
        timetable.deleteTimetableReferences(key)
        timetable.insertSubjects(value.subjects)
        timetable.insertReferences(value.subjects.map { SubjectReferenceEntity(it.id, "timetable", key) })
        timetable.insertObservations(value.observations)
        timetable.insertSessions(value.sessions)
        timetable.pruneUnreferenced(key)
        metadata.put(value.metadata)
    }

    /** M2 must supply an independently verified existing subject key, never a name lookup.
     * Called inside the same write barrier/transaction as learning-item insertion when shared identity is verified.
     */
    suspend fun retainLearningReference(scope: CacheScope, subjectId: String, referenceKey: String) =
        database.withTransaction {
            require(referenceKey.isNotBlank())
            require(timetable.subject(subjectId)?.scopeKey == scope.key)
            timetable.insertReferences(listOf(SubjectReferenceEntity(subjectId, "learning", referenceKey)))
        }

    /** Learning owns independent references; timetable refreshes cannot release these pins.
     * The repository holds the existing semester write barrier around this entire transaction.
     */
    suspend fun replaceLearning(metadataValue: SyncMetadataEntity, courses: List<LearningCourseEntity>,
        items: List<LearningItemEntity>, subjects: List<SubjectEntity>, completeCourses: Set<Int>,
        completeSnapshot: Boolean) = database.withTransaction {
        val learning = database.learningDao()
        val key = metadataValue.scopeKey
        require(metadataValue.source.startsWith("learning:"))
        require(courses.all { it.scopeKey == key && it.courseId > 0 })
        require(items.all { it.scopeKey == key && it.courseId in courses.map { course -> course.courseId } })
        require(items.all { row -> subjects.any { it.id == row.subjectId } })
        metadata.put(metadataValue)
        if (completeSnapshot) learning.deleteMissingCourses(key, courses.map { it.courseId })
        for (courseId in completeCourses) learning.deleteItems(key, courseId)
        learning.putCourses(courses)
        learning.putSubjects(subjects)
        learning.putItems(items)
        learning.deleteReferences(key)
        val retained = learning.subjects(key).distinctBy { it.id }
        learning.putReferences(retained.map { SubjectReferenceEntity(it.id, "learning", key) })
        // Query scopes share LMS subjects, but never a name-inferred timetable subject.
        val subjectScope = CacheScope(metadataValue.owner, metadataValue.lmsTermId, 0, "", "learning")
        timetable.pruneUnreferenced(subjectScope.key)
    }

    suspend fun recordFailure(scope: CacheScope, attemptedAt: Long, code: SyncFailureCode) = database.withTransaction {
        val old = metadata.read(scope.key)
        metadata.put(SyncMetadataEntity(scope.key, scope.owner, scope.lmsTermId, scope.academicYear,
            scope.term, scope.source, old?.snapshotId, old?.succeededAt, attemptedAt,
            SyncAttemptResult.FAILED.name, code.name))
    }

    /** Only invoked after immediate auth invalidation, while holding the existing write barrier. */
    suspend fun clearPersonalData() = database.withTransaction {
        database.learningDao().clear()
        timetable.clearObservations()
        timetable.clearReferences()
        timetable.clearSubjects()
        metadata.clear()
    }
}
