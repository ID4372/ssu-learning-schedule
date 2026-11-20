package kr.ac.ssu.learningschedule.app.navigation

import android.util.Log
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.BufferedReader
import java.io.InputStreamReader
import android.os.ParcelFileDescriptor

/** Native input needs window focus even when Compose's direct View clicks already work. */
internal class SystemBackSupport(
    private val compose: ComposeContentTestRule,
    activity: () -> ComponentActivity
) {
    // Retain this test's Activity so its final lifecycle can still be diagnosed after unexpected exit.
    private val targetActivity by lazy(activity)
    private data class ActivityState(
        val resumed: Boolean, val focused: Boolean, val exited: Boolean, val component: String
    )

    fun pressAndAwait(
        expected: String,
        currentDestination: () -> String?,
        sendBack: () -> Unit = {
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        }
    ) {
        requireReady(expected, currentDestination)
        val origin = currentDestination()
        var actual = origin
        Log.i(TAG, "SYSTEM_BACK_SEND origin=$origin expected=$expected ${activityState()}")
        try {
            sendBack()
        } catch (error: Exception) {
            fail("SYSTEM_BACK_DELIVERY_FAILED", expected, currentDestination(), error)
        }
        try {
            // The caller reads NavController on the UI thread, or observes screen semantics.
            // waitUntil yields to Android as well as advancing the Compose test clock.
            compose.waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
                val state = activityState()
                if (state.exited) {
                    val focus = nativeFocus()
                    fail(systemDialog(focus) ?: "SYSTEM_BACK_ACTIVITY_EXITED", expected, actual,
                        nativeFocus = focus, state = state)
                }
                actual = currentDestination()
                actual == expected
            }
        } catch (error: ComposeTimeoutException) {
            val nativeFocus = nativeFocus()
            val state = activityState()
            if (!state.exited) actual = currentDestination()
            val category = problemAfterBack(nativeFocus, state) ?: if (actual == origin) {
                "SYSTEM_BACK_NO_TRANSITION"
            } else "NAVIGATION_DESTINATION_TIMEOUT"
            fail(category, expected, actual, error, nativeFocus, state)
        }
        // An overlay appearing while Back was in flight must not be counted as product success.
        val nativeFocus = nativeFocus()
        val state = activityState()
        problemAfterBack(nativeFocus, state)?.let {
            fail(it, expected, actual, nativeFocus = nativeFocus, state = state)
        }
        Log.i(TAG, "SYSTEM_BACK_ARRIVED expected=$expected actual=$actual $state")
    }

    private fun requireReady(expected: String, currentDestination: () -> String?) {
        val initialFocus = nativeFocus()
        systemDialog(initialFocus)?.let {
            fail(it, expected, currentDestination(), nativeFocus = initialFocus)
        }
        try {
            compose.waitUntil(timeoutMillis = TIMEOUT_MILLIS) {
                val state = activityState()
                state.resumed && state.focused
            }
        } catch (error: ComposeTimeoutException) {
            val focus = nativeFocus()
            val state = activityState()
            fail(environmentProblem(focus, state) ?: "ENVIRONMENT_ACTIVITY_WINDOW_FOCUS",
                expected, currentDestination(), error, focus, state)
        }
        val focus = nativeFocus()
        val state = activityState()
        environmentProblem(focus, state)?.let {
            fail(it, expected, currentDestination(), nativeFocus = focus, state = state)
        }
    }

    private fun activityState(): ActivityState = compose.runOnUiThread {
        val current = targetActivity
        ActivityState(
            current.lifecycle.currentState == Lifecycle.State.RESUMED,
            current.window.decorView.hasWindowFocus(),
            current.isFinishing || current.isDestroyed,
            current.componentName.flattenToShortString()
        )
    }

    private fun nativeFocus(): String {
        // Shell output stays local. Only the focused-window line is retained in diagnostics.
        return try {
            val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("dumpsys -t 2 window")
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
                BufferedReader(InputStreamReader(stream)).use { reader ->
                    var focus: String? = null
                    reader.forEachLine { line ->
                        if (focus == null && line.trimStart().startsWith("mCurrentFocus=")) {
                            focus = line.trim()
                        }
                    }
                    focus ?: "FOCUS_DIAGNOSTICS_UNAVAILABLE"
                }
            }
        } catch (error: Exception) {
            "FOCUS_DIAGNOSTICS_UNAVAILABLE:${error.javaClass.simpleName}"
        }
    }

    private fun systemDialog(focus: String): String? = when {
        focus.contains("Application Not Responding:", ignoreCase = true) -> "ENVIRONMENT_SYSTEM_ANR"
        focus.contains("Application Error:", ignoreCase = true) ||
            focus.contains("Waiting For Debugger:", ignoreCase = true) ||
            focus.contains("StrictMode Violation:", ignoreCase = true) ||
            focus.contains("Strict Mode Violation:", ignoreCase = true) -> "ENVIRONMENT_SYSTEM_ERROR_DIALOG"
        else -> null
    }

    private fun environmentProblem(focus: String, state: ActivityState): String? = when {
        systemDialog(focus) != null -> systemDialog(focus)
        focus.startsWith("FOCUS_DIAGNOSTICS_UNAVAILABLE") -> "ENVIRONMENT_DIAGNOSTICS_UNAVAILABLE"
        !state.resumed -> "ENVIRONMENT_ACTIVITY_NOT_RESUMED"
        !state.focused || !focus.contains(state.component.substringBefore('/') + "/") ->
            "ENVIRONMENT_ACTIVITY_WINDOW_FOCUS"
        else -> null
    }

    private fun problemAfterBack(focus: String, state: ActivityState): String? =
        systemDialog(focus) ?: if (state.exited) "SYSTEM_BACK_ACTIVITY_EXITED"
        else environmentProblem(focus, state)

    private fun fail(
        category: String,
        expected: String,
        actual: String?,
        cause: Throwable? = null,
        nativeFocus: String = nativeFocus(),
        state: ActivityState = activityState()
    ): Nothing {
        val message = "$category expected=$expected actual=$actual $state nativeFocus=[$nativeFocus]"
        Log.e(TAG, message)
        throw AssertionError(message).apply { if (cause != null) initCause(cause) }
    }

    private companion object {
        const val TAG = "SystemBackTest"
        const val TIMEOUT_MILLIS = 5_000L
    }
}
