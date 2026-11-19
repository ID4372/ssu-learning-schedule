package kr.ac.ssu.learningschedule.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TimetableDao {
    @Transaction
    @Query("SELECT * FROM sync_metadata WHERE scopeKey = :scopeKey")
    fun observe(scopeKey: String): Flow<StoredTimetable?>

    @Transaction
    @Query("SELECT * FROM sync_metadata WHERE scopeKey = :scopeKey")
    suspend fun read(scopeKey: String): StoredTimetable?

    @Insert suspend fun insertSubjects(subjects: List<SubjectEntity>)
    @Insert suspend fun insertObservations(rows: List<TimetableObservationEntity>)
    @Insert suspend fun insertSessions(rows: List<ClassSessionEntity>)
    @Insert suspend fun insertReferences(rows: List<SubjectReferenceEntity>)
    @Query("SELECT * FROM subjects WHERE id = :id") suspend fun subject(id: String): SubjectEntity?
    @Query("DELETE FROM timetable_observations WHERE scopeKey = :scopeKey")
    suspend fun deleteObservations(scopeKey: String)
    @Query("DELETE FROM subject_references WHERE source = 'timetable' AND referenceKey = :scopeKey")
    suspend fun deleteTimetableReferences(scopeKey: String)
    @Query("DELETE FROM subjects WHERE scopeKey = :scopeKey AND NOT EXISTS (SELECT 1 FROM subject_references r WHERE r.subjectId = subjects.id) AND NOT EXISTS (SELECT 1 FROM timetable_observations o WHERE o.subjectId = subjects.id) AND NOT EXISTS (SELECT 1 FROM class_sessions c WHERE c.subjectId = subjects.id)")
    suspend fun pruneUnreferenced(scopeKey: String)
    @Query("DELETE FROM timetable_observations") suspend fun clearObservations()
    @Query("DELETE FROM subject_references") suspend fun clearReferences()
    @Query("DELETE FROM subjects") suspend fun clearSubjects()
}

@Dao
interface SyncMetadataDao {
    @Upsert suspend fun put(metadata: SyncMetadataEntity)
    @Query("SELECT * FROM sync_metadata WHERE scopeKey = :scopeKey")
    suspend fun read(scopeKey: String): SyncMetadataEntity?
    @Query("DELETE FROM sync_metadata") suspend fun clear()
}
