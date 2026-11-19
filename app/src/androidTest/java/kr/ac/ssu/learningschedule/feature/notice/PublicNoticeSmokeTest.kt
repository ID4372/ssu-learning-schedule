package kr.ac.ssu.learningschedule.feature.notice

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import kr.ac.ssu.learningschedule.core.integration.notice.PublicNoticeClient
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.data.repository.NoticeRepositoryImpl
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeStatus

/** Explicit opt-in; normal JVM/device regression tests never depend on public server availability. */
class PublicNoticeSmokeTest {
    @Test fun publicCategoriesAndFirstPage() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("noticeLiveSmoke") == "true")
        PublicNoticeClient().use { client ->
            val repository = NoticeRepositoryImpl(NoticeRemoteDataSource(client))
            val categories = repository.fetchCategories()
            assertEquals(NoticeStatus.SUCCESS, categories.status)
            assertTrue(categories.categories.isNotEmpty())
            val page = repository.fetch().toList().last()
            assertTrue("Public list status: ${page.status}; HTTP ${page.httpStatus}",
                page.status == NoticeStatus.SUCCESS || page.status == NoticeStatus.EMPTY)
            assertEquals(1, page.page!!.currentPage)
            assertTrue(page.notices.all { it.notice.dueAt == null })
        }
    }
}
