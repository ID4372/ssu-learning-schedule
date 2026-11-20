package kr.ac.ssu.learningschedule.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningDao {
    @Transaction @Query("SELECT * FROM sync_metadata WHERE scopeKey = :key")
    suspend fun read(key: String): StoredLearning?
    @Transaction @Query("SELECT * FROM sync_metadata WHERE scopeKey = :key")
    fun observe(key: String): Flow<StoredLearning?>
    @Upsert suspend fun putCourses(rows: List<LearningCourseEntity>)
    @Upsert suspend fun putItems(rows: List<LearningItemEntity>)
    @Query("DELETE FROM learning_items WHERE scopeKey = :key AND courseId = :courseId")
    suspend fun deleteItems(key: String, courseId: Int)
    @Query("DELETE FROM learning_courses WHERE scopeKey = :key AND courseId NOT IN (:courseIds)")
    suspend fun deleteMissingCourses(key: String, courseIds: List<Int>)
    @Query("DELETE FROM learning_courses") suspend fun clear()
    @Query("DELETE FROM subject_references WHERE source = 'learning' AND referenceKey = :key")
    suspend fun deleteReferences(key: String)
    @Query("SELECT s.* FROM subjects s INNER JOIN learning_items i ON i.subjectId = s.id WHERE i.scopeKey = :key")
    suspend fun subjects(key: String): List<SubjectEntity>
    @Upsert suspend fun putSubjects(rows: List<SubjectEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun putReferences(rows: List<SubjectReferenceEntity>)
}
