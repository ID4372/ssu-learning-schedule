package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import kotlinx.coroutines.CancellationException
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetCacheReadResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettingsSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetSettingsReadError
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetCacheReader
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetSettingsRepository

private val WidgetLightColors = lightColorScheme(
    primary = Color(0xFF006874),
    onPrimary = Color.White,
    secondary = Color(0xFF4A6267),
    surface = Color(0xFFF6FAFB),
    onSurface = Color(0xFF171D1E),
    surfaceVariant = Color(0xFFE1ECEE),
    onSurfaceVariant = Color(0xFF3F484A)
)

private val WidgetDarkColors = darkColorScheme(
    primary = Color(0xFF4FD8EB),
    onPrimary = Color(0xFF00363D),
    secondary = Color(0xFFB1CBD0),
    surface = Color(0xFF101415),
    onSurface = Color(0xFFDFE3E4),
    surfaceVariant = Color(0xFF252D2F),
    onSurfaceVariant = Color(0xFFBFC8CA)
)

private val SsuWidgetColorProviders = ColorProviders(
    light = WidgetLightColors,
    dark = WidgetDarkColors
)

/**
 * S09 Android 홈 화면 위젯의 Jetpack Glance 구현(M4.1~M4.2).
 *
 * 현재 단계에서는 안전한 상태별 기본 화면과 DataStore 표시 항목 설정 전달까지 제공하며,
 * 실제 수업·학습 내용 요약과 항목별 표시·숨김은 M4.3, 주기·이벤트 갱신은 M4.4, 상세 딥링크는 M4.5에서 연결한다.
 */
class SsuScheduleWidget(
    private val readerProvider: (Context) -> WidgetCacheReader? = ::resolveDefaultReader,
    private val settingsProvider: (Context) -> WidgetSettingsRepository? = ::resolveDefaultSettingsRepository
) : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val uiState = loadWidgetUiState(context)
        provideContent {
            GlanceTheme(colors = SsuWidgetColorProviders) {
                SsuScheduleWidgetContent(state = uiState)
            }
        }
    }

    /**
     * 현재 프로세스의 읽기 전용 캐시 경계와 표시 설정 저장소에서 위젯 상태를 비동기로 구성한다.
     *
     * 인증이 확인되지 않으면 Room 조회를 수행하지 않고 설정값과 무관하게 `LoginRequired`를 반환한다.
     */
    suspend fun loadWidgetUiState(context: Context): WidgetUiState {
        val reader = readerProvider(context)
            ?: return WidgetUiState.ReadFailed(kind = WidgetReadFailureKind.STORAGE_ERROR)

        val result = try {
            reader.readCurrentScope()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return WidgetUiState.ReadFailed(kind = WidgetReadFailureKind.STORAGE_ERROR)
        }

        if (result is WidgetCacheReadResult.Unauthenticated) {
            return WidgetUiState.LoginRequired
        }

        val settingsSnapshot = loadDisplaySettingsSafely(context)
        return WidgetUiStateMapper.map(
            result = result,
            settingsSnapshot = settingsSnapshot
        )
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
}

@Composable
fun SsuScheduleWidgetContent(state: WidgetUiState) {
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

private fun resolveDefaultReader(context: Context): WidgetCacheReader? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetCacheReader
}

private fun resolveDefaultSettingsRepository(context: Context): WidgetSettingsRepository? {
    val provider = context.applicationContext as? WidgetDependencyProvider ?: return null
    return provider.widgetSettingsRepository
}

private const val WIDGET_HEADER_TITLE = "숭실 학습 일정"
