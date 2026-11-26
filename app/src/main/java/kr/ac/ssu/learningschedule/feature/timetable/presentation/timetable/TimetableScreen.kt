package kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.DayOfWeek
import java.time.LocalDate
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterSelectionState
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.safeTimetableDiagnostic
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.TIMETABLE_ZONE

@Composable
internal fun TimetableScreen(onPreviewClass: () -> Unit) {
    PreparationContent("로그인 후 이용 가능 · 선택 학기의 시간표를 아직 조회하지 않았습니다.") {
        OutlinedButton(onClick = onPreviewClass) { Text("수업 상세 미리보기") }
    }
}

@Composable
internal fun LiveTimetableScreen(
    model: TimetableViewModel,
    onClass: (TimetableClassKey) -> Unit = {}
) {
    val state by model.uiState.collectAsStateWithLifecycle()
    TimetableContent(state, model::bind, model::refresh, onClass)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimetableContent(
    state: TimetableUiState,
    onBind: (SemesterSelectionState, String, String) -> Unit,
    onRefresh: () -> Unit,
    onClass: (TimetableClassKey) -> Unit,
    today: DayOfWeek = LocalDate.now(TIMETABLE_ZONE).dayOfWeek
) {
    val palette = timetablePalette()
    val isFailureMessage = remember(state.message) {
        state.message.contains("실패") ||
            state.message.contains("네트워크") ||
            state.message.contains("다르거나") ||
            state.message.contains("오류") || state.message.contains("못했") || state.message.contains("지연")
    }
    val isEmptyResult = !state.loading && state.entries.isEmpty() && state.hasSnapshot && !isFailureMessage

    key(state.selection.session, state.selection.selectionGeneration) {
        var year by remember { mutableStateOf("") }
        var term by remember { mutableStateOf("") }
        var showScopeEditor by remember(state.scope) { mutableStateOf(state.scope == null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top Header: Title + Refresh action (Figma V3 S03)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "주간 시간표",
                    color = palette.textPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                val refreshEnabled = state.scope != null && !state.loading && !state.selection.isSaving
                TextButton(
                    onClick = onRefresh,
                    enabled = refreshEnabled,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = "시간표 새로고침",
                        color = if (refreshEnabled) palette.accent else palette.disabledText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.size(4.dp))
                    Icon(
                        imageVector = TimetableIcons.Refresh,
                        contentDescription = null,
                        tint = if (refreshEnabled) palette.accent else palette.disabledText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Semester Pill + Scope toggle (Figma V3 S03)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = palette.accentContainer
                ) {
                    Text(
                        text = state.scope ?: state.selection.selected?.displayName ?: "미선택",
                        color = palette.onAccentContainer,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                if (state.selection.selected != null) {
                    val toggleShape = RoundedCornerShape(8.dp)
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 40.dp)
                            .clip(toggleShape)
                            .clickable(onClickLabel = "조회 범위 변경") {
                                showScopeEditor = !showScopeEditor
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (showScopeEditor) "조회 범위 닫기" else "조회 범위 변경 ›",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (state.loading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = palette.accent,
                    trackColor = palette.accentContainer
                )
            }

            // Status / Failure / Loading notice banner
            if (isFailureMessage || state.loading || (state.entries.isEmpty() && !isEmptyResult)) {
                val bannerContainer = when {
                    isFailureMessage -> palette.errorContainer
                    state.loading -> palette.infoContainer
                    else -> palette.warningContainer
                }
                val bannerText = when {
                    isFailureMessage -> palette.onErrorContainer
                    state.loading -> palette.onInfoContainer
                    else -> palette.onWarningContainer
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { liveRegion = LiveRegionMode.Polite },
                    shape = RoundedCornerShape(12.dp),
                    color = bannerContainer
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = state.message,
                            color = bannerText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (isFailureMessage && state.entries.isNotEmpty()) {
                            Text(
                                text = "마지막으로 성공한 시간표 캐시를 유지하고 있습니다.",
                                color = bannerText,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // QA diagnostics are a strict numeric format; copying requires an explicit tap.
            val diagnosticReport = state.diagnosticReport?.takeIf { kr.ac.ssu.learningschedule.BuildConfig.DEBUG }
                ?.let { safeTimetableDiagnostic(it) }
            if (isFailureMessage && diagnosticReport != null) {
                val clipboard = LocalClipboardManager.current
                var copied by remember(diagnosticReport) { mutableStateOf(false) }
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(diagnosticReport))
                    copied = true
                }) {
                    Text(if (copied) "진단 정보 복사됨" else "진단 정보 복사")
                }
                Text("표 구조 정보만 복사합니다. 과목명·계정 정보는 포함하지 않습니다.",
                    color = palette.textSecondary, fontSize = 11.sp)
            }

            // Normal empty state card (distinct from failure or not-loaded)
            if (isEmptyResult) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "등록된 주간 수업이 없어요",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = state.message,
                            color = palette.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // Main Weekly Timetable Grid
            WeeklyTimetableGrid(state.entries, onClass, today = today)

            // Incomplete observations outside the grid
            IncompleteTimetableEntries(state.entries, onClass)

            // u-SAINT Scope Binding Card (expanded when scope is missing or user toggled it)
            if (state.selection.selected != null && showScopeEditor) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "u-SAINT 조회 범위 연결",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "현재 선택 학기: ${state.selection.selected.displayName}",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "u-SAINT 조회 범위: ${state.scope ?: "연결 필요"}",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "선택한 LMS 학기와 같은 u-SAINT 학년도·학기를 직접 확인해 연결합니다. 자동 추정하지 않습니다.",
                            color = palette.textSecondary,
                            fontSize = 12.sp
                        )
                        OutlinedTextField(
                            value = year,
                            onValueChange = { year = it },
                            label = { Text("u-SAINT 학년도 (4자리)") },
                            singleLine = true,
                            enabled = !state.selection.isSaving,
                            modifier = Modifier.fillMaxWidth()
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            for (choice in listOf("1학기", "여름학기", "2학기", "겨울학기")) {
                                val selected = term == choice
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) palette.accentContainer else palette.surfaceMuted,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) palette.accent else palette.border
                                    )
                                ) {
                                    TextButton(
                                        onClick = { term = choice },
                                        enabled = !state.selection.isSaving
                                    ) {
                                        Text(
                                            text = if (selected) "선택: $choice" else choice,
                                            color = if (selected) palette.onAccentContainer else palette.textPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = { onBind(state.selection, year, term) },
                            enabled = year.matches(Regex("[1-9][0-9]{3}")) && term.isNotEmpty() && !state.selection.isSaving,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = palette.onAccent,
                                disabledContainerColor = palette.disabledContainer,
                                disabledContentColor = palette.disabledText
                            )
                        ) {
                            Text(if (state.selection.isSaving) "조회 학기 저장 중" else "이 학기에 연결해 저장")
                        }
                    }
                }
            }

            // Bottom Guidance & Cache Info Card (Figma V3 S03)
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
                        text = "수업 블록을 선택하면 상세 정보를 볼 수 있어요.",
                        color = palette.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "요일·시각 미확인 항목은 격자 밖에서 별도 표시",
                        color = palette.textSecondary,
                        fontSize = 11.5.sp
                    )
                    Text(
                        text = "원본 식별자·분반이 없어 과목 묶음은 임시입니다. 요일은 API 해석값이며 공식 u-SAINT 대조가 필요합니다.",
                        color = palette.textSecondary,
                        fontSize = 11.sp
                    )
                    state.lastSuccess?.let {
                        Text(
                            text = formatTimetableLastSuccess(it),
                            color = palette.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                    if (!isFailureMessage && !state.loading && state.entries.isNotEmpty()) {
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
}
