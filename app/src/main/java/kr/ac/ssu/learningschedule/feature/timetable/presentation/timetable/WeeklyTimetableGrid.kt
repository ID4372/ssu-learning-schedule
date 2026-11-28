package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.LocalDate
import kr.ac.ssu.learningschedule.core.ui.text.classroomDisplayText
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.TIMETABLE_ZONE

@Composable
internal fun WeeklyTimetableGrid(
    entries: List<TimetableEntry>,
    onClass: (TimetableClassKey) -> Unit,
    today: DayOfWeek = LocalDate.now(TIMETABLE_ZONE).dayOfWeek
) {
    val palette = timetablePalette()
    // Grow the time scale and lanes with the user's font scale; no tiny overlapping hit areas.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val minuteHeight = 0.8f * scale
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val roomStyle = LocalTextStyle.current.copy(fontSize = 8.5.sp, lineHeight = 11.sp)
    val titleStyle = LocalTextStyle.current.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
    val roomMinima = remember(entries, density, roomStyle, titleStyle, measurer) {
        entries.associateWith { entry ->
            val constraints = Constraints(maxWidth = with(density) { 46.dp.roundToPx() })
            val roomHeight = measurer.measure(classroomDisplayText(entry.roomLabel), style = roomStyle,
                constraints = constraints).size.height
            val titleHeight = measurer.measure(entry.title, style = titleStyle,
                constraints = constraints, maxLines = 2, overflow = TextOverflow.Ellipsis).size.height
            val contentDp = with(density) { (roomHeight + titleHeight).toDp().value }
            (contentDp + 12f) / minuteHeight
        }
    }
    val grid = remember(entries, roomMinima) { weeklyTimetable(entries, roomMinima) } ?: return

    val axisWidth = (24f * scale).dp
    val headerHeight = (30f * scale).dp
    // Short late-night targets may extend below 24:00, but the axis never invents 25:00.
    val bodyMinutes = maxOf(
        grid.endMinute.toFloat(),
        grid.days.flatMap { it.classes }.maxOf { it.end }
    ) - grid.startMinute
    // Keep the final 24:00 label clear of the rounded bottom edge as well.
    val bodyHeight = (bodyMinutes * minuteHeight + 28f * scale).dp
    val totalLanes = grid.days.sumOf { it.lanes }
    val hasExtendedLayout = totalLanes > 5 || grid.days.size > 5

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "주간 반복 수업",
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = "수업 선택 → 상세",
                color = palette.textSecondary,
                fontSize = 11.sp
            )
        }
        if (hasExtendedLayout || scale > 1.15f) {
            Text(
                text = "좌우로 밀어 모든 요일과 겹치는 수업을 확인하세요.",
                color = palette.textSecondary,
                fontSize = 11.sp
            )
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val availableForLanes = (maxWidth - axisWidth - 2.dp).coerceAtLeast(0.dp)
            val minLaneWidth = when {
                hasExtendedLayout || scale > 1.15f -> (116f * scale).dp
                else -> 60.dp
            }
            val fitLaneWidth = if (totalLanes > 0) availableForLanes / totalLanes else minLaneWidth
            val laneWidth = maxOf(minLaneWidth, fitLaneWidth)
            val gridShape = RoundedCornerShape(12.dp)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(gridShape)
                    .border(1.dp, palette.border, gridShape),
                shape = gridShape,
                color = palette.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                ) {
                    // Left time axis column
                    Column(modifier = Modifier.width(axisWidth)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(headerHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "",
                                color = palette.textSecondary,
                                fontSize = 10.sp
                            )
                        }
                        HorizontalDivider(thickness = 1.dp, color = palette.border)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(bodyHeight)
                        ) {
                            for (minute in grid.startMinute..grid.endMinute step 60) {
                                val yOffset = ((minute - grid.startMinute) * minuteHeight).dp
                                if (minute > grid.startMinute) {
                                    HorizontalDivider(
                                        modifier = Modifier.offset(y = yOffset),
                                        thickness = 1.dp,
                                        color = palette.border
                                    )
                                }
                                Text(
                                    text = "%02d".format(minute / 60),
                                    color = palette.textSecondary,
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .offset(y = yOffset + 4.dp)
                                        .padding(horizontal = 4.dp)
                                )
                            }
                        }
                    }

                    // Day columns
                    for (day in grid.days) {
                        val isToday = day.day == today
                        val dayWidth = laneWidth * day.lanes
                        val columnBg = if (isToday) palette.todayColumnBackground else palette.surface

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(headerHeight + 1.dp + bodyHeight)
                                .background(palette.border)
                        )

                        Column(
                            modifier = Modifier
                                .width(dayWidth)
                                .background(columnBg)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(headerHeight),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = day.day.koreanShortDay(),
                                    color = if (isToday) palette.todayHeaderText else palette.textSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                            HorizontalDivider(thickness = 1.dp, color = palette.border)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bodyHeight)
                            ) {
                                for (minute in grid.startMinute..grid.endMinute step 60) {
                                    if (minute > grid.startMinute) {
                                        HorizontalDivider(
                                            modifier = Modifier.offset(y = ((minute - grid.startMinute) * minuteHeight).dp),
                                            thickness = 1.dp,
                                            color = palette.border
                                        )
                                    }
                                }
                                if (day.lanes > 1) {
                                    for (laneIndex in 1 until day.lanes) {
                                        Box(
                                            modifier = Modifier
                                                .offset(x = laneWidth * laneIndex)
                                                .width(1.dp)
                                                .fillMaxHeight()
                                                .background(palette.border.copy(alpha = 0.5f))
                                        )
                                    }
                                }
                                for (block in day.classes) {
                                    key(block.entry.key ?: block) {
                                        val entry = block.entry
                                        val tone = palette.subjectTone(subjectColorIndex(entries, entry))
                                        val blockHeight = ((block.end - block.start) * minuteHeight).dp
                                        val blockShape = RoundedCornerShape(7.dp)
                                        val textRatio = remember(entry.title, entry.roomLabel, laneWidth, blockHeight,
                                            density, measurer, titleStyle, roomStyle) {
                                            val width = with(density) { (laneWidth - 10.dp).roundToPx().coerceAtLeast(1) }
                                            val available = with(density) { (blockHeight - 10.dp).roundToPx().coerceAtLeast(1) }
                                            (0..15).map { 1f - it * 0.04f }.firstOrNull { ratio ->
                                                val title = measurer.measure(entry.title,
                                                    style = titleStyle.copy(fontSize = (10.5f * ratio).sp, lineHeight = (13f * ratio).sp),
                                                    constraints = Constraints(maxWidth = width), maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis)
                                                val room = measurer.measure(classroomDisplayText(entry.roomLabel),
                                                    style = roomStyle.copy(fontSize = (8.5f * ratio).sp, lineHeight = (11f * ratio).sp),
                                                    constraints = Constraints(maxWidth = width))
                                                title.size.height + room.size.height <= available
                                            } ?: 0.4f
                                        }

                                        Surface(
                                            modifier = Modifier
                                                .offset(
                                                    x = laneWidth * block.lane,
                                                    y = ((block.start - grid.startMinute) * minuteHeight).dp
                                                )
                                                .width(laneWidth)
                                                .height(blockHeight)
                                                .padding(1.dp)
                                                .clip(blockShape)
                                                .semantics(mergeDescendants = true) {
                                                    contentDescription = block.sourceEntries.joinToString("; ") { it.description }
                                                }
                                                .clickable(
                                                    enabled = entry.key != null,
                                                    onClickLabel = "수업 상세 보기"
                                                ) {
                                                    entry.key?.let(onClass)
                                                },
                                            shape = blockShape,
                                            color = tone.container,
                                            border = BorderStroke(1.dp, tone.border.copy(alpha = 0.55f))
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = entry.title,
                                                    color = tone.title,
                                                    fontSize = (10.5f * textRatio).sp,
                                                    lineHeight = (13f * textRatio).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 3,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = classroomDisplayText(entry.roomLabel),
                                                    modifier = Modifier.fillMaxWidth(),
                                                    color = tone.meta,
                                                    fontSize = (8.5f * textRatio).sp,
                                                    lineHeight = (11f * textRatio).sp
                                                )
                                            }
                                        }
                                    }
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
internal fun IncompleteTimetableEntries(
    entries: List<TimetableEntry>,
    onClass: (TimetableClassKey) -> Unit
) {
    val incomplete = remember(entries) { entries.filter { it.observation.session == null } }
    if (incomplete.isEmpty()) return
    val palette = timetablePalette()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "그리드에 배치할 수 없는 원본 정보 (${incomplete.size}건)",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = "요일·실제 시각 또는 과목명이 없어 배치하지 못했습니다. 교시로 시각을 추정하지 않습니다.",
            color = palette.textSecondary,
            fontSize = 12.sp
        )
        for (entry in incomplete) {
            val tone = palette.subjectTone(subjectColorIndex(entries, entry))
            val shape = RoundedCornerShape(12.dp)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .semantics(mergeDescendants = true) {
                        contentDescription = entry.description
                    }
                    .clickable(
                        enabled = entry.key != null,
                        onClickLabel = "수업 상세 보기"
                    ) {
                        entry.key?.let(onClass)
                    },
                shape = shape,
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(tone.border)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = entry.title,
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${entry.dayLabel} · ${entry.timeLabel}",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "강의실 ${entry.roomLabel} · ${entry.observation.period?.takeIf(String::isNotBlank) ?: "교시 정보 없음"}",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
    }
}
