package dev.ktriz.analysis

private const val ALWAYS_ESCAPED = "\\`*_[]<>&#|~"
private const val LINE_START_ESCAPED = "-+=:"
private val ORDERED_LIST = Regex("""^(\d{1,9})([.)])""")

private fun isBreakOrControl(c: Char): Boolean = c.isISOControl() || c == '\u2028' || c == '\u2029'

private fun escapeCharacters(line: String): String =
    buildString {
        line.forEach { c ->
            if (c in ALWAYS_ESCAPED) append('\\')
            append(c)
        }
    }

private fun escapeLine(line: String): String {
    val escaped = escapeCharacters(line)
    if (escaped.isNotEmpty() && escaped[0] in LINE_START_ESCAPED) return "\\$escaped"
    return escaped.replaceFirst(ORDERED_LIST, "$1\\\\$2")
}

/** [text] as one line of Markdown, for headings and list items. */
internal fun escapeInline(text: String): String {
    val oneLine = StringBuilder()
    var gap = false
    text.forEach { c ->
        if (isBreakOrControl(c)) {
            gap = true
        } else {
            if (gap) oneLine.append(' ')
            gap = false
            oneLine.append(c)
        }
    }
    return escapeLine(oneLine.toString().trim())
}

/** [text] as Markdown paragraphs; leading white space is dropped so that no line becomes a code block. */
internal fun escapeBlock(text: String): String =
    text
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .replace('\u2028', '\n')
        .replace('\u2029', '\n')
        .split('\n')
        .joinToString("\n") { line ->
            val cleaned = line.map { if (it.isISOControl()) ' ' else it }.joinToString("")
            escapeLine(cleaned.trimStart())
        }
