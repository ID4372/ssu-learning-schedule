package kr.ac.ssu.learningschedule.app.navigation

import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableClassKey
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkParseResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkValidation

/**
 * Activity `onCreate`/`onNewIntent`에서 전달된 위젯 클릭 이벤트.
 * 동일 항목을 연속 탭해도 StateFlow 동등성으로 유실되지 않도록 단조 증가 시퀀스를 포함한다.
 */
internal data class WidgetDeepLinkEvent(
    val sequence: Long = 0L,
    val result: WidgetDeepLinkParseResult = WidgetDeepLinkParseResult.None
)

internal data class PendingWidgetNavigation(
    val sequence: Long,
    val request: WidgetDeepLinkRequest
)

/**
 * 위젯 탐색 요청의 현재 인증·학기·캐시 검증 결과.
 *
 * 위젯 요청은 권한이 아니라 탐색 의도이며, 매 단계에서 현재 세션·선택 학기·로컬 캐시를
 * 재검증해 통과한 경우에만 기존 ViewModel의 내부 선택 토큰 발급으로 이어진다.
 */
internal sealed interface WidgetDeepLinkResolution {
    data object Pending : WidgetDeepLinkResolution
    data object RequestLearningTodoRefresh : WidgetDeepLinkResolution
    data class OpenClassDetail(val key: TimetableClassKey) : WidgetDeepLinkResolution
    data class OpenLearningDetail(val entry: LearningEntry) : WidgetDeepLinkResolution
    data object OpenLearningList : WidgetDeepLinkResolution
    data object OpenTimetable : WidgetDeepLinkResolution
    data class FallbackToTimetable(val message: String) : WidgetDeepLinkResolution
    data class FallbackToLearning(val message: String) : WidgetDeepLinkResolution
    data class Rejected(val message: String) : WidgetDeepLinkResolution
}

internal object WidgetDeepLinkHandler {
    const val LOGIN_REQUIRED_NOTICE: String = "위젯에서 선택한 항목을 확인하려면 로그인해 주세요."
    const val SEMESTER_REQUIRED_NOTICE: String = "학기를 선택하면 위젯에서 선택한 항목을 확인합니다."
    const val INVALID_REQUEST_NOTICE: String = "위젯에서 전달된 요청 형식이 올바르지 않습니다. 앱에서 항목을 다시 선택해 주세요."
    const val ACCOUNT_MISMATCH_NOTICE: String = "다른 계정으로 로그인되어 이전 위젯 요청을 열 수 없습니다."
    const val SEMESTER_MISMATCH_NOTICE: String = "현재 선택된 학기와 다른 학기의 위젯 항목입니다. 학기를 확인한 뒤 다시 선택해 주세요."
    const val TIMETABLE_SEMESTER_UNBOUND_NOTICE: String = "현재 선택된 학기와 시간표 학기 연결이 일치하지 않습니다. 학기를 확인한 뒤 다시 선택해 주세요."
    const val EXPIRED_SESSION_NOTICE: String = "로그인이 만료되었습니다. 다시 로그인해 주세요."
    const val CLASS_NOT_FOUND_NOTICE: String = "선택한 수업 항목이 변경되었거나 찾을 수 없습니다. 시간표에서 다시 확인해 주세요."
    const val CLASS_AMBIGUOUS_NOTICE: String = "선택한 수업 항목을 유일하게 식별할 수 없습니다. 시간표에서 다시 선택해 주세요."
    const val CLASS_NOT_LOADED_NOTICE: String = "시간표가 아직 조회되지 않았습니다. 시간표에서 새로고침 후 다시 확인해 주세요."
    const val LEARNING_NOT_FOUND_NOTICE: String = "선택한 학습 항목이 변경되었거나 찾을 수 없습니다. 학습 일정에서 다시 확인해 주세요."
    const val LEARNING_AMBIGUOUS_NOTICE: String = "선택한 학습 항목을 유일하게 식별할 수 없습니다. 학습 일정에서 다시 선택해 주세요."
    const val LEARNING_NOT_LOADED_NOTICE: String = "학습 일정이 아직 조회되지 않았습니다. 새로고침 후 다시 확인해 주세요."

