package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.LocalContext
import kr.ac.ssu.learningschedule.core.ui.text.classroomDisplayText
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader

/**
 * S09 신규 독립 주간 시간표 홈 위젯(V3.1).
 *
 * 기존 요약 위젯([SsuScheduleWidget])을 대체하지 않고 별도 AppWidget으로 등록되며,
 * 월~금 5열 · 09~19시 세로 시간축 · S03 과목색 · 오늘 요일 강조 · S08 Light/Dark 테마 설정을 반영한다.
 * - 수업 블록 클릭 → S04 수업 상세
 * - 위젯 헤더·여백·하단 이동 클릭 → S03 시간표
 */
class SsuWeeklyTimetableWidget(
    private val readerProvider: (Context) -> WidgetCacheReader? = ::resolveDefaultTimetableReader,
    private val appPreferencesProvider: (Context) -> AppPreferencesRepository? = ::resolveDefaultTimetableAppPreferences,
    private val nowProvider: () -> Instant = Instant::now,
    private val deepLinkIntentProvider: (Context, WidgetDeepLinkRequest) -> Intent? = ::resolveDefaultTimetableDeepLinkIntent
) : GlanceAppWidget() {

    // Use launcher dimensions, not the closest smaller design canvas.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loaded = loadVerifiedData(context)
        val now = nowProvider()
        val widgetInstanceKey = "tt${id.hashCode()}"
        val actionBuilder: (WidgetDeepLinkRequest) -> Action? = { request ->
            deepLinkIntentProvider(context, request)?.let(WidgetActionFactory::createGlanceAction)
        }
        provideContent {
            val size = LocalSize.current
            val sizeTier = WeeklyTimetableSizeBuckets.classify(size)
            val uiState = mapLoadedData(
                loaded = loaded,
                sizeTier = sizeTier,
                now = now
            )
            val palette = WidgetThemeResolver.resolveTimetable(uiState.themePreference)
            GlanceTheme(colors = palette.glanceColorProviders()) {
                SsuWeeklyTimetableWidgetContent(
                    state = uiState,
                    availableHeightDp = size.height.value,
                    palette = palette,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }
        }
    }

    suspend fun loadWeeklyTimetableUiState(
        context: Context,
        sizeTier: WeeklyTimetableSizeTier = WeeklyTimetableSizeTier.EXPANDED,
        now: Instant = nowProvider()
    ): WeeklyTimetableWidgetUiState {
        val loaded = loadVerifiedData(context)
        return mapLoadedData(
            loaded = loaded,
            sizeTier = sizeTier,
            now = now
        )
    }

    private suspend fun loadVerifiedData(context: Context): LoadedTimetableWidgetData {
        val appPreferences = loadAppPreferencesSafely(context)
        val reader = readerProvider(context)
            ?: return LoadedTimetableWidgetData.FatalFailure(
                kind = WidgetReadFailureKind.STORAGE_ERROR,
                themePreference = appPreferences.themePreference
            )

        val result = try {
            reader.readCurrentScope()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return LoadedTimetableWidgetData.FatalFailure(
                kind = WidgetReadFailureKind.STORAGE_ERROR,
                themePreference = appPreferences.themePreference
            )
        }

        if (result is WidgetCacheReadResult.Unauthenticated) {
            return LoadedTimetableWidgetData.Unauthenticated(appPreferences.themePreference)
        }

        return LoadedTimetableWidgetData.Ready(
            reader = reader,
            cacheResult = result,
            themePreference = appPreferences.themePreference
        )
    }

    private fun mapLoadedData(
        loaded: LoadedTimetableWidgetData,
        sizeTier: WeeklyTimetableSizeTier,
        now: Instant
    ): WeeklyTimetableWidgetUiState {
        return when (loaded) {
            is LoadedTimetableWidgetData.Unauthenticated ->
                WeeklyTimetableWidgetUiState.LoginRequired(themePreference = loaded.themePreference)
            is LoadedTimetableWidgetData.FatalFailure ->
                WeeklyTimetableWidgetUiState.ReadFailed(
                    kind = loaded.kind,
                    themePreference = loaded.themePreference
                )
            is LoadedTimetableWidgetData.Ready -> {
                val verifiedScope = extractVerifiedScope(loaded.cacheResult)
                if (verifiedScope != null) {
                    when (loaded.reader.isScopeStillValid(verifiedScope)) {
                        WidgetScopeValidation.UNAUTHENTICATED ->
                            return WeeklyTimetableWidgetUiState.LoginRequired(themePreference = loaded.themePreference)
                        WidgetScopeValidation.SCOPE_CHANGED ->
                            return WeeklyTimetableWidgetUiState.ReadFailed(
                                kind = WidgetReadFailureKind.SCOPE_MISMATCH,
                                themePreference = loaded.themePreference
                            )
                        WidgetScopeValidation.VALID -> Unit
                    }
                }
                WeeklyTimetableWidgetMapper.map(
                    result = loaded.cacheResult,
                    sizeTier = sizeTier,
                    now = now,
                    themePreference = loaded.themePreference
                )
            }
        }
    }

    private fun extractVerifiedScope(result: WidgetCacheReadResult): WidgetVerifiedScope? {
        return when (result) {
            is WidgetCacheReadResult.Available -> result.snapshot.scope
            is WidgetCacheReadResult.Empty -> result.scope
            WidgetCacheReadResult.Unauthenticated,
            WidgetCacheReadResult.SemesterRequired,
            WidgetCacheReadResult.ScopeMismatch,
            is WidgetCacheReadResult.ReadFailure -> null
        }
    }

    private suspend fun loadAppPreferencesSafely(context: Context): AppUserPreferences {
        val repository = appPreferencesProvider(context) ?: return AppUserPreferences.DEFAULT
        return try {
            repository.readPreferences().preferences
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            AppUserPreferences.DEFAULT
        }
    }

    private sealed interface LoadedTimetableWidgetData {
        val themePreference: AppThemePreference

        data class Unauthenticated(
            override val themePreference: AppThemePreference
        ) : LoadedTimetableWidgetData

        data class FatalFailure(
            val kind: WidgetReadFailureKind,
            override val themePreference: AppThemePreference
        ) : LoadedTimetableWidgetData

        data class Ready(
            val reader: WidgetCacheReader,
            val cacheResult: WidgetCacheReadResult,
            override val themePreference: AppThemePreference
        ) : LoadedTimetableWidgetData
    }
}

