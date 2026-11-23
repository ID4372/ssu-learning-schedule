package kr.ac.ssu.learningschedule.feature.learning.presentation.detail

import java.net.URI
import java.util.Locale

internal const val MAX_DESCRIPTION_INPUT_LENGTH = 100_000
private const val MAX_NESTING_DEPTH = 64
private const val MAX_LIST_DISPLAY_DEPTH = 3

/**
 * Untrusted LMS HTML description parsed into a small, safe, display-only tree.
 * No JavaScript, raw HTML, event handlers, or unvalidated links ever survive parsing.
 */
data class SanitizedDescription(
    val blocks: List<DescriptionBlock> = emptyList(),
    val hadUnsafeContentStripped: Boolean = false
) {
    val isEmpty: Boolean get() = blocks.isEmpty()
}

sealed interface DescriptionBlock {
    data class Paragraph(val inlines: List<DescriptionInline>) : DescriptionBlock
    data class Heading(val level: Int, val inlines: List<DescriptionInline>) : DescriptionBlock
    data class ListItem(
        val ordered: Boolean,
        val index: Int,
        val depth: Int,
        val inlines: List<DescriptionInline>
    ) : DescriptionBlock
    data class Quote(val inlines: List<DescriptionInline>) : DescriptionBlock
    data object Divider : DescriptionBlock
}

sealed interface DescriptionInline {
    data class Text(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val strikethrough: Boolean = false,
        val code: Boolean = false
    ) : DescriptionInline

    data class Link(
        val text: String,
        val url: String,
        val bold: Boolean = false,
        val italic: Boolean = false
    ) : DescriptionInline

    data object LineBreak : DescriptionInline
}

/**
 * Validate an external link extracted from an untrusted HTML description.
 * Only explicit `https://` URLs with a non-blank host, no user-info, no control/whitespace chars,
 * and no backslashes are accepted. All other schemes (javascript:, data:, file:, intent:, http:, etc.)
 * are rejected.
 */
fun sanitizeExternalDescriptionUrl(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val decoded = decodeHtmlEntities(raw).trim()
    if (decoded.isEmpty()) return null
    if (decoded.any { it.isWhitespace() || it.isISOControl() } || decoded.contains('\\')) return null
    val uri = runCatching { URI(decoded) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme != "https") return null
    val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
    if (host.any { it.isWhitespace() || it.isISOControl() }) return null
    if (uri.rawUserInfo != null) return null
    if (uri.port != -1 && uri.port !in 1..65535) return null
    return decoded
}

private val DANGEROUS_DROP_CONTENT_TAGS = setOf(
    "script", "style", "iframe", "object", "embed", "applet",
    "form", "input", "button", "textarea", "select", "option",
    "svg", "math", "noscript", "template", "head", "title", "meta", "link", "base"
)

private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
private val BLOCK_BREAK_TAGS = setOf(
    "p", "div", "section", "article", "header", "footer", "main", "aside", "nav",
    "tr", "table", "thead", "tbody", "tfoot", "pre", "figure", "figcaption", "dl", "dt", "dd"
)
private val HTML_TAG_DETECT_REGEX = Regex("<\\s*/?\\s*[a-zA-Z][a-zA-Z0-9:-]*(\\s[^>]*)?>")

/**
 * Parse and sanitize an untrusted LMS assignment description (HTML or plain text).
 */
fun sanitizeLearningDescription(rawHtml: String?): SanitizedDescription {
    if (rawHtml.isNullOrBlank()) return SanitizedDescription()
    val bounded = if (rawHtml.length > MAX_DESCRIPTION_INPUT_LENGTH) {
        rawHtml.substring(0, MAX_DESCRIPTION_INPUT_LENGTH)
    } else rawHtml

    // If the input contains no HTML tags at all, treat it as plain text preserving newlines.
    if (!HTML_TAG_DETECT_REGEX.containsMatchIn(bounded) && !bounded.contains("<!--")) {
        return parsePlainText(bounded)
    }

    val parser = SafeHtmlParser(bounded)
    return parser.parse()
}

