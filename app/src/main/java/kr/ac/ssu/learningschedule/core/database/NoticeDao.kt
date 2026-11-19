package kr.ac.ssu.learningschedule.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface NoticeDao {
    @Transaction @Query("SELECT * FROM notice_scopes WHERE scopeKey = :key")
    fun observe(key: String): Flow<StoredNoticeScope?>
    @Transaction @Query("SELECT * FROM notice_scopes WHERE scopeKey = :key")
    suspend fun read(key: String): StoredNoticeScope?
    @Upsert suspend fun putScope(value: NoticeScopeEntity)
    @Upsert suspend fun putNotices(values: List<NoticeEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun putCategories(values: List<NoticeCategoryEntity>)
    @Insert suspend fun putEntries(values: List<NoticeEntryEntity>)
    @Insert suspend fun putCategoryRefs(values: List<NoticeCategoryCrossRef>)
    @Query("DELETE FROM notice_entries WHERE scopeKey = :key") suspend fun deleteEntries(key: String)
    @Query("DELETE FROM notices WHERE NOT EXISTS (SELECT 1 FROM notice_entries e WHERE e.noticeId = notices.id)")
    suspend fun pruneNotices()
    @Query("DELETE FROM notice_categories WHERE NOT EXISTS (SELECT 1 FROM notice_category_refs r WHERE r.categoryName = notice_categories.name)")
    suspend fun pruneCategories()
}
