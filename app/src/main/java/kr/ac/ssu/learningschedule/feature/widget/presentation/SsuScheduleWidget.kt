package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import android.content.Intent
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetScopeValidation
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSectionAvailability
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSizeTier
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetVerifiedScope
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository
import kr.ac.ssu.learningschedule.feature.widget.domain.usecase.BuildWidgetSummaryUseCase

private val WidgetLightColors = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color.White,
    secondary = Color(0xFF4A6267),
    surface = Color(0xFFF6FAFB),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFE1ECEE),
    onSurfaceVariant = Color(0xFF3F484A),
    error = Color(0xFFBA1A1A)
)

private val WidgetDarkColors = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    secondary = Color(0xFFB1CBD0),
    surface = Color(0xFF101415),
    onSurface = Color(0xFFDFE3E4),
    surfaceVariant = Color(0xFF252D2F),
    onSurfaceVariant = Color(0xFFBFC8CA),
    error = Color(0xFFFFB4AB)
)

private val SsuWidgetColorProviders = ColorProviders(
    light = WidgetLightColors,
    dark = WidgetDarkColors
)

/**
 * Android 런처 위젯 크기(dp)를 소형·중형·대형 표시 단계로 분류한다.
 */
object WidgetSizeBuckets {
    val SMALL = DpSize(110.dp, 110.dp)
    val MEDIUM = DpSize(220.dp, 170.dp)
    val LARGE = DpSize(280.dp, 260.dp)
    val ALL: Set<DpSize> = setOf(SMALL, MEDIUM, LARGE)

    fun classify(size: DpSize): WidgetSizeTier = classify(size.width.value, size.height.value)

    fun classify(widthDp: Float, heightDp: Float): WidgetSizeTier {
        return when {
            widthDp >= 260f && heightDp >= 240f -> WidgetSizeTier.LARGE
            widthDp >= 200f && heightDp >= 150f -> WidgetSizeTier.MEDIUM
            else -> WidgetSizeTier.SMALL
        }
    }
}

/**
 * S09 Android 홈 화면 위젯의 Jetpack Glance 구현(M4.3).
 *
 * 현재·다음 수업과 7일(168시간) 이내 마감 임박 학습 항목을 위젯 크기와 S08 표시 설정에 맞게 렌더링한다.
 * 주기·이벤트 갱신은 M4.4, 개별 항목·'그 외 N개' 딥링크는 M4.5에서 연결한다.
 */
