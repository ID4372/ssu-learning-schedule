package io.github.chlwhdtn03.internal

/** Structural ownership only. Nested layout tables must not supply a parent's rows/cells. */
internal class TimetableHtmlNode(
    val name: String,
    val tag: String,
    val start: Int,
    val contentStart: Int,
    val parent: TimetableHtmlNode?,
) {
    val children = mutableListOf<TimetableHtmlNode>()
    var contentEnd = contentStart
    var end = contentStart
    var closed = false

    fun content(html: String): String = html.substring(contentStart, contentEnd)
    fun markup(html: String): String = html.substring(start, end)

    fun ownedRows(): List<TimetableHtmlNode> = buildList {
        fun visit(node: TimetableHtmlNode) {
            for (child in node.children) when (child.name) {
                "table" -> Unit
                "tr" -> add(child)
                else -> visit(child)
            }
        }
        visit(this@TimetableHtmlNode)
    }

    fun cells(): List<TimetableHtmlNode> = children.filter { it.name == "td" || it.name == "th" }
    fun section(): TimetableHtmlNode? {
        var node = parent
        while (node != null && node.name != "table") {
            if (node.name in setOf("thead", "tbody", "tfoot")) return node
            node = node.parent
        }
        return null
    }
}

internal fun timetableHtmlTables(html: String): List<TimetableHtmlNode> {
    val root = TimetableHtmlNode("root", "", 0, 0, null)
    val stack = mutableListOf(root)
    val tables = mutableListOf<TimetableHtmlNode>()
    fun finishOptional(at: Int) {
        val node = stack.removeAt(stack.lastIndex)
        node.contentEnd = at
        node.end = at
        node.closed = true
    }
    fun finishCell(at: Int) {
        if (stack.last().name in setOf("td", "th")) finishOptional(at)
    }
    fun finishRow(at: Int) {
        finishCell(at)
        if (stack.last().name == "tr") finishOptional(at)
    }
    val tokens = Regex(
        """<!--[\s\S]*?-->|<(?:script|style)\b[^>]*>[\s\S]*?</(?:script|style)\s*>|</?(table|thead|tbody|tfoot|tr|th|td)\b(?:"[^"]*"|'[^']*'|[^'">])*>""",
        RegexOption.IGNORE_CASE,
    )
    for (match in tokens.findAll(html)) {
        val name = match.groupValues[1].lowercase()
        if (name.isEmpty()) continue
        if (match.value.startsWith("</")) {
            // HTML permits cells/rows to end with their parent, and tbody/tfoot with table.
            when (name) {
                "tr" -> finishCell(match.range.first)
                "thead", "tbody", "tfoot" -> finishRow(match.range.first)
                "table" -> {
                    finishRow(match.range.first)
                    if (stack.last().name in setOf("tbody", "tfoot")) finishOptional(match.range.first)
                }
            }
            val index = stack.indexOfLast { it.name == name }
            if (index <= 0) continue
            // A stray end tag inside a nested table cannot close an ancestor's row/cell.
            if (name != "table" && index < stack.indexOfLast { it.name == "table" }) continue
            val node = stack[index]
            node.contentEnd = match.range.first
            node.end = match.range.last + 1
            // Only the permitted optional endings above are repaired; other breaks stay invalid.
            node.closed = index == stack.lastIndex
            while (stack.size > index) stack.removeAt(stack.lastIndex)
        } else {
            // Adjacent cells/rows/sections are the other legal omitted-end-tag boundaries.
            when (name) {
                "td", "th" -> finishCell(match.range.first)
                "tr" -> finishRow(match.range.first)
                "tbody", "tfoot" -> {
                    finishRow(match.range.first)
                    if (stack.last().name in setOf("thead", "tbody")) finishOptional(match.range.first)
                }
            }
            val parent = stack.last()
            val node = TimetableHtmlNode(name, match.value, match.range.first, match.range.last + 1, parent)
            parent.children += node
            if (name == "table") tables += node
            stack += node
        }
    }
    root.contentEnd = html.length
    root.end = html.length
    root.closed = stack.size == 1
    return tables.ifEmpty { listOf(root) }
}
