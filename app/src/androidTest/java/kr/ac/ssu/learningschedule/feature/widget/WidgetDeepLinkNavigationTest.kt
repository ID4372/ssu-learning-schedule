package kr.ac.ssu.learningschedule.feature.widget

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kr.ac.ssu.learningschedule.app.MainActivity
import kr.ac.ssu.learningschedule.app.navigation.AppNavHost
import kr.ac.ssu.learningschedule.app.navigation.SystemBackSupport
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkEvent
import kr.ac.ssu.learningschedule.app.navigation.WidgetDeepLinkHandler
import kr.ac.ssu.learningschedule.app.theme.SsuScheduleTheme
import kr.ac.ssu.learningschedule.core.database.AppDatabase
import kr.ac.ssu.learningschedule.core.database.SubjectStorageCoordinator
import kr.ac.ssu.learningschedule.core.domain.model.ClassSession
import kr.ac.ssu.learningschedule.core.domain.model.LearningItem
import kr.ac.ssu.learningschedule.core.domain.model.LearningItemType
import kr.ac.ssu.learningschedule.core.domain.model.Semester
import kr.ac.ssu.learningschedule.core.domain.model.Subject
import kr.ac.ssu.learningschedule.core.sync.CacheScope
import kr.ac.ssu.learningschedule.feature.account.SemesterUiHarness
import kr.ac.ssu.learningschedule.feature.account.data.integration.AuthDataSource
import kr.ac.ssu.learningschedule.feature.account.data.integration.SemesterListResult
import kr.ac.ssu.learningschedule.feature.account.data.repository.AuthRepositoryImpl
import kr.ac.ssu.learningschedule.feature.account.domain.model.AuthFailure
import kr.ac.ssu.learningschedule.feature.account.domain.model.SemesterOption
import kr.ac.ssu.learningschedule.feature.account.presentation.login.LoginViewModel
import kr.ac.ssu.learningschedule.feature.learning.data.cache.LearningIdentity
import kr.ac.ssu.learningschedule.feature.learning.data.cache.RoomLearningCache
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteDataSource
import kr.ac.ssu.learningschedule.feature.learning.data.remote.LearningRemoteResult
import kr.ac.ssu.learningschedule.feature.learning.data.repository.LearningRepositoryImpl
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningDeadlineCandidates
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningEntry
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningFailure
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningQuery
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningState
import kr.ac.ssu.learningschedule.feature.learning.domain.repository.LearningStatus
import kr.ac.ssu.learningschedule.feature.learning.presentation.detail.LearningDetailViewModel
import kr.ac.ssu.learningschedule.feature.learning.presentation.list.LearningListViewModel
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeCategoriesResult
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeRepository
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeResult
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeScope
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeSnapshot
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.NoticeStatus
import kr.ac.ssu.learningschedule.feature.timetable.data.cache.RoomTimetableCache
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteDataSource
import kr.ac.ssu.learningschedule.feature.timetable.data.remote.TimetableRemoteResult
import kr.ac.ssu.learningschedule.feature.timetable.data.repository.TimetableRepositoryImpl
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableFailure
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableObservation
import kr.ac.ssu.learningschedule.feature.timetable.domain.repository.TimetableSnapshot
import kr.ac.ssu.learningschedule.feature.timetable.presentation.timetable.TimetableViewModel
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetClassTargetRef
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkParseResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetActionFactory
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetClassItemUi
import kr.ac.ssu.learningschedule.feature.widget.presentation.WidgetLearningItemUi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetDeepLinkNavigationTest {
    private val asyncTimeoutMillis = 10_000L
    private val kst = ZoneId.of("Asia/Seoul")

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var database: AppDatabase
    private lateinit var storageCoordinator: SubjectStorageCoordinator
    private lateinit var timetableCache: RoomTimetableCache
    private lateinit var learningCache: RoomLearningCache
    private lateinit var auth: AuthRepositoryImpl
    private lateinit var semesters: SemesterUiHarness
    private lateinit var loginModel: LoginViewModel
    private lateinit var timetableRepo: TimetableRepositoryImpl
    private lateinit var timetableModel: TimetableViewModel
    private lateinit var learningRepo: LearningRepositoryImpl
    private lateinit var learningModel: LearningListViewModel
    private lateinit var learningDetailModel: LearningDetailViewModel

    private val eventFlow = MutableStateFlow(WidgetDeepLinkEvent())
    private var nextSequence = 0L

    private val studentA = "20260001"
    private val studentB = "20269999"
    private val ownerKeyA = CacheScope.ownerKey(studentA)
    private val semesterA = Semester(2026, "1학기")
    private val optionA = SemesterOption(lmsTermId = 11, name = "2026-1", semester = semesterA)
    private val optionB = SemesterOption(lmsTermId = 22, name = "2026-2", semester = Semester(2026, "2학기"))

    private val notices = object : NoticeRepository {
        override fun fetch(scope: NoticeScope) = flowOf(NoticeResult(scope, NoticeStatus.EMPTY))
        override suspend fun fetchCategories() = NoticeCategoriesResult(NoticeStatus.EMPTY)
        override fun observe(scope: NoticeScope) = flowOf(NoticeSnapshot(scope, status = NoticeStatus.EMPTY))
        override suspend fun refresh(scope: NoticeScope) = Unit
    }

    private lateinit var seededSnapshotId: String
    private lateinit var seededCurrentObsId: String
    private lateinit var seededNextObsId: String
    private var pendingTimetableCallback: ((TimetableRemoteResult) -> Unit)? = null
    private var pendingLearningCallback: ((LearningRemoteResult) -> Unit)? = null

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        storageCoordinator = SubjectStorageCoordinator(database)
        timetableCache = RoomTimetableCache(database, storageCoordinator)
        learningCache = RoomLearningCache(database)
        auth = AuthRepositoryImpl(object : AuthDataSource {
            override fun login(studentNumber: String, password: String, completion: (AuthFailure?) -> Unit) {
                completion(null)
            }

            override fun logout(completion: (Boolean) -> Unit) {
                completion(true)
            }
        })
        semesters = SemesterUiHarness(auth)
        loginModel = LoginViewModel(auth)
        // 원격 네트워크 응답이 오지 않아도(지연/오프라인) 로컬 Room 캐시만으로 2초 이내 상세 진입하는지 검증한다.
        timetableRepo = TimetableRepositoryImpl(
            auth = auth,
            semesters = semesters.repository,
            source = TimetableRemoteDataSource { _, _, callback -> pendingTimetableCallback = callback },
            scope = semesters.scope,
            cache = timetableCache
        )
        learningRepo = LearningRepositoryImpl(
            auth = auth,
            semesters = semesters.repository,
            source = LearningRemoteDataSource { _, _, _, callback -> pendingLearningCallback = callback },
            scope = semesters.scope,
            cache = learningCache
        )
        timetableModel = TimetableViewModel(timetableRepo, semesters.repository, auth)
        learningModel = LearningListViewModel(learningRepo, semesters.repository, auth)
        learningDetailModel = LearningDetailViewModel(learningModel)

        seedRoomCachesForAccountA()
    }

    @After
    fun tearDown() {
        learningDetailModel.viewModelScope.cancel()
        learningModel.viewModelScope.cancel()
        timetableModel.viewModelScope.cancel()
        loginModel.viewModelScope.cancel()
        semesters.close()
        database.close()
    }

    @Test
    fun intentFactoryProducesDistinctNonSensitivePendingIntentsAndRejectsMalformed() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val scope = WidgetDeepLinkScope(ownerKeyA, 11, 2026, "1학기")
        val currentClassReq = WidgetActionFactory.buildClassDetailRequest(
            scope = scope,
            item = WidgetClassItemUi("자료구조", "09:00-10:30", "정보관 201", WidgetClassTargetRef(seededSnapshotId, seededCurrentObsId)),
            widgetInstanceKey = "g101"
        )!!
        val nextClassReq = WidgetActionFactory.buildClassDetailRequest(
            scope = scope,
            item = WidgetClassItemUi("자료구조", "13:00-14:30", "정보관 305", WidgetClassTargetRef(seededSnapshotId, seededNextObsId)),
            widgetInstanceKey = "g101"
        )!!
        val secondWidgetCurrentReq = WidgetActionFactory.buildClassDetailRequest(
            scope = scope,
            item = WidgetClassItemUi("자료구조", "09:00-10:30", "정보관 201", WidgetClassTargetRef(seededSnapshotId, seededCurrentObsId)),
            widgetInstanceKey = "g202"
        )!!
        val assignReq = WidgetActionFactory.buildLearningDetailRequest(
            scope = scope,
            item = WidgetLearningItemUi(
                courseId = 200,
                sourceKey = "assignment:1",
                title = "1주차 보고서",
                subjectName = "알고리즘",
                typeLabel = "과제",
                dueAtText = "오늘 23:59"
            ),
            widgetInstanceKey = "g101"
        )!!
        val videoReq = WidgetActionFactory.buildLearningDetailRequest(
            scope = scope,
            item = WidgetLearningItemUi(
                courseId = 300,
                sourceKey = "module-item:77",
                title = "2주차 영상",
                subjectName = "운영체제",
                typeLabel = "영상 강의",
                dueAtText = "내일 23:59"
            ),
            widgetInstanceKey = "g101"
        )!!
        val listReq = WidgetActionFactory.buildLearningListRequest(scope, "g101")!!

        val intents = listOf(currentClassReq, nextClassReq, secondWidgetCurrentReq, assignReq, videoReq, listReq)
            .map { request -> request to WidgetActionFactory.createLaunchIntent(context, MainActivity::class.java, request) }

        // 모든 항목·위젯 쌍은 PendingIntent 충돌 방지를 위해 Intent.filterEquals == false여야 한다.
        for (i in intents.indices) {
            val (req, intent) = intents[i]
            assertEquals(WidgetDeepLinkParseResult.Valid(req), WidgetActionFactory.parse(intent))
            val serialized = buildString {
                append(intent.dataString.orEmpty())
                val extras = intent.extras
                if (extras != null) {
                    for (key in extras.keySet()) {
                        append('|').append(key).append('=').append(extras.get(key))
                    }
                }
            }
            assertFalse("Raw student number must not appear in Intent", serialized.contains(studentA))
            assertFalse("Subject name must not appear in Intent", serialized.contains("자료구조"))
            assertFalse("Assignment title must not appear in Intent", serialized.contains("1주차 보고서"))
            assertFalse("URL must not appear in Intent", serialized.contains("https://"))

            for (j in i + 1 until intents.size) {
                assertFalse(
                    "PendingIntent collision detected between index $i and $j",
                    intent.filterEquals(intents[j].second)
                )
            }
        }

        // 비정상/위조 Intent 차단 검증
        val forgedRawOwner = Intent(context, MainActivity::class.java).apply {
            action = WidgetActionFactory.ACTION_OPEN_FROM_WIDGET
            putExtra("widget_destination", "learning_list")
            putExtra("widget_owner_key", studentA)
            putExtra("widget_term_id", 11)
            putExtra("widget_request_id", "forged-1")
        }
        assertEquals(WidgetDeepLinkParseResult.Invalid, WidgetActionFactory.parse(forgedRawOwner))

        val forgedBadSourceKey = Intent(context, MainActivity::class.java).apply {
            action = WidgetActionFactory.ACTION_OPEN_FROM_WIDGET
            putExtra("widget_destination", "learning_detail")
            putExtra("widget_owner_key", ownerKeyA)
            putExtra("widget_term_id", 11)
            putExtra("widget_course_id", 200)
            putExtra("widget_source_key", "javascript:alert(1)")
            putExtra("widget_request_id", "forged-2")
        }
        assertEquals(WidgetDeepLinkParseResult.Invalid, WidgetActionFactory.parse(forgedBadSourceKey))

        val launcherIntent = Intent(Intent.ACTION_MAIN)
        assertEquals(WidgetDeepLinkParseResult.None, WidgetActionFactory.parse(launcherIntent))
    }

    @Test
    fun warmCacheClassLearningAndExtraDeepLinksOpenExactScreensWithSafeBackstackAndMeasureLatency() {
        launchAuthenticated(studentA, optionA)
        // Warm cache 진입 전 시간표·학습 캐시가 메모리/Room에서 준비됐는지 확인
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            timetableModel.uiState.value.entries.size == 2 &&
                learningModel.currentState().snapshot.entries.size == 4
        }

        // 1. 현재 수업 클릭 -> S04 (정보관 201) -> 뒤로 -> S03 -> 뒤로 -> HOME
        val t1Start = SystemClock.elapsedRealtime()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededCurrentObsId,
                requestId = "warm_current_class"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText("강의실: 정보관 201").fetchSemanticsNodes().isNotEmpty()
        }
        val currentClassLatencyMs = SystemClock.elapsedRealtime() - t1Start
        compose.onNodeWithText("강의실: 정보관 201").assertIsDisplayed()
        assertTrue("Expected < 2000ms for cached S04, actual=${currentClassLatencyMs}ms", currentClassLatencyMs < 2_000L)
        backTo("timetable")
        backTo("home")

        // 2. 다음 수업 클릭 (동일 과목명 "자료구조", 다른 시간/강의실 "정보관 305") -> S04
        val t2Start = SystemClock.elapsedRealtime()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededNextObsId,
                requestId = "warm_next_class"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText("강의실: 정보관 305").fetchSemanticsNodes().isNotEmpty()
        }
        val nextClassLatencyMs = SystemClock.elapsedRealtime() - t2Start
        compose.onNodeWithText("강의실: 정보관 305").assertIsDisplayed()
        assertTrue("Expected < 2000ms for cached next S04, actual=${nextClassLatencyMs}ms", nextClassLatencyMs < 2_000L)
        backTo("timetable")

        // 3. 과제 클릭 (동일 제목 "1주차 보고서" 중 courseId=200 "알고리즘") -> S06 -> 뒤로 -> S05 -> 뒤로 -> HOME
        val t3Start = SystemClock.elapsedRealtime()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                courseId = 200,
                sourceKey = "assignment:1",
                requestId = "warm_assignment"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("알고리즘").fetchSemanticsNodes().isNotEmpty()
        }
        val assignmentLatencyMs = SystemClock.elapsedRealtime() - t3Start
        compose.onNodeWithText("1주차 보고서").assertIsDisplayed()
        compose.onNodeWithText("알고리즘").assertIsDisplayed()
        compose.onNodeWithText("과제").assertIsDisplayed()
        assertTrue("Expected < 2000ms for cached S06 assignment, actual=${assignmentLatencyMs}ms", assignmentLatencyMs < 2_000L)
        backTo("learning")
        backTo("home")

        // 4. 영상 강의 클릭 -> S06 -> 뒤로 -> S05
        val t4Start = SystemClock.elapsedRealtime()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                courseId = 300,
                sourceKey = "module-item:77",
                requestId = "warm_video"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("2주차 영상").fetchSemanticsNodes().isNotEmpty()
        }
        val videoLatencyMs = SystemClock.elapsedRealtime() - t4Start
        compose.onNodeWithText("영상 강의").assertIsDisplayed()
        assertTrue("Expected < 2000ms for cached S06 video, actual=${videoLatencyMs}ms", videoLatencyMs < 2_000L)
        backTo("learning")

        // 5. '그 외 N개' 클릭 -> S05 학습 일정 목록 -> 뒤로 -> HOME
        val t5Start = SystemClock.elapsedRealtime()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningList(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                requestId = "warm_extra_list"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithTag("learning_list").fetchSemanticsNodes().isNotEmpty()
        }
        val listLatencyMs = SystemClock.elapsedRealtime() - t5Start
        backTo("home")

        Log.i(
            "M45_LATENCY",
            "warm_s04_current_ms=$currentClassLatencyMs warm_s04_next_ms=$nextClassLatencyMs " +
                "warm_s06_assignment_ms=$assignmentLatencyMs warm_s06_video_ms=$videoLatencyMs warm_s05_list_ms=$listLatencyMs"
        )
    }

    @Test
    fun duplicateClicksAndRapidSwitchDoNotDuplicateBackstack() {
        launchAuthenticated(studentA, optionA)
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            learningModel.currentState().snapshot.entries.size == 4
        }

        val req = WidgetDeepLinkRequest.LearningDetail(
            ownerKey = ownerKeyA,
            lmsTermId = 11,
            courseId = 200,
            sourceKey = "assignment:1",
            requestId = "dup_assignment"
        )
        // 동일 항목 연속 3회 클릭 -> 상세 화면 중복 누적 없이 Back 1회로 S05 복귀
        repeat(3) {
            dispatchWidgetRequest(req)
            compose.waitForIdle()
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("알고리즘").fetchSemanticsNodes().isNotEmpty()
        }
        backTo("learning")

        // 수업 A 직후 영상 강의 B로 빠른 전환 -> 최종 목적지 B(S06)로 정리되고 Back 1회로 S05 복귀
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededCurrentObsId,
                requestId = "rapid_a"
            )
        )
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                courseId = 300,
                sourceKey = "module-item:77",
                requestId = "rapid_b"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("2주차 영상").fetchSemanticsNodes().isNotEmpty()
        }
        backTo("learning")
        backTo("home")
    }

    @Test
    fun coldStartLoginRestoresCachedDetailAndSeparatesLoginWaitFromCacheLatency() {
        // 프로세스 재시작 직후 미로그인 상태(S01)에서 위젯 클릭으로 진입
        setAppContent()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededCurrentObsId,
                requestId = "cold_class_1"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.LOGIN_REQUIRED_NOTICE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("학교 계정 로그인").assertIsDisplayed()
        assertTrue(compose.onAllNodesWithText("강의실: 정보관 201").fetchSemanticsNodes().isEmpty())

        // 로그인 + 동일 학기 복원 시점부터 Room 캐시 기반 S04 진입 시간 측정 (로그인 대기 시간과 분리)
        val postAuthStart = SystemClock.elapsedRealtime()
        compose.runOnIdle { auth.login(studentA, "synthetic-pw") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(optionA, optionB)))
            runBlocking { semesters.repository.select(optionA) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText("강의실: 정보관 201").fetchSemanticsNodes().isNotEmpty()
        }
        val coldPostAuthCacheLatencyMs = SystemClock.elapsedRealtime() - postAuthStart
        compose.onNodeWithText("강의실: 정보관 201").assertIsDisplayed()
        assertTrue(
            "Expected < 2000ms for post-auth cached restoration, actual=${coldPostAuthCacheLatencyMs}ms",
            coldPostAuthCacheLatencyMs < 2_000L
        )
        Log.i("M45_LATENCY", "cold_post_auth_cache_s04_ms=$coldPostAuthCacheLatencyMs")
        backTo("timetable")
        backTo("home")
    }

    @Test
    fun coldStartWrongAccountWrongSemesterAndLogoutDiscardPendingRequest() {
        // (a) 계정 불일치: A 계정의 위젯 클릭 -> B 계정 로그인 시 즉시 폐기 및 안내
        setAppContent()
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededCurrentObsId,
                requestId = "wrong_account_req"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.LOGIN_REQUIRED_NOTICE).fetchSemanticsNodes().isNotEmpty()
        }
        compose.runOnIdle { auth.login(studentB, "synthetic-pw") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.ACCOUNT_MISMATCH_NOTICE).fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(compose.onAllNodesWithText("강의실: 정보관 201").fetchSemanticsNodes().isEmpty())

        // 로그아웃 후 (b) 학기 불일치: Term 11 요청 -> A 계정 로그인 + Term 22 선택 -> 자동 전환 없이 거부
        compose.runOnIdle { auth.logout() }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText("학교 계정 로그인").fetchSemanticsNodes().isNotEmpty()
        }
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = seededCurrentObsId,
                requestId = "wrong_semester_req"
            )
        )
        compose.runOnIdle { auth.login(studentA, "synthetic-pw") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(optionA, optionB)))
            runBlocking { semesters.repository.select(optionB) }
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.SEMESTER_MISMATCH_NOTICE).fetchSemanticsNodes().isNotEmpty()
        }
        // 학기가 자동 변경되지 않았는지 확인
        assertEquals(22, semesters.repository.state.value.selected?.lmsTermId)
        assertTrue(compose.onAllNodesWithText("강의실: 정보관 201").fetchSemanticsNodes().isEmpty())

        // (c) 로그인 상태에서 위젯 요청 수신 직후 로그아웃 -> 재로그인해도 이전 요청이 재실행되지 않는다.
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningList(
                ownerKey = ownerKeyA,
                lmsTermId = 22,
                requestId = "pre_logout_req"
            )
        )
        compose.runOnIdle { auth.logout() }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText("학교 계정 로그인").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(
            compose.onAllNodesWithText(WidgetDeepLinkHandler.LOGIN_REQUIRED_NOTICE).fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun missingItemAndMalformedIntentShowSafeFallbackWithoutCrash() {
        launchAuthenticated(studentA, optionA)
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            timetableModel.uiState.value.entries.size == 2 &&
                learningModel.currentState().snapshot.entries.size == 4
        }

        // 1. 비정상 파싱 결과 -> 크래시 없이 안내 문구 표시
        nextSequence += 1L
        eventFlow.value = WidgetDeepLinkEvent(nextSequence, WidgetDeepLinkParseResult.Invalid)
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.INVALID_REQUEST_NOTICE).fetchSemanticsNodes().isNotEmpty()
        }

        // 2. 원격 조회가 실패로 종료된 뒤(이전 캐시 유지) 존재하지 않는 수업 관찰값 클릭 -> S03 안전 Fallback
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            pendingTimetableCallback != null && pendingLearningCallback != null
        }
        compose.runOnIdle {
            pendingTimetableCallback?.invoke(TimetableRemoteResult(failure = TimetableFailure.NETWORK))
            pendingLearningCallback?.invoke(LearningRemoteResult(failure = LearningFailure.NETWORK))
        }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            !timetableModel.uiState.value.loading &&
                learningModel.currentState().snapshot.status != LearningStatus.LOADING
        }

        dispatchWidgetRequest(
            WidgetDeepLinkRequest.ClassDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                academicYear = 2026,
                term = "1학기",
                snapshotId = seededSnapshotId,
                observationId = "nonexistent-observation-id",
                requestId = "missing_class"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.CLASS_NOT_FOUND_NOTICE).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText("시간표 새로고침").fetchSemanticsNodes().isNotEmpty()
        }

        // 3. 존재하지 않는 학습 항목 클릭 -> S05 안전 Fallback
        dispatchWidgetRequest(
            WidgetDeepLinkRequest.LearningDetail(
                ownerKey = ownerKeyA,
                lmsTermId = 11,
                courseId = 200,
                sourceKey = "assignment:99999",
                requestId = "missing_learning"
            )
        )
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) {
            compose.onAllNodesWithText(WidgetDeepLinkHandler.LEARNING_NOT_FOUND_NOTICE).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag("learning_list").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun seedRoomCachesForAccountA() = runBlocking {
        val syncedAt = Instant.parse("2026-03-09T00:00:00Z")
        val subjectDataStructure = Subject("자료구조")
        val sessionCurrent = ClassSession(
            subject = subjectDataStructure,
            dayOfWeek = DayOfWeek.MONDAY,
            classroom = "정보관 201",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(10, 30)
        )
        val sessionNext = ClassSession(
            subject = subjectDataStructure,
            dayOfWeek = DayOfWeek.MONDAY,
            classroom = "정보관 305",
            startTime = LocalTime.of(13, 0),
            endTime = LocalTime.of(14, 30)
        )
        timetableCache.replace(
            scope = CacheScope(ownerKeyA, 11, 2026, "1학기", "timetable"),
            snapshot = TimetableSnapshot(
                semester = Semester(2026, "1학기", listOf(subjectDataStructure)),
                observations = listOf(
                    TimetableObservation(
                        subject = subjectDataStructure,
                        name = "자료구조",
                        day = DayOfWeek.MONDAY,
                        period = "1,2",
                        periodTime = "09:00~10:30",
                        sourceTime = "월 09:00-10:30",
                        classroom = "정보관 201",
                        session = sessionCurrent
                    ),
                    TimetableObservation(
                        subject = subjectDataStructure,
                        name = "자료구조",
                        day = DayOfWeek.MONDAY,
                        period = "5,6",
                        periodTime = "13:00~14:30",
                        sourceTime = "월 13:00-14:30",
                        classroom = "정보관 305",
                        session = sessionNext
                    )
                )
            ),
            attemptedAt = syncedAt,
            succeededAt = syncedAt
        )
        val storedTimetable = requireNotNull(
            timetableCache.read(CacheScope(ownerKeyA, 11, 2026, "1학기", "timetable"))
        )
        val identity = requireNotNull(storedTimetable.snapshot?.storageIdentity)
        seededSnapshotId = identity.snapshotId
        seededCurrentObsId = identity.observationIds[0]
        seededNextObsId = identity.observationIds[1]
        assertNotNull(seededSnapshotId)

        val due1 = ZonedDateTime.of(2026, 3, 10, 23, 59, 0, 0, kst).toInstant()
        val due2 = ZonedDateTime.of(2026, 3, 11, 23, 59, 0, 0, kst).toInstant()
        val due3 = ZonedDateTime.of(2026, 3, 12, 23, 59, 0, 0, kst).toInstant()
        val due4 = ZonedDateTime.of(2026, 3, 13, 23, 59, 0, 0, kst).toInstant()
        learningCache.save(
            scope = LearningIdentity.scope(ownerKeyA, 11, LearningQuery.TODO),
            state = LearningState(
                query = LearningQuery.TODO,
                status = LearningStatus.READY,
                entries = listOf(
                    LearningEntry(
                        courseId = 100,
                        sourceKey = "assignment:1",
                        item = LearningItem(Subject("자료구조"), "1주차 보고서", LearningItemType.ASSIGNMENT, due1),
                        deadlines = LearningDeadlineCandidates(dueAt = due1.toString())
                    ),
                    LearningEntry(
                        courseId = 200,
                        sourceKey = "assignment:1",
                        item = LearningItem(Subject("알고리즘"), "1주차 보고서", LearningItemType.ASSIGNMENT, due2),
                        deadlines = LearningDeadlineCandidates(dueAt = due2.toString())
                    ),
                    LearningEntry(
                        courseId = 300,
                        sourceKey = "module-item:77",
                        item = LearningItem(Subject("운영체제"), "2주차 영상", LearningItemType.VIDEO_LECTURE, due3),
                        deadlines = LearningDeadlineCandidates(dueAt = due3.toString())
                    ),
                    LearningEntry(
                        courseId = 400,
                        sourceKey = "assignment:99",
                        item = LearningItem(Subject("네트워크"), "추가 과제", LearningItemType.ASSIGNMENT, due4),
                        deadlines = LearningDeadlineCandidates(dueAt = due4.toString())
                    )
                ),
                succeededAt = syncedAt.toEpochMilli(),
                attemptedAt = syncedAt.toEpochMilli()
            ),
            completeCourses = setOf(100, 200, 300, 400),
            courseIds = setOf(100, 200, 300, 400),
            attemptedAt = syncedAt.toEpochMilli(),
            succeededAt = syncedAt.toEpochMilli()
        )
    }

    private fun setAppContent() {
        compose.setContent {
            SsuScheduleTheme {
                val event by eventFlow.collectAsStateWithLifecycle()
                AppNavHost(
                    isPreviewEnabled = false,
                    loginViewModel = loginModel,
                    semesterViewModel = semesters.model,
                    timetableViewModel = timetableModel,
                    noticeRepository = notices,
                    learningViewModel = learningModel,
                    learningDetailViewModel = learningDetailModel,
                    widgetDeepLinkEvent = event,
                    onWidgetDeepLinkConsumed = { consumedSeq ->
                        if (eventFlow.value.sequence == consumedSeq) {
                            eventFlow.value = WidgetDeepLinkEvent(consumedSeq, WidgetDeepLinkParseResult.None)
                        }
                    }
                )
            }
        }
    }

    private fun launchAuthenticated(studentNumber: String, selectedOption: SemesterOption) {
        compose.runOnIdle { auth.login(studentNumber, "synthetic-pw") }
        compose.waitUntil(timeoutMillis = asyncTimeoutMillis) { semesters.callback != null }
        compose.runOnIdle {
            semesters.callback!!(SemesterListResult(listOf(optionA, optionB)))
            runBlocking { semesters.repository.select(selectedOption) }
        }
        setAppContent()
    }

    private fun dispatchWidgetRequest(request: WidgetDeepLinkRequest) {
        nextSequence += 1L
        eventFlow.value = WidgetDeepLinkEvent(nextSequence, WidgetDeepLinkParseResult.Valid(request))
    }

    private fun currentScreen(): String? = when {
        compose.onAllNodesWithTag("learning_detail").fetchSemanticsNodes().isNotEmpty() -> "learning_detail"
        compose.onAllNodesWithTag("learning_list").fetchSemanticsNodes().isNotEmpty() -> "learning"
        compose.onAllNodesWithText("시간표 새로고침").fetchSemanticsNodes().isNotEmpty() -> "timetable"
        compose.onAllNodes(hasText("학습 일정 전체 보기") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() -> "home"
        else -> null
    }

    private fun backTo(expected: String) {
        SystemBackSupport(compose) { compose.activity }.pressAndAwait(expected, ::currentScreen)
    }
}
