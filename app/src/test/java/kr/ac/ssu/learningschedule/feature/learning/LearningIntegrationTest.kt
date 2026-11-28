package kr.ac.ssu.learningschedule.feature.learning

import io.github.chlwhdtn03.LmsSubjectsResult
import io.github.chlwhdtn03.data.Lms.Subject as ApiSubject
import io.github.chlwhdtn03.data.Lms.TodoList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.integration.lms.LmsGateway
import kr.ac.ssu.learningschedule.feature.account.domain.model.*
import kr.ac.ssu.learningschedule.feature.account.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.data.mapper.LearningMapper
import kr.ac.ssu.learningschedule.feature.learning.data.remote.*
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*

@OptIn(ExperimentalCoroutinesApi::class, kotlin.time.ExperimentalTime::class)
class LearningIntegrationTest {
    private val dates = LearningDeadlines("2026-11-20T00:00:00Z", "2026-11-20T00:00:00Z",
        "2026-11-21T00:00:00Z", "2026-11-21T00:00:00Z", "2026-11-22T00:00:00Z")
    private fun item(type: String = "assignment", id: Int? = 1, title: String = "Synthetic item") =
        RemoteLearningItem(type, id, id, id, title, null, dates)
    private fun course(items: List<RemoteLearningItem> = listOf(item()), id: Int = 10,
        term: Int = 5, failed: Boolean = false) =
        RemoteLearningCourse(id, term, "Synthetic course", failed, items)

    @Test fun mapsTwoTypesAndPreservesSameCourseSubjectWithoutInferringSession() {
        val result = LearningMapper.map(listOf(course(listOf(item(), item("commons"), item("quiz")))))
        assertEquals(2, result.entries.size)
        assertSame(result.entries[0].item.subject, result.entries[1].item.subject)
        assertNull(result.entries[0].item.classSession)
        assertEquals(java.time.Instant.parse(dates.dueAt), result.entries[0].item.dueAt)
        assertEquals("2026-11-21T00:00:00Z", dates.submissionDeadline)
    }

    @Test fun deduplicatesOnlyWithinSourceNamespaceAndCourse() {
        val result = LearningMapper.map(listOf(course(listOf(item(), item(), item("commons"))),
            course(id = 11)))
        assertEquals(3, result.entries.size)
        assertEquals(1, result.duplicateItems)
        assertEquals(0, result.rejectedItems)
    }

    @Test fun conflictingIdsAndUnknownTypesAreIncomplete() {
        val result = LearningMapper.map(listOf(course(listOf(item(), item(title = "Conflicting item"),
            item("movie"), item(title = "")))))
        assertEquals(1, result.entries.size)
        assertEquals(3, result.rejectedItems)
    }

    @Test fun missingIdsRemainVisibleWithoutInventedKey() {
        val result = LearningMapper.map(listOf(course(listOf(item(id = null), item(id = -1)))))
        assertEquals(2, result.entries.size)
        assertTrue(result.entries.all { it.sourceKey == null })
        assertEquals(2, result.rejectedItems)
    }

    @Test fun malformedEmptyCourseAndConflictingCourseMetadataAreIncomplete() {
        val invalid = course(items = emptyList(), id = 0)
        val conflict = RemoteLearningCourse(10, 5, "Conflicting synthetic course", false, emptyList())
        val result = LearningMapper.map(listOf(course(), invalid, conflict))
        assertEquals(2, result.rejectedItems)
        assertEquals(1, result.entries.size)
    }

    @Test fun permissionFailureIsNotSuccessfulEmptyCourse() {
        val result = LearningMapper.map(listOf(course(failed = true), course(id = 11)))
        assertEquals(1, result.permissionFailedCourses)
        assertEquals(2, result.entries.size) // Submission failure must not discard valid video/other items.
    }

