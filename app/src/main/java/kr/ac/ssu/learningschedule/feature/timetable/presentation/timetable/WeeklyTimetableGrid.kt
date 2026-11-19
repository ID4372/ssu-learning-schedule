package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun WeeklyTimetableGrid(entries: List<TimetableEntry>, onClass: (TimetableClassKey) -> Unit) {
    val grid = remember(entries) { weeklyTimetable(entries) } ?: return
    // Grow the time scale and lanes with the user's font scale; no tiny overlapping hit areas.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val minuteHeight = 2f * scale
    val laneWidth = 168f * scale
    val axisWidth = 64.dp
    // Short late-night targets may extend below 24:00, but the axis never invents 25:00.
    val bodyMinutes = maxOf(grid.endMinute.toFloat(), grid.days.flatMap { it.classes }.maxOf { it.end }) - grid.startMinute
    Text("주간 반복 수업 · 좌우로 밀어 모든 요일과 겹치는 수업을 확인하세요.")
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        Column(Modifier.width(axisWidth)) {
            Text("시각", Modifier.height(40.dp))
            Box(Modifier.height((bodyMinutes * minuteHeight + 28).dp)) {
                for (minute in grid.startMinute..grid.endMinute step 60) {
                    Text("%02d:00".format(minute / 60),
                        Modifier.offset(y = ((minute - grid.startMinute) * minuteHeight).dp),
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        for (day in grid.days) {
            Column(Modifier.width((laneWidth * day.lanes).dp)) {
                Text(day.day.koreanDay(), Modifier.height(40.dp).padding(horizontal = 8.dp),
                    style = MaterialTheme.typography.titleSmall)
                Box(Modifier.fillMaxWidth().height((bodyMinutes * minuteHeight + 28).dp)) {
                    for (minute in grid.startMinute..grid.endMinute step 60) {
                        HorizontalDivider(Modifier.offset(y = ((minute - grid.startMinute) * minuteHeight).dp))
                    }
                    for (block in day.classes) {
                        key(block.entry.key ?: block) {
                            val entry = block.entry
                            Card(
                                modifier = Modifier.offset(x = (block.lane * laneWidth).dp,
                                    y = ((block.start - grid.startMinute) * minuteHeight).dp)
                                    .width(laneWidth.dp).height(((block.end - block.start) * minuteHeight).dp)
                                    .padding(2.dp)
                                    .semantics(mergeDescendants = true) { contentDescription = entry.description }
                                    .clickable(enabled = entry.key != null, onClickLabel = "수업 상세 보기") {
                                        entry.key?.let(onClass)
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Column(Modifier.padding(8.dp)) {
                                    Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelLarge)
                                    Text(entry.timeLabel, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                                    Text("강의실 ${entry.roomLabel}", maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun IncompleteTimetableEntries(entries: List<TimetableEntry>, onClass: (TimetableClassKey) -> Unit) {
    val incomplete = remember(entries) { entries.filter { it.observation.session == null } }
    if (incomplete.isEmpty()) return
    Text("그리드에 배치할 수 없는 원본 정보 (${incomplete.size}건)", style = MaterialTheme.typography.titleMedium)
    Text("요일·실제 시각 또는 과목명이 없어 배치하지 못했습니다. 교시로 시각을 추정하지 않습니다.")
    for (entry in incomplete) {
        OutlinedCard(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
            contentDescription = entry.description
        }.clickable(enabled = entry.key != null) { entry.key?.let(onClass) }) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(entry.title)
                Text("${entry.dayLabel} · ${entry.timeLabel}")
                Text("강의실 ${entry.roomLabel} · ${entry.observation.period?.takeIf(String::isNotBlank) ?: "교시 정보 없음"}")
            }
        }
    }
}
