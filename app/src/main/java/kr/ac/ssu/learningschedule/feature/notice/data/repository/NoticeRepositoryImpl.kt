package kr.ac.ssu.learningschedule.feature.notice.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kr.ac.ssu.learningschedule.core.integration.notice.NoticeRequest
import kr.ac.ssu.learningschedule.feature.notice.data.mapper.NoticeMapper
import kr.ac.ssu.learningschedule.feature.notice.data.remote.NoticeRemoteDataSource
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class NoticeRepositoryImpl(
    private val remote: NoticeRemoteDataSource,
    private val mapper: NoticeMapper = NoticeMapper()
) : NoticeRepository {
    override fun fetch(scope: NoticeScope): Flow<NoticeResult> = flow {
        emit(NoticeResult(scope, NoticeStatus.LOADING))
        val response = remote.fetch(NoticeRequest.ListPage(scope.page, scope.category))
        val data = response.data
        val result = if (data == null) {
            NoticeResult(scope, requireNotNull(response.failure))
        } else {
            mapper.map(data, scope)
        }
        emit(result.copy(httpStatus = response.httpStatus, retryAfter = response.retryAfter))
    }

    override suspend fun fetchCategories(): NoticeCategoriesResult {
        val response = remote.fetch(NoticeRequest.Categories)
        val data = response.data
        val result = if (data == null) {
            NoticeCategoriesResult(requireNotNull(response.failure))
        } else {
            mapper.mapCategories(data)
        }
        return result.copy(httpStatus = response.httpStatus, retryAfter = response.retryAfter)
    }
}