    private class Auth : AuthRepository {
        val session = AuthSession("synthetic-user", 1)
        override val state = MutableStateFlow(AuthState(AuthStatus.AUTHENTICATED, 1, session))
        override fun login(studentNumber: String, password: String) = Unit
        override fun logout() { state.value = AuthState() }
        override fun expire(expectedGeneration: Long) {
            if (state.value.session?.generation == expectedGeneration) logout()
        }
    }
    private class Terms(val auth: Auth) : SemesterRepository {
        override val state = MutableStateFlow(SemesterSelectionState(session = auth.session,
            selected = SemesterOption(5, "Synthetic term"), selectionGeneration = 1))
        private var sequence = 0L
        override suspend fun bindTimetableSemester(expected: SemesterSelectionState, semester: Semester) = Unit
        override suspend fun refresh() = Unit
        override suspend fun select(option: SemesterOption) {
            state.value = state.value.copy(selected = option,
                selectionGeneration = state.value.selectionGeneration + 1)
        }
        override suspend fun beginRequest(scope: String): SemesterRequestContext? {
            val session = auth.state.value.session ?: return null
            return SemesterRequestContext(session, state.value.selected?.lmsTermId,
                state.value.selectionGeneration, scope, ++sequence)
        }
        override suspend fun commitIfCurrent(context: SemesterRequestContext, commit: suspend () -> Unit): Boolean {
            if (auth.state.value.session != context.session || context.sequence != sequence ||
                state.value.selectionGeneration != context.selectionGeneration ||
                state.value.selected?.lmsTermId != context.termId) return false
            commit()
            return true
        }
    }
    private class Source : LearningRemoteDataSource {
        val callbacks = mutableListOf<(LearningRemoteResult) -> Unit>()
        val modes = mutableListOf<LearningQuery>()
        val guards = mutableListOf<() -> Boolean>()
        override fun fetch(termId: Int, query: LearningQuery, isAuthorized: () -> Boolean,
            completion: (LearningRemoteResult) -> Unit) {
            assertEquals(5, termId)
            assertTrue(isAuthorized())
            callbacks += completion
            modes += query
            guards += isAuthorized
        }
    }
    private fun TestScope.fixture(): Triple<Auth, Terms, Pair<Source, LearningRepositoryImpl>> {
        val auth = Auth()
        val terms = Terms(auth)
        val source = Source()
        return Triple(auth, terms, source to LearningRepositoryImpl(auth, terms, source, backgroundScope, 1000))
    }