private fun parsePlainText(text: String): SanitizedDescription {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
    val paragraphs = normalized.split(Regex("\n{2,}"))
    val blocks = mutableListOf<DescriptionBlock>()
    for (paragraph in paragraphs) {
        val lines = paragraph.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) continue
        val inlines = mutableListOf<DescriptionInline>()
        lines.forEachIndexed { idx, line ->
            if (idx > 0) inlines += DescriptionInline.LineBreak
            inlines += DescriptionInline.Text(decodeHtmlEntities(line))
        }
        blocks += DescriptionBlock.Paragraph(inlines)
    }
    return SanitizedDescription(blocks = blocks)
}

private class SafeHtmlParser(private val input: String) {
    private var pos = 0
    private var hadUnsafe = false
    private val blocks = mutableListOf<DescriptionBlock>()
    private val currentInlines = mutableListOf<DescriptionInline>()

    private var boldDepth = 0
    private var italicDepth = 0
    private var underlineDepth = 0
    private var strikeDepth = 0
    private var codeDepth = 0
    private var headingLevel = 0
    private var quoteDepth = 0

    private data class ListContext(val ordered: Boolean, var nextIndex: Int = 1)
    private val listStack = ArrayDeque<ListContext>()
    private var activeListItem: Pair<ListContext, Int>? = null
    private var activeListItemDepth: Int = 0

    private var activeLinkUrl: String? = null
    private val activeLinkText = StringBuilder()
    private var activeLinkBold = false
    private var activeLinkItalic = false

    fun parse(): SanitizedDescription {
        while (pos < input.length) {
            val lt = input.indexOf('<', pos)
            if (lt < 0) {
                appendText(input.substring(pos))
                break
            }
            if (lt > pos) {
                appendText(input.substring(pos, lt))
            }
            pos = lt
            parseTagOrComment()
        }
        flushActiveLink()
        flushCurrentBlock()
        return SanitizedDescription(blocks = blocks, hadUnsafeContentStripped = hadUnsafe)
    }

    private fun parseTagOrComment() {
        // HTML comment <!-- ... -->
        if (input.startsWith("<!--", pos)) {
            val end = input.indexOf("-->", pos + 4)
            pos = if (end >= 0) end + 3 else input.length
            return
        }
        // CDATA <![CDATA[ ... ]]>
        if (input.startsWith("<![CDATA[", pos)) {
            val end = input.indexOf("]]>", pos + 9)
            pos = if (end >= 0) end + 3 else input.length
            hadUnsafe = true
            return
        }
        // DOCTYPE or processing instruction <! ... > / <? ... >
        if (pos + 1 < input.length && (input[pos + 1] == '!' || input[pos + 1] == '?')) {
            val end = input.indexOf('>', pos + 2)
            pos = if (end >= 0) end + 1 else input.length
            hadUnsafe = true
            return
        }

        val tagEnd = findTagEnd(pos + 1)
        if (tagEnd < 0) {
            // Unclosed '<' — treat as literal text if not starting a dangerous tag
            val remaining = input.substring(pos)
            if (remaining.lowercase(Locale.ROOT).startsWith("<script") ||
                remaining.lowercase(Locale.ROOT).startsWith("<style") ||
                remaining.lowercase(Locale.ROOT).startsWith("<iframe")
            ) {
                hadUnsafe = true
                pos = input.length
            } else {
                appendText(remaining)
                pos = input.length
            }
            return
        }

        val rawTag = input.substring(pos + 1, tagEnd).trim()
        pos = tagEnd + 1
        if (rawTag.isEmpty()) return

        val isClosing = rawTag.startsWith("/")
        val tagBody = if (isClosing) rawTag.substring(1).trim() else rawTag
        val isSelfClosing = !isClosing && tagBody.endsWith("/")
        val cleanBody = if (isSelfClosing) tagBody.dropLast(1).trim() else tagBody
        if (cleanBody.isEmpty()) return

        val nameEnd = cleanBody.indexOfFirst { it.isWhitespace() || it == '/' }.let { if (it < 0) cleanBody.length else it }
        val tagName = cleanBody.substring(0, nameEnd).lowercase(Locale.ROOT)
        val attrs = if (nameEnd < cleanBody.length) cleanBody.substring(nameEnd) else ""

        if (tagName in DANGEROUS_DROP_CONTENT_TAGS) {
            hadUnsafe = true
            if (!isClosing && !isSelfClosing) {
                skipUntilClosingTag(tagName)
            }
            return
        }

        if (isClosing) {
            handleCloseTag(tagName)
        } else {
            handleOpenTag(tagName, attrs, isSelfClosing)
        }
    }

