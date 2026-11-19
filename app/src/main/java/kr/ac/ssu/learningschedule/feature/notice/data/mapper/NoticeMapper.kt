package kr.ac.ssu.learningschedule.feature.notice.data.mapper

import java.net.URI
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kr.ac.ssu.learningschedule.core.domain.model.Notice
import kr.ac.ssu.learningschedule.core.domain.model.NoticeCategory
import kr.ac.ssu.learningschedule.feature.notice.domain.repository.*

class NoticeMapper {
    internal fun map(data: JsonObject, scope: NoticeScope): NoticeResult {
        val current = integer(data, "currentPage")
        val total = integer(data, "totalPages")
        val items = data["items"] as? JsonArray
        val emptyValue = data["empty"] as? JsonPrimitive
        val empty = if (emptyValue?.isString == false) emptyValue.booleanOrNull else null
        if (current == null || current != scope.page || total == null || total < 1 || current > total) {
            return invalid(scope, NoticeProblem.PAGINATION)
        }
        val page = NoticePage(current, total)
        if (items == null || empty == null || empty != items.isEmpty()) {
            return invalid(scope, NoticeProblem.ENVELOPE).copy(page = page)
        }
        val notices = linkedMapOf<NoticeKey, IdentifiedNotice>()
        val issues = mutableListOf<NoticeIssue>()
        for ((index, element) in items.withIndex()) {
            val row = element as? JsonObject
            if (row == null) {
                issues.add(NoticeIssue(index, NoticeProblem.REQUIRED_FIELD))
                continue
            }
            val title = string(row, "title")
            val source = string(row, "department")
            val category = string(row, "category")
            val url = string(row, "link")
            val date = string(row, "date")
            if (title.isNullOrBlank() || source.isNullOrBlank() || category.isNullOrBlank() || url.isNullOrBlank() || date == null) {
                issues.add(NoticeIssue(index, NoticeProblem.REQUIRED_FIELD))
                continue
            }
            if (!isSafeOriginalUrl(url)) {
                issues.add(NoticeIssue(index, NoticeProblem.URL))
                continue
            }
            val posted = try {
                LocalDate.parse(date)
            } catch (_: DateTimeParseException) {
                null
            }
            if (posted == null) {
                issues.add(NoticeIssue(index, NoticeProblem.DATE))
                continue
            }
            // List connector currently emits null. Non-null semantics/confidence need re-verification.
            if (row["deadlineAt"] != null && row["deadlineAt"] != JsonNull) {
                issues.add(NoticeIssue(index, NoticeProblem.UNVERIFIED_DEADLINE))
                continue
            }
            val key = NoticeKey(scope.source, source, url)
            val notice = Notice(title, posted, null, source, url, setOf(NoticeCategory(category)))
            val previous = notices[key]
            if (previous == null) {
                notices[key] = IdentifiedNotice(key, notice)
            } else if (previous.notice.copy(categories = notice.categories) == notice) {
                notices[key] = previous.copy(notice = previous.notice.copy(categories = previous.notice.categories + notice.categories))
            } else {
                issues.add(NoticeIssue(index, NoticeProblem.CONFLICTING_DUPLICATE))
            }
        }
        val status = when {
            issues.isNotEmpty() -> NoticeStatus.INVALID_RESPONSE
            notices.isEmpty() -> NoticeStatus.EMPTY
            else -> NoticeStatus.SUCCESS
        }
        return NoticeResult(scope, status, notices.values.toList(), page, issues)
    }

    internal fun mapCategories(data: JsonObject): NoticeCategoriesResult {
        val items = data["categories"] as? JsonArray
            ?: return NoticeCategoriesResult(NoticeStatus.INVALID_RESPONSE)
        val categories = linkedMapOf<String, AvailableNoticeCategory>()
        for (item in items) {
            val row = item as? JsonObject
                ?: return NoticeCategoriesResult(NoticeStatus.INVALID_RESPONSE)
            val slug = string(row, "slug")
            val label = string(row, "label")
            if (slug.isNullOrBlank() || label.isNullOrBlank()) {
                return NoticeCategoriesResult(NoticeStatus.INVALID_RESPONSE)
            }
            val value = AvailableNoticeCategory(slug, NoticeCategory(label))
            if (categories.containsKey(slug) && categories[slug] != value) {
                return NoticeCategoriesResult(NoticeStatus.INVALID_RESPONSE)
            }
            categories[slug] = value
        }
        val status = if (categories.isEmpty()) {
            NoticeStatus.EMPTY
        } else {
            NoticeStatus.SUCCESS
        }
        return NoticeCategoriesResult(status, categories.values.toList())
    }

    /** Exact observed host only; absolute HTTP(S), default ports, no credentials or repairs. */
    fun isSafeOriginalUrl(value: String): Boolean {
        val uri = try {
            URI(value)
        } catch (_: java.net.URISyntaxException) {
            return false
        }
        val scheme = uri.scheme?.lowercase()
        return scheme in setOf("http", "https") && uri.host?.lowercase() == "scatch.ssu.ac.kr" &&
            uri.rawUserInfo == null && (uri.port == -1 || (scheme == "https" && uri.port == 443) ||
            (scheme == "http" && uri.port == 80)) && !value.contains('\\')
    }

    private fun string(row: JsonObject, field: String): String? {
        val primitive = row[field] as? JsonPrimitive ?: return null
        return if (primitive.isString) primitive.content else null
    }

    private fun integer(row: JsonObject, field: String): Int? {
        val primitive = row[field] as? JsonPrimitive ?: return null
        return if (!primitive.isString) primitive.intOrNull else null
    }

    private fun invalid(scope: NoticeScope, problem: NoticeProblem): NoticeResult {
        return NoticeResult(scope, NoticeStatus.INVALID_RESPONSE, issues = listOf(NoticeIssue(null, problem)))
    }
}
