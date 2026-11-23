package kr.ac.ssu.learningschedule.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkEvent
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkParseResult
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetActionFactory

class MainActivity : ComponentActivity() {
    private var deepLinkSequence: Long = 0L
    private val widgetDeepLinkEvent = MutableStateFlow(WidgetDeepLinkEvent())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            dispatchWidgetIntent(intent)
        }
        enableEdgeToEdge()
        val appPreferencesRepository = (application as? SsuScheduleApplication)?.appPreferencesRepository
        setContent {
            val preferencesSnapshot by (appPreferencesRepository?.observePreferences()
                ?: MutableStateFlow(AppPreferencesSnapshot()))
                .collectAsStateWithLifecycle(initialValue = AppPreferencesSnapshot())
            val systemDarkTheme = isSystemInDarkTheme()
            val darkTheme = preferencesSnapshot.preferences.themePreference
                .resolveDarkTheme(systemDarkTheme)
            val deadlinePolicy = preferencesSnapshot.preferences.deadlineHealthBarPolicy

            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle
                )
                onDispose { }
            }

            SsuScheduleTheme(
                darkTheme = darkTheme,
                deadlineHealthBarPolicy = deadlinePolicy
            ) {
                val event by widgetDeepLinkEvent.collectAsStateWithLifecycle()
                AppNavHost(
                    widgetDeepLinkEvent = event,
                    onWidgetDeepLinkConsumed = ::consumeWidgetDeepLink
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        dispatchWidgetIntent(intent)
    }

    private fun dispatchWidgetIntent(incoming: Intent?) {
        if (incoming == null) {
            return
        }
        // 최근 앱 목록(Recents)에서 재진입할 때는 이전 위젯 클릭 Intent를 재실행하지 않는다.
        if ((incoming.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
            return
        }
        val parsed = WidgetActionFactory.parse(incoming)
        if (parsed == WidgetDeepLinkParseResult.None) {
            return
        }
        deepLinkSequence += 1L
        widgetDeepLinkEvent.value = WidgetDeepLinkEvent(
            sequence = deepLinkSequence,
            result = parsed
        )
    }

    private fun consumeWidgetDeepLink(sequence: Long) {
        val current = widgetDeepLinkEvent.value
        if (current.sequence == sequence) {
            widgetDeepLinkEvent.value = WidgetDeepLinkEvent(
                sequence = sequence,
                result = WidgetDeepLinkParseResult.None
            )
        }
    }
}
