package kr.ac.ssu.learningschedule.feature.widget.domain.model

/**
 * 위젯 클릭 시 전달되는 비민감 조회 범위 문맥.
 *
 * 학번 원문·인증 토큰·쿠키·과목명 원문은 절대 포함하지 않으며,
 * 기존 Room 캐시와 동일한 SHA-256 소유자 해시(`ownerKey`)와 학기 식별자만 보관한다.
 */
data class WidgetDeepLinkScope(
    val ownerKey: String,
    val lmsTermId: Int,
    val academicYear: Int?,
    val term: String?
) {
    override fun toString(): String = "WidgetDeepLinkScope(redacted)"
}

/**
 * Room 시간표 캐시의 특정 주간 반복 수업 관찰값을 가리키는 불투명 기술 참조.
 *
 * 과목명·강의실·리스트 순번 대신 `TimetableStorageIdentity`의 UUID(`snapshotId`, `observationId`)만 보관한다.
 */
data class WidgetClassTargetRef(
    val snapshotId: String,
    val observationId: String
) {
    val isValid: Boolean
        get() = WidgetDeepLinkValidation.isValidTechnicalId(snapshotId) &&
            WidgetDeepLinkValidation.isValidTechnicalId(observationId)

    override fun toString(): String = "WidgetClassTargetRef(redacted)"
}

/**
 * S09 홈 위젯에서 발행된 앱 내부 탐색 요청.
 *
 * 권한이나 인증 증거가 아닌 '탐색 요청'으로만 취급하며,
 * 앱 진입 후 현재 인증·계정·선택 학기·Room 캐시를 모두 재검증해 새 내부 선택 토큰을 발급한다.
 */
sealed interface WidgetDeepLinkRequest {
    val ownerKey: String
    val lmsTermId: Int
    val requestId: String

    data class ClassDetail(
        override val ownerKey: String,
        override val lmsTermId: Int,
        val academicYear: Int,
        val term: String,
        val snapshotId: String,
        val observationId: String,
        override val requestId: String
    ) : WidgetDeepLinkRequest {
        override fun toString(): String = "WidgetDeepLinkRequest.ClassDetail(redacted)"
    }

    data class LearningDetail(
        override val ownerKey: String,
        override val lmsTermId: Int,
        val courseId: Int,
        val sourceKey: String,
        override val requestId: String
    ) : WidgetDeepLinkRequest {
        override fun toString(): String = "WidgetDeepLinkRequest.LearningDetail(redacted)"
    }

    data class LearningList(
        override val ownerKey: String,
        override val lmsTermId: Int,
        override val requestId: String
    ) : WidgetDeepLinkRequest {
        override fun toString(): String = "WidgetDeepLinkRequest.LearningList(redacted)"
    }

    data class Timetable(
        override val ownerKey: String,
        override val lmsTermId: Int,
        override val requestId: String
    ) : WidgetDeepLinkRequest {
        override fun toString(): String = "WidgetDeepLinkRequest.Timetable(redacted)"
    }
}

sealed interface WidgetDeepLinkParseResult {
    data object None : WidgetDeepLinkParseResult
    data class Valid(val request: WidgetDeepLinkRequest) : WidgetDeepLinkParseResult
    data object Invalid : WidgetDeepLinkParseResult
}

object WidgetDeepLinkValidation {
    private val OWNER_HASH_REGEX = Regex("^[0-9a-f]{64}$")
    private val TECHNICAL_ID_REGEX = Regex("^[A-Za-z0-9._-]{1,128}$")
    private val ALLOWED_TERMS = setOf("1학기", "여름학기", "2학기", "겨울학기")
    private val ALLOWED_LEARNING_PREFIXES = setOf("assignment", "module-item", "component")

    fun isValidOwnerKey(ownerKey: String?): Boolean {
        return ownerKey != null && OWNER_HASH_REGEX.matches(ownerKey)
    }

    fun isValidTermId(lmsTermId: Int): Boolean = lmsTermId > 0

    fun isValidAcademicYear(year: Int): Boolean = year in 1000..9999

    fun isValidTerm(term: String?): Boolean = term != null && term in ALLOWED_TERMS

    fun isValidTechnicalId(value: String?): Boolean {
        return value != null && TECHNICAL_ID_REGEX.matches(value)
    }

    fun isValidCourseId(courseId: Int): Boolean = courseId > 0

    fun isValidLearningSourceKey(sourceKey: String?): Boolean {
        if (sourceKey.isNullOrBlank()) {
            return false
        }
        val parts = sourceKey.split(':')
        if (parts.size != 2) {
            return false
        }
        val prefix = parts[0]
        val numericId = parts[1].toIntOrNull() ?: return false
        return prefix in ALLOWED_LEARNING_PREFIXES && numericId > 0
    }
}