    private const val TIMETABLE_NOT_LOADED_MESSAGE = "시간표 미조회"
    private const val TIMETABLE_EMPTY_MESSAGE = "선택한 학기의 시간표 조회 결과가 0건입니다."

    /**
     * 학기 선택 이전 단계에서도 현재 로그인 계정이 위젯 요청의 소유자와 일치하는지 즉시 검증한다.
     * 계정이 다르면 학기를 고르기 전에 요청을 폐기해 이전 계정 문맥이 이어지지 않도록 차단한다.
     */
    fun matchesAccountOwner(
        request: WidgetDeepLinkRequest,
        selection: SemesterSelectionState
    ): Boolean? {
        val session = selection.session ?: return null
        return CacheScope.ownerKey(session.studentNumber) == request.ownerKey
    }

    fun resolve(
        request: WidgetDeepLinkRequest,
        selection: SemesterSelectionState,
        timetableState: TimetableUiState,
        learningState: LearningListUiState,
        cacheWaitTimedOut: Boolean = false
    ): WidgetDeepLinkResolution {
        val session = selection.session ?: return WidgetDeepLinkResolution.Pending
        if (CacheScope.ownerKey(session.studentNumber) != request.ownerKey) {
            return WidgetDeepLinkResolution.Rejected(ACCOUNT_MISMATCH_NOTICE)
        }
        if (selection.isRestoring || selection.isSaving) {
            return WidgetDeepLinkResolution.Pending
        }
        val selectedSemester = selection.selected ?: return WidgetDeepLinkResolution.Pending
        if (selectedSemester.lmsTermId != request.lmsTermId) {
            return WidgetDeepLinkResolution.Rejected(SEMESTER_MISMATCH_NOTICE)
        }

        return when (request) {
            is WidgetDeepLinkRequest.LearningList -> WidgetDeepLinkResolution.OpenLearningList
            is WidgetDeepLinkRequest.Timetable -> WidgetDeepLinkResolution.OpenTimetable
            is WidgetDeepLinkRequest.ClassDetail -> resolveClassDetail(
                request = request,
                selection = selection,
                timetableState = timetableState,
                cacheWaitTimedOut = cacheWaitTimedOut
            )
            is WidgetDeepLinkRequest.LearningDetail -> resolveLearningDetail(
                request = request,
                selection = selection,
                learningState = learningState,
                cacheWaitTimedOut = cacheWaitTimedOut
            )
        }
    }

    private fun resolveClassDetail(
        request: WidgetDeepLinkRequest.ClassDetail,
        selection: SemesterSelectionState,
        timetableState: TimetableUiState,
        cacheWaitTimedOut: Boolean
    ): WidgetDeepLinkResolution {
        val boundSemester = selection.selected?.semester
            ?: return WidgetDeepLinkResolution.Rejected(TIMETABLE_SEMESTER_UNBOUND_NOTICE)
        if (boundSemester.academicYear != request.academicYear || boundSemester.term != request.term) {
            return WidgetDeepLinkResolution.Rejected(SEMESTER_MISMATCH_NOTICE)
        }

        val timetableSynced = timetableState.selection.session == selection.session &&
            timetableState.selection.selected?.lmsTermId == selection.selected.lmsTermId &&
            timetableState.selection.selectionGeneration == selection.selectionGeneration
        if (!timetableSynced) {
            return if (cacheWaitTimedOut) {
                WidgetDeepLinkResolution.FallbackToTimetable(CLASS_NOT_LOADED_NOTICE)
            } else {
                WidgetDeepLinkResolution.Pending
            }
        }

        val matches = timetableState.entries.filter { entry ->
            val key = entry.key
            key != null &&
                key.snapshotId == request.snapshotId &&
                key.observationId == request.observationId
        }
        if (matches.size == 1) {
            val matchedKey = matches[0].key
            if (matchedKey != null) {
                return WidgetDeepLinkResolution.OpenClassDetail(matchedKey)
            }
        }
        if (matches.size > 1) {
            return WidgetDeepLinkResolution.FallbackToTimetable(CLASS_AMBIGUOUS_NOTICE)
        }

        if (timetableState.loading) {
            return WidgetDeepLinkResolution.Pending
        }
        if (!timetableState.hasSnapshot &&
            timetableState.message == TIMETABLE_NOT_LOADED_MESSAGE &&
            !cacheWaitTimedOut
        ) {
            return WidgetDeepLinkResolution.Pending
        }
        if (timetableState.hasSnapshot || timetableState.message == TIMETABLE_EMPTY_MESSAGE) {
            return WidgetDeepLinkResolution.FallbackToTimetable(CLASS_NOT_FOUND_NOTICE)
        }
        return WidgetDeepLinkResolution.FallbackToTimetable(CLASS_NOT_LOADED_NOTICE)
    }

