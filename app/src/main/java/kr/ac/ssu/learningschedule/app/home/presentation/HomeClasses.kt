package kr.ac.ssu.learningschedule.app.home.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.*

/** Lifecycle scoped: re-entry/resume reads the clock, leaving RESUMED cancels the wait.
 * Clock is injectable; no timer writes to Room or drives repository refreshes.
 */
@Composable
internal fun HomeClasses(state: TimetableUiState, onClass: (TimetableClassKey) -> Unit,
    clock: Clock = Clock.systemUTC()) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(clock.instant(), state.entries, lifecycle, clock) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val instant = clock.instant()
                value = instant
                delay(Duration.between(instant, nextClassBoundary(state.entries, instant)).toMillis().coerceAtLeast(1))
            }
        }
    }
    HomeClassCards(state, now, onClass)
}

@Composable
internal fun HomeClassCards(state: TimetableUiState, now: Instant, onClass: (TimetableClassKey) -> Unit) {
    Text("API 해석 시간표 기준 · 공식 u-SAINT 대조 필요")
    if (!state.hasSnapshot) {
        Text("현재·다음 수업을 판단할 시간표가 없습니다. 시간표 조회 상태를 확인해 주세요.")
        return
    }
    val classes = currentNextClasses(state.entries, now)
    ClassGroup("현재 수업", "현재 수업 없음", classes.current, onClass)
    ClassGroup("다음 수업", "오늘 남은 수업 없음", classes.next, onClass)
    if (state.entries.any { it.observation.session == null }) {
        Text("요일·시각이 불완전한 원본은 현재·다음 수업 계산에서 제외했습니다.")
    }
}

@Composable
private fun ClassGroup(title: String, empty: String, entries: List<TimetableEntry>, onClass: (TimetableClassKey) -> Unit) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    if (entries.isEmpty()) Text(empty)
    entries.forEach { entry ->
        Card(onClick = { entry.key?.let(onClass) }, enabled = entry.key != null) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title)
                Text(entry.timeLabel)
                Text("강의실: ${entry.roomLabel}")
            }
        }
    }
}
