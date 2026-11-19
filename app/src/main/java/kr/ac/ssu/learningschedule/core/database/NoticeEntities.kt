package kr.ac.ssu.learningschedule.core.database

import androidx.room.*

/** Exact, length-prefixed (origin, department, URL), not an invented school ID. */
@Entity(tableName = "notices")
data class NoticeEntity(@PrimaryKey val id: String, val origin: String, val department: String,
    val originalUrl: String, val title: String, val postedDate: String, val dueAt: String?)

@Entity(tableName = "notice_categories")
data class NoticeCategoryEntity(@PrimaryKey val name: String)

/** Public metadata deliberately has no student/semester ownership. */
@Entity(tableName = "notice_scopes")
data class NoticeScopeEntity(@PrimaryKey val scopeKey: String, val origin: String,
    val category: String?, val requestedPage: Int, val currentPage: Int?, val totalPages: Int?,
    val returnedCount: Int?, val succeededAt: Long?, val attemptedAt: Long, val result: String)

@Entity(tableName = "notice_entries", primaryKeys = ["scopeKey", "noticeId"],
    indices = [Index("noticeId")], foreignKeys = [
        ForeignKey(entity = NoticeScopeEntity::class, parentColumns = ["scopeKey"], childColumns = ["scopeKey"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = NoticeEntity::class, parentColumns = ["id"], childColumns = ["noticeId"], onDelete = ForeignKey.RESTRICT)])
data class NoticeEntryEntity(val scopeKey: String, val noticeId: String, val ordinal: Int)

/** Category evidence belongs to a page membership; replacing one page preserves other evidence. */
@Entity(tableName = "notice_category_refs", primaryKeys = ["scopeKey", "noticeId", "categoryName"],
    indices = [Index("noticeId"), Index("categoryName")], foreignKeys = [
        ForeignKey(entity = NoticeEntryEntity::class, parentColumns = ["scopeKey", "noticeId"],
            childColumns = ["scopeKey", "noticeId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = NoticeCategoryEntity::class, parentColumns = ["name"], childColumns = ["categoryName"], onDelete = ForeignKey.RESTRICT)])
data class NoticeCategoryCrossRef(val scopeKey: String, val noticeId: String, val categoryName: String)

data class NoticeWithCategories(
    @Embedded val notice: NoticeEntity,
    @Relation(parentColumn = "id", entityColumn = "name", associateBy = Junction(
        value = NoticeCategoryCrossRef::class, parentColumn = "noticeId", entityColumn = "categoryName"))
    val categories: List<NoticeCategoryEntity>
)

data class StoredNoticeEntry(
    @Embedded val entry: NoticeEntryEntity,
    @Relation(entity = NoticeEntity::class, parentColumn = "noticeId", entityColumn = "id")
    val notices: List<NoticeWithCategories>
)

data class StoredNoticeScope(
    @Embedded val metadata: NoticeScopeEntity,
    @Relation(entity = NoticeEntryEntity::class, parentColumn = "scopeKey", entityColumn = "scopeKey")
    val entries: List<StoredNoticeEntry>
)
