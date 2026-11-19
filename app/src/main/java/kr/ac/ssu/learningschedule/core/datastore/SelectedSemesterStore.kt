package kr.ac.ssu.learningschedule.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption

interface SelectedSemesterStore {
    suspend fun read(studentNumber: String): SemesterOption?
    suspend fun write(studentNumber: String, option: SemesterOption)
    suspend fun clear()
}

/** Single selected-user record. No authentication secret or raw student number is stored. */
class DataStoreSelectedSemesterStore(private val dataStore: DataStore<Preferences>) : SelectedSemesterStore {
    override suspend fun read(studentNumber: String): SemesterOption? {
        val preferences = dataStore.data.first()
        if (preferences[OWNER] != ownerKey(studentNumber)) return null
        val id = preferences[TERM_ID] ?: return null
        if (id <= 0) return null
        val year = preferences[YEAR]
        val term = preferences[USAINT_TERM]
        val semester = if (year != null && year in 1000..9999 &&
            term in listOf("1학기", "여름학기", "2학기", "겨울학기")) {
            Semester(year, requireNotNull(term))
        } else null
        return SemesterOption(id, preferences[NAME], preferences[START], preferences[END], semester)
    }

    override suspend fun write(studentNumber: String, option: SemesterOption) {
        require(option.isSelectable)
        dataStore.edit { preferences ->
            preferences.clear()
            preferences[OWNER] = ownerKey(studentNumber)
            preferences[TERM_ID] = requireNotNull(option.lmsTermId)
            option.semester?.let {
                preferences[YEAR] = it.academicYear
                preferences[USAINT_TERM] = it.term
            }
            option.name?.let { preferences[NAME] = it }
            option.startsAt?.let { preferences[START] = it }
            option.endsAt?.let { preferences[END] = it }
        }
    }

    override suspend fun clear() { dataStore.edit { it.clear() } }

    private fun ownerKey(identity: String): String = MessageDigest.getInstance("SHA-256")
        .digest(identity.toByteArray(Charsets.UTF_8)).joinToString("") { byte -> "%02x".format(byte) }

    private companion object {
        val YEAR = intPreferencesKey("usaint_year")
        val USAINT_TERM = stringPreferencesKey("usaint_term")
        val OWNER = stringPreferencesKey("owner")
        val TERM_ID = intPreferencesKey("lms_term_id")
        val NAME = stringPreferencesKey("term_name")
        val START = stringPreferencesKey("starts_at")
        val END = stringPreferencesKey("ends_at")
    }
}