    private fun findTagEnd(start: Int): Int {
        var i = start
        var quote: Char? = null
        while (i < input.length) {
            val c = input[i]
            if (quote != null) {
                if (c == quote) quote = null
            } else {
                if (c == '"' || c == '\'') quote = c
                else if (c == '>') return i
            }
            i++
        }
        return -1
    }

    private fun skipUntilClosingTag(tagName: String) {
        val needle = "</$tagName"
        var searchFrom = pos
        while (searchFrom < input.length) {
            val idx = input.indexOf(needle, searchFrom, ignoreCase = true)
            if (idx < 0) {
                pos = input.length
                return
            }
            val afterName = idx + needle.length
            if (afterName < input.length && (input[afterName] == '>' || input[afterName].isWhitespace())) {
                val closeEnd = input.indexOf('>', afterName)
                pos = if (closeEnd >= 0) closeEnd + 1 else input.length
                return
            }
            searchFrom = afterName
        }
        pos = input.length
    }

    private fun handleOpenTag(tagName: String, attrs: String, selfClosing: Boolean) {
        when (tagName) {
            "br" -> {
                if (activeLinkUrl != null) {
                    activeLinkText.append(' ')
                } else if (currentInlines.isNotEmpty() && currentInlines.last() != DescriptionInline.LineBreak) {
                    currentInlines += DescriptionInline.LineBreak
                }
            }
            "hr" -> {
                flushActiveLink()
                flushCurrentBlock()
                blocks += DescriptionBlock.Divider
            }
            "b", "strong" -> if (!selfClosing && boldDepth < MAX_NESTING_DEPTH) boldDepth++
            "i", "em" -> if (!selfClosing && italicDepth < MAX_NESTING_DEPTH) italicDepth++
            "u", "ins" -> if (!selfClosing && underlineDepth < MAX_NESTING_DEPTH) underlineDepth++
            "s", "strike", "del" -> if (!selfClosing && strikeDepth < MAX_NESTING_DEPTH) strikeDepth++
            "code", "kbd", "samp" -> if (!selfClosing && codeDepth < MAX_NESTING_DEPTH) codeDepth++
            "a" -> {
                if (!selfClosing) {
                    flushActiveLink()
                    val href = extractAttribute(attrs, "href")
                    val safeUrl = sanitizeExternalDescriptionUrl(href)
                    if (safeUrl != null) {
                        activeLinkUrl = safeUrl
                        activeLinkText.clear()
                        activeLinkBold = boldDepth > 0
                        activeLinkItalic = italicDepth > 0
                    } else if (!href.isNullOrBlank()) {
                        hadUnsafe = true
                    }
                }
            }
            "ul", "ol" -> {
                if (!selfClosing && listStack.size < MAX_NESTING_DEPTH) {
                    flushActiveLink()
                    flushCurrentBlock()
                    listStack.addLast(ListContext(ordered = tagName == "ol"))
                }
            }
            "li" -> {
                flushActiveLink()
                flushCurrentBlock()
                val ctx = listStack.lastOrNull() ?: ListContext(ordered = false).also { listStack.addLast(it) }
                val itemIdx = ctx.nextIndex++
                activeListItem = ctx to itemIdx
                activeListItemDepth = (listStack.size - 1).coerceIn(0, MAX_LIST_DISPLAY_DEPTH)
            }
            "blockquote" -> {
                if (!selfClosing && quoteDepth < MAX_NESTING_DEPTH) {
                    flushActiveLink()
                    flushCurrentBlock()
                    quoteDepth++
                }
            }
            in HEADING_TAGS -> {
                if (!selfClosing) {
                    flushActiveLink()
                    flushCurrentBlock()
                    headingLevel = tagName[1] - '0'
                }
            }
            in BLOCK_BREAK_TAGS -> {
                flushActiveLink()
                flushCurrentBlock()
            }
            "td", "th" -> {
                if (currentInlines.isNotEmpty()) appendText(" ")
            }
            else -> {
                // Unknown tags like <img>, <span>, <font>: drop tag safely, preserve inner text.
                if (attrs.contains("on", ignoreCase = true)) {
                    hadUnsafe = true
                }
            }
        }
    }

