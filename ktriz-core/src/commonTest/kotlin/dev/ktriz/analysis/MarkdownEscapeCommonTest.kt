package dev.ktriz.analysis

import kotlin.test.Test
import kotlin.test.assertEquals

/** The core cases of the Markdown escaping, whose regular expressions differ between platforms. */
class MarkdownEscapeCommonTest {
    @Test
    fun blockStarts() {
        assertEquals("1\\. x", escapeInline("1. x"))
        assertEquals("12\\) x", escapeInline("12) x"))
        assertEquals("\\# x", escapeInline("# x"))
        assertEquals("\\- x", escapeInline("- x"))
        assertEquals("text\n\\===", escapeBlock("text\n==="))
    }

    @Test
    fun controlCharactersAndLineSeparators() {
        assertEquals("a \\# b c", escapeInline(" a\r\n# b\tc "))
        assertEquals("a \\[31mb", escapeInline("a\u001b[31mb"))
        assertEquals("a b c", escapeInline("a\u2028b\u0085c"))
        assertEquals("a\nb\nc d\n1\\. e", escapeBlock("a\r\nb\rc\u001bd\u20281. e"))
    }
}
