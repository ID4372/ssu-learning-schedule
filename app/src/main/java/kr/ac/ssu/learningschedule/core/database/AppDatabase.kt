package kr.ac.ssu.learningschedule.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [SubjectEntity::class, SubjectReferenceEntity::class, ClassSessionEntity::class,
    TimetableObservationEntity::class, SyncMetadataEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun timetableDao(): TimetableDao
    abstract fun syncMetadataDao(): SyncMetadataDao
}