    private fun handleCloseTag(tagName: String) {
        when (tagName) {
            "b", "strong" -> if (boldDepth > 0) boldDepth--
            "i", "em" -> if (italicDepth > 0) italicDepth--
            "u", "ins" -> if (underlineDepth > 0) underlineDepth--
            "s", "strike", "del" -> if (strikeDepth > 0) strikeDepth--
            "code", "kbd", "samp" -> if (codeDepth > 0) codeDepth--
            "a" -> flushActiveLink()
            "li" -> {
                flushActiveLink()
                flushCurrentBlock()
                activeListItem = null
            }
            "ul", "ol" -> {
                flushActiveLink()
                flushCurrentBlock()
                activeListItem = null
                if (listStack.isNotEmpty()) listStack.removeLast()
            }
            "blockquote" -> {
                flushActiveLink()
                flushCurrentBlock()
                if (quoteDepth > 0) quoteDepth--
            }
            in HEADING_TAGS -> {
                flushActiveLink()
                flushCurrentBlock()
                headingLevel = 0
            }
            in BLOCK_BREAK_TAGS -> {
                flushActiveLink()
                flushCurrentBlock()
            }
        }
    }

    private fun appendText(raw: String) {
        if (raw.isEmpty()) return
        val decoded = decodeHtmlEntities(raw)
        val collapsed = collapseHtmlWhitespace(decoded)
        if (collapsed.isEmpty()) return

        if (activeLinkUrl != null) {
            activeLinkText.append(collapsed)
            return
        }

        // Avoid leading space at the start of a block or right after a line break
        val text = if (currentInlines.isEmpty() || currentInlines.last() == DescriptionInline.LineBreak) {
            collapsed.trimStart()
        } else {
            val prevEndsSpace = (currentInlines.lastOrNull() as? DescriptionInline.Text)?.text?.endsWith(' ') == true
            if (prevEndsSpace && collapsed.startsWith(' ')) collapsed.substring(1) else collapsed
        }
        if (text.isEmpty()) return

        val bold = boldDepth > 0
        val italic = italicDepth > 0
        val underline = underlineDepth > 0
        val strike = strikeDepth > 0
        val code = codeDepth > 0

        val last = currentInlines.lastOrNull()
        if (last is DescriptionInline.Text &&
            last.bold == bold && last.italic == italic &&
            last.underline == underline && last.strikethrough == strike &&
            last.code == code
        ) {
            currentInlines[currentInlines.lastIndex] = last.copy(text = last.text + text)
        } else {
            currentInlines += DescriptionInline.Text(text, bold, italic, underline, strike, code)
        }
    }

    private fun flushActiveLink() {
        val url = activeLinkUrl ?: return
        val label = activeLinkText.toString().trim().ifEmpty { url }
        currentInlines += DescriptionInline.Link(
            text = label,
            url = url,
            bold = activeLinkBold,
            italic = activeLinkItalic
        )
        activeLinkUrl = null
        activeLinkText.clear()
    }

