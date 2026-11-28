package kr.ac.ssu.learningschedule.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Additive v2 -> v3: timetable, public notices and their clocks are untouched. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS learning_courses (scopeKey TEXT NOT NULL, courseId INTEGER NOT NULL, succeededAt INTEGER, attemptedAt INTEGER NOT NULL, complete INTEGER NOT NULL, PRIMARY KEY(scopeKey, courseId), FOREIGN KEY(scopeKey) REFERENCES sync_metadata(scopeKey) ON UPDATE NO ACTION ON DELETE CASCADE)")
        db.execSQL("CREATE TABLE IF NOT EXISTS learning_items (scopeKey TEXT NOT NULL, id TEXT NOT NULL, courseId INTEGER NOT NULL, sourceKey TEXT NOT NULL, subjectId TEXT NOT NULL, title TEXT NOT NULL, itemType TEXT NOT NULL, url TEXT, dueDate TEXT, dueAt TEXT, submissionDeadline TEXT, lateAt TEXT, lockAt TEXT, PRIMARY KEY(scopeKey, id), FOREIGN KEY(scopeKey, courseId) REFERENCES learning_courses(scopeKey, courseId) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(subjectId) REFERENCES subjects(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_items_scopeKey_courseId ON learning_items(scopeKey, courseId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_items_subjectId ON learning_items(subjectId)")
    }
}

/** Additive v3 -> v4: preserve existing cached learning items while storing unlockAt and description. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE learning_items ADD COLUMN unlockAt TEXT")
        db.execSQL("ALTER TABLE learning_items ADD COLUMN description TEXT")
    }
}

/** Additive metadata migration: existing personal caches are preserved. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE learning_items ADD COLUMN pointsPossible REAL")
        db.execSQL("ALTER TABLE learning_items ADD COLUMN submissionMethod TEXT")
    }
}

/** Keep existing items and success clocks; new catalog metadata is unknown until refresh. */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE learning_courses ADD COLUMN courseName TEXT")
        db.execSQL("ALTER TABLE learning_courses ADD COLUMN professor TEXT")
    }
}
