package kr.ac.ssu.learningschedule.app.startup

import java.util.concurrent.atomic.AtomicBoolean

/** One claim for the process, including starts that intentionally bypass the introduction. */
internal class LaunchSplashGate {
    private val firstActivity = AtomicBoolean(true)

    fun shouldPlay(isLauncher: Boolean, isRecreation: Boolean, animationsEnabled: Boolean): Boolean {
        val first = firstActivity.getAndSet(false)
        return first && isLauncher && !isRecreation && animationsEnabled
    }
}