@Composable
internal fun SsuWeeklyTimetableWidgetContent(
    state: WeeklyTimetableWidgetUiState,
    availableHeightDp: Float,
    palette: WidgetV3Palette,
    widgetInstanceKey: String = "tt_default",
    actionBuilder: (WidgetDeepLinkRequest) -> Action? = { null }
) {
    when (state) {
        is WeeklyTimetableWidgetUiState.Ready -> {
            if (state.sizeTier == WeeklyTimetableSizeTier.COMPACT) {
                CompactWeeklyTimetableContent(
                    state = state,
                    palette = palette,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            } else {
                GridWeeklyTimetableContent(
                    state = state,
                    availableHeightDp = availableHeightDp,
                    palette = palette,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }
        }
        else -> StatusWeeklyTimetableContent(
            state = state,
            palette = palette,
            widgetInstanceKey = widgetInstanceKey,
            actionBuilder = actionBuilder
        )
    }
}

@Composable
private fun StatusWeeklyTimetableContent(
    state: WeeklyTimetableWidgetUiState,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val scope = when (state) {
        is WeeklyTimetableWidgetUiState.NoData -> state.deepLinkScope
        is WeeklyTimetableWidgetUiState.ReadFailed -> state.deepLinkScope
        else -> null
    }
    val openTimetableAction = WidgetActionFactory.buildTimetableRequest(
        scope = scope,
        widgetInstanceKey = "${widgetInstanceKey}_status"
    )?.let(actionBuilder)

    val openAction = openTimetableAction ?: widgetOpenAppAction()
    val rootModifier = GlanceModifier
        .fillMaxSize()
        .background(palette.surface)
        .cornerRadius(16.dp)
        .padding(14.dp)
        .let { if (openAction != null) it.clickable(openAction) else it }

    Column(
        modifier = rootModifier,
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier
                    .width(4.dp)
                    .height(14.dp)
                    .background(palette.primary)
                    .cornerRadius(2.dp)
            ) {}
            Spacer(modifier = GlanceModifier.width(6.dp))
            Text(
                text = "주간 시간표",
                style = TextStyle(
                    color = palette.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        Text(
            text = state.statusHeadline,
            style = TextStyle(
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = state.guidanceText,
            style = TextStyle(
                color = palette.textSecondary,
                fontSize = 12.sp
            ),
            maxLines = 3
        )
        val footer = state.footerText
        if (footer != null) {
            Spacer(modifier = GlanceModifier.height(8.dp))
            Text(
                text = footer,
                style = TextStyle(
                    color = palette.textMuted,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
        if (state is WeeklyTimetableWidgetUiState.LoginRequired && openAction != null) {
            Spacer(GlanceModifier.defaultWeight())
            Spacer(GlanceModifier.height(8.dp))
            Box(GlanceModifier.fillMaxWidth().height(34.dp).background(palette.semesterBadgeBg)
                .cornerRadius(9.dp).clickable(openAction), contentAlignment = Alignment.Center) {
                Text("앱 열기", style = TextStyle(color = palette.semesterBadgeText,
                    fontSize = 11.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
        }
    }
}

/**
 * 5열 격자를 무리하게 축소하면 글씨와 블록이 겹치는 소형 크기에서의 의도적 대체 레이아웃.
 * 오늘 요일의 수업 목록을 보여주고 S03 전체 시간표로 이동할 수 있게 한다.
 */
@Composable
private fun CompactWeeklyTimetableContent(
    state: WeeklyTimetableWidgetUiState.Ready,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val openTimetableAction = WidgetActionFactory.buildTimetableRequest(
        scope = state.deepLinkScope,
        widgetInstanceKey = "${widgetInstanceKey}_compact_open"
    )?.let(actionBuilder)

    val containerModifier = GlanceModifier
        .fillMaxSize()
        .background(palette.surface)
        .cornerRadius(16.dp)
        .padding(12.dp)
        .let { if (openTimetableAction != null) it.clickable(openTimetableAction) else it }

    Column(
        modifier = containerModifier,
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "주간 시간표",
                modifier = GlanceModifier.defaultWeight(),
                style = TextStyle(
                    color = palette.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Text(
                text = "열기 ›",
                style = TextStyle(
                    color = palette.textSecondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = state.todayHighlightText,
            style = TextStyle(
                color = palette.textMuted,
                fontSize = 10.sp
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(6.dp))

        if (state.todayClasses.isEmpty()) {
            Text(
                text = "오늘 예정된 수업이 없어요.",
                style = TextStyle(
                    color = palette.textSecondary,
                    fontSize = 11.sp
                ),
                maxLines = 2
            )
        } else {
            for (block in state.todayClasses.take(1)) {
                val tone = palette.subjectTone(block.colorSlot)
                val blockAction = block.toClassDetailAction(
                    scope = state.deepLinkScope,
                    widgetInstanceKey = "${widgetInstanceKey}_cmp",
                    actionBuilder = actionBuilder
                )
                val rowMod = GlanceModifier
                    .fillMaxWidth()
                    .background(tone.container)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .let { if (blockAction != null) it.clickable(blockAction) else it }
                Column(modifier = rowMod) {
                    Text(
                        text = block.subjectName,
                        style = TextStyle(
                            color = tone.title,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    if (block.classroom.isNotBlank()) {
                        Text(
                            text = classroomDisplayText(block.classroom),
                            style = TextStyle(color = tone.room, fontSize = 9.sp)
                        )
                    }
                }
                Spacer(modifier = GlanceModifier.height(4.dp))
            }
            val hidden = state.todayClasses.size - 1
            if (hidden > 0) {
                Text("그 외 ${hidden}개 수업 · 시간표 열기 ›",
                    style = TextStyle(color = palette.primary, fontSize = 9.sp), maxLines = 1)
            }
        }
    }
}

@Composable
private fun GridWeeklyTimetableContent(
    state: WeeklyTimetableWidgetUiState.Ready,
    availableHeightDp: Float,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val isExpanded = state.sizeTier == WeeklyTimetableSizeTier.EXPANDED
    val outerPadding = if (isExpanded) 14.dp else 8.dp
    // At 370x430: 26dp day header + 300dp body, 326dp total grid.
    val chromeHeightDp = if (isExpanded) 130f else 84f
    val busyHours = (state.startHour until state.endHour).filter { hour ->
        state.weekdayColumns.any { column -> column.blocks.any {
            it.startMinute < (hour + 1) * 60 && it.endMinute > hour * 60
        } }
    }.toSet()
    val hourHeights = weeklyTimetableHourHeights((availableHeightDp - chromeHeightDp).coerceAtLeast(1f),
        state.startHour, state.endHour, busyHours)
    val totalGridHeightDp = hourHeights.sum()
    fun minuteOffset(minute: Int) = weeklyTimetableMinuteOffset(state.startHour, hourHeights, minute)


    val openTimetableAction = WidgetActionFactory.buildTimetableRequest(
        scope = state.deepLinkScope,
        widgetInstanceKey = "${widgetInstanceKey}_open"
    )?.let(actionBuilder)

    val rootModifier = GlanceModifier
        .fillMaxSize()
        .background(palette.surface)
        .padding(outerPadding - 1.dp)
        .let { if (openTimetableAction != null) it.clickable(openTimetableAction) else it }

    WidgetFrame(palette, if (isExpanded) 20.dp else 16.dp) {
        Column(
            modifier = rootModifier,
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.Start
        ) {
            // 헤더: 좌측 타이틀 + 우측 학기 배지 (클릭 시 S03 이동)
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = GlanceModifier
                        .width(4.dp)
                        .height(if (isExpanded) 18.dp else 13.dp)
                        .background(palette.primary)
                        .cornerRadius(2.dp)
                ) {}
                Spacer(modifier = GlanceModifier.width(if (isExpanded) 8.dp else 6.dp))
                Text(
                    text = "주간 시간표",
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = palette.textPrimary,
                        fontSize = if (isExpanded) 16.sp else 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (state.semesterBadgeText != null) {
                    Box(
                        modifier = GlanceModifier
                            .background(palette.semesterBadgeBg)
                            .cornerRadius(11.dp)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = state.semesterBadgeText,
                            style = TextStyle(
                                color = palette.semesterBadgeText,
                                fontSize = if (isExpanded) 8.7.sp else 9.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                }
            }

            if (isExpanded) {
                Spacer(modifier = GlanceModifier.height(3.dp))
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (state.hasSyncWarning) {
                            "이전 저장 시간표 · 갱신 실패"
                        } else {
                            "이번 학기 · 주간 반복 수업"
                        },
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = if (state.hasSyncWarning) palette.error else palette.textMuted,
                            fontSize = 9.sp
                        ),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = GlanceModifier.height(if (isExpanded) 10.dp else 6.dp))

            // 요일 헤더 행 (월~금 5열, 오늘 요일 강조)
            val timeAxisWidth = if (isExpanded) 26.dp else 18.dp
            Column(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(palette.gridBorder)
                    .cornerRadius(9.dp)
                    .padding(1.dp)
            ) {
                Column(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(palette.surface)
                        .cornerRadius(8.dp)
                ) {
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(if (isExpanded) 24.dp else 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Spacer(modifier = GlanceModifier.width(timeAxisWidth))
                        for (column in state.weekdayColumns) {
                            Box(
                                modifier = GlanceModifier
                                    .defaultWeight()
                                    .fillMaxHeight()
                                    .background(if (column.isToday) palette.todayHeaderBg else palette.surface),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = column.shortLabel,
                                    style = TextStyle(
                                        color = if (column.isToday) palette.todayHeaderText else palette.textPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // 격자 본문: 실제 표시 범위 시간축 + 우측 월~금 5열 비례 배치
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .height(totalGridHeightDp.dp)
                    ) {
                        // 세로 시간축 (기본 09 ~ 23)
                        Column(
                            modifier = GlanceModifier
                                .width(timeAxisWidth)
                                .fillMaxHeight()
                        ) {
                            // Glance only keeps ten direct children per Column.
                            (state.startHour until state.endHour).toList().chunked(10).forEach { hours ->
                                Column(GlanceModifier.fillMaxWidth()) {
                                    for (hour in hours) {
                                        Box(
                                            modifier = GlanceModifier
                                                .fillMaxWidth()
                                                .height(hourHeights[hour - state.startHour].dp),
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            Box(
                                                modifier = GlanceModifier
                                                    .fillMaxWidth()
                                                    .height(1.dp)
                                                    .background(palette.gridBorder)
                                            ) {}
                                            Text(
                                                text = hour.toString().padStart(2, '0'),
                                                modifier = GlanceModifier.padding(top = 1.dp),
                                                style = TextStyle(
                                                    color = palette.textMuted,
                                                    fontSize = widgetHourFontSp(LocalContext.current,
                                                        hourHeights[hour - state.startHour], if (isExpanded) 8.5f else 8f).sp,
                                                    textAlign = TextAlign.Center
                                                ),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 월~금 5열
                        for (column in state.weekdayColumns) {
                            Box(
                                modifier = GlanceModifier
                                    .defaultWeight()
                                    .fillMaxHeight()
                                    .background(if (column.isToday) palette.todayColumnBg else palette.surface)
                            ) {
                                // 시간 구분선 레이어
                                Column(modifier = GlanceModifier.fillMaxSize()) {
                                    (state.startHour until state.endHour).toList().chunked(10).forEach { hours ->
                                        Column(GlanceModifier.fillMaxWidth()) {
                                            for (hour in hours) {
                                                Column(
                                                    modifier = GlanceModifier
                                                        .fillMaxWidth()
                                                        .height(hourHeights[hour - state.startHour].dp)
                                                ) {
                                                    Box(
                                                        modifier = GlanceModifier
                                                            .fillMaxWidth()
                                                            .height(1.dp)
                                                            .background(palette.gridBorder)
                                                    ) {}
                                                }
                                            }
                                        }
                                    }
                                }

                                // 좌측 1dp 세로 경계선
                                Box(
                                    modifier = GlanceModifier
                                        .width(1.dp)
                                        .fillMaxHeight()
                                        .background(palette.gridBorder)
                                ) {}

                                // 수업 블록 레이어 (겹치는 수업은 레인 분리)
                                if (column.blocks.isNotEmpty()) {
                                    val gridStartMinute = state.startHour * 60
                                    Row(
                                        modifier = GlanceModifier
                                            .fillMaxSize()
                                            .padding(start = 2.dp, end = 1.dp)
                                    ) {
                                        for (lane in 0 until column.laneCount) {
                                            val laneBlocks = column.blocks.filter { it.lane == lane }
                                            Column(
                                                modifier = GlanceModifier
                                                    .defaultWeight()
                                                    .fillMaxHeight()
                                            ) {
                                                var cursorMinute = gridStartMinute
                                                for (block in laneBlocks) {
                                                    val gapMinutes = (block.clampedStartMinute - cursorMinute).coerceAtLeast(0)
                                                    if (gapMinutes > 0) {
                                                        Spacer(modifier = GlanceModifier.height((minuteOffset(block.clampedStartMinute) - minuteOffset(cursorMinute)).dp))
                                                    }
                                                    val remainingHeightDp =
                                                        (totalGridHeightDp - minuteOffset(block.clampedStartMinute)).coerceAtLeast(0f)
                                                    val blockHeightDp = (minuteOffset(block.clampedEndMinute) - minuteOffset(block.clampedStartMinute))
                                                        .coerceAtLeast(16f).coerceAtMost(remainingHeightDp)
                                                    TimetableGridBlock(
                                                        block = block,
                                                        blockHeightDp = blockHeightDp,
                                                        availableWidthDp = ((LocalSize.current.width.value - outerPadding.value * 2f - timeAxisWidth.value) / 5f - 3f) / column.laneCount,
                                                        isExpanded = isExpanded,
                                                        singleLane = column.laneCount == 1,
                                                        palette = palette,
                                                        deepLinkScope = state.deepLinkScope,
                                                        widgetInstanceKey = widgetInstanceKey,
                                                        actionBuilder = actionBuilder
                                                    )
                                                    cursorMinute = maxOf(cursorMinute, block.clampedEndMinute)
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

            Spacer(modifier = GlanceModifier.height(if (isExpanded) 10.dp else 6.dp))

            // 하단 바: 오늘 강조 또는 주말/범위외 안내 + 시간표 열기 ›
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val leftCaption = state.extraTimetableNotice ?: state.todayHighlightText
                Text(
                    text = leftCaption,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = palette.primary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = "시간표 열기 ›",
                    style = TextStyle(
                        color = palette.textSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun TimetableGridBlock(
    block: WeeklyTimetableBlockUi,
    blockHeightDp: Float,
    availableWidthDp: Float,
    isExpanded: Boolean,
    singleLane: Boolean,
    palette: WidgetV3Palette,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val tone = palette.subjectTone(block.colorSlot)
    val blockAction = block.toClassDetailAction(
        scope = deepLinkScope,
        widgetInstanceKey = widgetInstanceKey,
        actionBuilder = actionBuilder
    )
    val roomLayout = block.classroom.takeIf(String::isNotBlank)?.let {
        widgetClassroomTextLayout(LocalContext.current, classroomDisplayText(it),
            (availableWidthDp - if (singleLane) 9f else 5f).coerceAtLeast(1f), blockHeightDp, isExpanded)
    }


    val modifier = GlanceModifier
        .fillMaxWidth()
        .height(blockHeightDp.dp)
        .padding(bottom = 1.dp, end = 1.dp)
        .background(tone.container)
        .cornerRadius(6.dp)
        .padding(start = if (singleLane) 4.dp else 2.dp, end = if (singleLane) 4.dp else 2.dp, top = 3.dp)
        .let { if (blockAction != null) it.clickable(blockAction) else it }

    Column(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = block.subjectName,
            modifier = if (roomLayout != null) GlanceModifier.height(roomLayout.titleHeightDp.dp) else GlanceModifier,
            style = TextStyle(
                color = tone.title,
                fontSize = (roomLayout?.titleFontSp ?: if (isExpanded && singleLane) 9.2f else 8f).sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = if (roomLayout != null) 1 else 2
        )
        if (roomLayout != null) {
            Text(
                text = classroomDisplayText(block.classroom),
                modifier = GlanceModifier.height(roomLayout.roomHeightDp.dp),
                style = TextStyle(
                    color = tone.room,
                    fontSize = roomLayout.roomFontSp.sp
                ),
                maxLines = roomLayout.roomLines
            )
        }
    }
}

private fun WeeklyTimetableBlockUi.toClassDetailAction(
    scope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
): Action? {
    val item = WidgetClassItemUi(
        subjectName = subjectName,
        timeRangeText = timeRangeText,
        classroom = classroom,
        targetRef = targetRef
    )
    return WidgetActionFactory.buildClassDetailRequest(
        scope = scope,
        item = item,
        widgetInstanceKey = widgetInstanceKey
    )?.let(actionBuilder)
}

private fun resolveDefaultTimetableReader(context: Context): WidgetCacheReader? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetCacheReader
}

private fun resolveDefaultTimetableAppPreferences(context: Context): AppPreferencesRepository? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.appPreferencesRepository
}

private fun resolveDefaultTimetableDeepLinkIntent(
    context: Context,
    request: WidgetDeepLinkRequest
): Intent? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.createWidgetDeepLinkIntent(request)
}
