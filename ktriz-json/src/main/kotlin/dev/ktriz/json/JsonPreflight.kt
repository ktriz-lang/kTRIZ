package dev.ktriz.json

/**
 * One linear, non-recursive pass over a JSON text before it is parsed: bounds the nesting depth
 * and rejects duplicate keys (the parser would silently keep the last one) and escaped keys (which
 * would hide a duplicate). It does not validate the grammar; the parser does that afterwards.
 */
internal object JsonPreflight {
    const val MAX_DEPTH = 8

    private class Frame(
        val isObject: Boolean,
    ) {
        val keys = HashSet<String>()
        var expectKey = isObject
        var key = ""
        var index = 0
    }

    fun check(text: String) {
        val stack = ArrayList<Frame>(MAX_DEPTH)
        var i = 0
        while (i < text.length) {
            when (text[i]) {
                '"' -> {
                    var end = i + 1
                    var escaped = false
                    while (end < text.length && text[end] != '"') {
                        if (text[end] == '\\') {
                            escaped = true
                            end++
                        }
                        end++
                    }
                    val top = stack.lastOrNull()
                    if (top != null && top.expectKey && end < text.length) {
                        key(stack, top, text.substring(i + 1, end), escaped)
                    }
                    i = end
                }
                '{', '[' -> {
                    if (stack.size == MAX_DEPTH) {
                        throw ModelFormatException("$", "nested deeper than $MAX_DEPTH levels")
                    }
                    stack += Frame(isObject = text[i] == '{')
                }
                '}', ']' -> stack.removeLastOrNull()
                ',' ->
                    stack.lastOrNull()?.let {
                        if (it.isObject) it.expectKey = true else it.index++
                    }
            }
            i++
        }
    }

    private fun key(
        stack: List<Frame>,
        top: Frame,
        key: String,
        escaped: Boolean,
    ) {
        top.expectKey = false
        top.key = echo(key)
        if (escaped) {
            throw ModelFormatException(path(stack), "${path(stack)}: escape sequences are not allowed in keys")
        }
        if (!top.keys.add(key)) throw ModelFormatException(path(stack), "${path(stack)}: duplicate key")
    }

    private fun path(stack: List<Frame>): String {
        val path = StringBuilder()
        for (frame in stack) {
            if (frame.isObject) {
                if (path.isNotEmpty()) path.append('.')
                path.append(frame.key)
            } else {
                path.append('[').append(frame.index).append(']')
            }
        }
        return path.toString()
    }
}
