package kr.ac.ssu.learningschedule.core.preferences

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.edit
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.datastore.AppPreferencesCorruptionTracker
import kr.ac.ssu.learningschedule.core.datastore.DataStoreAppPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.core.datastore.DataStoreWidgetPreferencesStore
import kr.ac.ssu.learningschedule.core.datastore.appPreferencesCorruptionHandler
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.preferences.data.repository.AppPreferencesRepositoryImpl
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesReadError
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppPreferencesSaveResult
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppThemePreference
import kr.ac.ssu.learningschedule.core.preferences.domain.model.AppUserPreferences
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarPolicy
import kr.ac.ssu.learningschedule.core.preferences.domain.model.DeadlineHealthBarValidationError
import kr.ac.ssu.learningschedule.core.preferences.domain.usecase.SaveAppPreferencesUseCase
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.widget.data.repository.WidgetSettingsRepositoryImpl
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDisplaySettings
import kr.ac.ssu.learningschedule.feature.widget.domain.repository.WidgetRefreshRequester
import okio.FileSystem
import okio.Path.Companion.toPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun defaultPreferencesUseSystemThemeAndDefaultDeadlinePolicy() = runBlocking {
        val file = newDataStoreFile("defaults")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(dataStore))

            val snapshot = repository.readPreferences()
            assertEquals(AppUserPreferences.DEFAULT, snapshot.preferences)
            assertEquals(AppThemePreference.SYSTEM, snapshot.preferences.themePreference)
            assertEquals(DeadlineHealthBarPolicy(24, 72, 168), snapshot.preferences.deadlineHealthBarPolicy)
            assertNull(snapshot.readError)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun themeAndDeadlinePolicyPersistAcrossReopenAndResetRestoresDefault() = runBlocking {
        val file = newDataStoreFile("persist")
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        val thirdJob = SupervisorJob()
        try {
            val firstDs = createRealDataStore(file, firstJob)
            val firstRepo = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(firstDs))

            val darkSaved = firstRepo.updateTheme(AppThemePreference.DARK)
            assertTrue(darkSaved is AppPreferencesSaveResult.Saved)

            val policySaved = firstRepo.updateDeadlinePolicy(12, 48, 240)
            assertEquals(
                AppPreferencesSaveResult.Saved(
                    AppUserPreferences(
                        themePreference = AppThemePreference.DARK,
                        deadlineHealthBarPolicy = DeadlineHealthBarPolicy(12, 48, 240)
                    )
                ),
                policySaved
            )

            val storedKeys = firstDs.data.first().asMap().keys.map { it.name }.toSet()
            assertEquals(
                setOf(
                    "theme_mode",
                    "deadline_urgent_hours",
                    "deadline_warning_hours",
                    "deadline_max_duration_hours"
                ),
                storedKeys
            )
            firstJob.cancelAndJoin()

            // Reopen DataStore (simulating app restart)
            val secondDs = createRealDataStore(file, secondJob)
            val secondRepo = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(secondDs))
            val restored = secondRepo.readPreferences()
            assertEquals(AppThemePreference.DARK, restored.preferences.themePreference)
            assertEquals(DeadlineHealthBarPolicy(12, 48, 240), restored.preferences.deadlineHealthBarPolicy)
            assertNull(restored.readError)

            // Switch to LIGHT and reset deadline policy
            assertTrue(secondRepo.updateTheme(AppThemePreference.LIGHT) is AppPreferencesSaveResult.Saved)
            assertEquals(
                AppPreferencesSaveResult.Saved(
                    AppUserPreferences(
                        themePreference = AppThemePreference.LIGHT,
                        deadlineHealthBarPolicy = DeadlineHealthBarPolicy.DEFAULT
                    )
                ),
                secondRepo.resetDeadlinePolicy()
            )
            secondJob.cancelAndJoin()

            val thirdDs = createRealDataStore(file, thirdJob)
            val thirdRepo = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(thirdDs))
            val afterReset = thirdRepo.readPreferences()
            assertEquals(AppThemePreference.LIGHT, afterReset.preferences.themePreference)
            assertEquals(DeadlineHealthBarPolicy.DEFAULT, afterReset.preferences.deadlineHealthBarPolicy)
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
            thirdJob.cancelAndJoin()
        }
    }

    @Test
    fun invalidDeadlinePolicyIsRejectedWithoutMutatingPersistedValues() = runBlocking {
        val file = newDataStoreFile("invalid-policy")
        val job = SupervisorJob()
        try {
            val dataStore = createRealDataStore(file, job)
            val repository = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(dataStore))
            repository.updateDeadlinePolicy(12, 48, 120)

            val urgentGeWarning = repository.updateDeadlinePolicy(48, 48, 120)
            assertEquals(
                AppPreferencesSaveResult.InvalidPolicy(
                    error = DeadlineHealthBarValidationError.URGENT_NOT_LESS_THAN_WARNING,
                    currentPreferences = AppUserPreferences(
                        themePreference = AppThemePreference.SYSTEM,
                        deadlineHealthBarPolicy = DeadlineHealthBarPolicy(12, 48, 120)
                    )
                ),
                urgentGeWarning
            )

            val warningGeMax = repository.updateDeadlinePolicy(12, 120, 120)
            assertEquals(
                AppPreferencesSaveResult.InvalidPolicy(
                    error = DeadlineHealthBarValidationError.WARNING_NOT_LESS_THAN_MAX_DURATION,
                    currentPreferences = AppUserPreferences(
                        themePreference = AppThemePreference.SYSTEM,
                        deadlineHealthBarPolicy = DeadlineHealthBarPolicy(12, 48, 120)
                    )
                ),
                warningGeMax
            )

            assertEquals(DeadlineHealthBarPolicy(12, 48, 120), repository.readPreferences().preferences.deadlineHealthBarPolicy)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun appPreferencesSurviveSemesterClearAndRemainIsolatedFromWidgetStore() = runBlocking {
        val semesterFile = newDataStoreFile("semester")
        val widgetFile = newDataStoreFile("widget")
        val prefsFile = newDataStoreFile("app-prefs")
        val job = SupervisorJob()
        try {
            val semesterStore = DataStoreSelectedSemesterStore(createRealDataStore(semesterFile, job))
            val widgetRepo = WidgetSettingsRepositoryImpl(
                DataStoreWidgetPreferencesStore(createRealDataStore(widgetFile, job))
            )
            val prefsRepo = AppPreferencesRepositoryImpl(
                DataStoreAppPreferencesStore(createRealDataStore(prefsFile, job))
            )

            prefsRepo.updateTheme(AppThemePreference.DARK)
            prefsRepo.updateDeadlinePolicy(12, 36, 120)
            widgetRepo.save(showClasses = true, showLearning = false)

            val term = SemesterOption(20262, "2026-2", semester = Semester(2026, "2학기"))
            semesterStore.write("synthetic-user", term)
            semesterStore.clear()

            assertNull(semesterStore.read("synthetic-user"))
            assertEquals(AppThemePreference.DARK, prefsRepo.readPreferences().preferences.themePreference)
            assertEquals(DeadlineHealthBarPolicy(12, 36, 120), prefsRepo.readPreferences().preferences.deadlineHealthBarPolicy)
            assertEquals(WidgetDisplaySettings(showClasses = true, showLearning = false), widgetRepo.readSettings().settings)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun corruptedFileAndLogicalCorruptionRecoverSafelyWithoutHidingError() = runBlocking {
        val corruptFile = newDataStoreFile("corrupt-bytes")
        corruptFile.writeBytes(byteArrayOf(0x00, -0x01, 0x7F, 0x33, -0x44))
        val logicalFile = newDataStoreFile("corrupt-logical")
        val job = SupervisorJob()
        try {
            val tracker = AppPreferencesCorruptionTracker()
            val corruptDs = createRealDataStore(
                file = corruptFile,
                job = job,
                corruptionHandler = appPreferencesCorruptionHandler(tracker)
            )
            val corruptRepo = AppPreferencesRepositoryImpl(
                DataStoreAppPreferencesStore(corruptDs, tracker)
            )

            val recovered = corruptRepo.readPreferences()
            assertEquals(AppUserPreferences.DEFAULT, recovered.preferences)
            assertEquals(AppPreferencesReadError.CORRUPTED_RECOVERED, recovered.readError)

            assertTrue(corruptRepo.updateTheme(AppThemePreference.LIGHT) is AppPreferencesSaveResult.Saved)
            assertNull(corruptRepo.readPreferences().readError)

            // Logical corruption: urgent >= warning written directly
            val logicalDs = createRealDataStore(logicalFile, job)
            logicalDs.edit { prefs ->
                prefs[DataStoreAppPreferencesStore.THEME_MODE_KEY] = AppThemePreference.DARK.storageValue
                prefs[DataStoreAppPreferencesStore.DEADLINE_URGENT_HOURS_KEY] = 96
                prefs[DataStoreAppPreferencesStore.DEADLINE_WARNING_HOURS_KEY] = 48
                prefs[DataStoreAppPreferencesStore.DEADLINE_MAX_DURATION_HOURS_KEY] = 168
            }
            val logicalRepo = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(logicalDs))
            val logicalRead = logicalRepo.readPreferences()
            assertEquals(AppPreferencesReadError.CORRUPTED_RECOVERED, logicalRead.readError)
            assertEquals(AppThemePreference.DARK, logicalRead.preferences.themePreference)
            assertEquals(DeadlineHealthBarPolicy.DEFAULT, logicalRead.preferences.deadlineHealthBarPolicy)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test
    fun ioFailuresSurfaceReadAndSaveFailuresAndRefreshFailureDoesNotRevertSave() = runBlocking {
        val ioFailingRepo = AppPreferencesRepositoryImpl(
            DataStoreAppPreferencesStore(FailingDataStore(IOException("disk error")))
        )
        val read = ioFailingRepo.readPreferences()
        assertEquals(AppPreferencesReadError.READ_FAILED, read.readError)
        assertEquals(AppUserPreferences.DEFAULT, read.preferences)

        val save = ioFailingRepo.updateTheme(AppThemePreference.DARK)
        assertTrue(save is AppPreferencesSaveResult.SaveFailed)
        assertEquals(AppPreferencesReadError.READ_FAILED, (save as AppPreferencesSaveResult.SaveFailed).readError)

        // Refresh failure after durable save must not revert saved preferences
        val file = newDataStoreFile("refresh-fail")
        val job = SupervisorJob()
        try {
            val repo = AppPreferencesRepositoryImpl(DataStoreAppPreferencesStore(createRealDataStore(file, job)))
            var refreshAttempts = 0
            val useCase = SaveAppPreferencesUseCase(
                repository = repo,
                refreshRequester = WidgetRefreshRequester {
                    refreshAttempts += 1
                    throw IllegalStateException("Glance refresh transient failure")
                }
            )
            val result = useCase.updateTheme(AppThemePreference.DARK)
            assertTrue(result is AppPreferencesSaveResult.Saved)
            assertEquals(1, refreshAttempts)
            assertEquals(AppThemePreference.DARK, repo.readPreferences().preferences.themePreference)
        } finally {
            job.cancelAndJoin()
        }
    }

    private fun newDataStoreFile(prefix: String): File {
        return File(tempFolder.root, "$prefix-${System.nanoTime()}.preferences_pb")
    }

    private fun createRealDataStore(
        file: File,
        job: kotlinx.coroutines.Job,
        corruptionHandler: ReplaceFileCorruptionHandler<Preferences>? = null
    ): DataStore<Preferences> {
        return DataStoreFactory.create(
            storage = OkioStorage(
                fileSystem = FileSystem.SYSTEM,
                serializer = PreferencesSerializer,
                producePath = { file.absolutePath.toPath() }
            ),
            corruptionHandler = corruptionHandler,
            scope = CoroutineScope(job + Dispatchers.IO)
        )
    }

    private class FailingDataStore(
        private val failure: Throwable
    ) : DataStore<Preferences> {
        override val data: Flow<Preferences> = flow { throw failure }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            throw failure
        }
    }
}
