package kr.ac.ssu.learningschedule.feature.account

import java.io.File
import kr.ac.ssu.learningschedule.feature.account.data.integration.LmsAuthDataSource
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import org.junit.Assert.*
import org.junit.Test

class AuthenticationSecurityTest {
    @Test fun authenticationSourcesDoNotWriteLogsOrPersistentStorage() {
        val relative = "src/main/java/kr/ac/ssu/learningschedule/feature/account"
        val directory = listOf(File(relative), File("app/$relative")).first { it.isDirectory }
        val prohibited = Regex("\\b(Log\\.|Timber\\.|println\\s*\\(|printStackTrace\\s*\\(|FileOutputStream\\s*\\(|getSharedPreferences\\s*\\(|rememberSaveable\\s*\\(|SavedStateHandle\\s*\\()")
        val files = directory.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            assertFalse("Forbidden credential output/storage API in ${file.name}", prohibited.containsMatchIn(file.readText()))
        }
    }

    @Test fun passwordIsNotAViewModelOrDataSourceField() {
        assertFalse(LoginViewModel::class.java.declaredFields.any { it.type == String::class.java })
        assertFalse(LmsAuthDataSource::class.java.declaredFields.any { it.type == String::class.java })
    }
}