class SsuScheduleWidget(
    private val readerProvider: (Context) -> WidgetCacheReader? = ::resolveDefaultReader,
    private val settingsProvider: (Context) -> WidgetSettingsRepository? = ::resolveDefaultSettingsRepository,
    private val nowProvider: () -> Instant = Instant::now,
    private val buildWidgetSummary: BuildWidgetSummaryUseCase = BuildWidgetSummaryUseCase(),
    private val deepLinkIntentProvider: (Context, WidgetDeepLinkRequest) -> Intent? = ::resolveDefaultDeepLinkIntent
) : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Responsive(WidgetSizeBuckets.ALL)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val loaded = loadVerifiedWidgetData(context)
        val now = nowProvider()
        val widgetInstanceKey = "g${id.hashCode()}"
        val actionBuilder: (WidgetDeepLinkRequest) -> Action? = { request ->
            deepLinkIntentProvider(context, request)?.let(WidgetActionFactory::createGlanceAction)
        }
        provideContent {
            val sizeTier = WidgetSizeBuckets.classify(LocalSize.current)
            val uiState = mapLoadedData(
                loaded = loaded,
                sizeTier = sizeTier,
                now = now
            )
            GlanceTheme(colors = SsuWidgetColorProviders) {
                SsuScheduleWidgetContent(
                    state = uiState,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }
        }
    }

    /**
     * 현재 프로세스의 읽기 전용 캐시 경계와 표시 설정 저장소에서 위젯 상태를 비동기로 구성한다.
     *
     * 비민감 표시 설정을 먼저 읽은 뒤 인증·학기 범위 검증이 포함된 캐시 조회를 마지막으로 수행하여
     * 조회와 상태 생성 사이에 로그아웃·학기 전환으로 이전 데이터가 노출되는 창을 제거한다.
     */
    suspend fun loadWidgetUiState(
        context: Context,
        sizeTier: WidgetSizeTier = WidgetSizeTier.MEDIUM,
        now: Instant = nowProvider()
    ): WidgetUiState {
        val loaded = loadVerifiedWidgetData(context)
        return mapLoadedData(
            loaded = loaded,
            sizeTier = sizeTier,
            now = now
        )
    }

    private suspend fun loadVerifiedWidgetData(context: Context): LoadedWidgetData {
        val reader = readerProvider(context)
            ?: return LoadedWidgetData.FatalFailure(WidgetReadFailureKind.STORAGE_ERROR)

        val settingsSnapshot = loadDisplaySettingsSafely(context)
        val result = try {
            reader.readCurrentScope()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return LoadedWidgetData.FatalFailure(WidgetReadFailureKind.STORAGE_ERROR)
        }

        if (result is WidgetCacheReadResult.Unauthenticated) {
            return LoadedWidgetData.Unauthenticated
        }

        return LoadedWidgetData.Ready(
            reader = reader,
            cacheResult = result,
            settingsSnapshot = settingsSnapshot
        )
    }

    private fun mapLoadedData(
        loaded: LoadedWidgetData,
        sizeTier: WidgetSizeTier,
        now: Instant
    ): WidgetUiState {
        return when (loaded) {
            LoadedWidgetData.Unauthenticated -> WidgetUiState.LoginRequired
            is LoadedWidgetData.FatalFailure -> WidgetUiState.ReadFailed(kind = loaded.kind)
            is LoadedWidgetData.Ready -> {
                // Glance 적용 직전에 인증·계정·학기 세대가 무효화되지 않았는지 한 번 더 확인한다.
                val verifiedScope = extractVerifiedScope(loaded.cacheResult)
                if (verifiedScope != null) {
                    when (loaded.reader.isScopeStillValid(verifiedScope)) {
                        WidgetScopeValidation.UNAUTHENTICATED -> return WidgetUiState.LoginRequired
                        WidgetScopeValidation.SCOPE_CHANGED -> {
                            return WidgetUiState.ReadFailed(kind = WidgetReadFailureKind.SCOPE_MISMATCH)
                        }
                        WidgetScopeValidation.VALID -> Unit
                    }
                }
                WidgetUiStateMapper.map(
                    result = loaded.cacheResult,
                    settingsSnapshot = loaded.settingsSnapshot,
                    sizeTier = sizeTier,
                    now = now,
                    buildWidgetSummary = buildWidgetSummary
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

    private suspend fun loadDisplaySettingsSafely(context: Context): WidgetDisplaySettingsSnapshot {
        val repository = settingsProvider(context)
            ?: return WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings.DEFAULT,
                readError = WidgetSettingsReadError.READ_FAILED
            )

        return try {
            repository.readSettings()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            WidgetDisplaySettingsSnapshot(
                settings = WidgetDisplaySettings.DEFAULT,
                readError = WidgetSettingsReadError.READ_FAILED
            )
        }
    }

    private sealed interface LoadedWidgetData {
        data object Unauthenticated : LoadedWidgetData

        data class FatalFailure(val kind: WidgetReadFailureKind) : LoadedWidgetData

        data class Ready(
            val reader: WidgetCacheReader,
            val cacheResult: WidgetCacheReadResult,
            val settingsSnapshot: WidgetDisplaySettingsSnapshot
        ) : LoadedWidgetData
    }
}

@Composable
fun SsuScheduleWidgetContent(
    state: WidgetUiState,
    widgetInstanceKey: String = "default",
    actionBuilder: (WidgetDeepLinkRequest) -> Action? = { null }
) {
    when (state) {
        is WidgetUiState.Summary -> SummaryWidgetContent(
            state = state,
            widgetInstanceKey = widgetInstanceKey,
            actionBuilder = actionBuilder
        )
        else -> StatusWidgetContent(state = state)
    }
}

@Composable
private fun StatusWidgetContent(state: WidgetUiState) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(16.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = WIDGET_HEADER_TITLE,
            style = TextStyle(
                color = GlanceTheme.colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
        Text(
            text = state.statusHeadline,
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = state.guidanceText,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 12.sp
            ),
            maxLines = 3
        )
        val displaySettingsSummary = state.displaySettingsSummaryText
        if (displaySettingsSummary != null) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = displaySettingsSummary,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(
                    color = GlanceTheme.colors.secondary,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }
        val footer = state.footerText
        if (footer != null) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = footer,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(
                    color = GlanceTheme.colors.secondary,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SummaryWidgetContent(
    state: WidgetUiState.Summary,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val padding = if (state.sizeTier == WidgetSizeTier.SMALL) 10.dp else 12.dp
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .cornerRadius(16.dp)
            .padding(padding),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = WIDGET_HEADER_TITLE,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            if (state.hasSyncWarning) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = "일부 갱신 실패",
                    style = TextStyle(
                        color = GlanceTheme.colors.error,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
            }
        }

        val staleNotice = state.staleCacheNoticeText
        if (staleNotice != null) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = staleNotice,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(
                    color = GlanceTheme.colors.error,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }

        // 수업과 학습을 함께 표시할 때는 현재·다음 수업 영역을 우선 배치한다.
        val classSection = state.classSection
        if (classSection != null) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            ClassSummarySection(
                section = classSection,
                sizeTier = state.sizeTier,
                deepLinkScope = state.deepLinkScope,
                widgetInstanceKey = widgetInstanceKey,
                actionBuilder = actionBuilder
            )
        }

        val learningSection = state.learningSection
        if (learningSection != null) {
            Spacer(modifier = GlanceModifier.height(if (classSection != null) 6.dp else 4.dp))
            LearningSummarySection(
                section = learningSection,
                sizeTier = state.sizeTier,
                deepLinkScope = state.deepLinkScope,
                widgetInstanceKey = widgetInstanceKey,
                actionBuilder = actionBuilder
            )
        }

        val footer = state.footerText
        if (footer != null) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = footer,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(
                    color = GlanceTheme.colors.secondary,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ClassSummarySection(
    section: WidgetClassSectionUi,
    sizeTier: WidgetSizeTier,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(GlanceTheme.colors.surfaceVariant)
            .cornerRadius(10.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        val unavailable = section.unavailableMessage
        if (section.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
            Text(
                text = unavailable,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 2
            )
            return@Column
        }

        if (section.currentClasses.isEmpty() && section.nextClasses.isEmpty()) {
            Text(
                text = "현재 수업 없음 · 오늘 남은 수업 없음",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
            return@Column
        }

        ClassSlotBlock(
            label = "현재",
            items = section.currentClasses,
            conflictText = section.currentConflictText,
            emptyText = "현재 수업 없음",
            sizeTier = sizeTier,
            deepLinkScope = deepLinkScope,
            widgetInstanceKey = "${widgetInstanceKey}_cur",
            actionBuilder = actionBuilder
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        ClassSlotBlock(
            label = "다음",
            items = section.nextClasses,
            conflictText = section.nextConflictText,
            emptyText = "오늘 남은 수업 없음",
            sizeTier = sizeTier,
            deepLinkScope = deepLinkScope,
            widgetInstanceKey = "${widgetInstanceKey}_nxt",
            actionBuilder = actionBuilder
        )
    }
}

@Composable
private fun ClassSlotBlock(
    label: String,
    items: List<WidgetClassItemUi>,
    conflictText: String?,
    emptyText: String,
    sizeTier: WidgetSizeTier,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    if (items.isEmpty()) {
        Text(
            text = "$label · $emptyText",
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 11.sp
            ),
            maxLines = 1
        )
        return
    }

    if (conflictText != null) {
        Text(
            text = "$label · $conflictText",
            style = TextStyle(
                color = GlanceTheme.colors.error,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        val previewLimit = if (sizeTier == WidgetSizeTier.LARGE) 2 else 1
        val previewItems = items.take(previewLimit)
        val extraCount = items.size - previewItems.size
        for (item in previewItems) {
            val itemAction = WidgetActionFactory.buildClassDetailRequest(
                scope = deepLinkScope,
                item = item,
                widgetInstanceKey = widgetInstanceKey
            )?.let(actionBuilder)
            val itemModifier = if (itemAction != null) {
                GlanceModifier.fillMaxWidth().clickable(itemAction)
            } else {
                GlanceModifier.fillMaxWidth()
            }
            Text(
                text = "${item.subjectName} (${item.timeRangeText} · ${item.classroom})",
                modifier = itemModifier,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
        }
        if (extraCount > 0) {
            Text(
                text = "외 ${extraCount}건 겹침 · 앱에서 시간표 충돌 확인",
                style = TextStyle(
                    color = GlanceTheme.colors.error,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
        return
    }

    val item = items.first()
    val slotAction = WidgetActionFactory.buildClassDetailRequest(
        scope = deepLinkScope,
        item = item,
        widgetInstanceKey = widgetInstanceKey
    )?.let(actionBuilder)
    val slotModifier = if (slotAction != null) {
        GlanceModifier.fillMaxWidth().clickable(slotAction)
    } else {
        GlanceModifier.fillMaxWidth()
    }
    Column(modifier = slotModifier) {
        Text(
            text = "$label · ${item.subjectName}",
            style = TextStyle(
                color = GlanceTheme.colors.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Text(
            text = "${item.timeRangeText} · ${item.classroom}",
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 11.sp
            ),
            maxLines = 1
        )
    }
}

@Composable
private fun LearningSummarySection(
    section: WidgetLearningSectionUi,
    sizeTier: WidgetSizeTier,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        val unavailable = section.unavailableMessage
        if (section.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
            Text(
                text = unavailable,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 2
            )
            return@Column
        }

        if (section.items.isEmpty() && !section.hasMoreItems) {
            Text(
                text = "7일 이내 마감 예정 항목 없음",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp
                ),
                maxLines = 1
            )
            return@Column
        }

        if (sizeTier != WidgetSizeTier.SMALL && section.items.isNotEmpty()) {
            Text(
                text = "마감 임박 학습",
                style = TextStyle(
                    color = GlanceTheme.colors.secondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
        }

        for (item in section.items) {
            val itemAction = WidgetActionFactory.buildLearningDetailRequest(
                scope = deepLinkScope,
                item = item,
                widgetInstanceKey = widgetInstanceKey
            )?.let(actionBuilder)
            val rowModifier = if (itemAction != null) {
                GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clickable(itemAction)
            } else {
                GlanceModifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            }
            Column(modifier = rowModifier) {
                Text(
                    text = "[${item.typeLabel}] ${item.title}",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    maxLines = 1
                )
                Text(
                    text = "${item.subjectName} · ${item.dueAtText}",
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 10.sp
                    ),
                    maxLines = 1
                )
            }
        }

        val hiddenText = section.hiddenCountText
        if (hiddenText != null) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            val listAction = WidgetActionFactory.buildLearningListRequest(
                scope = deepLinkScope,
                widgetInstanceKey = widgetInstanceKey
            )?.let(actionBuilder)
            val hiddenModifier = if (listAction != null) {
                GlanceModifier.fillMaxWidth().clickable(listAction)
            } else {
                GlanceModifier.fillMaxWidth()
            }
            Text(
                text = hiddenText,
                modifier = hiddenModifier,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}

private fun resolveDefaultReader(context: Context): WidgetCacheReader? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetCacheReader
}

private fun resolveDefaultSettingsRepository(context: Context): WidgetSettingsRepository? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetSettingsRepository
}

private fun resolveDefaultDeepLinkIntent(
    context: Context,
    request: WidgetDeepLinkRequest
): Intent? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.createWidgetDeepLinkIntent(request)
}

private const val WIDGET_HEADER_TITLE = "숭실 학습 일정"
