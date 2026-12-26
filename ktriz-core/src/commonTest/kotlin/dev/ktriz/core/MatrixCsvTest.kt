package dev.ktriz.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val HEADER = "improving,worsening,principles,sources"
private const val BOM = "\uFEFF"

private fun parse(text: String): Map<Pair<Int, Int>, List<Int>> =
    MatrixCsv.parse(text.lineSequence()).mapValues { (_, principles) -> principles.map { it.id } }

private fun rejected(
    text: String,
    message: String,
) {
    assertEquals(message, assertFailsWith<IllegalStateException> { parse(text) }.message)
}

/** The parser accepts and rejects the same files with the same messages on every platform. */
class MatrixCsvTest {
    @Test
    fun acceptedShapes() {
        val expected = mapOf((1 to 2) to listOf(15, 8))
        assertEquals(expected, parse("# comment\n\n$HEADER\n1,2,15 8,TEST"))
        assertEquals(expected, parse("$BOM$HEADER\r\n1,2,15 8,TEST\r\n"))
        assertEquals(expected, parse("\t01 , 002 ,  015\t 8 , TEST "))
        assertEquals(mapOf((39 to 1) to listOf(40, 1)), parse("39,1,40 1,TEST"))
        // trim() removes non-breaking spaces around a column; inside a list they do not separate.
        assertEquals(expected, parse("\u00A01\u00A0,2,15 8\u00A0,TEST"))
    }

    @Test
    fun byteOrderMarks() {
        rejected("$BOM$BOM$HEADER\n1,2,15,TEST", "line 1: 'improving' is not a valid integer: '${BOM}improving'")
    }

    @Test
    fun structure() {
        rejected("1,2,15,TEST\n$HEADER", "line 2: header row is only allowed as the first non-comment line")
        rejected(
            "1,2,15,8,TEST",
            "line 1: expected exactly 4 comma-separated columns (improving,worsening,principles,sources), " +
                "found 5: '1,2,15,8,TEST' -- if this is meant to be a comma-separated principles list " +
                "(e.g. '15,8,29,34'), use spaces instead ('15 8 29 34')",
        )
        rejected(
            "1,3,15,8",
            "line 1: 'sources' column is purely numeric ('8') -- a genuine provenance note is never purely " +
                "numeric, so this looks like a comma-separated principles list that happened to land on exactly " +
                "four columns (e.g. '1,3,15,8' meaning principles '15,8') -- use a space-separated principles " +
                "list instead ('15 8') and a real provenance note in the sources column",
        )
    }

    @Test
    fun parameterIds() {
        rejected("x,2,15,TEST", "line 1: 'improving' is not a valid integer: 'x'")
        rejected("1,+2,15,TEST", "line 1: 'worsening' is not a valid integer: '+2'")
        rejected("-1,2,15,TEST", "line 1: 'improving' is not a valid integer: '-1'")
        rejected("\u0661,2,15,TEST", "line 1: 'improving' is not a valid integer: '\u0661'")
        for (id in listOf(0, 40, 41)) {
            rejected(
                "$id,2,15,TEST",
                "line 1: 'improving' id $id is out of range (1..39) -- this parser only accepts the classical " +
                    "39-parameter matrix, not a Matrix 2003/2010/2022 (48-parameter) file",
            )
        }
        rejected(
            "5,5,15,TEST",
            "line 1: improving and worsening are both '5' -- a parameter cannot contradict itself, " +
                "the diagonal must stay empty",
        )
    }

    @Test
    fun principleIds() {
        rejected(
            "1,2, ,TEST",
            "line 1: empty principles list for cell (1, 2) -- an unpopulated cell must be omitted entirely, " +
                "not written with no principles",
        )
        rejected("1,2,x,TEST", "line 1: principle id is not a valid integer: 'x'")
        rejected("1,2,\u0661,TEST", "line 1: principle id is not a valid integer: '\u0661'")
        rejected("1,2,15\u00A08,TEST", "line 1: principle id is not a valid integer: '15\u00A08'")
        rejected("1,2,0,TEST", "line 1: principle id 0 is out of range (1..40)")
        rejected("1,2,41,TEST", "line 1: principle id 41 is out of range (1..40)")
        rejected(
            "1,2,8 08,TEST",
            "line 1: duplicate principle id in the principles list for cell (1, 2): '8 08' -- a ranked " +
                "principle list must not repeat an id; deduplicate it before shipping this file",
        )
    }

    @Test
    fun duplicateCell() {
        rejected("1,2,15,TEST\n1,2,8,TEST", "line 2: duplicate cell (1, 2) -- already defined earlier in this file")
    }
}
