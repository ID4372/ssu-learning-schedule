package kr.ac.ssu.learningschedule.feature.timetable.infrastructure.browser

import android.content.Context
import android.content.Intent
import android.net.Uri
import kr.ac.ssu.learningschedule.feature.timetable.domain.usecase.CourseLink

/** Receives only domain-approved URLs. No account state, extras, cookies or headers. */
class ExternalLinkLauncher(private val start: (Intent) -> Unit) {
    constructor(context: Context) : this({ intent -> context.startActivity(intent) })

    fun open(link: CourseLink.Available): Boolean = runCatching {
        start(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }.isSuccess
}
