package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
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
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.policy.DeadlineHealthStatus
import kr.ac.ssu.learningschedule.core.preferences.domain.repository.AppPreferencesRepository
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
 * S09 Android 홈 화면 요약 위젯의 Jetpack Glance 구현(V3).
 *
 * 현재·다음 수업과 7일(168시간) 이내 마감 임박 학습 항목을 위젯 크기(소형·중형·대형)와
 * S08 표시 설정, 테마 설정(Light/Dark/SYSTEM), 마감 체력바 기준에 맞게 렌더링한다.
 */
class SsuScheduleWidget(
    private val readerProvider: (Context) -> WidgetCacheReader? = ::resolveDefaultReader,
    private val settingsProvider: (Context) -> WidgetSettingsRepository? = ::resolveDefaultSettingsRepository,
    private val nowProvider: () -> Instant = Instant::now,
    private val buildWidgetSummary: BuildWidgetSummaryUseCase = BuildWidgetSummaryUseCase(),
    private val deepLinkIntentProvider: (Context, WidgetDeepLinkRequest) -> Intent? = ::resolveDefaultDeepLinkIntent,
    private val appPreferencesProvider: (Context) -> AppPreferencesRepository? = ::resolveDefaultAppPreferencesRepository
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
            val themePreference = loaded.appPreferences.themePreference
            val palette = WidgetThemeResolver.resolve(themePreference)
            GlanceTheme(colors = palette.glanceColorProviders()) {
                SsuScheduleWidgetContent(
                    state = uiState,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder,
                    themePreference = themePreference
                )
            }
        }
    }

    /**
     * 현재 프로세스의 읽기 전용 캐시 경계와 표시·공통 설정 저장소에서 위젯 상태를 비동기로 구성한다.
     *
     * 비민감 설정을 먼저 읽은 뒤 인증·학기 범위 검증이 포함된 캐시 조회를 마지막으로 수행하여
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
        val appPreferences = loadAppPreferencesSafely(context)
        val reader = readerProvider(context)
            ?: return LoadedWidgetData.FatalFailure(
                kind = WidgetReadFailureKind.STORAGE_ERROR,
                appPreferences = appPreferences
            )

        val settingsSnapshot = loadDisplaySettingsSafely(context)
        val result = try {
            reader.readCurrentScope()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return LoadedWidgetData.FatalFailure(
                kind = WidgetReadFailureKind.STORAGE_ERROR,
                appPreferences = appPreferences
            )
        }

        if (result is WidgetCacheReadResult.Unauthenticated) {
            return LoadedWidgetData.Unauthenticated(appPreferences)
        }

        return LoadedWidgetData.Ready(
            reader = reader,
            cacheResult = result,
            settingsSnapshot = settingsSnapshot,
            appPreferences = appPreferences
        )
    }

    private fun mapLoadedData(
        loaded: LoadedWidgetData,
        sizeTier: WidgetSizeTier,
        now: Instant
    ): WidgetUiState {
        return when (loaded) {
            is LoadedWidgetData.Unauthenticated -> WidgetUiState.LoginRequired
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
                    buildWidgetSummary = buildWidgetSummary,
                    appPreferences = loaded.appPreferences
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

    private sealed interface LoadedWidgetData {
        val appPreferences: AppUserPreferences

        data class Unauthenticated(
            override val appPreferences: AppUserPreferences
        ) : LoadedWidgetData

        data class FatalFailure(
            val kind: WidgetReadFailureKind,
            override val appPreferences: AppUserPreferences
        ) : LoadedWidgetData

        data class Ready(
            val reader: WidgetCacheReader,
            val cacheResult: WidgetCacheReadResult,
            val settingsSnapshot: WidgetDisplaySettingsSnapshot,
            override val appPreferences: AppUserPreferences
        ) : LoadedWidgetData
    }
}

@Composable
fun SsuScheduleWidgetContent(
    state: WidgetUiState,
    widgetInstanceKey: String = "default",
    actionBuilder: (WidgetDeepLinkRequest) -> Action? = { null },
    themePreference: AppThemePreference = (state as? WidgetUiState.Summary)?.themePreference ?: AppThemePreference.SYSTEM
) {
    val palette = WidgetThemeResolver.resolve(themePreference)
    when (state) {
        is WidgetUiState.Summary -> when (state.sizeTier) {
            WidgetSizeTier.SMALL -> SmallSummaryWidgetContent(
                state = state,
                palette = palette,
                widgetInstanceKey = widgetInstanceKey,
                actionBuilder = actionBuilder
            )
            WidgetSizeTier.MEDIUM -> MediumSummaryWidgetContent(
                state = state,
                palette = palette,
                widgetInstanceKey = widgetInstanceKey,
                actionBuilder = actionBuilder
            )
            WidgetSizeTier.LARGE -> LargeSummaryWidgetContent(
                state = state,
                palette = palette,
                widgetInstanceKey = widgetInstanceKey,
                actionBuilder = actionBuilder
            )
        }
        else -> StatusWidgetContent(state = state, palette = palette)
    }
}

@Composable
private fun StatusWidgetContent(
    state: WidgetUiState,
    palette: WidgetV3Palette
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(palette.surface)
            .cornerRadius(16.dp)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start
    ) {
        Text(
            text = WIDGET_HEADER_TITLE,
            style = TextStyle(
                color = palette.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Spacer(modifier = GlanceModifier.height(6.dp))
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
        val displaySettingsSummary = state.displaySettingsSummaryText
        if (displaySettingsSummary != null) {
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = displaySettingsSummary,
                modifier = GlanceModifier.fillMaxWidth(),
                style = TextStyle(
                    color = palette.textMuted,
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
                    color = palette.textMuted,
                    fontSize = 10.sp
                ),
                maxLines = 1
            )
        }
    }
}

/**
 * 소형(110×110dp 기준) V3 요약 위젯.
 * 수업 중심 요약을 우선 표시하며, 수업 표시 비활성화 시 학습 전용으로 대체한다.
 */
