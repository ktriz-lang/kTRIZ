package dev.ktriz.core

/** The parser of the matrix CSV shape, shared by all platforms. */
internal object MatrixCsv {
    const val BUNDLED_NAME: String = "contradiction-matrix-1971.csv"

    /** Provenance note attached to the bundled classical matrix. */
    const val BUNDLED_PROVENANCE: String =
        "Classical Altshuller 39x39 matrix, kTRIZ in-house reconciliation of four transcriptions " +
            "(at most three independent), 2026-09-02; see docs/matrix-provenance.adoc"

    private const val MIN_PARAMETER_ID = 1
    private const val MAX_PARAMETER_ID = 39
    private const val MIN_PRINCIPLE_ID = 1
    private const val MAX_PRINCIPLE_ID = 40
    private const val EXPECTED_DATA_COLUMNS = 4

    // Explicit classes: `\\s` and `\\d` do not mean the same on every platform.
    private val WHITESPACE = Regex("[ \\t\\n\\u000B\\f\\r]+")
    private val PURELY_NUMERIC = Regex("[0-9]+")
    private const val BYTE_ORDER_MARK = "\uFEFF"

    /**
     * Parses the lines of a matrix file; the format is described on `ContradictionMatrixData.parse`
     * of the JVM target.
     *
     * @throws IllegalStateException on any malformed line or duplicate.
     */
    fun parse(lines: Sequence<String>): Map<Pair<Int, Int>, List<InventivePrinciple>> {
        val cells = mutableMapOf<Pair<Int, Int>, List<InventivePrinciple>>()
        var contentSeen = false

        lines.forEachIndexed { index, rawLine ->
            val lineNumber = index + 1
            // Before trim(): U+FEFF is not whitespace.
            val line = (if (index == 0) rawLine.removePrefix(BYTE_ORDER_MARK) else rawLine).trim()

            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val isFirstContent = !contentSeen
            contentSeen = true
            if (line.startsWith("improving,worsening,principles")) {
                check(isFirstContent) {
                    "line $lineNumber: header row is only allowed as the first non-comment line"
                }
                return@forEachIndexed
            }

            val columns = line.split(",")
            check(columns.size == EXPECTED_DATA_COLUMNS) {
                "line $lineNumber: expected exactly $EXPECTED_DATA_COLUMNS comma-separated " +
                    "columns (improving,worsening,principles,sources), found ${columns.size}: " +
                    "'$line' -- if this is meant to be a comma-separated principles list " +
                    "(e.g. '15,8,29,34'), use spaces instead ('15 8 29 34')"
            }
            check(!PURELY_NUMERIC.matches(columns[3].trim())) {
                "line $lineNumber: 'sources' column is purely numeric ('${columns[3].trim()}') -- " +
                    "a genuine provenance note is never purely numeric, so this looks like a " +
                    "comma-separated principles list that happened to land on exactly four " +
                    "columns (e.g. '$line' meaning principles '${columns[2].trim()}," +
                    "${columns[3].trim()}') " +
                    "-- use a space-separated principles list instead ('${columns[2].trim()} " +
                    "${columns[3].trim()}') and a real provenance note in the sources column"
            }

            val improving = parseParameterId(columns[0].trim(), lineNumber, "improving")
            val worsening = parseParameterId(columns[1].trim(), lineNumber, "worsening")
            check(improving != worsening) {
                "line $lineNumber: improving and worsening are both '$improving' -- " +
                    "a parameter cannot contradict itself, the diagonal must stay empty"
            }

            val principleTokens = columns[2].trim().split(WHITESPACE).filter { it.isNotEmpty() }
            check(principleTokens.isNotEmpty()) {
                "line $lineNumber: empty principles list for cell ($improving, $worsening) -- " +
                    "an unpopulated cell must be omitted entirely, not written with no principles"
            }
            // Compared as numbers: '8' and '08' are the same principle.
            val principleIds = principleTokens.map { token -> parsePrincipleId(token, lineNumber) }
            check(principleIds.size == principleIds.toSet().size) {
                "line $lineNumber: duplicate principle id in the principles list for cell " +
                    "($improving, $worsening): '${columns[2].trim()}' -- a ranked principle " +
                    "list must not repeat an id; deduplicate it before shipping this file"
            }

            // buildList is read-only on every platform, so a caller cannot mutate a cell's
            // principle list via an unchecked cast.
            val principles = buildList { principleIds.forEach { add(InventivePrinciple.ofId(it)) } }

            val key = improving to worsening
            check(key !in cells) {
                "line $lineNumber: duplicate cell ($improving, $worsening) -- " +
                    "already defined earlier in this file"
            }
            cells[key] = principles
        }

        return cells.toMap()
    }

    // toIntOrNull alone would accept a sign and non-ASCII digits.
    private fun parseDigits(token: String): Int? = if (token.all { it in '0'..'9' }) token.toIntOrNull() else null

    private fun parseParameterId(
        token: String,
        lineNumber: Int,
        columnName: String,
    ): Int {
        val value =
            parseDigits(token)
                ?: error("line $lineNumber: '$columnName' is not a valid integer: '$token'")
        check(value in MIN_PARAMETER_ID..MAX_PARAMETER_ID) {
            "line $lineNumber: '$columnName' id $value is out of range " +
                "($MIN_PARAMETER_ID..$MAX_PARAMETER_ID) -- this parser only accepts the " +
                "classical 39-parameter matrix, not a Matrix 2003/2010/2022 (48-parameter) file"
        }
        return value
    }

    private fun parsePrincipleId(
        token: String,
        lineNumber: Int,
    ): Int {
        val value =
            parseDigits(token)
                ?: error("line $lineNumber: principle id is not a valid integer: '$token'")
        check(value in MIN_PRINCIPLE_ID..MAX_PRINCIPLE_ID) {
            "line $lineNumber: principle id $value is out of range " +
                "($MIN_PRINCIPLE_ID..$MAX_PRINCIPLE_ID)"
        }
        return value
    }
}
