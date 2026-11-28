package kr.ac.ssu.learningschedule.core.database

import androidx.room.*

/** A query membership, not a new business domain. Course success clocks survive partial failure. */
@Entity(tableName = "learning_courses", primaryKeys = ["scopeKey", "courseId"],
    foreignKeys = [ForeignKey(entity = SyncMetadataEntity::class, parentColumns = ["scopeKey"],
        childColumns = ["scopeKey"], onDelete = ForeignKey.CASCADE)])
data class LearningCourseEntity(val scopeKey: String, val courseId: Int,
    val succeededAt: Long?, val attemptedAt: Long, val complete: Boolean,
    val courseName: String? = null, val professor: String? = null)

/** Source identity never comes from a title, URL, ordinal or random UUID. */
@Entity(tableName = "learning_items", primaryKeys = ["scopeKey", "id"],
    indices = [Index(value = ["scopeKey", "courseId"]), Index("subjectId")], foreignKeys = [
        ForeignKey(entity = LearningCourseEntity::class, parentColumns = ["scopeKey", "courseId"],
            childColumns = ["scopeKey", "courseId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SubjectEntity::class, parentColumns = ["id"],
            childColumns = ["subjectId"], onDelete = ForeignKey.RESTRICT)])
data class LearningItemEntity(val scopeKey: String, val id: String, val courseId: Int,
    val sourceKey: String, val subjectId: String, val title: String, val itemType: String,
    val url: String?, val dueDate: String?, val dueAt: String?, val submissionDeadline: String?,
    val lateAt: String?, val lockAt: String?, val unlockAt: String? = null, val description: String? = null,
    val pointsPossible: Double? = null, val submissionMethod: String? = null)

data class StoredLearning(
    @Embedded val metadata: SyncMetadataEntity,
    @Relation(parentColumn = "scopeKey", entityColumn = "scopeKey") val courses: List<LearningCourseEntity>,
    @Relation(parentColumn = "scopeKey", entityColumn = "scopeKey") val items: List<LearningItemEntity>
)
