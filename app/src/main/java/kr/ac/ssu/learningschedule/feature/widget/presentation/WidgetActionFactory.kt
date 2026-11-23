package kr.ac.ssu.learningschedule.feature.widget.presentation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.glance.action.Action
import androidx.glance.appwidget.action.actionStartActivity
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkParseResult
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkRequest
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkScope
import kr.ac.ssu.learningschedule.feature.widget.domain.model.WidgetDeepLinkValidation

/**
 * S09 홈 위젯의 항목별 클릭 액션(`S04` 수업 상세, `S06` 학습 상세, `S05` 학습 목록)을
 * 명시적 Android `Intent` 및 Glance `Action`으로 변환·파싱한다.
 *
 * 보안·식별 원칙:
 * - 비밀번호·쿠키·인증 토큰·학번 원문·과목명·과제 제목을 Intent에 담지 않는다.
 * - Android `PendingIntent`는 `Intent.extras`만 다를 경우 덮어쓰기 충돌이 발생하므로,
 *   항목·위젯별로 고유한 비민감 `data` URI를 함께 설정해 클릭 액션 간 충돌을 차단한다.
 * - 파싱 시 모든 파라미터 형식을 엄격히 검증하며, 검증을 통과해도 인증·권한이 아닌 탐색 요청으로만 취급한다.
 */
object WidgetActionFactory {
    const val ACTION_OPEN_FROM_WIDGET: String = "kr.ac.ssu.learningschedule.action.OPEN_FROM_WIDGET"

    private const val URI_SCHEME = "ssu-widget"
    private const val URI_AUTHORITY = "open"

    private const val DEST_CLASS_DETAIL = "class_detail"
    private const val DEST_LEARNING_DETAIL = "learning_detail"
    private const val DEST_LEARNING_LIST = "learning_list"
    private const val DEST_TIMETABLE = "timetable"

    private const val EXTRA_DESTINATION = "widget_destination"
    private const val EXTRA_OWNER_KEY = "widget_owner_key"
    private const val EXTRA_TERM_ID = "widget_term_id"
    private const val EXTRA_YEAR = "widget_academic_year"
    private const val EXTRA_TERM = "widget_term"
    private const val EXTRA_SNAPSHOT_ID = "widget_snapshot_id"
    private const val EXTRA_OBSERVATION_ID = "widget_observation_id"
    private const val EXTRA_COURSE_ID = "widget_course_id"
    private const val EXTRA_SOURCE_KEY = "widget_source_key"
    private const val EXTRA_REQUEST_ID = "widget_request_id"

    fun buildClassDetailRequest(
        scope: WidgetDeepLinkScope?,
        item: WidgetClassItemUi,
        widgetInstanceKey: String
    ): WidgetDeepLinkRequest.ClassDetail? {
        val currentScope = scope ?: return null
        val target = item.targetRef ?: return null
        val year = currentScope.academicYear ?: return null
        val term = currentScope.term ?: return null
        if (!WidgetDeepLinkValidation.isValidOwnerKey(currentScope.ownerKey) ||
            !WidgetDeepLinkValidation.isValidTermId(currentScope.lmsTermId) ||
            !WidgetDeepLinkValidation.isValidAcademicYear(year) ||
            !WidgetDeepLinkValidation.isValidTerm(term) ||
            !target.isValid
        ) {
            return null
        }
        val requestId = sanitizeRequestId("cls_${widgetInstanceKey}_${target.observationId}")
        return WidgetDeepLinkRequest.ClassDetail(
            ownerKey = currentScope.ownerKey,
            lmsTermId = currentScope.lmsTermId,
            academicYear = year,
            term = term,
            snapshotId = target.snapshotId,
            observationId = target.observationId,
            requestId = requestId
        )
    }

    fun buildLearningDetailRequest(
        scope: WidgetDeepLinkScope?,
        item: WidgetLearningItemUi,
        widgetInstanceKey: String
    ): WidgetDeepLinkRequest.LearningDetail? {
        val currentScope = scope ?: return null
        val sourceKey = item.sourceKey ?: return null
        if (!WidgetDeepLinkValidation.isValidOwnerKey(currentScope.ownerKey) ||
            !WidgetDeepLinkValidation.isValidTermId(currentScope.lmsTermId) ||
            !WidgetDeepLinkValidation.isValidCourseId(item.courseId) ||
            !WidgetDeepLinkValidation.isValidLearningSourceKey(sourceKey)
        ) {
            return null
        }
        val safeKey = sourceKey.replace(':', '_')
        val requestId = sanitizeRequestId("lrn_${widgetInstanceKey}_${item.courseId}_$safeKey")
        return WidgetDeepLinkRequest.LearningDetail(
            ownerKey = currentScope.ownerKey,
            lmsTermId = currentScope.lmsTermId,
            courseId = item.courseId,
            sourceKey = sourceKey,
            requestId = requestId
        )
    }

