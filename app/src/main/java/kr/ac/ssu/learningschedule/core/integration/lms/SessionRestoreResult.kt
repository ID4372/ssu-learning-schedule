package kr.ac.ssu.learningschedule.core.integration.lms

/** A network failure does not erase a still-encrypted session or grant offline access. */
class SessionRestoreResult(val identity: String? = null, val retryable: Boolean = false) {
    override fun toString() = "SessionRestoreResult(retryable=$retryable, redacted)"
}
