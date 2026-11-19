package kr.ac.ssu.learningschedule.feature.notice

import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import androidx.lifecycle.viewModelScope
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoticeFilterSortTest {
    private val now = Instant.parse("2026-11-20T00:00:00Z")
    private val sorter = FilterAndSortNoticesUseCase()
    private fun row(id: String, date: String = "2026-11-19", due: Instant? = null) =
        IdentifiedNotice(NoticeKey("scatch.ssu.ac.kr", "팀", "https://scatch.ssu.ac.kr/$id"),
            Notice(id, LocalDate.parse(date), due, "팀", "https://scatch.ssu.ac.kr/$id",
                setOf(NoticeCategory("학사"), NoticeCategory("장학"))))

    @Test fun postedDateDescendingPreservesSourceOrderOnTiesAndOriginalValues() {
        val rows = listOf(row("old", "2026-01-01"), row("b"), row("a"))
        val before = rows.toList()
        assertEquals(listOf(rows[1], rows[2], rows[0]), sorter(rows))
        assertEquals(before, rows)
        assertTrue(rows.all { it.notice.dueAt == null })
    }
    @Test fun manyToManyDoesNotDuplicateIdentity() {
        val a = row("a")
        assertEquals(listOf(a), sorter(listOf(a, a)))
    }
    @Test fun syntheticUpcomingNearestFirstThenExpiredThenUnknown() {
        val far = row("far", due = now.plusSeconds(100))
        val near = row("near", due = now.plusSeconds(1))
        val old = row("old", due = now.minusSeconds(100))
        val recent = row("recent", due = now.minusSeconds(1))
        val unknown = row("unknown", "2099-01-01")
        assertEquals(listOf(near, far, recent, old, unknown),
            sorter(listOf(unknown, old, far, recent, near), NoticeSort.DEADLINE, now))
        assertEquals(DeadlineGroup.EXPIRED, sorter.deadlineGroup(old, now))
        assertEquals(DeadlineGroup.UNKNOWN, sorter.deadlineGroup(unknown, now))
    }
    @Test fun exactNowUpcomingAndInstantBoundaryIndependentOfKstDate() {
        val boundary = row("boundary", due = Instant.parse("2026-11-20T09:00:00+09:00"))
        assertEquals(DeadlineGroup.UPCOMING, sorter.deadlineGroup(boundary, now))
        assertEquals(DeadlineGroup.EXPIRED, sorter.deadlineGroup(boundary, now.plusNanos(1)))
    }
    @Test fun deadlineTiesUsePostedThenSourceOrdinal() {
        val a = row("a", due = now)
        val b = row("b", due = now)
        val old = row("old", "2026-01-01", now)
        assertEquals(listOf(a,b,old), sorter(listOf(old,a,b), NoticeSort.DEADLINE, now))
    }
    @Test fun noDeadlineUsesPostedDatesWithoutInventingDeadline() {
        val rows = listOf(row("old", "2026-01-01"), row("new"))
        assertEquals(rows.reversed(), sorter(rows, NoticeSort.DEADLINE, now))
        assertTrue(rows.all { sorter.deadlineGroup(it, now) == DeadlineGroup.UNKNOWN })
    }

    private class FakeRepository : NoticeRepository {
        val categories = listOf(AvailableNoticeCategory("academic-slug", NoticeCategory("학사 표시명")),
            AvailableNoticeCategory("scholarship-slug", NoticeCategory("장학")))
        var categoryResult = NoticeCategoriesResult(NoticeStatus.SUCCESS, categories)
        val states = mutableMapOf<NoticeScope, MutableStateFlow<NoticeSnapshot>>()
        val requests = mutableListOf<NoticeScope>()
        val gates = mutableMapOf<NoticeScope, CompletableDeferred<Unit>>()
        val responses = mutableMapOf<NoticeScope, NoticeSnapshot>()
        fun state(scope: NoticeScope) = states.getOrPut(scope) { MutableStateFlow(NoticeSnapshot(scope)) }
        override fun observe(scope: NoticeScope) = state(scope)
        override suspend fun refresh(scope: NoticeScope) { requests.add(scope); gates[scope]?.await(); responses[scope]?.let { state(scope).value = it } }
        override suspend fun fetchCategories() = categoryResult
        override fun fetch(scope: NoticeScope): Flow<NoticeResult> = error("Not used by S07")
    }
    private fun vmTest(block: suspend TestScope.(FakeRepository, NoticeListViewModel) -> Unit) = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo = FakeRepository()
        val model = NoticeListViewModel(repo)
        try { runCurrent(); block(repo, model) }
        finally { model.viewModelScope.cancel(); Dispatchers.resetMain() }
    }
    @Test fun initialAllAndVerifiedSlugRatherThanLabel() = vmTest { repo, model ->
        assertEquals(listOf(NoticeScope()), repo.requests)
        model.selectCategory("academic-slug"); runCurrent()
        assertEquals(NoticeScope(1,"academic-slug"), repo.requests.last())
        assertEquals("학사 표시명", model.uiState.value.categoryName)
        model.selectCategory("학사 표시명"); runCurrent()
        assertEquals(2, repo.requests.size)
    }
    @Test fun sameCategoryReselectDoesNotRequestAgainAndRefreshUsesCurrentScope() = vmTest { repo, model ->
        model.selectCategory("academic-slug"); runCurrent()
        model.selectCategory("academic-slug"); runCurrent()
        assertEquals(2, repo.requests.size)
        model.refresh(); runCurrent()
        assertEquals(NoticeScope(category="academic-slug"),repo.requests.last())
        assertEquals(3, repo.requests.size)
    }
    @Test fun allCategoryAllRestoresItsOwnCacheAndSuccessTime() = vmTest { repo, model ->
        val all = NoticeScope()
        val category = NoticeScope(category="academic-slug")
        repo.state(all).value = NoticeSnapshot(all,listOf(row("all")),succeededAt=now)
        repo.state(category).value = NoticeSnapshot(category,listOf(row("category")),succeededAt=now.minusSeconds(100))
        runCurrent()
        model.selectCategory(category.category)
        assertTrue(model.uiState.value.notices.isEmpty())
        assertNull(model.uiState.value.snapshot.succeededAt)
        runCurrent()
        assertEquals("category",model.uiState.value.notices.single().notice.title)
        assertEquals(now.minusSeconds(100),model.uiState.value.snapshot.succeededAt)
        model.selectCategory(null); runCurrent()
        assertEquals("all",model.uiState.value.notices.single().notice.title)
        assertEquals(now,model.uiState.value.snapshot.succeededAt)
    }
    @Test fun rapidSwitchAndReverseArrivalNeverDisplayOldScope() = vmTest { repo, model ->
        val academic = NoticeScope(category="academic-slug")
        val scholarship = NoticeScope(category="scholarship-slug")
        repo.gates[academic] = CompletableDeferred()
        repo.gates[scholarship] = CompletableDeferred()
        repo.responses[academic] = NoticeSnapshot(academic,listOf(row("late academic")))
        repo.responses[scholarship] = NoticeSnapshot(scholarship,listOf(row("late scholarship")))
        model.selectCategory(academic.category); runCurrent()
        model.selectCategory(scholarship.category); runCurrent()
        model.selectCategory(null); runCurrent()
        repo.gates[scholarship]!!.complete(Unit); runCurrent()
        assertEquals(NoticeScope(),model.uiState.value.snapshot.scope)
        repo.gates[academic]!!.complete(Unit)
        runCurrent()
        assertEquals(NoticeScope(),model.uiState.value.snapshot.scope)
        assertTrue(model.uiState.value.notices.isEmpty())
    }
    @Test fun categoryFailureDoesNotBlockAllOrChangeListStatus() = vmTest { repo, model ->
        repo.categoryResult = NoticeCategoriesResult(NoticeStatus.NETWORK_ERROR)
        model.retryCategories(); runCurrent()
        assertEquals(NoticeStatus.NETWORK_ERROR,model.uiState.value.categoriesStatus)
        assertNull(model.uiState.value.snapshot.status)
        assertEquals(listOf(NoticeScope()),repo.requests)
    }
    @Test fun listFailureKeepsCurrentCacheAndNormalZeroDiffersFromUnqueried() = vmTest { repo, model ->
        assertNull(model.uiState.value.snapshot.status)
        val scope = NoticeScope()
        repo.state(scope).value = NoticeSnapshot(scope,listOf(row("cached")),succeededAt=now,status=NoticeStatus.NETWORK_ERROR)
        runCurrent()
        assertEquals("cached",model.uiState.value.notices.single().notice.title)
        assertEquals(now,model.uiState.value.snapshot.succeededAt)
        repo.state(scope).value = NoticeSnapshot(scope,succeededAt=now,status=NoticeStatus.EMPTY)
        runCurrent()
        assertTrue(model.uiState.value.notices.isEmpty())
        assertEquals(NoticeStatus.EMPTY,model.uiState.value.snapshot.status)
    }
    @Test fun sortsOnlyCurrentScopeAndDoesNotModifyRepositoryOrder() = vmTest { repo, model ->
        val scope = NoticeScope()
        val rows = listOf(row("old","2026-01-01"),row("new"))
        repo.state(scope).value = NoticeSnapshot(scope,rows)
        repo.state(NoticeScope(page=2)).value = NoticeSnapshot(NoticeScope(page=2),listOf(row("not fetched", "2099-01-01")))
        runCurrent()
        assertEquals(rows.reversed(),model.uiState.value.notices)
        assertEquals(rows,repo.state(scope).value.notices)
        assertEquals(NoticeSort.POSTED_DATE,model.uiState.value.sort)
    }
    @Test fun returningWhileRequestActiveDoesNotDuplicateIt() = vmTest { repo, model ->
        val scope = NoticeScope(category="academic-slug")
        repo.gates[scope] = CompletableDeferred()
        model.selectCategory(scope.category); runCurrent()
        model.selectCategory(null); runCurrent()
        model.selectCategory(scope.category); runCurrent()
        assertEquals(1,repo.requests.count { it == scope })
        repo.gates[scope]!!.complete(Unit); runCurrent()
    }
    @Test fun newViewModelStartsAllWithoutRestoringPreference() = vmTest { repo, model ->
        model.selectCategory("academic-slug"); runCurrent()
        val next = NoticeListViewModel(repo)
        try { runCurrent(); assertNull(next.uiState.value.selectedCategory) }
        finally { next.viewModelScope.cancel() }
    }
}