    fun buildLearningListRequest(
        scope: WidgetDeepLinkScope?,
        widgetInstanceKey: String
    ): WidgetDeepLinkRequest.LearningList? {
        val currentScope = scope ?: return null
        if (!WidgetDeepLinkValidation.isValidOwnerKey(currentScope.ownerKey) ||
            !WidgetDeepLinkValidation.isValidTermId(currentScope.lmsTermId)
        ) {
            return null
        }
        val requestId = sanitizeRequestId("list_${widgetInstanceKey}_${currentScope.lmsTermId}")
        return WidgetDeepLinkRequest.LearningList(
            ownerKey = currentScope.ownerKey,
            lmsTermId = currentScope.lmsTermId,
            requestId = requestId
        )
    }

    fun buildTimetableRequest(
        scope: WidgetDeepLinkScope?,
        widgetInstanceKey: String
    ): WidgetDeepLinkRequest.Timetable? {
        val currentScope = scope ?: return null
        if (!WidgetDeepLinkValidation.isValidOwnerKey(currentScope.ownerKey) ||
            !WidgetDeepLinkValidation.isValidTermId(currentScope.lmsTermId)
        ) {
            return null
        }
        val requestId = sanitizeRequestId("tt_${widgetInstanceKey}_${currentScope.lmsTermId}")
        return WidgetDeepLinkRequest.Timetable(
            ownerKey = currentScope.ownerKey,
            lmsTermId = currentScope.lmsTermId,
            requestId = requestId
        )
    }

