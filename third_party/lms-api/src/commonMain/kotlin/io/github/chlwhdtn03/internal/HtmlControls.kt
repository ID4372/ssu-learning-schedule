package io.github.chlwhdtn03.internal

import io.github.chlwhdtn03.decodeHtmlEntities

/** SAP attribute order, whitespace and quote style are not stable across responses. */
internal fun String.htmlAttribute(name: String): String? = Regex(
    """(?:^|\s)${Regex.escape(name)}\s*=\s*(["'])(.*?)\1""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
).find(this)?.groupValues?.get(2)?.decodeHtmlEntities()

internal fun htmlTags(html: String, name: String): Sequence<String> =
    Regex("""<$name\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html).map { it.value }

internal fun controlIdForLabel(html: String, label: String): String? =
    Regex("""<label\b[^>]*>[\s\S]*?</label>""", RegexOption.IGNORE_CASE)
        .findAll(html).firstOrNull { it.value.substringAfter('>').contains(label) }
        ?.value?.substringBefore('>')?.htmlAttribute("for")

internal fun selectedControlValue(html: String, label: String): String {
    val id = controlIdForLabel(html, label) ?: return ""
    return htmlTags(html, "input").firstOrNull { it.htmlAttribute("id") == id }
        ?.htmlAttribute("value").orEmpty()
}
