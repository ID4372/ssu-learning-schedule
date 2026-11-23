package kr.ac.ssu.learningschedule.feature.learning.presentation.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.util.UUID
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthSession
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.domain.usecase.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.*

enum class LearningOrigin { HOME, LEARNING }

/** A process-local selection handle; the source key is never a title, URL or list ordinal. */
class LearningDetailSelection(val token: String, val session: AuthSession, val termId: Int,
    val generation: Long, val query: LearningQuery, val courseId: Int, val sourceKey: String,
    val origin: LearningOrigin) {
    override fun toString() = "LearningDetailSelection(redacted)"
}

class LearningDetailUiState(val selection: LearningDetailSelection? = null,
    val entry: LearningEntry? = null, val snapshot: LearningState = LearningState(),
    val message: String = "선택한 학습 항목이 없습니다.", val canRefresh: Boolean = false,
    val link: LearningItemLink = LearningItemLink.Unavailable("학습 항목을 선택해 주세요."),
    val semesterLabel: String? = null, val now: Instant = Instant.EPOCH)

internal fun validLearningIdentity(entry: LearningEntry): Boolean {
    val parts = entry.sourceKey?.split(':') ?: return false
    if (entry.courseId <= 0 || parts.size != 2 || parts[1].toIntOrNull()?.let { it > 0 } != true) return false
    return if (entry.item.itemType == LearningItemType.ASSIGNMENT) parts[0] == "assignment"
        else parts[0] in setOf("module-item", "component")
}

/** Use raw snapshot membership, independent of list filters, and recheck scope synchronously. */
internal fun learningDetailState(current: LearningListUiState, selected: LearningDetailSelection?): LearningDetailUiState {
    if (selected == null) return LearningDetailUiState(message = "선택한 학습 항목이 없습니다. 목록에서 다시 선택해 주세요.")
    val scope = current.selection
    if (!current.canQuery || scope.session != selected.session || scope.selected?.lmsTermId != selected.termId ||
        scope.selectionGeneration != selected.generation) {
        return LearningDetailUiState(selected, message = if (current.expired) "로그인이 만료되었습니다. 다시 로그인해 주세요."
            else "조회 범위가 변경되었습니다. 로그인·학기를 확인한 뒤 다시 선택해 주세요.")
    }
    val snapshot = current.snapshot
    if (snapshot.context == null || snapshot.query != selected.query) {
        val pendingSame = current.pendingQuery == selected.query
        return LearningDetailUiState(
            selected,
            message = if (pendingSame) "${learningQueryLabel(selected.query)} 조회 대기 중입니다. 현재 조회가 끝나면 자동으로 실행됩니다."
                else "선택한 조회 범위의 학습 항목을 다시 조회해 주세요.",
            canRefresh = !pendingSame
        )
    }
    val entry = snapshot.entries.singleOrNull { it.courseId == selected.courseId && it.sourceKey == selected.sourceKey }
        ?.takeIf(::validLearningIdentity)
    val message = when {
        snapshot.status == LearningStatus.LOADING -> "학습 항목 조회 중"
        snapshot.status == LearningStatus.FAILED -> "갱신하지 못했습니다. 이전 조회 정보가 있으면 표시합니다."
        snapshot.status == LearningStatus.PARTIAL -> "일부 조회 실패 또는 원본 정보 불완전 · 이전 정보가 포함될 수 있습니다."
        entry == null -> "현재 조회 범위에서 항목을 찾을 수 없습니다. 목록에서 다시 선택해 주세요."
        snapshot.isFromCache -> "저장된 캐시 표시 중 · 현재 원본과 다를 수 있습니다."
        else -> "조회 이후 변경될 수 있습니다. 정확한 정보는 LMS에서 확인해 주세요."
    }
    // Conflict counts do not survive Room reconstruction. A later failure may also retain
    // a previously partial payload. Only a complete successful snapshot proves link eligibility.
    val link = if (snapshot.status != LearningStatus.READY || snapshot.duplicateItems > 0 && snapshot.rejectedItems > 0) {
        LearningItemLink.Unavailable("원본 항목 정보를 확인 중이거나 조회가 불완전하여 연결할 수 없습니다. 다시 조회해 주세요.")
    } else ResolveLearningItemLinkUseCase()(entry)
    return LearningDetailUiState(selected, entry, snapshot, message,
        snapshot.status != LearningStatus.LOADING, link,
        semesterLabel = scope.selected.displayName, now = current.now)
}

