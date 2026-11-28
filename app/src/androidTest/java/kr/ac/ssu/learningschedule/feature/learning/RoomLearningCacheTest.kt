package kr.ac.ssu.learningschedule.feature.learning

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.database.*
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.learning.data.cache.*
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class RoomLearningCacheTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    @get:Rule val migration = MigrationTestHelper(instrumentation,
        AppDatabase::class.java.canonicalName!!, FrameworkSQLiteOpenHelperFactory())
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val cache = RoomLearningCache(db)
    private val a = LearningIdentity.scope(CacheScope.ownerKey("synthetic-A"), 11, LearningQuery.TODO)
    private fun entry(course: Int = 10, key: String? = "assignment:1", title: String = "Synthetic") =
        LearningEntry(course, key, LearningItem(Subject("Same name"), title,
            if (key?.startsWith("module") == true) LearningItemType.VIDEO_LECTURE else LearningItemType.ASSIGNMENT),
            LearningDeadlineCandidates("raw date", "raw due", "raw submission", "raw late", "raw lock"))
    private fun state(entries: List<LearningEntry> = listOf(entry()), status: LearningStatus = LearningStatus.READY,
        query: LearningQuery = LearningQuery.TODO, failure: LearningFailure? = null) =
        LearningState(query = query, status = status, entries = entries, failure = failure)
    private suspend fun save(entries: List<LearningEntry> = listOf(entry()), time: Long = 1000) {
        cache.save(a, state(entries), entries.map { it.courseId }.toSet(), entries.map { it.courseId }.toSet(), time)
    }
    @After fun close() = db.close()

    @Test fun emptyCourseCatalogSurvivesCacheWithoutInventingAssignments() = runBlocking {
        cache.save(a, LearningState(status = LearningStatus.EMPTY,
            courseCatalog = listOf(LearningCourseSummary(10, "마감 없는 실제 강좌", "합성 교수"))),
            setOf(10), setOf(10), 1000)
        val restored = cache.read(a)!!
        assertTrue(restored.entries.isEmpty())
        assertEquals("마감 없는 실제 강좌", restored.courseCatalog.single().name)
        assertEquals("합성 교수", restored.courseCatalog.single().professor)
    }

    @Test fun v5ToV6MigrationPreservesCourseClocksAndLeavesUnknownNamesNull() {
        val name = "synthetic-course-catalog-migration"
        context.deleteDatabase(name)
        migration.createDatabase(name, 5).use { before ->
            before.execSQL("INSERT INTO sync_metadata VALUES ('synthetic', 'owner', 11, 0, '', 'learning:TODO', NULL, 1000, 1000, 'EMPTY', NULL)")
            before.execSQL("INSERT INTO learning_courses VALUES ('synthetic', 10, 1000, 1000, 1)")
        }
        migration.runMigrationsAndValidate(name, 6, true, MIGRATION_5_6).use { after ->
            after.query("SELECT courseId, succeededAt, courseName, professor FROM learning_courses").use { row ->
                assertTrue(row.moveToFirst()); assertEquals(10, row.getInt(0)); assertEquals(1000, row.getLong(1))
                assertTrue(row.isNull(2)); assertTrue(row.isNull(3))
            }
        }
        context.deleteDatabase(name)
    }

    @Test fun assignmentMetadataSurvivesCacheRoundTrip() = runBlocking {
        val original = entry()
        save(listOf(LearningEntry(original.courseId, original.sourceKey, original.item,
            original.deadlines, description = "Synthetic body", pointsPossible = 0.0,
            submissionMethod = "online_upload, online_text_entry")))
        val restored = cache.read(a)!!.entries.single()
        assertEquals(0.0, restored.pointsPossible!!, 0.0)
        assertEquals("online_upload, online_text_entry", restored.submissionMethod)
        assertEquals("Synthetic body", restored.description)
    }

    @Test fun v4ToV5MigrationPreservesExistingRowsAndLeavesUnknownMetadataNull() {
        val name = "synthetic-learning-metadata-migration"
        context.deleteDatabase(name)
        migration.createDatabase(name, 4).use { before ->
            before.execSQL("INSERT INTO subjects VALUES ('synthetic-subject', 'synthetic-subject-scope', 'Synthetic course')")
            before.execSQL("INSERT INTO sync_metadata VALUES ('synthetic', 'synthetic-owner', 11, 0, '', 'learning:TODO', NULL, 1000, 1000, 'SUCCESS', NULL)")
            before.execSQL("INSERT INTO learning_courses VALUES ('synthetic', 10, 1000, 1000, 1)")
            before.execSQL("INSERT INTO learning_items VALUES ('synthetic', 'synthetic-item', 10, 'assignment:1', 'synthetic-subject', 'Synthetic assignment', 'ASSIGNMENT', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'Synthetic body')")
        }
        migration.runMigrationsAndValidate(name, 5, true, MIGRATION_4_5).use { after ->
            after.query("SELECT COUNT(*) FROM sync_metadata WHERE scopeKey = 'synthetic'").use { rows ->
                assertTrue(rows.moveToFirst()); assertEquals(1, rows.getInt(0))
            }
            after.query("PRAGMA table_info(learning_items)").use { columns ->
                val names = mutableSetOf<String>()
                while (columns.moveToNext()) names += columns.getString(columns.getColumnIndexOrThrow("name"))
                assertTrue(names.containsAll(listOf("pointsPossible", "submissionMethod")))
            }
            after.query("SELECT title, description, pointsPossible, submissionMethod FROM learning_items WHERE id = 'synthetic-item'").use { row ->
                assertTrue(row.moveToFirst())
                assertEquals("Synthetic assignment", row.getString(0))
                assertEquals("Synthetic body", row.getString(1))
                assertTrue(row.isNull(2)); assertTrue(row.isNull(3))
            }
        }
        context.deleteDatabase(name)
    }

    @Test fun interpretedNormalDeadlinesRoundTripWithoutChangingRawBounds() = runBlocking {
        val raws = listOf(
            LearningDeadlineCandidates("2026-11-22T00:00:00+09:00", "2026-11-21T15:00:00Z",
                "2026-11-23T00:00:00Z", "2026-11-23T00:00:00Z", "2026-11-24T00:00:00Z"),
            LearningDeadlineCandidates(dueAt = "2026-11-21T16:00:00Z"),
            LearningDeadlineCandidates(dueAt = "2026-11-22T00:00:00"),
            LearningDeadlineCandidates(dueDate = "2026-11-22"),
            LearningDeadlineCandidates(submissionDeadline = "2026-11-23T00:00:00Z"))
        val entries = raws.mapIndexed { index, raw ->
            val type = if (index == 1) LearningItemType.VIDEO_LECTURE else LearningItemType.ASSIGNMENT
            LearningEntry(10, if (index == 1) "module-item:1" else "assignment:${index + 1}",
                LearningItem(Subject("Synthetic"), "Synthetic $index", type,
                    dueAt = kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningDeadlineResolver.resolve(raw)), raw)
        }
        save(entries)
        val restored = cache.read(a)!!.entries
        for (before in entries) {
            val after = restored.single { it.sourceKey == before.sourceKey }
            assertEquals(before.item.dueAt, after.item.dueAt)
            assertEquals(before.deadlines.dueAt, after.deadlines.dueAt)
            assertEquals(before.deadlines.dueDate, after.deadlines.dueDate)
            assertEquals(before.deadlines.submissionDeadline, after.deadlines.submissionDeadline)
            assertEquals(before.deadlines.lateAt, after.deadlines.lateAt)
            assertEquals(before.deadlines.lockAt, after.deadlines.lockAt)
            assertEquals(before.item.itemType, after.item.itemType)
        }
        assertEquals(java.time.Instant.parse("2026-11-21T15:00:00Z"),
            restored.single { it.sourceKey == "assignment:1" }.item.dueAt)
        assertTrue(restored.all { it.item.subject === restored.first().item.subject })
        val sort = kr.ac.ssu.learningschedule.feature.learning.domain.usecase.FilterAndSortLearningItemsUseCase()
        val now = java.time.Instant.parse("2026-11-21T15:00:00Z")
        assertEquals(sort(entries, now).map { it.sourceKey }, sort(restored, now).map { it.sourceKey })
    }

    @Test fun identityNamespacesSubjectsAndDeadlineCandidatesRoundTrip() = runBlocking {
        save(listOf(entry(), entry(key = "module-item:1"), entry(course = 20)))
        val restored = cache.observe(a).first()!!
        assertEquals(3, restored.entries.size)
        val course = restored.entries.filter { it.courseId == 10 }
        assertSame(course[0].item.subject, course[1].item.subject)
        assertNotSame(course[0].item.subject, restored.entries.first { it.courseId == 20 }.item.subject)
        assertTrue(restored.entries.all { it.item.classSession == null && it.item.dueAt == null })
        assertEquals("raw submission", restored.entries.first().deadlines.submissionDeadline)
        save(listOf(entry(), entry(key = "module-item:1"), entry(course = 20)), 2000)
        assertEquals(3, cache.read(a)!!.entries.size)
        assertEquals(2000L, cache.read(a)!!.succeededAt)
        assertEquals("SUCCESS", db.learningDao().read(a.key)!!.metadata.result)
    }

    @Test fun missingIdIsVisibleInputButNeverStoredAndDoesNotInventSuccessClock() = runBlocking {
        cache.save(a, state(listOf(entry(key = null)), LearningStatus.PARTIAL), emptySet(), setOf(10), 1000)
        assertTrue(cache.read(a)!!.entries.isEmpty())
        assertNull(cache.read(a)!!.succeededAt)
        assertNull(cache.read(a)!!.courseSucceededAt[10])
    }

    @Test fun partialAndFailurePreserveFailedCourseAndItsSuccessTime() = runBlocking {
        save(listOf(entry(), entry(course = 20)))
        cache.save(a, state(listOf(entry(key = "module-item:1"), entry(course = 20, title = "Updated")),
            LearningStatus.PARTIAL), setOf(20), setOf(10, 20), 2000)
        val partial = cache.read(a)!!
        assertEquals("PARTIAL", db.learningDao().read(a.key)!!.metadata.result)
        assertEquals(3, partial.entries.size)
        assertEquals(1000L, partial.succeededAt)
        assertEquals(1000L, partial.courseSucceededAt[10])
        assertEquals(2000L, partial.courseSucceededAt[20])
        cache.save(a, state(status = LearningStatus.FAILED, failure = LearningFailure.NETWORK),
            emptySet(), emptySet(), 3000)
        val failed = cache.read(a)!!
        assertEquals(LearningFailure.NETWORK, failed.failure)
        assertEquals(3, failed.entries.size)
        assertEquals(partial.courseSucceededAt, failed.courseSucceededAt)
        assertEquals(1000L, failed.succeededAt)
        assertEquals(3000L, failed.attemptedAt)
    }

    @Test fun partialSuccessfulZeroDeletesOnlyThatCourse() = runBlocking {
        save(listOf(entry(), entry(course = 20)))
        cache.save(a, state(emptyList(), LearningStatus.PARTIAL), setOf(20), setOf(10, 20), 2000, 2500)
        val restored = cache.read(a)!!
        assertEquals(10, restored.entries.single().courseId)
        assertEquals(1000L, restored.courseSucceededAt[10])
        assertEquals(2500L, restored.courseSucceededAt[20])
        assertEquals(2000L, restored.attemptedAt)
        assertEquals(1000L, restored.succeededAt)
    }

    @Test fun inferredClassSessionCannotBePersisted() = runBlocking {
        val subject = Subject("Synthetic")
        val session = ClassSession(subject, java.time.DayOfWeek.MONDAY, "Room",
            java.time.LocalTime.of(9, 0), java.time.LocalTime.of(10, 0))
        val inferred = LearningEntry(10, "assignment:1",
            LearningItem(subject, "Synthetic", LearningItemType.ASSIGNMENT, classSession = session))
        try { save(listOf(inferred)); fail("Unverified session accepted") }
        catch (_: IllegalArgumentException) { }
        assertNull(cache.read(a))
    }

    @Test fun accountTermQueryAndNormalEmptyAreIsolated() = runBlocking {
        save()
        val b = a.copy(owner = CacheScope.ownerKey("synthetic-B"))
        val termB = a.copy(lmsTermId = 22)
        val compare = LearningIdentity.scope(a.owner, 11, LearningQuery.SUBJECTS_COMPARISON)
        assertNull(cache.read(b)); assertNull(cache.read(termB)); assertNull(cache.read(compare))
        cache.save(termB, state(listOf(entry(course = 30))), setOf(30), setOf(30), 2000)
        cache.save(compare, state(query = LearningQuery.SUBJECTS_COMPARISON), setOf(10), setOf(10), 2000)
        cache.save(a, state(emptyList(), LearningStatus.EMPTY), emptySet(), emptySet(), 3000)
        assertTrue(cache.read(a)!!.entries.isEmpty())
        assertEquals(LearningStatus.EMPTY, cache.read(a)!!.status)
        assertEquals(3000L, cache.read(a)!!.succeededAt)
        assertEquals(1, cache.read(termB)!!.entries.size)
        assertEquals(1, cache.read(compare)!!.entries.size)
    }

    @Test fun fkRejectsMissingSubjectAndDuplicateIdentityAndTransactionRollsBack() = runBlocking {
        save()
        val row = db.learningDao().read(a.key)!!.items.single()
        try { db.learningDao().putItems(listOf(row.copy(subjectId = "absent"))); fail("FK accepted") }
        catch (_: android.database.sqlite.SQLiteConstraintException) { }
        try { cache.save(a, state(listOf(entry(), entry())), setOf(10), setOf(10), 2000); fail("Duplicate accepted") }
        catch (_: IllegalArgumentException) { }
        assertEquals(1000L, cache.read(a)!!.succeededAt)
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER synthetic_fail BEFORE INSERT ON learning_items BEGIN SELECT RAISE(ABORT, 'synthetic'); END")
        try { save(listOf(entry(title = "Changed")), 2000); fail("Write should fail") }
        catch (_: android.database.sqlite.SQLiteException) { }
        assertEquals("Synthetic", cache.read(a)!!.entries.single().item.title)
        assertEquals(1000L, cache.read(a)!!.succeededAt)
    }

    @Test fun timetableEmptyFailureAndLogoutPreserveCorrectOwners() = runBlocking {
        save()
        val timetableScope = CacheScope(a.owner, 11, 2026, "2학기")
        val timetable = kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache(db, SubjectStorageCoordinator(db))
        val snapshot = kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper.map(
            kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetable("2026", "2학기", listOf(
                kr.ac.ssu.learningschedule.feature.timetable.data.remote.RemoteTimetableCell("MONDAY", null,
                    null, "Same name", null, "09:00-10:00", null))), Semester(2026, "2학기"))
        val time = java.time.Instant.ofEpochMilli(1000)
        timetable.replace(timetableScope, snapshot, time, time)
        val before = db.timetableDao().read(timetableScope.key)!!
        assertNotEquals(before.subjects.single().id, db.learningDao().read(a.key)!!.items.single().subjectId)
        save(time = 2000)
        assertEquals(before, db.timetableDao().read(timetableScope.key))
        timetable.failure(timetableScope, time, kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure.NETWORK)
        timetable.replace(timetableScope,
            kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot(Semester(2026, "2학기"), emptyList()), time, time)
        assertEquals(1, cache.read(a)!!.entries.size)
        val noticeScope = NoticeScopeEntity("public", "synthetic", null, 1, 1, 1, 0, 1000, 1000, "SUCCESS")
        db.noticeDao().putScope(noticeScope)
        SubjectStorageCoordinator(db).clearPersonalData()
        assertNull(cache.read(a))
        assertNull(db.timetableDao().read(timetableScope.key))
        assertEquals(noticeScope, db.noticeDao().read("public")!!.metadata)
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
    }

    @Test fun versionTwoMigrationPreservesTimetableAndNoticesAndValidatesNewSchema() = runBlocking {
        val name = "m22-migration.db"
        context.deleteDatabase(name)
        migration.createDatabase(name, 2).apply {
            execSQL("INSERT INTO subjects VALUES ('subject', 'personal', 'Synthetic')")
            execSQL("INSERT INTO subject_references VALUES ('subject', 'timetable', 'personal')")
            execSQL("INSERT INTO timetable_observations (id, scopeKey, snapshotId, ordinal, subjectId, candidateCount) VALUES ('row', 'personal', 'snapshot', 0, 'subject', 0)")
            execSQL("INSERT INTO class_sessions VALUES ('row', 'personal', 'subject', 1, 'Room', '09:00', '10:00')")
            execSQL("INSERT INTO sync_metadata VALUES ('personal', 'owner', 11, 2026, '2학기', 'timetable', 'snapshot', 123, 120, 'SUCCESS', NULL)")
            execSQL("INSERT INTO notice_scopes VALUES ('public', 'synthetic', NULL, 1, 1, 1, 1, 123, 120, 'SUCCESS')")
            execSQL("INSERT INTO notices VALUES ('notice', 'synthetic', 'dept', 'https://example.org', 'Synthetic', '2026-01-01', NULL)")
            execSQL("INSERT INTO notice_entries VALUES ('public', 'notice', 0)")
            execSQL("INSERT INTO notice_categories VALUES ('category')")
            execSQL("INSERT INTO notice_category_refs VALUES ('public', 'notice', 'category')")
            close()
        }
        migration.runMigrationsAndValidate(name, 3, true, MIGRATION_2_3).close()
        try {
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
            try {
                val old = migrated.timetableDao().read("personal")!!
                assertEquals(123L, old.metadata.succeededAt)
                assertEquals("subject", old.sessions.single().subjectId)
                assertEquals("subject", old.observations.single().subjectId)
                assertEquals("subject", old.subjects.single().id)
                val notice = migrated.noticeDao().read("public")!!
                assertEquals(123L, notice.metadata.succeededAt)
                assertEquals("category", notice.entries.single().notices.single().categories.single().name)
                val learning = RoomLearningCache(migrated)
                learning.save(a, state(), setOf(10), setOf(10), 2000)
                assertEquals(old, migrated.timetableDao().read("personal"))
                assertEquals(notice, migrated.noticeDao().read("public"))
                migrated.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertEquals(0, it.count) }
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun reopenRestoresSuccessfulItemsAndFailedAttempt() = runBlocking {
        val name = "m22-reopen.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
        try {
            val first = open()
            try {
                val stored = RoomLearningCache(first)
                stored.save(a, state(), setOf(10), setOf(10), 1000)
                stored.save(a, state(status = LearningStatus.FAILED, failure = LearningFailure.TIMEOUT), emptySet(), emptySet(), 2000)
            } finally { first.close() }
            val second = open()
            try {
                val restored = RoomLearningCache(second).read(a)!!
                assertEquals(1, restored.entries.size)
                assertEquals(1000L, restored.succeededAt)
                assertEquals(LearningFailure.TIMEOUT, restored.failure)
            } finally { second.close() }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun descriptionAndUnlockAtRoundTripThroughRoomCache() = runBlocking {
        val html = "<p>아키텍처 설계 안내</p><ul><li>모듈 구조</li></ul>"
        val unlock = "2026-11-02T15:00:00Z"
        val withDesc = LearningEntry(
            10,
            "assignment:42",
            LearningItem(
                Subject("소프트웨어공학"),
                "과제 5",
                LearningItemType.ASSIGNMENT,
                dueAt = java.time.Instant.parse("2026-11-15T14:59:00Z")
            ),
            LearningDeadlineCandidates(
                dueDate = "2026-11-15T14:59:00Z",
                dueAt = "2026-11-15T14:59:00Z",
                lockAt = "2026-11-21T14:59:00Z",
                unlockAt = unlock
            ),
            description = html
        )
        save(listOf(withDesc))
        val restored = cache.read(a)!!.entries.single()
        assertEquals(html, restored.description)
        assertEquals(unlock, restored.deadlines.unlockAt)
        assertEquals("2026-11-21T14:59:00Z", restored.deadlines.lockAt)
    }

    @Test fun versionThreeMigrationPreservesExistingLearningItemsAndSupportsDescription() = runBlocking {
        val name = "s06-v3-to-v4-migration.db"
        context.deleteDatabase(name)
        migration.createDatabase(name, 3).apply {
            execSQL("INSERT INTO subjects VALUES ('${LearningIdentity.subject(a, 10)}', '${LearningIdentity.subjectScope(a).key}', '기존 과목')")
            execSQL("INSERT INTO sync_metadata VALUES ('${a.key}', '${a.owner}', 11, 0, '', '${a.source}', NULL, 500, 500, 'SUCCESS', NULL)")
            execSQL("INSERT INTO learning_courses VALUES ('${a.key}', 10, 500, 500, 1)")
            val itemId = LearningIdentity.item(a, entry(10, "assignment:1"))
            execSQL("INSERT INTO learning_items VALUES ('${a.key}', '$itemId', 10, 'assignment:1', '${LearningIdentity.subject(a, 10)}', '기존 과제', 'ASSIGNMENT', NULL, NULL, '2026-11-15T14:59:00Z', NULL, NULL, NULL)")
            close()
        }
        migration.runMigrationsAndValidate(name, 4, true, MIGRATION_3_4).close()
        try {
            val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6).build()
            try {
                val learning = RoomLearningCache(migrated)
                val before = learning.read(a)!!.entries.single()
                assertEquals("기존 과제", before.item.title)
                assertNull(before.description)
                assertNull(before.deadlines.unlockAt)

                val updated = LearningEntry(
                    10,
                    "assignment:1",
                    before.item,
                    LearningDeadlineCandidates(dueAt = "2026-11-15T14:59:00Z", unlockAt = "2026-11-02T15:00:00Z"),
                    description = "<p>새 안내문</p>"
                )
                learning.save(a, state(listOf(updated)), setOf(10), setOf(10), 2000)
                val after = learning.read(a)!!.entries.single()
                assertEquals("<p>새 안내문</p>", after.description)
                assertEquals("2026-11-02T15:00:00Z", after.deadlines.unlockAt)
            } finally { migrated.close() }
        } finally { context.deleteDatabase(name) }
    }
}
