package kr.ac.ssu.learningschedule.core.integration.lms

interface SessionStore {
    fun read(): String?
    fun write(value: String)
    fun clear()
}

object NoSessionStore : SessionStore {
    override fun read(): String? = null
    override fun write(value: String) = Unit
    override fun clear() = Unit
}
