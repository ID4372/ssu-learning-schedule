package kr.ac.ssu.learningschedule.app.settings.presentation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Duration
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthBarCalculator
import kr.ac.ssu.learningschedule.core.ui.PreparationContent
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthBadge
import kr.ac.ssu.learningschedule.core.ui.design.DeadlineHealthProgressBar
import kr.ac.ssu.learningschedule.core.ui.design.LocalPlannerColors
import kr.ac.ssu.learningschedule.core.ui.design.PlannerShapes
import kr.ac.ssu.learningschedule.core.ui.design.PlannerSpacing
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionContent
import kr.ac.ssu.learningschedule.feature.account.presentation.semester.SemesterSelectionUiState

@Composable
internal fun SettingsScreen(
    uiState: SemesterSelectionUiState,
    onRefresh: () -> Unit,
    onApply: (SemesterOption) -> Unit,
    appPreferencesState: AppPreferencesUiState = AppPreferencesUiState(isLoaded = true),
    onSelectTheme: (AppThemePreference) -> Unit = {},
    onSelectUrgentHours: (Int) -> Unit = {},
    onSelectWarningHours: (Int) -> Unit = {},
    onSelectMaxDurationHours: (Int) -> Unit = {},
    onResetDeadlinePolicy: () -> Unit = {},
    widgetSettingsState: WidgetSettingsUiState,
    onToggleWidgetClasses: (Boolean) -> Unit,
    onToggleWidgetLearning: (Boolean) -> Unit,
    onLogout: () -> Unit
) {
    val planner = LocalPlannerColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PlannerSpacing.xl, vertical = PlannerSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xl)
    ) {
        Text(
            text = "학기·테마·마감 기준·위젯을 설정해요.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 1. 조회 학기
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
            SettingsSectionHeader(
                title = "조회 학기",
                meta = "학기별 데이터 분리"
            )
            SettingsCard {
                SemesterSelectionContent(
                    uiState = uiState,
                    onRefresh = onRefresh,
                    onApply = onApply,
                    showSectionHeading = false
                )
            }
            Text(
                text = "학기를 적용하면 해당 학기 정보만 다시 조회합니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2. 화면 테마
        ThemeSettingsSection(
            state = appPreferencesState,
            onSelectTheme = onSelectTheme
        )

        // 3. 마감 체력바 기준
        DeadlineHealthBarSettingsSection(
            state = appPreferencesState,
            onSelectUrgentHours = onSelectUrgentHours,
            onSelectWarningHours = onSelectWarningHours,
            onSelectMaxDurationHours = onSelectMaxDurationHours,
            onResetDeadlinePolicy = onResetDeadlinePolicy
        )

        // 4. 홈 화면 위젯
        WidgetDisplaySettingsSection(
            state = widgetSettingsState,
            onToggleClasses = onToggleWidgetClasses,
            onToggleLearning = onToggleWidgetLearning
        )

        // 5. 계정
        Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
            SettingsSectionHeader(title = "계정")
            Surface(
                onClick = onLogout,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = PlannerSpacing.touchTarget),
                shape = PlannerShapes.card,
                color = planner.dangerCardContainer,
                border = BorderStroke(1.dp, planner.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(PlannerSpacing.lg),
                    verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)
                ) {
                    Text(
                        text = "로그아웃",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "학교 계정 연결을 종료하고 개인 일정을 정리합니다.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "로그아웃 후 로그인 화면으로 이동해요.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Text(
            text = "공지 분야 선택은 학교 공지 탭에서만 적용돼요.",
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = PlannerSpacing.md),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    meta: String? = null,
    subtitle: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.xs)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            if (meta != null) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsCard(
    content: @Composable ColumnScope.() -> Unit
) {
    val planner = LocalPlannerColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = PlannerShapes.card,
        color = planner.cardSurface,
        border = BorderStroke(1.dp, planner.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(PlannerSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(PlannerSpacing.md),
            content = content
        )
    }
}

@Composable
internal fun ThemeSettingsSection(
    state: AppPreferencesUiState,
    onSelectTheme: (AppThemePreference) -> Unit
) {
    val effectiveDark = state.themePreference.resolveDarkTheme(isSystemInDarkTheme())
    val lightSelected = !effectiveDark
    val darkSelected = effectiveDark

    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        SettingsSectionHeader(
            title = "화면 테마",
            meta = "변경 즉시 저장",
            subtitle = "라이트·다크 모드를 선택하세요."
        )
        SettingsCard {
            val readWarning = state.readWarningMessage
            if (readWarning != null) {
                Text(
                    text = readWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.md)
            ) {
                ThemeOptionButton(
                    label = "라이트",
                    accessibilityLabel = THEME_LIGHT_OPTION_DESCRIPTION,
                    isSelected = lightSelected,
                    enabled = state.isThemeInteractive,
                    isDarkIcon = false,
                    onClick = { onSelectTheme(AppThemePreference.LIGHT) },
                    modifier = Modifier.weight(1f)
                )
                ThemeOptionButton(
                    label = "다크",
                    accessibilityLabel = THEME_DARK_OPTION_DESCRIPTION,
                    isSelected = darkSelected,
                    enabled = state.isThemeInteractive,
                    isDarkIcon = true,
                    onClick = { onSelectTheme(AppThemePreference.DARK) },
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "선택한 모드는 앱 화면에 즉시 적용됩니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isSavingTheme) {
                Text(
                    text = "화면 테마 저장 중",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            val feedbackMessage = state.themeFeedbackMessage
            if (feedbackMessage != null) {
                val isError = state.themeFeedback == ThemeSettingsFeedback.SAVE_FAILED
                Text(
                    text = feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun ThemeOptionButton(
    label: String,
    accessibilityLabel: String,
    isSelected: Boolean,
    enabled: Boolean,
    isDarkIcon: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = if (isSelected) scheme.primaryContainer else scheme.background
    val contentColor = if (isSelected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val border = if (isSelected) BorderStroke(1.dp, scheme.primary) else null

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = PlannerSpacing.touchTarget)
            .semantics {
                contentDescription = accessibilityLabel
                role = Role.RadioButton
                selected = isSelected
            },
        shape = PlannerShapes.selector,
        color = containerColor,
        contentColor = contentColor,
        border = border
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PlannerSpacing.md, vertical = PlannerSpacing.sm),
            horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.sm, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ThemeModeGlyph(isDark = isDarkIcon, color = contentColor)
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                ),
                color = contentColor
            )
        }
    }
}

@Composable
private fun ThemeModeGlyph(
    isDark: Boolean,
    color: Color
) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val cx = size.width / 2f
        val cy = size.height / 2f
        if (!isDark) {
            val r = size.minDimension * 0.2f
            drawCircle(color = color, radius = r, center = Offset(cx, cy), style = stroke)
            val inner = size.minDimension * 0.34f
            val outer = size.minDimension * 0.44f
            for (angleDeg in 0 until 360 step 45) {
                val rad = Math.toRadians(angleDeg.toDouble())
                val cos = kotlin.math.cos(rad).toFloat()
                val sin = kotlin.math.sin(rad).toFloat()
                drawLine(
                    color = color,
                    start = Offset(cx + cos * inner, cy + sin * inner),
                    end = Offset(cx + cos * outer, cy + sin * outer),
                    strokeWidth = stroke.width,
                    cap = StrokeCap.Round
                )
            }
        } else {
            val path = Path().apply {
                moveTo(cx + size.width * 0.08f, cy - size.height * 0.36f)
                cubicTo(
                    cx - size.width * 0.28f, cy - size.height * 0.28f,
                    cx - size.width * 0.28f, cy + size.height * 0.28f,
                    cx + size.width * 0.14f, cy + size.height * 0.34f
                )
                cubicTo(
                    cx + size.width * 0.26f, cy + size.height * 0.32f,
                    cx + size.width * 0.34f, cy + size.height * 0.22f,
                    cx + size.width * 0.36f, cy + size.height * 0.12f
                )
                cubicTo(
                    cx + size.width * 0.08f, cy + size.height * 0.18f,
                    cx - size.width * 0.04f, cy - size.height * 0.08f,
                    cx + size.width * 0.08f, cy - size.height * 0.36f
                )
                close()
            }
            drawPath(path = path, color = color, style = stroke)
        }
    }
}

@Composable
internal fun DeadlineHealthBarSettingsSection(
    state: AppPreferencesUiState,
    onSelectUrgentHours: (Int) -> Unit,
    onSelectWarningHours: (Int) -> Unit,
    onSelectMaxDurationHours: (Int) -> Unit,
    onResetDeadlinePolicy: () -> Unit
) {
    val policy = state.deadlinePolicy
    val previewEvaluation = remember(policy) {
        DeadlineHealthBarCalculator.evaluateRemaining(
            remaining = Duration.ofHours(PREVIEW_SAMPLE_REMAINING_HOURS.toLong()),
            policy = policy
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        SettingsSectionHeader(
            title = "마감 체력바 기준",
            meta = "변경 즉시 저장",
            subtitle = "홈·학습 목록·학습 상세에 공통 적용"
        )
        SettingsCard {
            DeadlineThresholdDropdownRow(
                title = "빨강 · 임박",
                description = "이 시간 이하면 빨강으로 표시",
                selectedLabel = DeadlineHealthBarCalculator.formatThresholdHoursLabel(policy.urgentThresholdHours),
                accessibilityLabel = DEADLINE_URGENT_DROPDOWN_DESCRIPTION,
                options = DeadlineHealthBarPolicy.URGENT_PRESET_HOURS,
                optionLabel = DeadlineHealthBarCalculator::formatThresholdHoursLabel,
                enabled = state.isDeadlinePolicyInteractive,
                onOptionSelected = onSelectUrgentHours
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            DeadlineThresholdDropdownRow(
                title = "노랑 · 주의",
                description = "이 시간 이하면 노랑으로 표시",
                selectedLabel = DeadlineHealthBarCalculator.formatThresholdHoursLabel(policy.warningThresholdHours),
                accessibilityLabel = DEADLINE_WARNING_DROPDOWN_DESCRIPTION,
                options = DeadlineHealthBarPolicy.WARNING_PRESET_HOURS,
                optionLabel = DeadlineHealthBarCalculator::formatThresholdHoursLabel,
                enabled = state.isDeadlinePolicyInteractive,
                onOptionSelected = onSelectWarningHours
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            DeadlineThresholdDropdownRow(
                title = "체력바 최대 기간",
                description = "가득 찬 체력바의 남은 시간",
                selectedLabel = DeadlineHealthBarCalculator.formatMaxDurationLabel(policy.maxDurationHours),
                accessibilityLabel = DEADLINE_MAX_DURATION_DROPDOWN_DESCRIPTION,
                options = DeadlineHealthBarPolicy.MAX_DURATION_PRESET_HOURS,
                optionLabel = DeadlineHealthBarCalculator::formatMaxDurationLabel,
                enabled = state.isDeadlinePolicyInteractive,
                onOptionSelected = onSelectMaxDurationHours
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 실시간 체력바 미리보기 (48시간 남은 과제 기준)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = PlannerShapes.selector,
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier.padding(PlannerSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "체력바 미리보기",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "마감까지 ${PREVIEW_SAMPLE_REMAINING_HOURS}시간 남은 과제",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DeadlineHealthBadge(status = previewEvaluation.status)
                    }

                    DeadlineHealthProgressBar(evaluation = previewEvaluation)

                    val maxLabel = DeadlineHealthBarCalculator.formatMaxDurationLabel(policy.maxDurationHours)
                    val percent = previewEvaluation.remainingPercentRounded ?: 0
                    Text(
                        text = "${PREVIEW_SAMPLE_REMAINING_HOURS}시간 / $maxLabel 기준 · 약 ${percent}% 남음",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (state.isSavingDeadlinePolicy) {
                Text(
                    text = "마감 기준 저장 중",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            val deadlineFeedbackMessage = state.deadlineFeedbackMessage
            if (deadlineFeedbackMessage != null) {
                val isError = state.deadlineFeedback == DeadlinePolicyFeedback.INVALID_RANGE ||
                    state.deadlineFeedback == DeadlinePolicyFeedback.SAVE_FAILED
                Text(
                    text = deadlineFeedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            TextButton(
                onClick = onResetDeadlinePolicy,
                enabled = state.isDeadlinePolicyInteractive,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("기본 기준으로 되돌리기")
            }
        }
    }
}

@Composable
private fun DeadlineThresholdDropdownRow(
    title: String,
    description: String,
    selectedLabel: String,
    accessibilityLabel: String,
    options: List<Int>,
    optionLabel: (Int) -> String,
    enabled: Boolean,
    onOptionSelected: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val planner = LocalPlannerColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            Surface(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier
                    .widthIn(min = 112.dp)
                    .heightIn(min = 40.dp)
                    .semantics {
                        contentDescription = "$accessibilityLabel: $selectedLabel"
                    },
                shape = PlannerShapes.timetable,
                color = MaterialTheme.colorScheme.background,
                border = BorderStroke(1.dp, planner.cardBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = PlannerSpacing.md, vertical = PlannerSpacing.sm),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    ChevronDownGlyph(color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                for (option in options) {
                    val label = optionLabel(option)
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            expanded = false
                            onOptionSelected(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ChevronDownGlyph(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = 1.5.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.2f, size.height * 0.35f)
            lineTo(size.width * 0.5f, size.height * 0.68f)
            lineTo(size.width * 0.8f, size.height * 0.35f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
internal fun WidgetDisplaySettingsSection(
    state: WidgetSettingsUiState,
    onToggleClasses: (Boolean) -> Unit,
    onToggleLearning: (Boolean) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(PlannerSpacing.sm)) {
        SettingsSectionHeader(
            title = "홈 화면 위젯",
            meta = "변경 즉시 저장",
            subtitle = "위젯에 표시할 일정 종류를 선택해 주세요."
        )

        SettingsCard {
            if (!state.isLoaded) {
                Text(
                    text = "위젯 설정 확인 중",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            val readWarning = state.readWarningMessage
            if (readWarning != null) {
                Text(
                    text = readWarning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            WidgetToggleRow(
                title = "수업 일정 표시",
                description = "현재·다음 수업 정보를 보여줘요.",
                accessibilityLabel = WIDGET_CLASSES_SWITCH_DESCRIPTION,
                checked = state.showClasses,
                enabled = state.isToggleInteractive,
                isSaving = state.isSaving,
                isLastEnabled = state.isClassesLastEnabled,
                onCheckedChange = onToggleClasses
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            WidgetToggleRow(
                title = "학습 마감 일정 표시",
                description = "마감 임박 학습 항목을 보여줘요.",
                accessibilityLabel = WIDGET_LEARNING_SWITCH_DESCRIPTION,
                checked = state.showLearning,
                enabled = state.isToggleInteractive,
                isSaving = state.isSaving,
                isLastEnabled = state.isLearningLastEnabled,
                onCheckedChange = onToggleLearning
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Text(
                text = "변경하면 즉시 자동 저장됩니다.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isSaving) {
                Text(
                    text = "위젯 설정 저장 중",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            val feedbackMessage = state.feedbackMessage
            if (feedbackMessage != null) {
                val isError = state.feedback == WidgetSettingsFeedback.MINIMUM_ONE_REQUIRED ||
                    state.feedback == WidgetSettingsFeedback.SAVE_FAILED
                Text(
                    text = feedbackMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
    }
}

@Composable
private fun WidgetToggleRow(
    title: String,
    description: String,
    accessibilityLabel: String,
    checked: Boolean,
    enabled: Boolean,
    isSaving: Boolean,
    isLastEnabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val toggleStateDescription = buildToggleStateDescription(
        checked = checked,
        isSaving = isSaving,
        isLastEnabled = isLastEnabled
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(PlannerSpacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (isLastEnabled) {
                Text(
                    text = "최소 한 항목을 유지하기 위해 현재 켜짐 상태로 고정됩니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics {
                contentDescription = accessibilityLabel
                stateDescription = toggleStateDescription
            }
        )
    }
}

private fun buildToggleStateDescription(
    checked: Boolean,
    isSaving: Boolean,
    isLastEnabled: Boolean
): String {
    if (isSaving) {
        return "저장 중"
    }
    if (!checked) {
        return "꺼짐"
    }
    if (isLastEnabled) {
        return "켜짐, 마지막 활성 항목"
    }
    return "켜짐"
}

@Composable
internal fun SettingsScreen() {
    PreparationContent("조회 학기 선택·저장과 로그아웃 기능은 준비 중입니다. 현재 인증 세션은 없습니다. 홈 화면 위젯(S09)과 표시 설정은 이번 구현 범위에 포함하지 않습니다.")
}

private const val PREVIEW_SAMPLE_REMAINING_HOURS = 48

internal const val WIDGET_CLASSES_SWITCH_DESCRIPTION = "위젯 수업 일정 표시"
internal const val WIDGET_LEARNING_SWITCH_DESCRIPTION = "위젯 학습 마감 일정 표시"
internal const val THEME_LIGHT_OPTION_DESCRIPTION = "라이트 테마 선택"
internal const val THEME_DARK_OPTION_DESCRIPTION = "다크 테마 선택"
internal const val DEADLINE_URGENT_DROPDOWN_DESCRIPTION = "빨강 임박 기준 선택"
internal const val DEADLINE_WARNING_DROPDOWN_DESCRIPTION = "노랑 주의 기준 선택"
internal const val DEADLINE_MAX_DURATION_DROPDOWN_DESCRIPTION = "체력바 최대 기간 선택"
