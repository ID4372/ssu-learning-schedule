package kr.ac.ssu.learningschedule.feature.account

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.core.datastore.DataStoreSelectedSemesterStore
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import org.junit.Assert.*
import org.junit.Test

class SelectedSemesterDataStoreTest {
    @Test fun realDataStorePersistsAcrossReopenIsolatesOwnerAndErasesOnClear() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.cacheDir, "synthetic-semester-${System.nanoTime()}.preferences_pb")
        val firstJob = SupervisorJob()
        val secondJob = SupervisorJob()
        try {
            val first = DataStoreSelectedSemesterStore(PreferenceDataStoreFactory.create(
                scope = CoroutineScope(firstJob + Dispatchers.IO), produceFile = { file }
            ))
            assertNull(first.read("synthetic-A"))
            val option = SemesterOption(11, null, null, null,
                kr.ac.ssu.learningschedule.core.domain.model.Semester(2026, "2학기"))
            first.write("synthetic-A", option)
            assertEquals(option, first.read("synthetic-A"))
            assertNull(first.read("synthetic-B"))
            firstJob.cancelAndJoin()
            val second = DataStoreSelectedSemesterStore(PreferenceDataStoreFactory.create(
                scope = CoroutineScope(secondJob + Dispatchers.IO), produceFile = { file }
            ))
            assertEquals(option, second.read("synthetic-A"))
            second.clear()
            assertNull(second.read("synthetic-A"))
            assertNull(second.read("synthetic-B"))
        } finally {
            firstJob.cancelAndJoin()
            secondJob.cancelAndJoin()
            file.delete()
        }
    }
}
