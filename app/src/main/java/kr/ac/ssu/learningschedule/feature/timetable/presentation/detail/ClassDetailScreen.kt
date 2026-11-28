package kr.ac.ssu.learningschedule.feature.timetable.presentation.detail

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.ac.ssu.learningschedule.core.platform.browser.ExternalLinkLauncher
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.CourseLink
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.ResolveCourseLinkUseCase
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableIcons
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetablePalette
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableUiState
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.formatTimetableLastSuccess
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.subjectColorIndex
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.timetablePalette
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.consecutiveTimetableClasses

internal data class ClassCourseOption(val id: Int, val name: String)

/** Debug-only preview calls this with no authenticated state. Release uses the live overload. */
@Composable
internal fun ClassDetailScreen() {
    PreparationContent("로그인 후 이용 가능 · 선택된 수업 데이터가 없습니다. 과목·요일·시각·강의실 조회는 준비 중입니다. LMS 강좌 주소가 없어 연결할 수 없습니다.")
}

@Composable
internal fun ClassDetailScreen(
    state: TimetableUiState,
    token: String?,
    resolveLink: ResolveCourseLinkUseCase = ResolveCourseLinkUseCase(),
    launchLink: ((CourseLink.Available) -> Boolean)? = null,
    courseOptions: List<ClassCourseOption> = emptyList(),
    openCourse: ((Int?) -> Boolean)? = null,
    refreshCourses: (() -> Unit)? = null
) {
    val palette = timetablePalette()
    val entry = state.detail.takeIf { token != null && state.detailToken == token }
    val displayTime = remember(entry, state.entries) {
        val day = entry?.observation?.session?.dayOfWeek
        val group = if (day == null || entry.key == null) null else consecutiveTimetableClasses(
            state.entries.filter { it.observation.session?.dayOfWeek == day }
        ).firstOrNull { rows -> rows.any { it.key == entry.key } }
        if (group != null && group.size > 1)
            "${group.first().observation.session!!.startTime}–${group.last().observation.session!!.endTime}"
        else entry?.timeLabel
    }
    val context = LocalContext.current
    var launchFailed by remember(entry?.key, token) { mutableStateOf(false) }
    var choosingCourse by remember(entry?.key, token) { mutableStateOf(false) }
    var selectedCourseId by remember(entry?.key, token) { mutableStateOf<Int?>(null) }
    val selectedCourse = courseOptions.singleOrNull { it.id == selectedCourseId }
        ?: courseOptions.singleOrNull()
    val hasCoursePicker = openCourse != null && courseOptions.isNotEmpty()

    if (choosingCourse && entry != null && hasCoursePicker) {
        AlertDialog(
            onDismissRequest = { choosingCourse = false },
            title = { Text("LMS 강좌 선택") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("현재 학기에서 불러온 강좌입니다. 과목명과 분반을 확인해 선택해 주세요.")
                    courseOptions.forEach { course ->
                        TextButton(
                            onClick = {
                                choosingCourse = false
                                selectedCourseId = course.id
                                launchFailed = openCourse?.invoke(course.id) != true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (courseOptions.count { it.name == course.name } > 1)
                                "${course.name} · 강좌 번호 ${course.id}" else course.name)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    choosingCourse = false
                    launchFailed = openCourse?.invoke(null) != true
                }) { Text("학교 LMS 열기") }
            },
            dismissButton = { TextButton(onClick = { choosingCourse = false }) { Text("취소") } }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        if (entry == null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "수업 정보를 불러올 수 없어요",
                        color = palette.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "선택한 수업 데이터가 없거나 변경되었습니다. 시간표로 돌아가 다시 선택해 주세요.",
                        color = palette.textSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            return@Column
        }

        val tone = palette.subjectTone(subjectColorIndex(state.entries, entry))
        val semesterChipLabel = state.scope ?: state.selection.selected?.displayName ?: "학기 정보 없음"
        val lmsTermLabel = state.selection.selected?.displayName?.takeIf {
            it.isNotBlank() && it != semesterChipLabel
        }

        // 1. Subject Color Hero Header Card (Figma V3 S04)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = tone.container,
            border = BorderStroke(1.dp, tone.border)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(7.dp),
                    color = tone.badgeContainer
                ) {
                    Text(
                        text = semesterChipLabel,
                        color = tone.badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Text(
                    text = entry.title,
                    color = tone.title,
                    fontSize = 24.sp,
                    lineHeight = 31.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                val subtitle = buildString {
                    if (entry.professorLabel != null) {
                        append("담당 교수: ${entry.professorLabel}")
                    } else {
                        append("과목명에 포함된 분반 표기만 표시합니다. 별도 분반·교수 정보는 확인되지 않았습니다.")
                    }
                    if (lmsTermLabel != null) {
                        append(" · $lmsTermLabel")
                    }
                }
                Text(
                    text = subtitle,
                    color = tone.meta,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
        }

        // 2. Class Information Card (Figma V3 S04)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "수업 정보",
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    DetailInfoRow(
                        palette = palette,
                        icon = TimetableIcons.Calendar,
                        label = "수업 요일",
                        value = "매주 반복 · ${entry.dayLabel}"
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    DetailInfoRow(
                        palette = palette,
                        icon = TimetableIcons.Clock,
                        label = "수업 시간",
                        value = displayTime ?: entry.timeLabel,
                        supporting = "교시: ${entry.observation.period?.takeIf(String::isNotBlank) ?: "정보 없음"} · " +
                            "교시 원문 시각: ${entry.observation.periodTime?.takeIf(String::isNotBlank) ?: "정보 없음"}"
                    )
                    HorizontalDivider(thickness = 1.dp, color = palette.border)
                    DetailInfoRow(
                        palette = palette,
                        icon = TimetableIcons.Location,
                        label = "강의실",
                        value = "강의실: ${entry.roomLabel}"
                    )
                }
            }

            if (entry.observation.session == null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = palette.warningContainer
                ) {
                    Text(
                        text = "원본 정보가 불완전해 주간 그리드에 배치하지 못한 관찰값입니다.",
                        color = palette.onWarningContainer,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }

        // 3. LMS Course Link Card (Figma V3 S04)
        val link = resolveLink(entry.observation.session?.subject ?: entry.observation.subject)
        val linkAvailable = link is CourseLink.Available
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "LMS 강좌",
                color = palette.textPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "학교 LMS",
                            color = palette.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (linkAvailable) "연결 가능" else if (selectedCourse != null) "과목명 일치" else if (hasCoursePicker) "분반 확인 필요" else "일치하는 강좌 없음",
                            color = if (linkAvailable) palette.accent else palette.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Button(
                        onClick = {
                            if (link is CourseLink.Available) {
                                launchFailed = !(launchLink?.invoke(link)
                                    ?: ExternalLinkLauncher(context).open(link.url))
                            } else if (selectedCourse != null) {
                                launchFailed = openCourse?.invoke(selectedCourse.id) != true
                            } else if (hasCoursePicker) {
                                choosingCourse = true
                            } else {
                                refreshCourses?.invoke()
                            }
                        },
                        enabled = linkAvailable || selectedCourse != null || hasCoursePicker || refreshCourses != null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = palette.onAccent,
                            disabledContainerColor = palette.disabledContainer,
                            disabledContentColor = palette.disabledText
                        )
                    ) {
                        Text(
                            text = if (linkAvailable || selectedCourse != null || openCourse == null) "LMS 강좌 바로가기"
                                else if (hasCoursePicker) "분반 선택해서 열기" else "LMS 강좌 다시 확인",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    if (link is CourseLink.Unavailable) {
                        Text(
                            text = if (selectedCourse != null) "열 강좌: ${selectedCourse.name}"
                                else if (hasCoursePicker) "같은 과목의 강좌가 여러 개입니다. 분반을 확인해 한 번 선택해 주세요."
                                else if (openCourse != null) "현재 학기에서 이 과목과 일치하는 LMS 강좌를 확인하지 못했습니다."
                                else link.reason,
                            color = palette.textSecondary,
                            fontSize = 11.5.sp
                        )
                    }
                    if (launchFailed) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = palette.errorContainer
                        ) {
                            Text(
                                text = "외부 브라우저를 열 수 없습니다. 설치된 브라우저를 확인해 주세요.",
                                color = palette.onErrorContainer,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Text(
                        text = "외부 브라우저에서는 LMS 로그인이 다시 필요할 수 있습니다.",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }

        // 4. Recurring Schedule & Source Metadata Card (Figma V3 S04)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.border)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "매주 반복되는 수업 일정입니다.",
                    color = palette.textPrimary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "요일은 API 해석값이며 공식 u-SAINT 원본 대조가 필요합니다. 특정 날짜의 휴강·보강을 나타내지 않습니다.",
                    color = palette.textSecondary,
                    fontSize = 11.5.sp
                )
                state.lastSuccess?.let {
                    Text(
                        text = formatTimetableLastSuccess(it),
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
                if (state.message.isNotBlank()) {
                    Text(
                        text = state.message,
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailInfoRow(
    palette: TimetablePalette,
    icon: ImageVector,
    label: String,
    value: String,
    supporting: String? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(palette.accentContainer, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.onAccentContainer,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = palette.textSecondary,
                fontSize = 11.sp
            )
            Text(
                text = value,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            if (supporting != null) {
                Text(
                    text = supporting,
                    color = palette.textSecondary,
                    fontSize = 11.5.sp
                )
            }
        }
    }
}
