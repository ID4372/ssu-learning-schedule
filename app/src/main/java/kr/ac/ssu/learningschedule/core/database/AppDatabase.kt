package kr.ac.ssu.learningschedule.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [SubjectEntity::class, SubjectReferenceEntity::class, ClassSessionEntity::class,
    TimetableObservationEntity::class, SyncMetadataEntity::class, NoticeEntity::class,
    NoticeCategoryEntity::class, NoticeScopeEntity::class, NoticeEntryEntity::class,
    NoticeCategoryCrossRef::class, LearningCourseEntity::class, LearningItemEntity::class], version = 4, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun timetableDao(): TimetableDao
    abstract fun syncMetadataDao(): SyncMetadataDao
    abstract fun learningDao(): LearningDao
    abstract fun noticeDao(): NoticeDao
}
