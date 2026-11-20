package kr.ac.ssu.learningschedule.core.platform.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.URI

/** Callers apply their feature's URL policy. This final guard never repairs a URL. */
class ExternalLinkLauncher(private val start: (Intent) -> Unit) {
    constructor(context: Context) : this({ intent -> context.startActivity(intent) })

    fun open(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        if (uri.scheme != "https" || uri.host.isNullOrBlank() || uri.rawUserInfo != null ||
            uri.port !in listOf(-1, 443) || url.any { it.isWhitespace() || it.isISOControl() }) return false
        return runCatching {
            start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.isSuccess
    }
}
