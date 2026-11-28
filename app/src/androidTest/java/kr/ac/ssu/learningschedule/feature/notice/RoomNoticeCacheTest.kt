package kr.ac.ssu.learningschedule.feature.notice

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.Notice
import kr.ac.ssu.learningschedule.core.domain.model.NoticeCategory
import kr.ac.ssu.learningschedule.feature.notice.data.cache.RoomNoticeCache
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RoomNoticeCacheTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val migration = MigrationTestHelper(instrumentation,
        AppDatabase::class.java.canonicalName!!, FrameworkSQLiteOpenHelperFactory())
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val cache = RoomNoticeCache(db)
    private val scope = NoticeScope()
    private val time = Instant.ofEpochMilli(1000)
    @After fun close() = db.close()

    private fun notice(url: String = "https://scatch.ssu.ac.kr/notice/1", department: String = "학생팀",
        categories: Set<String> = setOf("학사", "장학"), title: String = "합성 공지") =
        IdentifiedNotice(NoticeKey(scope.source, department, url), Notice(title, LocalDate.of(2026, 11, 19),
            null, department, url, categories.map(::NoticeCategory).toSet()))
    private fun result(s: NoticeScope = scope, rows: List<IdentifiedNotice> = listOf(notice())) =
        NoticeResult(s, if (rows.isEmpty()) NoticeStatus.EMPTY else NoticeStatus.SUCCESS, rows, NoticePage(s.page, 10))

    @Test fun realRoomStoresOrderedNoticesCategoriesAndNullDeadline() = runBlocking {
        val rows = listOf(notice(url = "https://scatch.ssu.ac.kr/notice/2"), notice())
        cache.replace(result(rows = rows), time, time)
        val restored = cache.observe(scope).first()!!
        assertEquals(rows, restored.notices)
        assertEquals(time, restored.succeededAt)
        assertTrue(restored.notices.all { it.notice.dueAt == null })
        assertEquals(2, restored.notices.first().notice.categories.size)
        assertEquals(2, db.noticeDao().read(scope.cacheKey)!!.entries.size)
    }

    @Test fun pagesAndCategoriesShareNoticeButRetainIndependentMembershipAndCategoryEvidence() = runBlocking {
        val page2 = NoticeScope(page = 2)
        val category = NoticeScope(category = "학사")
        cache.replace(result(rows = listOf(notice(categories = setOf("학사")))), time, time)
        cache.replace(result(page2, listOf(notice(categories = setOf("장학")))) , time, time)
        cache.replace(result(category), time, time)
        assertEquals(2, cache.read(scope)!!.notices.single().notice.categories.size)
        cache.replace(result(rows = emptyList()), time, time.plusSeconds(1))
        assertTrue(cache.read(scope)!!.notices.isEmpty())
        assertEquals(1, cache.read(page2)!!.notices.size)
        assertEquals(1, cache.read(category)!!.notices.size)
        cache.replace(result(category, emptyList()), time, time)
        assertEquals(setOf(NoticeCategory("장학")), cache.read(page2)!!.notices.single().notice.categories)
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM notices").use {
            assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0))
        }
    }

    @Test fun sameTitleDifferentUrlOrDepartmentIsIndependent() = runBlocking {
        val rows = listOf(notice(), notice(url = "https://scatch.ssu.ac.kr/notice/2"), notice(department = "다른 부서"))
        cache.replace(result(rows = rows), time, time)
        assertEquals(rows, cache.read(scope)!!.notices)
    }

    @Test fun failuresAndPartialResponseCannotEraseSuccessOrInventIdentity() = runBlocking {
        cache.replace(result(), time, time)
        cache.recordFailure(scope, NoticeStatus.NETWORK_ERROR, time.plusSeconds(2))
        assertEquals(time, cache.read(scope)!!.succeededAt)
        assertEquals(time.plusSeconds(2), cache.read(scope)!!.attemptedAt)
        assertEquals(1, cache.read(scope)!!.notices.size)
        for (invalid in listOf(
            result().copy(status = NoticeStatus.INVALID_RESPONSE),
            result(rows = listOf(notice().copy(key = notice().key.copy(originalUrl = "")))),
            result(rows = listOf(notice().copy(key = notice().key.copy(origin = "other.example")))),
            result().copy(page = NoticePage(2, 10)))) {
            try { cache.replace(invalid, time, time.plusSeconds(10)); fail("Invalid snapshot accepted") }
            catch (_: IllegalArgumentException) { }
        }
        assertEquals(time, cache.read(scope)!!.succeededAt)
        assertEquals(NoticeStatus.NETWORK_ERROR, cache.read(scope)!!.status)
    }

    @Test fun triggerFailureRollsBackMembershipNoticeAndSuccessTimeTogether() = runBlocking {
        cache.replace(result(), time, time)
        val before = cache.read(scope)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER synthetic_fail BEFORE INSERT ON notice_entries BEGIN SELECT RAISE(ABORT, 'synthetic storage failure'); END")
        try {
            cache.replace(result(rows = listOf(notice(title = "바뀐 제목"))), time.plusSeconds(1), time.plusSeconds(1))
            fail("Expected SQLite failure")
        } catch (_: android.database.sqlite.SQLiteException) { }
        assertEquals(before, cache.read(scope))
    }

    @Test fun personalLogoutCleanupPreservesPublicNoticesAndMetadata() = runBlocking {
        cache.replace(result(), time, time)
        val before = cache.read(scope)
        SubjectStorageCoordinator(db).clearPersonalData()
        assertEquals(before, cache.read(scope))
    }

    @Test fun processDatabaseReopenRestoresNoticeAndFailureMetadata() = runBlocking {
        val name = "m3-2-reopen.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            open().useDatabase { database ->
                val stored = RoomNoticeCache(database)
                stored.replace(result(), time, time)
                stored.recordFailure(scope, NoticeStatus.INVALID_RESPONSE, time.plusSeconds(3))
            }
            open().useDatabase { database ->
                val restored = RoomNoticeCache(database).observe(scope).first()!!
                assertEquals(result().notices, restored.notices)
                assertEquals(time, restored.succeededAt)
                assertEquals(NoticeStatus.INVALID_RESPONSE, restored.status)
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun actualVersionOneDatabaseMigratesWithoutLosingSubjectsRelationsSessionsOrSuccess() = runBlocking {
        val name = "m3-2-migration.db"
        context.deleteDatabase(name)
        migration.createDatabase(name, 1).apply {
            execSQL("INSERT INTO subjects VALUES ('subject', 'personal', '합성 수업')")
            execSQL("INSERT INTO subject_references VALUES ('subject', 'learning', 'retained')")
            execSQL("INSERT INTO timetable_observations (id, scopeKey, snapshotId, ordinal, subjectId, candidateCount) VALUES ('observation', 'personal', 'snapshot', 0, 'subject', 0)")
            execSQL("INSERT INTO class_sessions VALUES ('observation', 'personal', 'subject', 1, '합성 강의실', '09:00', '10:00')")
            execSQL("INSERT INTO sync_metadata VALUES ('personal', 'synthetic-owner', 11, 2026, '2학기', 'timetable', 'snapshot', 12345, 12000, 'SUCCESS', NULL)")
            close()
        }
        migration.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).close()
        try {
            Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build().useDatabase { migrated ->
                val old = migrated.timetableDao().read("personal")!!
                assertEquals(12345L, old.metadata.succeededAt)
                assertEquals("subject", old.subjects.single().id)
                assertEquals("subject", old.observations.single().subjectId)
                assertEquals("subject", old.sessions.single().subjectId)
                migrated.openHelper.readableDatabase.query("SELECT referenceKey FROM subject_references").use {
                    assertTrue(it.moveToFirst()); assertEquals("retained", it.getString(0))
                }
                RoomNoticeCache(migrated).replace(result(), time, time)
                assertEquals(1, RoomNoticeCache(migrated).read(scope)!!.notices.size)
                assertEquals(old, migrated.timetableDao().read("personal"))
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun filterScopeSuccessFailureEmptyAndPresentationSortRemainIsolated() = runBlocking {
        val academic = NoticeScope(category = "academic-slug")
        val scholarship = NoticeScope(category = "scholarship-slug")
        val older = notice(url = "https://scatch.ssu.ac.kr/notice/old").let {
            it.copy(notice = it.notice.copy(postedDate = LocalDate.of(2026, 1, 1))) }
        val rows = listOf(older, notice())
        cache.replace(result(scope, rows), time, time)
        cache.replace(result(academic, rows.reversed()), time, time.plusSeconds(1))
        cache.replace(result(scholarship, emptyList()), time, time.plusSeconds(2))
        cache.recordFailure(academic, NoticeStatus.INVALID_RESPONSE, time.plusSeconds(3))
        val sorted = kr.ac.ssu.learningschedule.feature.notice.domain.usecase.FilterAndSortNoticesUseCase()(cache.read(scope)!!.notices)
        assertEquals(rows.reversed(), sorted)
        assertEquals(rows, cache.read(scope)!!.notices)
        assertEquals(time, cache.read(scope)!!.succeededAt)
        assertEquals(time.plusSeconds(1), cache.read(academic)!!.succeededAt)
        assertEquals(NoticeStatus.INVALID_RESPONSE, cache.read(academic)!!.status)
        assertEquals(rows.reversed(), cache.read(academic)!!.notices)
        assertEquals(NoticeStatus.EMPTY, cache.read(scholarship)!!.status)
        assertEquals(time.plusSeconds(2), cache.read(scholarship)!!.succeededAt)
        assertNull(cache.read(NoticeScope(category = "unqueried-slug")))
    }

    private suspend fun AppDatabase.useDatabase(block: suspend (AppDatabase) -> Unit) {
        try { block(this) } finally { close() }
    }
}
