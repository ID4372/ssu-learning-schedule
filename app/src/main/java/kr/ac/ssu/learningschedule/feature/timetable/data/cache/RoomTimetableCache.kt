package kr.ac.ssu.learningschedule.feature.timetable.data.cache

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.util.IdentityHashMap
import java.util.UUID
import kotlinx.coroutines.flow.map
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.sync.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*

class RoomTimetableCache(private val database: AppDatabase,
    private val coordinator: SubjectStorageCoordinator) : TimetableCache {
    override fun observe(scope: CacheScope) = database.timetableDao().observe(scope.key).map { restore(it) }
    override suspend fun read(scope: CacheScope) = restore(database.timetableDao().read(scope.key))

    override suspend fun replace(scope: CacheScope, snapshot: TimetableSnapshot,
        attemptedAt: Instant, succeededAt: Instant) {
        require(scope.source == "timetable" && scope.academicYear == snapshot.semester.academicYear &&
            scope.term == snapshot.semester.term)
        val snapshotId = UUID.randomUUID().toString()
        val subjects = IdentityHashMap<Subject, SubjectEntity>()
        val observations = mutableListOf<TimetableObservationEntity>()
        val sessions = mutableListOf<ClassSessionEntity>()
        snapshot.observations.forEachIndexed { ordinal, row ->
            val subject = row.subject?.let { original ->
                subjects.getOrPut(original) { SubjectEntity(UUID.randomUUID().toString(), scope.key, original.nameAndSection) }
            }
            val id = UUID.randomUUID().toString()
            observations += TimetableObservationEntity(id, scope.key, snapshotId, ordinal, subject?.id,
                row.name, row.day?.value, row.period, row.periodTime, row.sourceTime, row.classroom,
                row.courseMatch?.status?.name, row.courseMatch?.reasons?.joinToString(",") { it.name },
                row.courseMatch?.candidateCount ?: 0, row.sourceFields?.day, row.sourceFields?.name,
                row.sourceFields?.professor, row.sourceFields?.classroom)
            row.session?.let { session ->
                require(subject != null && session.subject === row.subject)
                sessions += ClassSessionEntity(id, scope.key, subject.id, session.dayOfWeek.value,
                    session.classroom, session.startTime.toString(), session.endTime.toString())
            }
        }
        val result = if (observations.isEmpty()) SyncAttemptResult.EMPTY else SyncAttemptResult.SUCCESS
        val metadata = SyncMetadataEntity(scope.key, scope.owner, scope.lmsTermId, scope.academicYear,
            scope.term, scope.source, snapshotId, succeededAt.toEpochMilli(), attemptedAt.toEpochMilli(), result.name, null)
        coordinator.replaceTimetable(StoredTimetable(metadata, observations, subjects.values.toList(), sessions))
    }

    override suspend fun failure(scope: CacheScope, attemptedAt: Instant, failure: TimetableFailure) =
        coordinator.recordFailure(scope, attemptedAt.toEpochMilli(), TimetableFailureCodec.encode(failure))

    private fun restore(stored: StoredTimetable?): CachedTimetable? {
        if (stored == null) return null
        val metadata = stored.metadata
        // A selection key is meaningful only when every restored relation belongs to the
        // same committed scope/snapshot. Corruption is a storage failure, never a retarget.
        require(stored.observations.all { it.scopeKey == metadata.scopeKey && it.snapshotId == metadata.snapshotId })
        require(stored.sessions.all { it.scopeKey == metadata.scopeKey })
        require(stored.subjects.all { it.scopeKey == metadata.scopeKey })
        // A cached match is historical, not fresh identity evidence. Never resurrect a URL.
        val subjects = stored.subjects.associate { it.id to Subject(it.name) }
        val sessions = stored.sessions.associateBy { it.observationId }
        val observations = stored.observations.sortedBy { it.ordinal }.map { row ->
            val subject = row.subjectId?.let { subjects.getValue(it) }
            val session = sessions[row.id]?.let { saved ->
                ClassSession(requireNotNull(subject), DayOfWeek.of(saved.day), saved.classroom,
                    LocalTime.parse(saved.startTime), LocalTime.parse(saved.endTime))
            }
            val match = row.matchStatus?.let { status -> CourseMatchResult(CourseMatchStatus.valueOf(status),
                row.matchReasons.orEmpty().split(",").filter { it.isNotEmpty() }
                    .map { CourseMatchReason.valueOf(it) }.toSet(), row.candidateCount) }
            TimetableObservation(subject, row.name, row.day?.let(DayOfWeek::of), row.period,
                row.periodTime, row.sourceTime, row.classroom, session, match,
                TimetableSourceFields(row.sourceDay, row.sourceName, row.sourceProfessor, row.sourceClassroom))
        }
        // Include only timetable-owned subjects; retained learning-only rows are not timetable output.
        val activeSubjects = observations.mapNotNull { it.subject }.distinct()
        val snapshot = metadata.snapshotId?.let {
            TimetableSnapshot(Semester(metadata.academicYear, metadata.term, activeSubjects), observations,
                TimetableStorageIdentity(it, stored.observations.sortedBy { row -> row.ordinal }.map { row -> row.id }))
        }
        return CachedTimetable(snapshot, metadata.succeededAt?.let(Instant::ofEpochMilli),
            Instant.ofEpochMilli(metadata.attemptedAt), SyncAttemptResult.valueOf(metadata.result),
            metadata.failureCode?.let(TimetableFailureCodec::decode))
    }
}