@Composable
private fun SmallSummaryWidgetContent(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    WidgetFrame(palette, 16.dp) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(start = 8.dp, top = 8.dp, end = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = WIDGET_SMALL_HEADER_TITLE,
                style = TextStyle(
                    color = palette.primary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(6.dp))

            val classSection = state.classSection
            val learningSection = state.learningSection
            val primaryClass = classSection?.currentClasses?.firstOrNull()
                ?: classSection?.nextClasses?.firstOrNull()
            val isCurrentClass = classSection?.currentClasses?.isNotEmpty() == true

            if (classSection != null && (primaryClass != null || learningSection == null || learningSection.items.isEmpty())) {
                val unavailable = classSection.unavailableMessage
                if (classSection.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
                    Text(
                        text = unavailable,
                        style = TextStyle(color = palette.textSecondary, fontSize = 10.sp),
                        maxLines = 3
                    )
                } else if (primaryClass != null) {
                    val conflictText = if (isCurrentClass) classSection.currentConflictText else classSection.nextConflictText
                    val classAction = WidgetActionFactory.buildClassDetailRequest(
                        scope = state.deepLinkScope,
                        item = primaryClass,
                        widgetInstanceKey = "${widgetInstanceKey}_sm_cls"
                    )?.let(actionBuilder)
                    val classModifier = GlanceModifier
                        .fillMaxWidth()
                        .let { if (classAction != null) it.clickable(classAction) else it }

                    Column(modifier = classModifier) {
                        Text(
                            text = if (conflictText != null) {
                                "수업 충돌"
                            } else if (isCurrentClass) {
                                "지금 수업"
                            } else {
                                "다음 수업"
                            },
                            style = TextStyle(
                                color = if (conflictText != null) palette.error else palette.textSecondary,
                                fontSize = 9.sp,
                                fontWeight = if (conflictText != null) FontWeight.Bold else FontWeight.Normal
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.height(1.dp))
                        Text(
                            text = primaryClass.subjectName,
                            style = TextStyle(
                                color = palette.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = primaryClass.timeRangeText,
                            style = TextStyle(
                                color = palette.textPrimary,
                                fontSize = 10.sp
                            ),
                            maxLines = 1
                        )
                        if (primaryClass.classroom.isNotBlank()) {
                            Text(
                                text = primaryClass.classroom,
                                style = TextStyle(
                                    color = palette.textSecondary,
                                    fontSize = 9.sp
                                ),
                                maxLines = 1
                            )
                        }
                    }
                } else {
                    Text(
                        text = "오늘 수업 없음",
                        style = TextStyle(
                            color = palette.textSecondary,
                            fontSize = 10.sp
                        ),
                        maxLines = 2
                    )
                }
            } else if (learningSection != null) {
                SmallLearningFallback(
                    section = learningSection,
                    palette = palette,
                    deepLinkScope = state.deepLinkScope,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            val bottomCaption = when {
                state.hasSyncWarning -> "일부 갱신 실패"
                state.lastSyncedText != null -> "갱신 ${formatShortTime(state.lastSyncedText)}"
                else -> null
            }
            if (bottomCaption != null) {
                Text(
                    text = bottomCaption,
                    style = TextStyle(
                        color = if (state.hasSyncWarning) palette.error else palette.textMuted,
                        fontSize = 8.sp
                    ),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SmallLearningFallback(
    section: WidgetLearningSectionUi,
    palette: WidgetV3Palette,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val unavailable = section.unavailableMessage
    if (section.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
        Text(
            text = unavailable,
            style = TextStyle(color = palette.textSecondary, fontSize = 10.sp),
            maxLines = 3
        )
        return
    }
    val topItem = section.items.firstOrNull()
    if (topItem == null) {
        Text(
            text = "7일 이내 마감 없음",
            style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
            maxLines = 2
        )
        return
    }
    val itemAction = WidgetActionFactory.buildLearningDetailRequest(
        scope = deepLinkScope,
        item = topItem,
        widgetInstanceKey = "${widgetInstanceKey}_sm_lrn"
    )?.let(actionBuilder)
    val mod = GlanceModifier
        .fillMaxWidth()
        .let { if (itemAction != null) it.clickable(itemAction) else it }
    Column(modifier = mod) {
        Text(
            text = topItem.compactRemainingLabel ?: "마감 임박",
            style = TextStyle(
                color = palette.deadlineColor(topItem.deadlineHealth?.status ?: DeadlineHealthStatus.SAFE),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 1
        )
        Text(
            text = topItem.title,
            style = TextStyle(
                color = palette.textPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            maxLines = 2
        )
        Spacer(modifier = GlanceModifier.height(3.dp))
        WidgetDeadlineHealthBar(
            evaluation = topItem.deadlineHealth,
            palette = palette,
            height = 5.dp
        )
    }
}

/**
 * 중형(220×170dp 기준) V3 요약 위젯.
 * 현재 수업 · 다음 수업 카드 + 가까운 학습 마감 1건과 체력바를 표시한다.
 */
@Composable
private fun MediumSummaryWidgetContent(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    WidgetFrame(palette, 16.dp) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = WIDGET_HEADER_TITLE,
                    modifier = GlanceModifier.defaultWeight().let { modifier ->
                        val openList = WidgetActionFactory.buildLearningListRequest(state.deepLinkScope,
                            "${widgetInstanceKey}_md_list")?.let(actionBuilder)
                        if (openList != null) modifier.clickable(openList) else modifier
                    },
                    style = TextStyle(
                        color = palette.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (state.hasSyncWarning) {
                    Text(
                        text = "갱신 실패",
                        style = TextStyle(
                            color = palette.error,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                } else if (state.shortDateHeaderText != null) {
                    Text(
                        text = state.shortDateHeaderText,
                        style = TextStyle(
                            color = palette.textSecondary,
                            fontSize = 9.sp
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
                    style = TextStyle(color = palette.error, fontSize = 9.sp),
                    maxLines = 1
                )
            }

            val classSection = state.classSection
            if (classSection != null) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                V3ClassSummaryCard(
                    section = classSection,
                    sizeTier = WidgetSizeTier.MEDIUM,
                    palette = palette,
                    deepLinkScope = state.deepLinkScope,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }

            val learningSection = state.learningSection?.limitVisibleItems(if (classSection != null) 1 else 2)
            if (learningSection != null) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                V3LearningSummarySection(
                    section = learningSection,
                    sizeTier = WidgetSizeTier.MEDIUM,
                    palette = palette,
                    deepLinkScope = state.deepLinkScope,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }

            Spacer(modifier = GlanceModifier.height(6.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.lastSyncedText != null) {
                    Text(
                        text = "원본 갱신 ${formatShortTime(state.lastSyncedText)}",
                        style = TextStyle(
                            color = palette.textMuted,
                            fontSize = 9.sp
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * 대형(280×260dp 기준) V3 요약 위젯.
 * 오늘의 수업(현재·다음) 카드 + 다가오는 마감 여러 건 + S08 마감 체력바 + 전체 학습 일정 이동을 표시한다.
 */
@Composable
private fun LargeSummaryWidgetContent(
    state: WidgetUiState.Summary,
    palette: WidgetV3Palette,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    WidgetFrame(palette, 17.dp) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(start = 12.dp, top = 11.dp, end = 12.dp, bottom = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = WIDGET_HEADER_TITLE,
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = palette.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (state.hasSyncWarning) {
                    Text(
                        text = "일부 갱신 실패",
                        style = TextStyle(
                            color = palette.error,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                } else if (state.longDateHeaderText != null) {
                    Text(
                        text = state.longDateHeaderText,
                        style = TextStyle(
                            color = palette.textSecondary,
                            fontSize = 10.sp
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
                    style = TextStyle(color = palette.error, fontSize = 10.sp),
                    maxLines = 1
                )
            }

            val classSection = state.classSection
            if (classSection != null) {
                Spacer(modifier = GlanceModifier.height(5.dp))
                V3ClassSummaryCard(
                    section = classSection,
                    sizeTier = WidgetSizeTier.LARGE,
                    palette = palette,
                    deepLinkScope = state.deepLinkScope,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }

            val learningLimit = when {
                classSection == null -> 4
                state.staleCacheNoticeText != null || classSection.currentConflictText != null ||
                    classSection.nextConflictText != null -> 1
                else -> 2
            }
            val learningSection = state.learningSection?.limitVisibleItems(learningLimit)
            if (learningSection != null) {
                Spacer(modifier = GlanceModifier.height(5.dp))
                V3LearningSummarySection(
                    section = learningSection,
                    sizeTier = WidgetSizeTier.LARGE,
                    palette = palette,
                    deepLinkScope = state.deepLinkScope,
                    widgetInstanceKey = widgetInstanceKey,
                    actionBuilder = actionBuilder
                )
            }

            Spacer(modifier = GlanceModifier.height(5.dp))

            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val hiddenText = learningSection?.hiddenCountText
                val leftActionLabel = when {
                    hiddenText != null -> "$hiddenText ›"
                    learningSection != null -> "전체 학습 일정 ›"
                    else -> null
                }
                if (leftActionLabel != null) {
                    val listAction = WidgetActionFactory.buildLearningListRequest(
                        scope = state.deepLinkScope,
                        widgetInstanceKey = "${widgetInstanceKey}_lg_more"
                    )?.let(actionBuilder)
                    val leftMod = GlanceModifier
                        .defaultWeight()
                        .let { if (listAction != null) it.clickable(listAction) else it }
                    Text(
                        text = leftActionLabel,
                        modifier = leftMod,
                        style = TextStyle(
                            color = palette.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                } else {
                    Spacer(modifier = GlanceModifier.defaultWeight())
                }
                if (state.lastSyncedText != null) {
                    Text(
                        text = "갱신 ${formatShortTime(state.lastSyncedText)}",
                        style = TextStyle(
                            color = palette.textMuted,
                            fontSize = 9.sp
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun V3ClassSummaryCard(
    section: WidgetClassSectionUi,
    sizeTier: WidgetSizeTier,
    palette: WidgetV3Palette,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val isLarge = sizeTier == WidgetSizeTier.LARGE
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .background(palette.classCardSurface)
            .cornerRadius(if (isLarge) 12.dp else 9.dp)
            .padding(horizontal = if (isLarge) 12.dp else 5.dp, vertical = if (isLarge) 7.dp else 6.dp)
    ) {
        if (isLarge) {
            Text(
                text = "오늘의 수업",
                style = TextStyle(
                    color = palette.classCardTitle,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(5.dp))
        }

        val unavailable = section.unavailableMessage
        if (section.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
            Text(
                text = unavailable,
                style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
                maxLines = 2
            )
            return@Column
        }

        if (section.currentClasses.isEmpty() && section.nextClasses.isEmpty()) {
            Text(
                text = "현재 수업 없음 · 오늘 남은 수업 없음",
                style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
                maxLines = 1
            )
            return@Column
        }

        V3ClassSlotBlock(
            label = "현재",
            items = section.currentClasses,
            conflictText = section.currentConflictText,
            emptyText = "현재 수업 없음",
            sizeTier = sizeTier,
            emphasize = true,
            palette = palette,
            deepLinkScope = deepLinkScope,
            widgetInstanceKey = "${widgetInstanceKey}_cur",
            actionBuilder = actionBuilder
        )
        if (isLarge) {
            Spacer(modifier = GlanceModifier.height(5.dp))
            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.classCardDivider)
            ) {}
            Spacer(modifier = GlanceModifier.height(5.dp))
        } else {
            Spacer(modifier = GlanceModifier.height(5.dp))
        }
        V3ClassSlotBlock(
            label = "다음",
            items = section.nextClasses,
            conflictText = section.nextConflictText,
            emptyText = "오늘 남은 수업 없음",
            sizeTier = sizeTier,
            emphasize = false,
            palette = palette,
            deepLinkScope = deepLinkScope,
            widgetInstanceKey = "${widgetInstanceKey}_nxt",
            actionBuilder = actionBuilder
        )
    }
}

@Composable
private fun V3ClassSlotBlock(
    label: String,
    items: List<WidgetClassItemUi>,
    conflictText: String?,
    emptyText: String,
    sizeTier: WidgetSizeTier,
    emphasize: Boolean,
    palette: WidgetV3Palette,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    if (items.isEmpty()) {
        Text(
            text = "$label · $emptyText",
            style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
            maxLines = 1
        )
        return
    }

    if (conflictText != null) {
        Text(
            text = "$label · $conflictText",
            style = TextStyle(
                color = palette.error,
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
            val itemModifier = GlanceModifier
                .fillMaxWidth()
                .let { if (itemAction != null) it.clickable(itemAction) else it }
            Text(
                text = "${item.subjectName} (${item.timeRangeText} · ${item.classroom})",
                modifier = itemModifier,
                style = TextStyle(color = palette.textPrimary, fontSize = 11.sp),
                maxLines = 1
            )
        }
        if (extraCount > 0) {
            Text(
                text = "외 ${extraCount}건 겹침 · 앱에서 시간표 충돌 확인",
                style = TextStyle(color = palette.error, fontSize = 10.sp),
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
    val slotModifier = GlanceModifier
        .fillMaxWidth()
        .let { if (slotAction != null) it.clickable(slotAction) else it }

    if (sizeTier == WidgetSizeTier.MEDIUM) {
        Column(modifier = slotModifier.padding(vertical = 1.dp)) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "$label · ${item.subjectName}",
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                if (item.classroom.isNotBlank()) {
                    Spacer(modifier = GlanceModifier.width(4.dp))
                    Text(
                        text = item.classroom,
                        style = TextStyle(color = palette.textSecondary, fontSize = 9.sp),
                        maxLines = 1
                    )
                }
            }
            Spacer(modifier = GlanceModifier.height(3.dp))
            Text(
                text = item.timeRangeText,
                style = TextStyle(color = palette.textSecondary, fontSize = 9.sp),
                maxLines = 1
            )
        }
    } else {
        Column(modifier = slotModifier) {
            Text(
                text = "$label · ${item.subjectName}",
                style = TextStyle(
                    color = palette.textPrimary,
                    fontSize = if (emphasize) 13.sp else 11.sp,
                    fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(if (emphasize) 5.dp else 4.dp))
            Text(
                text = if (item.classroom.isNotBlank()) {
                    "${item.timeRangeText} · ${item.classroom}"
                } else {
                    item.timeRangeText
                },
                style = TextStyle(color = palette.textSecondary, fontSize = 10.sp),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun V3LearningSummarySection(
    section: WidgetLearningSectionUi,
    sizeTier: WidgetSizeTier,
    palette: WidgetV3Palette,
    deepLinkScope: WidgetDeepLinkScope?,
    widgetInstanceKey: String,
    actionBuilder: (WidgetDeepLinkRequest) -> Action?
) {
    val isLarge = sizeTier == WidgetSizeTier.LARGE
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        if (isLarge) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "다가오는 마감",
                    modifier = GlanceModifier.defaultWeight(),
                    style = TextStyle(
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Text(
                    text = "7일 이내",
                    style = TextStyle(color = palette.textMuted, fontSize = 9.sp),
                    maxLines = 1
                )
            }
            Spacer(modifier = GlanceModifier.height(5.dp))
        }

        val unavailable = section.unavailableMessage
        if (section.availability != WidgetSectionAvailability.AVAILABLE && unavailable != null) {
            Text(
                text = unavailable,
                style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
                maxLines = 2
            )
            return@Column
        }

        if (section.items.isEmpty() && !section.hasMoreItems) {
            Text(
                text = "7일 이내 마감 예정 항목 없음",
                style = TextStyle(color = palette.textSecondary, fontSize = 11.sp),
                maxLines = 1
            )
            return@Column
        }

        for ((index, item) in section.items.withIndex()) {
            if (isLarge && index > 0) Spacer(modifier = GlanceModifier.height(5.dp))
            val itemAction = WidgetActionFactory.buildLearningDetailRequest(
                scope = deepLinkScope,
                item = item,
                widgetInstanceKey = widgetInstanceKey
            )?.let(actionBuilder)
            val rowModifier = GlanceModifier
                .fillMaxWidth()
                .let { if (itemAction != null) it.clickable(itemAction) else it }

            val status = item.deadlineHealth?.status ?: DeadlineHealthStatus.SAFE
            val remainingText = if (isLarge) {
                item.remainingLabel ?: item.dueAtText
            } else {
                item.compactRemainingLabel ?: item.dueAtText
            }
            val titlePrefix = if (isLarge) "" else "마감 · "

            Column(modifier = rowModifier) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$titlePrefix${item.title}",
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(
                            color = palette.textPrimary,
                            fontSize = if (isLarge) 11.sp else 10.sp,
                            fontWeight = if (isLarge) FontWeight.Medium else FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = remainingText,
                        style = TextStyle(
                            color = palette.deadlineTextColor(status),
                            fontSize = if (isLarge) 10.sp else 9.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        maxLines = 1
                    )
                }
                Spacer(modifier = GlanceModifier.height(if (isLarge) 5.dp else 4.dp))
                WidgetDeadlineHealthBar(
                    evaluation = item.deadlineHealth,
                    palette = palette,
                    height = 7.dp
                )
            }
        }
    }
}

private fun formatShortTime(lastSyncedText: String): String {
    val parts = lastSyncedText.split(' ')
    return if (parts.size == 2) parts[1] else lastSyncedText
}

private fun resolveDefaultReader(context: Context): WidgetCacheReader? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetCacheReader
}

private fun resolveDefaultSettingsRepository(context: Context): WidgetSettingsRepository? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetSettingsRepository
}

private fun resolveDefaultAppPreferencesRepository(context: Context): AppPreferencesRepository? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.appPreferencesRepository
}

private fun resolveDefaultDeepLinkIntent(
    context: Context,
    request: WidgetDeepLinkRequest
): Intent? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.createWidgetDeepLinkIntent(request)
}

private const val WIDGET_HEADER_TITLE = "숭실 학습 일정"
private const val WIDGET_SMALL_HEADER_TITLE = "SSU 일정"
