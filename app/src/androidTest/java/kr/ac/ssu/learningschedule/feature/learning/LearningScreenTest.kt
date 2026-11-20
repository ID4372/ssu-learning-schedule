package kr.ac.ssu.learningschedule.feature.learning

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.*
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListContent
import android.os.Handler
import android.os.Looper
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kr.ac.ssu.learningschedule.core.integration.lms.DefaultLmsGateway
import io.github.chlwhdtn03.data.Lms.Term

/** Offline UI contract. No account, school request, screenshot or raw-response artifacts. */
class LearningScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyRetainsVideoCoverageWarningAndComparisonIsExplicit() {
        var selected: LearningQuery? = null
        compose.setContent {
            MaterialTheme { LearningListContent(LearningState(status = LearningStatus.EMPTY)) { selected = it } }
        }
        compose.onNodeWithText("조회 범위에서 반환된 항목 없음").assertIsDisplayed()
        compose.onNodeWithText("영상 수집은 공식 LMS 원본과 대조하지 않았습니다. 0건이어도 영상이 없다는 뜻은 아닙니다.").assertIsDisplayed()
        compose.onNodeWithText("추가 강좌 조회로 비교").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(LearningQuery.SUBJECTS_COMPARISON, selected) }
    }

    @Test fun partialHasDistinctStatus() {
        compose.setContent {
            MaterialTheme { LearningListContent(LearningState(status = LearningStatus.PARTIAL)) {} }
        }
        compose.onNodeWithText("일부 조회 실패 또는 원본 정보 불완전").assertIsDisplayed()
    }

    @Test fun loadingDisablesBothQueries() {
        compose.setContent {
            MaterialTheme { LearningListContent(LearningState(status = LearningStatus.LOADING)) {} }
        }
        compose.onNodeWithText("할 일 조회").assertIsNotEnabled()
        compose.onNodeWithText("추가 강좌 조회로 비교").assertIsNotEnabled()
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    @Test fun gatewayConstructionAndRejectedReadKeepMainResponsive() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val callback = CountDownLatch(1)
        val heartbeat = CountDownLatch(1)
        val callbackOffMain = AtomicBoolean()
        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val gateway = DefaultLmsGateway(scope)
                // Rejected inside the session boundary: no LMS singleton access or school request.
                gateway.learning(Term(id = 5, start_at = null, end_at = null), false, { false }) {
                    callbackOffMain.set(Looper.myLooper() != Looper.getMainLooper())
                    org.junit.Assert.assertFalse(it.success)
                    callback.countDown()
                }
                Handler(Looper.getMainLooper()).post { heartbeat.countDown() }
            }
            org.junit.Assert.assertTrue(heartbeat.await(15, TimeUnit.SECONDS))
            org.junit.Assert.assertTrue(callback.await(15, TimeUnit.SECONDS))
            org.junit.Assert.assertTrue(callbackOffMain.get())
        } finally { scope.cancel() }
    }
}
