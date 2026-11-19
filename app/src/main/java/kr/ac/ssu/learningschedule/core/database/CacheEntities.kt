package kr.ac.ssu.learningschedule.core.database

import androidx.room.*

@Entity(tableName = "sync_metadata")
data class SyncMetadataEntity(
    @PrimaryKey val scopeKey: String,
    val owner: String,
    val lmsTermId: Int,
    val academicYear: Int,
    val term: String,
    val source: String,
    val snapshotId: String?,
    val succeededAt: Long?,
    val attemptedAt: Long,
    val result: String,
    val failureCode: String?
)

/** Random internal key; never an inferred school offering ID. */
@Entity(tableName = "subjects", indices = [Index("scopeKey")])
data class SubjectEntity(@PrimaryKey val id: String, val scopeKey: String, val name: String)

/** Ownership/reference contract for M2. No LearningItem or synthetic learning source exists here. */
@Entity(tableName = "subject_references", primaryKeys = ["subjectId", "source", "referenceKey"],
    foreignKeys = [ForeignKey(entity = SubjectEntity::class, parentColumns = ["id"],
        childColumns = ["subjectId"], onDelete = ForeignKey.RESTRICT)])
data class SubjectReferenceEntity(val subjectId: String, val source: String, val referenceKey: String)

@Entity(tableName = "timetable_observations", indices = [Index("scopeKey"), Index("subjectId")],
    foreignKeys = [ForeignKey(entity = SubjectEntity::class, parentColumns = ["id"],
        childColumns = ["subjectId"], onDelete = ForeignKey.RESTRICT)])
data class TimetableObservationEntity(
    @PrimaryKey val id: String, val scopeKey: String, val snapshotId: String, val ordinal: Int,
    val subjectId: String?, val name: String?, val day: Int?, val period: String?,
    val periodTime: String?, val sourceTime: String?, val classroom: String?,
    val matchStatus: String?, val matchReasons: String?, val candidateCount: Int,
    val sourceDay: String?, val sourceName: String?, val sourceProfessor: String?, val sourceClassroom: String?
)

@Entity(tableName = "class_sessions", indices = [Index("subjectId"), Index("scopeKey")],
    foreignKeys = [ForeignKey(entity = TimetableObservationEntity::class, parentColumns = ["id"],
        childColumns = ["observationId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SubjectEntity::class, parentColumns = ["id"], childColumns = ["subjectId"],
            onDelete = ForeignKey.RESTRICT)])
data class ClassSessionEntity(@PrimaryKey val observationId: String, val scopeKey: String,
    val subjectId: String, val day: Int, val classroom: String, val startTime: String, val endTime: String)

/** All relations are read inside a single Room transaction, including success metadata. */
data class StoredTimetable(
    @Embedded val metadata: SyncMetadataEntity,
    @Relation(parentColumn = "scopeKey", entityColumn = "scopeKey") val observations: List<TimetableObservationEntity>,
    @Relation(parentColumn = "scopeKey", entityColumn = "scopeKey") val subjects: List<SubjectEntity>,
    @Relation(parentColumn = "scopeKey", entityColumn = "scopeKey") val sessions: List<ClassSessionEntity>
)
