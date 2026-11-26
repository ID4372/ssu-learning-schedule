package kr.ac.ssu.learningschedule.core.sync

import java.security.MessageDigest

/** Persistence scope, independent of login/request generations (which must never be restored). */
data class CacheScope(val owner: String, val lmsTermId: Int, val academicYear: Int, val term: String,
    val source: String = "timetable") {
    val key: String get() = listOf(owner, lmsTermId.toString(), academicYear.toString(), term, source)
        .joinToString("") { "${it.length}:$it" }
    override fun toString(): String = "CacheScope(redacted)"
    companion object {
        fun ownerKey(studentNumber: String): String = MessageDigest.getInstance("SHA-256")
            .digest(studentNumber.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }
}

enum class SyncAttemptResult { SUCCESS, EMPTY, FAILED, PARTIAL }
enum class SyncFailureCode { NETWORK, EXPIRED, SERVICE, SCOPE_MISMATCH, STORAGE, PARSE, SESSION, TIMEOUT, PARSE_MISSING_HEADER, PARSE_UNSUPPORTED_HEADER, PARSE_DUPLICATE_HEADER, PARSE_HEADER_COLUMN_MISMATCH }