    private fun resolveLearningDetail(
        request: WidgetDeepLinkRequest.LearningDetail,
        selection: SemesterSelectionState,
        learningState: LearningListUiState,
        cacheWaitTimedOut: Boolean
    ): WidgetDeepLinkResolution {
        if (learningState.expired) {
            return WidgetDeepLinkResolution.Rejected(EXPIRED_SESSION_NOTICE)
        }
        val learningSynced = learningState.canQuery &&
            learningState.selection.session == selection.session &&
            learningState.selection.selected?.lmsTermId == selection.selected?.lmsTermId &&
            learningState.selection.selectionGeneration == selection.selectionGeneration
        if (!learningSynced) {
            return if (cacheWaitTimedOut) {
                WidgetDeepLinkResolution.FallbackToLearning(LEARNING_NOT_LOADED_NOTICE)
            } else {
                WidgetDeepLinkResolution.Pending
            }
        }

        val snapshot = learningState.snapshot
        if (snapshot.context != null && snapshot.query != LearningQuery.TODO) {
            return if (learningState.pendingQuery == LearningQuery.TODO) {
                WidgetDeepLinkResolution.Pending
            } else {
                WidgetDeepLinkResolution.RequestLearningTodoRefresh
            }
        }
        if (snapshot.context == null) {
            return if (snapshot.status == LearningStatus.NOT_LOADED && !cacheWaitTimedOut) {
                WidgetDeepLinkResolution.Pending
            } else {
                WidgetDeepLinkResolution.FallbackToLearning(LEARNING_NOT_LOADED_NOTICE)
            }
        }

        val matches = snapshot.entries.filter { entry ->
            entry.courseId == request.courseId && entry.sourceKey == request.sourceKey
        }
        if (matches.size == 1 && hasValidLearningIdentity(matches[0])) {
            return WidgetDeepLinkResolution.OpenLearningDetail(matches[0])
        }
        if (snapshot.status == LearningStatus.LOADING) {
            return WidgetDeepLinkResolution.Pending
        }
        if (matches.size > 1 || (matches.size == 1 && !hasValidLearningIdentity(matches[0]))) {
            return WidgetDeepLinkResolution.FallbackToLearning(LEARNING_AMBIGUOUS_NOTICE)
        }
        if (snapshot.status == LearningStatus.NOT_LOADED && !cacheWaitTimedOut) {
            return WidgetDeepLinkResolution.Pending
        }
        if (snapshot.status == LearningStatus.NOT_LOADED ||
            (snapshot.status == LearningStatus.FAILED && snapshot.entries.isEmpty())
        ) {
            return WidgetDeepLinkResolution.FallbackToLearning(LEARNING_NOT_LOADED_NOTICE)
        }
        return WidgetDeepLinkResolution.FallbackToLearning(LEARNING_NOT_FOUND_NOTICE)
    }

    private fun hasValidLearningIdentity(entry: LearningEntry): Boolean {
        val sourceKey = entry.sourceKey ?: return false
        if (entry.courseId <= 0 || !WidgetDeepLinkValidation.isValidLearningSourceKey(sourceKey)) {
            return false
        }
        val prefix = sourceKey.substringBefore(':')
        return when (entry.item.itemType) {
            LearningItemType.ASSIGNMENT -> prefix == "assignment"
            LearningItemType.VIDEO_LECTURE -> prefix == "module-item" || prefix == "component"
        }
    }
}
