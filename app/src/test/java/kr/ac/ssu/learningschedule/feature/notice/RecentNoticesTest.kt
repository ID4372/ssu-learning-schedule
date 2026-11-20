package kr.ac.ssu.learningschedule.feature.notice

import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kr.ac.ssu.learningschedule.app.home.presentation.RecentNoticesViewModel
import kr.ac.ssu.learningschedule.core.domain.model.*
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*
import kr.ac.ssu.learningschedule.feature.notice.presentation.list.NoticeListViewModel
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecentNoticesTest {
    private class Repository : NoticeRepository {
        val snapshots = mutableMapOf<NoticeScope, MutableStateFlow<NoticeSnapshot>>()
        val requests = mutableListOf<NoticeScope>()
        var pending: CompletableDeferred<Unit>? = null
        override fun observe(scope: NoticeScope) = snapshots.getOrPut(scope) { MutableStateFlow(NoticeSnapshot(scope)) }
        override suspend fun refresh(scope: NoticeScope) { requests.add(scope); pending?.await() }
        override fun fetch(scope: NoticeScope): Flow<NoticeResult> = error("cache must be reused")
        override suspend fun fetchCategories() = NoticeCategoriesResult(NoticeStatus.SUCCESS,
            listOf(AvailableNoticeCategory("academic", NoticeCategory("학사"))))
    }
    private fun row(id: String, day: Int) = IdentifiedNotice(
        NoticeKey("scatch.ssu.ac.kr", "팀", "https://scatch.ssu.ac.kr/$id"),
        Notice("동일 제목", LocalDate.of(2026, 11, day), source = "팀",
            originalUrl = "https://scatch.ssu.ac.kr/$id", categories = setOf(NoticeCategory("학사"))))

    @Test fun homeSharesAllScopeCacheButNeverS07CategoryAndKeepsFailureMetadata() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo = Repository()
        val home = RecentNoticesViewModel(repo)
        val list = NoticeListViewModel(repo)
        try {
            runCurrent()
            val rows = listOf(row("old", 1), row("new", 20), row("tie", 20))
            val success = NoticeSnapshot(NoticeScope(), rows, succeededAt = Instant.EPOCH, status = NoticeStatus.SUCCESS)
            repo.observe(NoticeScope()).value = success
            runCurrent()
            assertEquals(listOf(rows[1], rows[2], rows[0]), home.uiState.value.notices)
            assertEquals(list.uiState.value.notices, home.uiState.value.notices)
            list.selectCategory("academic"); runCurrent()
            repo.observe(NoticeScope(1, "academic")).value = NoticeSnapshot(NoticeScope(1, "academic"), status = NoticeStatus.EMPTY)
            runCurrent()
            assertEquals(NoticeScope(), home.uiState.value.scope)
            assertEquals(3, home.uiState.value.notices.size)
            repo.observe(NoticeScope()).value = success.copy(status = NoticeStatus.NETWORK_ERROR)
            runCurrent()
            assertEquals(Instant.EPOCH, home.uiState.value.succeededAt)
            assertEquals(3, home.uiState.value.notices.size)
            repo.observe(NoticeScope()).value = success.copy(notices = emptyList(), status = NoticeStatus.EMPTY)
            runCurrent()
            assertTrue(home.uiState.value.notices.isEmpty())
        } finally { home.viewModelScope.cancel(); list.viewModelScope.cancel(); Dispatchers.resetMain() }
    }

    @Test fun duplicateRefreshIsSuppressedAndLeavingCancelsPendingWork() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repo = Repository().apply { pending = CompletableDeferred() }
        val home = RecentNoticesViewModel(repo)
        try {
            runCurrent(); home.refresh(); runCurrent()
            assertEquals(listOf(NoticeScope()), repo.requests)
            home.viewModelScope.cancel(); runCurrent()
            repo.observe(NoticeScope()).value = NoticeSnapshot(NoticeScope(), listOf(row("late", 20)))
            runCurrent()
            assertTrue(home.uiState.value.notices.isEmpty())
        } finally { home.viewModelScope.cancel(); Dispatchers.resetMain() }
    }
}