    private fun flushCurrentBlock() {
        val cleaned = trimBlockInlines(currentInlines)
        currentInlines.clear()
        if (cleaned.isEmpty()) return

        val listItem = activeListItem
        blocks += when {
            listItem != null -> DescriptionBlock.ListItem(
                ordered = listItem.first.ordered,
                index = listItem.second,
                depth = activeListItemDepth,
                inlines = cleaned
            )
            headingLevel > 0 -> DescriptionBlock.Heading(headingLevel, cleaned)
            quoteDepth > 0 -> DescriptionBlock.Quote(cleaned)
            else -> DescriptionBlock.Paragraph(cleaned)
        }
    }
}

private fun trimBlockInlines(inlines: List<DescriptionInline>): List<DescriptionInline> {
    if (inlines.isEmpty()) return emptyList()
    val result = inlines.toMutableList()
    while (result.isNotEmpty() && result.first() == DescriptionInline.LineBreak) {
        result.removeAt(0)
    }
    while (result.isNotEmpty() && result.last() == DescriptionInline.LineBreak) {
        result.removeAt(result.lastIndex)
    }
    if (result.isNotEmpty()) {
        val first = result.first()
        if (first is DescriptionInline.Text) {
            val trimmed = first.text.trimStart()
            if (trimmed.isEmpty()) result.removeAt(0) else result[0] = first.copy(text = trimmed)
        }
    }
    if (result.isNotEmpty()) {
        val last = result.last()
        if (last is DescriptionInline.Text) {
            val trimmed = last.text.trimEnd()
            if (trimmed.isEmpty()) result.removeAt(result.lastIndex) else result[result.lastIndex] = last.copy(text = trimmed)
        }
    }
    return result.filter { inline ->
        when (inline) {
            is DescriptionInline.Text -> inline.text.isNotEmpty()
            is DescriptionInline.Link -> inline.text.isNotEmpty()
            DescriptionInline.LineBreak -> true
        }
    }
}

private fun extractAttribute(attrs: String, name: String): String? {
    if (attrs.isBlank()) return null
    val pattern = Regex(
        """(?i)(?:^|\s)${Regex.escape(name)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+))"""
    )
    val match = pattern.find(attrs) ?: return null
    return match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value
}

private fun collapseHtmlWhitespace(text: String): String {
    val sb = StringBuilder(text.length)
    var inSpace = false
    for (c in text) {
        if (c == '\u00A0') {
            sb.append(' ')
            inSpace = true
        } else if (c.isWhitespace()) {
            if (!inSpace) {
                sb.append(' ')
                inSpace = true
            }
        } else if (!c.isISOControl()) {
            sb.append(c)
            inSpace = false
        }
    }
    return sb.toString()
}

internal fun decodeHtmlEntities(text: String): String {
    if (!text.contains('&')) return text
    val sb = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        if (text[i] == '&') {
            val semi = text.indexOf(';', i + 1)
            if (semi in (i + 2)..(i + 12)) {
                val entity = text.substring(i + 1, semi)
                val decoded = decodeSingleEntity(entity)
                if (decoded != null) {
                    sb.append(decoded)
                    i = semi + 1
                    continue
                }
            }
        }
        sb.append(text[i])
        i++
    }
    return sb.toString()
}

private fun decodeSingleEntity(entity: String): String? = when (entity) {
    "amp" -> "&"
    "lt" -> "<"
    "gt" -> ">"
    "quot" -> "\""
    "apos" -> "'"
    "nbsp" -> "\u00A0"
    "middot" -> "·"
    "bull" -> "•"
    "ndash" -> "–"
    "mdash" -> "—"
    "lsquo" -> "‘"
    "rsquo" -> "’"
    "ldquo" -> "“"
    "rdquo" -> "”"
    "hellip" -> "…"
    "copy" -> "©"
    else -> {
        if (entity.startsWith("#")) {
            val codePoint = if (entity.startsWith("#x", ignoreCase = true)) {
                entity.substring(2).toIntOrNull(16)
            } else {
                entity.substring(1).toIntOrNull(10)
            }
            if (codePoint != null && codePoint >= 0x20 && Character.isValidCodePoint(codePoint) &&
                !Character.isISOControl(codePoint)
            ) {
                String(Character.toChars(codePoint))
            } else null
        } else null
    }
}
