package kr.ac.ssu.learningschedule.core.database

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.platform.app.InstrumentationRegistry
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.sync.*
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.*
import kr.ac.ssu.learningschedule.feature.timetable.data.mapper.TimetableMapper
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.*
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class RoomTimetableCacheTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
    private val coordinator = SubjectStorageCoordinator(database)
    private val cache = RoomTimetableCache(database, coordinator)
    private val a = CacheScope(CacheScope.ownerKey("synthetic-A"), 11, 2026, "2\uD559\uAE30")
    private val time = Instant.ofEpochMilli(1000)
    private fun snapshot(empty: Boolean = false) = TimetableMapper.map(RemoteTimetable("2026", "2\uD559\uAE30",
        if (empty) emptyList() else listOf(
            RemoteTimetableCell("MONDAY", "1", "raw-period", "Synthetic course", "Professor", "09:00-10:00", null),
            RemoteTimetableCell("WEDNESDAY", "1", null, "Synthetic course", "Professor", "09:00-10:00", "Incomplete raw"),
            RemoteTimetableCell("MONDAY", "1", null, "Overlapping course", null, "09:00-10:00", "Incomplete raw"),
            RemoteTimetableCell(null, null, "incomplete", null, null, "Incomplete raw", null))), Semester(2026, "2\uD559\uAE30"))
    @After fun close() = database.close()

    @Test fun realRoomRoundTripKeepsMultipleOverlappingSessionsAndIncompleteObservations() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        val restored = cache.observe(a).first()!!
        assertEquals(time, restored.succeededAt)
        val rows = restored.snapshot!!.observations
        assertEquals(4, rows.size)
        assertEquals(3, rows.count { it.session != null })
        assertSame(rows[0].subject, rows[1].subject)
        assertNotSame(rows[0].subject, rows[2].subject)
        assertEquals("Incomplete raw", rows[3].sourceTime)
        assertNull(rows[3].session)
        assertNull(rows[3].subject)
        assertEquals("Professor", rows[0].sourceFields!!.professor)
        assertNull(rows[3].sourceFields!!.day)
        assertTrue(rows.mapNotNull { it.subject }.all { it.lmsCourseUrl == null })
        assertEquals(3, database.timetableDao().read(a.key)!!.sessions.size)
        val stored = database.timetableDao().read(a.key)!!
        assertEquals(stored.metadata.snapshotId, restored.snapshot.storageIdentity!!.snapshotId)
        assertEquals(stored.observations.sortedBy { it.ordinal }.map { it.id },
            restored.snapshot.storageIdentity.observationIds)
        assertEquals(restored.snapshot.storageIdentity, cache.read(a)!!.snapshot!!.storageIdentity)
    }

    @Test fun everyScopeDimensionIsIsolatedAndRefreshIssuesNewInternalKeys() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        for (scope in listOf(a.copy(owner = CacheScope.ownerKey("synthetic-B")), a.copy(lmsTermId = 22),
            a.copy(academicYear = 2025), a.copy(term = "1\uD559\uAE30"), a.copy(source = "learning"))) {
            assertNull(cache.read(scope))
        }
        val old = database.timetableDao().read(a.key)!!
        cache.replace(a, snapshot(), time, time.plusSeconds(1))
        val current = database.timetableDao().read(a.key)!!
        assertNotEquals(old.metadata.snapshotId, current.metadata.snapshotId)
        assertTrue(old.subjects.map { it.id }.intersect(current.subjects.map { it.id }.toSet()).isEmpty())
    }

    @Test fun unrecognizedAndBlankSourceFieldsSurviveWithoutInventingDomainValues() = runBlocking {
        val raw = RemoteTimetable("2026", a.term, listOf(
            RemoteTimetableCell("UNKNOWN", "raw", "period text", "  ", "Raw professor", "unparsed", "  ")))
        cache.replace(a, TimetableMapper.map(raw, Semester(a.academicYear, a.term)), time, time)
        val row = cache.read(a)!!.snapshot!!.observations.single()
        assertNull(row.subject)
        assertNull(row.session)
        assertNull(row.day)
        assertNull(row.classroom)
        assertEquals("UNKNOWN", row.sourceFields!!.day)
        assertEquals("  ", row.sourceFields.name)
        assertEquals("Raw professor", row.sourceFields.professor)
        assertEquals("  ", row.sourceFields.classroom)
        assertEquals("period text", row.periodTime)
        assertEquals("unparsed", row.sourceTime)
    }

    @Test fun normalEmptyRemovesOnlyTimetableOwnershipAndRetainsPinnedLearningSubject() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        val other = a.copy(owner = CacheScope.ownerKey("synthetic-B"))
        cache.replace(other, snapshot(), time, time)
        val pinned = database.timetableDao().read(a.key)!!.subjects.first()
        coordinator.retainLearningReference(a, pinned.id, "synthetic-future-reference")
        cache.replace(a, snapshot(true), time.plusSeconds(1), time.plusSeconds(1))
        val stored = database.timetableDao().read(a.key)!!
        assertEquals(listOf(pinned), stored.subjects)
        assertTrue(stored.sessions.isEmpty())
        assertTrue(stored.observations.isEmpty())
        val restored = cache.read(a)!!
        assertEquals(SyncAttemptResult.EMPTY, restored.result)
        assertTrue(restored.snapshot!!.semester.subjects.isEmpty())
        assertEquals(time.plusSeconds(1), restored.succeededAt)
        assertEquals(4, cache.read(other)!!.snapshot!!.observations.size)
    }

    @Test fun failedAttemptPreservesSnapshotAndSuccessAndPersistsSafeMetadataOnly() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        cache.failure(a, time.plusSeconds(10), TimetableFailure.NETWORK)
        val restored = cache.read(a)!!
        assertEquals(4, restored.snapshot!!.observations.size)
        assertEquals(time, restored.succeededAt)
        assertEquals(time.plusSeconds(10), restored.attemptedAt)
        assertEquals(SyncAttemptResult.FAILED, restored.result)
        assertEquals("NETWORK", database.syncMetadataDao().read(a.key)!!.failureCode)
        val noCache = a.copy(lmsTermId = 33)
        cache.failure(noCache, time, TimetableFailure.SCOPE_MISMATCH)
        assertNull(cache.read(noCache)!!.snapshot)
        assertNull(cache.read(noCache)!!.succeededAt)
    }

    @Test fun everyFailureCodePersistsAndRestoresWithoutErasingSuccessfulData() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        val identity = cache.read(a)!!.snapshot!!.storageIdentity
        for ((index, failure) in TimetableFailure.entries.withIndex()) {
            val attempt = time.plusSeconds(index.toLong() + 1)
            cache.failure(a, attempt, failure)
            val restored = RoomTimetableCache(database, SubjectStorageCoordinator(database)).read(a)!!
            assertEquals(failure, restored.failure)
            assertEquals(SyncAttemptResult.FAILED, restored.result)
            assertEquals(time, restored.succeededAt)
            assertEquals(attempt, restored.attemptedAt)
            assertEquals(identity, restored.snapshot!!.storageIdentity)
            assertEquals(4, restored.snapshot.observations.size)
            assertEquals(failure.name, database.syncMetadataDao().read(a.key)!!.failureCode)

            val emptyScope = a.copy(lmsTermId = 100 + index)
            cache.failure(emptyScope, attempt, failure)
            val withoutSnapshot = cache.read(emptyScope)!!
            assertEquals(failure, withoutSnapshot.failure)
            assertNull(withoutSnapshot.snapshot)
            assertNull(withoutSnapshot.succeededAt)
        }
    }

    @Test fun databaseFailureRollsBackDataAndSuccessMetadataTogether() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        val original = database.timetableDao().read(a.key)!!
        val duplicate = original.subjects.first().copy(id = "synthetic-duplicate")
        val broken = original.copy(metadata = original.metadata.copy(succeededAt = 9999),
            subjects = listOf(duplicate, duplicate), observations = emptyList(), sessions = emptyList())
        try { coordinator.replaceTimetable(broken); fail("Expected SQLite primary-key failure") }
        catch (_: android.database.sqlite.SQLiteConstraintException) { }
        val after = database.timetableDao().read(a.key)!!
        assertEquals(original, after)
    }

    @Test fun learningReferencesCannotCrossScopeAndForeignKeysRestrictSubjectDeletion() = runBlocking {
        cache.replace(a, snapshot(), time, time)
        val subject = database.timetableDao().read(a.key)!!.subjects.first()
        try { coordinator.retainLearningReference(a.copy(lmsTermId = 22), subject.id, "ref"); fail() }
        catch (_: IllegalArgumentException) { }
        coordinator.retainLearningReference(a, subject.id, "ref")
        try { database.timetableDao().clearSubjects(); fail() }
        catch (_: android.database.sqlite.SQLiteConstraintException) { }
        assertNotNull(database.timetableDao().subject(subject.id))
        coordinator.clearPersonalData()
        assertNull(cache.read(a))
        assertNull(database.timetableDao().subject(subject.id))
    }

    @Test fun fileDatabaseReopenRestoresSameUserWithoutPersistingLoginGenerationsOrUrls() = runBlocking {
        val name = "synthetic-room-reopen.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        var disk = open()
        try {
            val first = RoomTimetableCache(disk, SubjectStorageCoordinator(disk))
            val value = snapshot()
            // Historical matching must never be treated as renewed URL proof after restart.
            val subject = kr.ac.ssu.learningschedule.core.domain.model.Subject("Synthetic", "https://lms.ssu.ac.kr/courses/123")
            val row = value.observations[0].copy(subject = subject, session = null,
                courseMatch = CourseMatchResult(CourseMatchStatus.MATCHED, setOf(CourseMatchReason.VERIFIED_SHARED_ID)))
            first.replace(a, value.copy(observations = listOf(row)), time, time)
            disk.close()
            disk = open()
            val restored = RoomTimetableCache(disk, SubjectStorageCoordinator(disk)).read(a)!!
            assertEquals(1, restored.snapshot!!.observations.size)
            assertNull(restored.snapshot.observations.single().subject!!.lmsCourseUrl)
            assertEquals(time, restored.succeededAt)
        } finally { disk.close(); context.deleteDatabase(name) }
    }

    @Test fun suspendedRealTransactionAndLogoutDeletionAreSerializedByExistingBarrier() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        lateinit var semesters: kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl
        val auth = kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl(
            object : kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource {
                override fun login(studentNumber: String, password: String, completion: (kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure?) -> Unit) = completion(null)
                override fun logout(completion: (Boolean) -> Unit) = completion(true)
            }) { completion -> scope.launch {
                try { semesters.clearForLogout { coordinator.clearPersonalData() }; completion(true) }
                catch (_: Exception) { completion(false) }
            } }
        val option = kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption(11, "Synthetic", semester = Semester(2026, "2\uD559\uAE30"))
        semesters = kr.ac.ssu.learningschedule.feature.account.data.repository.SemesterRepositoryImpl(auth,
            object : kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterDataSource {
                override fun getTerms(completion: (kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult) -> Unit) = completion(
                    kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult(listOf(option)))
            }, object : kr.ac.ssu.learningschedule.core.datastore.SelectedSemesterStore {
                override suspend fun read(studentNumber: String) = option
                override suspend fun write(studentNumber: String, option: kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption) { }
                override suspend fun clear() { }
            }, scope)
        try {
            auth.login("synthetic-A", "synthetic")
            withTimeout(5000) { while (semesters.state.value.selected == null) delay(10) }
            val request = semesters.beginRequest("timetable")!!
            val saving = launch(Dispatchers.Default) {
                semesters.commitIfCurrent(request) {
                    database.withTransaction {
                        cache.replace(a, snapshot(), time, time)
                        entered.complete(Unit)
                        release.await()
                    }
                }
            }
            withTimeout(5000) { entered.await() }
            auth.logout()
            assertNull(auth.state.value.session)
            auth.login("synthetic-B", "synthetic")
            assertNull(auth.state.value.session)
            assertTrue(auth.state.value.isCleaningUp)
            release.complete(Unit)
            saving.join()
            withTimeout(5000) { while (auth.state.value.isCleaningUp) delay(10) }
            assertNull(cache.read(a))
            auth.login("synthetic-B", "synthetic")
            assertEquals("synthetic-B", auth.state.value.session!!.studentNumber)
        } finally { release.complete(Unit); scope.cancel() }
    }
}
