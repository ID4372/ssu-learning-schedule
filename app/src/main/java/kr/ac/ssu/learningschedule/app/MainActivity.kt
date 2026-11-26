package kr.ac.ssu.learningschedule.app

import android.content.Intent
import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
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
import kr.ac.ssu.learningschedule.app.startup.LaunchSplashGate
import kr.ac.ssu.learningschedule.app.startup.StartupSplashHost
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSnapshot
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkParseResult
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetActionFactory

class MainActivity : ComponentActivity() {
    private companion object { val launchSplashGate = LaunchSplashGate() }
    private var deepLinkSequence: Long = 0L
    private val startupSplashVisible = MutableStateFlow(false)
    private val startupSplashReady = MutableStateFlow(Build.VERSION.SDK_INT < 31)
    private val widgetDeepLinkEvent = MutableStateFlow(WidgetDeepLinkEvent())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val animationsEnabled = if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled() else
            Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        startupSplashVisible.value = launchSplashGate.shouldPlay(
            isLauncher = intent?.action == Intent.ACTION_MAIN && intent?.hasCategory(Intent.CATEGORY_LAUNCHER) == true,
            isRecreation = savedInstanceState != null,
            animationsEnabled = animationsEnabled,
        )
        if (Build.VERSION.SDK_INT >= 31) {
            // The matching Compose wordmark is already drawn underneath; avoid a second icon fade.
            splashScreen.setOnExitAnimationListener { view ->
                view.remove()
                startupSplashReady.value = true
            }
        }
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
                val showSplash by startupSplashVisible.collectAsStateWithLifecycle()
                val splashReady by startupSplashReady.collectAsStateWithLifecycle()
                StartupSplashHost(visible = showSplash, onFinished = { startupSplashVisible.value = false },
                    playAnimation = splashReady) {
                    AppNavHost(
                        widgetDeepLinkEvent = event,
                        onWidgetDeepLinkConsumed = ::consumeWidgetDeepLink
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        startupSplashVisible.value = false
        setIntent(intent)
        dispatchWidgetIntent(intent)
    }

    override fun onStop() {
        // Returning from the background must not resume an unfinished introduction.
        startupSplashVisible.value = false
        super.onStop()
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