    @Test fun courseCatalogKeepsCoursesWithoutTodoItemsAndRejectsAnotherTerm() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val request = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(items = emptyList())))); request.join()
        assertEquals(LearningStatus.EMPTY, repository.state.value.status)
        assertTrue(repository.state.value.entries.isEmpty())
        assertEquals("Synthetic course", repository.state.value.courseCatalog.single().name)
        val next = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(items = emptyList(), term = 6)))); next.join()
        assertEquals(LearningFailure.SCOPE_MISMATCH, repository.state.value.failure)
        assertEquals(10, repository.state.value.courseCatalog.single().id)
    }

    @Test fun successAndEmptyAreDistinctAndCoverageRemainsUnverified() = runTest {
        val (_, _, pair) = fixture()
        val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); first.join()
        assertEquals(LearningStatus.READY, repository.state.value.status)
        assertFalse(repository.state.value.videoCoverageVerified)
        val second = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult()); second.join()
        assertEquals(LearningStatus.EMPTY, repository.state.value.status)
    }

    @Test fun failedRefreshPreservesPreviousSameScopeResults() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); first.join()
        val second = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(failure = LearningFailure.NETWORK)); second.join()
        assertEquals(LearningStatus.FAILED, repository.state.value.status)
        assertEquals(1, repository.state.value.entries.size)
    }

    @Test fun partialDoesNotBecomeEmpty() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val job = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(items = emptyList(), failed = true))))
        job.join()
        assertEquals(LearningStatus.PARTIAL, repository.state.value.status)
    }

    @Test fun partialPermissionFailureKeepsPreviousCourseItems() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); first.join()
        val next = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(items = emptyList(), failed = true))))
        next.join()
        assertEquals(LearningStatus.PARTIAL, repository.state.value.status)
        assertEquals(1, repository.state.value.entries.size)
    }

    @Test fun partialMergesNewVideoAndPriorAssignmentWithoutDuplicatingKnownKeys() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); first.join()
        val next = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(listOf(item("commons")), failed = true))))
        next.join()
        assertEquals(2, repository.state.value.entries.size)
        assertEquals(LearningStatus.PARTIAL, repository.state.value.status)
    }

    @Test fun wrongTermIsRejected() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val job = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course(term = 6)))); job.join()
        assertEquals(LearningFailure.SCOPE_MISMATCH, repository.state.value.failure)
        assertTrue(repository.state.value.entries.isEmpty())
    }

    @Test fun termAtoBtoARejectsOldReply() = runTest {
        val (_, terms, pair) = fixture(); val (source, repository) = pair
        val job = launch { repository.refresh() }; runCurrent()
        terms.select(SemesterOption(6, "Synthetic term B")); runCurrent()
        terms.select(SemesterOption(5, "Synthetic term A")); runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); job.join()
        assertEquals(LearningStatus.NOT_LOADED, repository.state.value.status)
    }

    @Test fun newestRequestWinsAndDuplicateCallbackIsIgnored() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val old = launch { repository.refresh() }; runCurrent()
        val recent = launch { repository.refresh(LearningQuery.SUBJECTS_COMPARISON) }; runCurrent()
        source.callbacks[1](LearningRemoteResult()); source.callbacks[1](LearningRemoteResult(listOf(course())))
        recent.join()
        source.callbacks[0](LearningRemoteResult(listOf(course()))); old.join()
        assertEquals(LearningQuery.SUBJECTS_COMPARISON, source.modes.last())
        assertEquals(LearningStatus.EMPTY, repository.state.value.status)
    }

    @Test fun expirationInvalidatesOnlyCurrentSession() = runTest {
        val (auth, _, pair) = fixture(); val (source, repository) = pair
        val job = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(failure = LearningFailure.EXPIRED)); job.join()
        assertNull(auth.state.value.session)
        assertEquals(LearningStatus.NOT_LOADED, repository.state.value.status)
    }

    @Test fun logoutDropsInFlightAndAlreadyVisibleData() = runTest {
        val (auth, _, pair) = fixture(); val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); first.join()
        val second = launch { repository.refresh() }; runCurrent()
        auth.logout(); runCurrent()
        source.callbacks.last()(LearningRemoteResult(listOf(course()))); second.join()
        assertTrue(repository.state.value.entries.isEmpty())
    }

    @Test fun timeoutAndCancellationIgnoreLateCallback() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val job = launch { repository.refresh() }; runCurrent()
        advanceTimeBy(1001); runCurrent(); job.join()
        assertEquals(LearningFailure.TIMEOUT, repository.state.value.failure)
        assertFalse(source.guards.last()())
        source.callbacks.last()(LearningRemoteResult(listOf(course())))
        val cancelled = launch { repository.refresh() }; runCurrent()
        cancelled.cancel(); runCurrent()
        assertFalse(source.guards.last()())
        source.callbacks.last()(LearningRemoteResult(listOf(course())))
        assertTrue(repository.state.value.entries.isEmpty())
    }

    @Test fun repeatedSameQueryIsCoalescedWithoutInvalidatingOriginalRequest() = runTest {
        val (_, _, pair) = fixture(); val (source, repository) = pair
        val first = launch { repository.refresh() }; runCurrent()
        repository.refresh()
        assertEquals(1, source.callbacks.size)
        assertTrue(source.guards.single()())
        source.callbacks.single()(LearningRemoteResult(listOf(course()))); first.join()
        assertEquals(LearningStatus.READY, repository.state.value.status)
    }

    @Test fun unknownExpiryMessageIsServiceFailureAndDoesNotLeakBody() {
        val source = LmsLearningRemoteDataSource(NoNetworkGateway(), { true })
        val result = source.fromApi(LmsSubjectsResult(false, errorMessage = "Synthetic private payload"))
        assertEquals(LearningFailure.SERVICE, result.failure)
        assertFalse(result.toString().contains("private"))
    }

    @Test fun deployedDtoFieldsRemainSeparateAndPermissionIsPreserved() {
        val api = ApiSubject(10, 5, "Synthetic term", "Synthetic course", "", 0,
            listOf(TodoList(component_type = "commons", component_id = 4, moduleItemId = 7,
                title = "Synthetic video", due_date = dates.dueDate.orEmpty(), due_at = dates.dueAt,
                submission_deadline = dates.submissionDeadline, late_at = dates.lateAt, lock_at = dates.lockAt)),
            emptyList(), emptyList(), emptyList(), emptyList(), true)
        val result = LmsLearningRemoteDataSource(NoNetworkGateway(), { true })
            .fromApi(LmsSubjectsResult(true, listOf(api)))
        assertTrue(result.courses.single().permissionFailed)
        val copied = result.courses.single().items.single().deadlines
        assertNotEquals(copied.dueAt, copied.submissionDeadline)
        assertNotEquals(copied.lockAt, copied.lateAt)
    }

    @Test fun remotePassesActualTermAndExplicitQueryWithoutSchoolRequest() {
        var calls = 0
        val gateway = object : NoNetworkGateway() {
            override fun learning(term: io.github.chlwhdtn03.data.Lms.Term, compareSubjects: Boolean,
                isAuthorized: () -> Boolean, completion: (LmsSubjectsResult) -> Unit) {
                assertEquals(5, term.id)
                assertTrue(compareSubjects)
                assertTrue(isAuthorized())
                calls++
                completion(LmsSubjectsResult(true))
            }
        }
        var result: LearningRemoteResult? = null
        val source = LmsLearningRemoteDataSource(gateway, { true })
        source.fetch(5, LearningQuery.SUBJECTS_COMPARISON, { true }) { result = it }
        assertEquals(1, calls)
        assertNull(result?.failure)
        val offline = LmsLearningRemoteDataSource(gateway, { false })
        offline.fetch(5, LearningQuery.TODO, { true }) { result = it }
        assertEquals(1, calls)
        assertEquals(LearningFailure.NETWORK, result?.failure)
        source.fetch(0, LearningQuery.TODO, { true }) { result = it }
        assertEquals(LearningFailure.SCOPE_MISMATCH, result?.failure)
    }

    private open class NoNetworkGateway : LmsGateway {
        override fun login(id: String, password: String, completion: (io.github.chlwhdtn03.LmsLoginResult) -> Unit) = Unit
        override fun logout(completion: (Boolean) -> Unit) = Unit
        override fun terms(completion: (io.github.chlwhdtn03.LmsTermsResult) -> Unit) = Unit
        override fun timetable(year: String, term: io.github.chlwhdtn03.data.Lms.Semester,
            isAuthorized: () -> Boolean, completion: (io.github.chlwhdtn03.LmsTimetableResult) -> Unit) = Unit
    }
}
