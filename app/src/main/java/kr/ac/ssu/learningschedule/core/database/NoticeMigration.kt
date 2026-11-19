package kr.ac.ssu.learningschedule.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Additive migration: no writes to v1 personal tables or their success metadata. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS notices (id TEXT NOT NULL PRIMARY KEY, origin TEXT NOT NULL, department TEXT NOT NULL, originalUrl TEXT NOT NULL, title TEXT NOT NULL, postedDate TEXT NOT NULL, dueAt TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS notice_categories (name TEXT NOT NULL PRIMARY KEY)")
        db.execSQL("CREATE TABLE IF NOT EXISTS notice_scopes (scopeKey TEXT NOT NULL PRIMARY KEY, origin TEXT NOT NULL, category TEXT, requestedPage INTEGER NOT NULL, currentPage INTEGER, totalPages INTEGER, returnedCount INTEGER, succeededAt INTEGER, attemptedAt INTEGER NOT NULL, result TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS notice_entries (scopeKey TEXT NOT NULL, noticeId TEXT NOT NULL, ordinal INTEGER NOT NULL, PRIMARY KEY(scopeKey, noticeId), FOREIGN KEY(scopeKey) REFERENCES notice_scopes(scopeKey) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(noticeId) REFERENCES notices(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notice_entries_noticeId ON notice_entries(noticeId)")
        db.execSQL("CREATE TABLE IF NOT EXISTS notice_category_refs (scopeKey TEXT NOT NULL, noticeId TEXT NOT NULL, categoryName TEXT NOT NULL, PRIMARY KEY(scopeKey, noticeId, categoryName), FOREIGN KEY(scopeKey, noticeId) REFERENCES notice_entries(scopeKey, noticeId) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(categoryName) REFERENCES notice_categories(name) ON UPDATE NO ACTION ON DELETE RESTRICT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notice_category_refs_noticeId ON notice_category_refs(noticeId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_notice_category_refs_categoryName ON notice_category_refs(categoryName)")
    }
}