    fun createLaunchIntent(
        context: Context,
        targetActivity: Class<*>,
        request: WidgetDeepLinkRequest
    ): Intent {
        return Intent(context, targetActivity).apply {
            action = ACTION_OPEN_FROM_WIDGET
            data = buildUniqueDataUri(request)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OWNER_KEY, request.ownerKey)
            putExtra(EXTRA_TERM_ID, request.lmsTermId)
            putExtra(EXTRA_REQUEST_ID, request.requestId)
            when (request) {
                is WidgetDeepLinkRequest.ClassDetail -> {
                    putExtra(EXTRA_DESTINATION, DEST_CLASS_DETAIL)
                    putExtra(EXTRA_YEAR, request.academicYear)
                    putExtra(EXTRA_TERM, request.term)
                    putExtra(EXTRA_SNAPSHOT_ID, request.snapshotId)
                    putExtra(EXTRA_OBSERVATION_ID, request.observationId)
                }
                is WidgetDeepLinkRequest.LearningDetail -> {
                    putExtra(EXTRA_DESTINATION, DEST_LEARNING_DETAIL)
                    putExtra(EXTRA_COURSE_ID, request.courseId)
                    putExtra(EXTRA_SOURCE_KEY, request.sourceKey)
                }
                is WidgetDeepLinkRequest.LearningList -> {
                    putExtra(EXTRA_DESTINATION, DEST_LEARNING_LIST)
                }
                is WidgetDeepLinkRequest.Timetable -> {
                    putExtra(EXTRA_DESTINATION, DEST_TIMETABLE)
                }
            }
        }
    }

    fun createGlanceAction(
        intent: Intent
    ): Action {
        return actionStartActivity(intent)
    }

    fun parse(intent: Intent?): WidgetDeepLinkParseResult {
        if (intent == null || intent.action != ACTION_OPEN_FROM_WIDGET) {
            return WidgetDeepLinkParseResult.None
        }

        val destination = intent.getStringExtra(EXTRA_DESTINATION)
            ?: return WidgetDeepLinkParseResult.Invalid
        val ownerKey = intent.getStringExtra(EXTRA_OWNER_KEY)
        val termId = intent.getIntExtra(EXTRA_TERM_ID, -1)
        val requestId = intent.getStringExtra(EXTRA_REQUEST_ID)

        if (!WidgetDeepLinkValidation.isValidOwnerKey(ownerKey) ||
            !WidgetDeepLinkValidation.isValidTermId(termId) ||
            !WidgetDeepLinkValidation.isValidTechnicalId(requestId)
        ) {
            return WidgetDeepLinkParseResult.Invalid
        }

        val verifiedOwnerKey = requireNotNull(ownerKey)
        val verifiedRequestId = requireNotNull(requestId)

        return when (destination) {
            DEST_CLASS_DETAIL -> {
                val year = intent.getIntExtra(EXTRA_YEAR, -1)
                val term = intent.getStringExtra(EXTRA_TERM)
                val snapshotId = intent.getStringExtra(EXTRA_SNAPSHOT_ID)
                val observationId = intent.getStringExtra(EXTRA_OBSERVATION_ID)
                if (!WidgetDeepLinkValidation.isValidAcademicYear(year) ||
                    !WidgetDeepLinkValidation.isValidTerm(term) ||
                    !WidgetDeepLinkValidation.isValidTechnicalId(snapshotId) ||
                    !WidgetDeepLinkValidation.isValidTechnicalId(observationId)
                ) {
                    WidgetDeepLinkParseResult.Invalid
                } else {
                    WidgetDeepLinkParseResult.Valid(
                        WidgetDeepLinkRequest.ClassDetail(
                            ownerKey = verifiedOwnerKey,
                            lmsTermId = termId,
                            academicYear = year,
                            term = requireNotNull(term),
                            snapshotId = requireNotNull(snapshotId),
                            observationId = requireNotNull(observationId),
                            requestId = verifiedRequestId
                        )
                    )
                }
            }
            DEST_LEARNING_DETAIL -> {
                val courseId = intent.getIntExtra(EXTRA_COURSE_ID, -1)
                val sourceKey = intent.getStringExtra(EXTRA_SOURCE_KEY)
                if (!WidgetDeepLinkValidation.isValidCourseId(courseId) ||
                    !WidgetDeepLinkValidation.isValidLearningSourceKey(sourceKey)
                ) {
                    WidgetDeepLinkParseResult.Invalid
                } else {
                    WidgetDeepLinkParseResult.Valid(
                        WidgetDeepLinkRequest.LearningDetail(
                            ownerKey = verifiedOwnerKey,
                            lmsTermId = termId,
                            courseId = courseId,
                            sourceKey = requireNotNull(sourceKey),
                            requestId = verifiedRequestId
                        )
                    )
                }
            }
            DEST_LEARNING_LIST -> WidgetDeepLinkParseResult.Valid(
                WidgetDeepLinkRequest.LearningList(
                    ownerKey = verifiedOwnerKey,
                    lmsTermId = termId,
                    requestId = verifiedRequestId
                )
            )
            DEST_TIMETABLE -> WidgetDeepLinkParseResult.Valid(
                WidgetDeepLinkRequest.Timetable(
                    ownerKey = verifiedOwnerKey,
                    lmsTermId = termId,
                    requestId = verifiedRequestId
                )
            )
            else -> WidgetDeepLinkParseResult.Invalid
        }
    }

    private fun buildUniqueDataUri(request: WidgetDeepLinkRequest): Uri {
        val builder = Uri.Builder()
            .scheme(URI_SCHEME)
            .authority(URI_AUTHORITY)
        when (request) {
            is WidgetDeepLinkRequest.ClassDetail -> {
                builder
                    .appendPath(DEST_CLASS_DETAIL)
                    .appendPath(request.snapshotId)
                    .appendPath(request.observationId)
            }
            is WidgetDeepLinkRequest.LearningDetail -> {
                builder
                    .appendPath(DEST_LEARNING_DETAIL)
                    .appendPath(request.courseId.toString())
                    .appendPath(request.sourceKey)
            }
            is WidgetDeepLinkRequest.LearningList -> {
                builder
                    .appendPath(DEST_LEARNING_LIST)
                    .appendPath(request.lmsTermId.toString())
            }
            is WidgetDeepLinkRequest.Timetable -> {
                builder
                    .appendPath(DEST_TIMETABLE)
                    .appendPath(request.lmsTermId.toString())
            }
        }
        return builder.appendQueryParameter("req", request.requestId).build()
    }

    private fun sanitizeRequestId(raw: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.take(120).ifBlank { "widget_req" }
    }
}