class LearningDetailViewModel(private val list: LearningListViewModel,
    private val saved: SavedStateHandle = SavedStateHandle()) : ViewModel() {
    private val selected = MutableStateFlow<LearningDetailSelection?>(null)
    val uiState = combine(list.uiState, selected) { _, choice -> learningDetailState(list.currentState(), choice) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LearningDetailUiState())

    fun currentState(token: String?): LearningDetailUiState {
        val choice = selected.value?.takeIf { it.token == token }
        return learningDetailState(list.currentState(), choice)
    }

    fun select(entry: LearningEntry, origin: LearningOrigin): String? {
        val current = list.currentState()
        if (!current.canQuery || !validLearningIdentity(entry) ||
            current.snapshot.entries.singleOrNull { it.courseId == entry.courseId && it.sourceKey == entry.sourceKey } !== entry) return null
        val scope = current.selection
        val choice = LearningDetailSelection(UUID.randomUUID().toString(), requireNotNull(scope.session),
            requireNotNull(scope.selected?.lmsTermId), scope.selectionGeneration, current.snapshot.query,
            entry.courseId, requireNotNull(entry.sourceKey), origin)
        selected.value = choice
        saved["owner"] = owner(choice.session)
        saved["term"] = choice.termId
        saved["query"] = choice.query.name
        saved["course"] = choice.courseId
        saved["key"] = choice.sourceKey
        saved["origin"] = choice.origin.name
        return choice.token
    }

    /** Saved keys are a navigation request, never an authentication grant or a cached item.
     * A new login must finish loading the same account/term before a new token is issued.
     * An explicit semester change invalidates the old request, even in A -> B -> A.
     */
    fun restore(): String? {
        val current = list.currentState()
        if (!current.canQuery) return null
        val session = current.selection.session ?: return null
        val previous = selected.value
        if (previous?.session == session) {
            if (previous.generation != current.selection.selectionGeneration) clear()
            return null
        }
        val pendingOwner = saved.get<String>("owner") ?: return null
        if (pendingOwner != owner(session) || saved.get<Int>("term") != current.selection.selected?.lmsTermId) {
            clear()
            return null
        }
        if (saved.get<String>("query") != current.snapshot.query.name) return null
        if (current.snapshot.context == null) return null
        val course = saved.get<Int>("course")?.takeIf { it > 0 } ?: return null
        val key = saved.get<String>("key") ?: return null
        val parts = key.split(':')
        if (parts.size != 2 || parts[0] !in setOf("assignment", "module-item", "component") ||
            parts[1].toIntOrNull()?.let { it > 0 } != true) {
            clear()
            return null
        }
        val origin = LearningOrigin.entries.firstOrNull { it.name == saved.get<String>("origin") } ?: return null
        val choice = LearningDetailSelection(UUID.randomUUID().toString(), session,
            requireNotNull(current.selection.selected?.lmsTermId), current.selection.selectionGeneration,
            current.snapshot.query, course, key, origin)
        selected.value = choice
        return choice.token
    }

    fun pendingQuery(): LearningQuery? {
        val current = list.currentState()
        val session = current.selection.session ?: return null
        if (!current.canQuery || selected.value?.session == session || saved.get<String>("owner") != owner(session) ||
            saved.get<Int>("term") != current.selection.selected?.lmsTermId) return null
        return LearningQuery.entries.firstOrNull { it.name == saved.get<String>("query") }
    }

    /** A comparison query is expensive; restore it only after an explicit user action. */
    fun refreshPending() { pendingQuery()?.let(list::refresh) }

    private fun owner(session: AuthSession): String = MessageDigest.getInstance("SHA-256")
        .digest(session.studentNumber.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    /** Resolve immediately on click. Never queue a URL across logout/semester changes. */
    fun linkForClick(token: String?): LearningItemLink = currentState(token).link

    fun refresh(token: String?) {
        val state = currentState(token)
        if (state.canRefresh) state.selection?.let { list.refresh(it.query) }
    }

    fun clear() { selected.value = null; saved.keys().forEach { saved.remove<Any?>(it) } }
}
