package dev.ktriz.mcp

import dev.ktriz.KtrizInternalApi
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.script.ScriptDiagnosticView
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Shared by `ktriz run`, `ktriz check` and the check_script tool, so that they report a script's
// diagnostics identically.

private const val MAX_DIAGNOSTICS_WITH_SUGGESTIONS = 20

private val UNRESOLVED_REFERENCE = Regex("Unresolved reference '([^']+)'")
private val PARAMETER_LIKE_NAME = Regex("[A-Z][A-Z0-9_]{3,}")
private val PARAMETER_QUALIFIER = Regex("(^|[^A-Za-z0-9_])EngineeringParameter\\s*\\.$")

private const val QUALIFIER_WINDOW = 200

/**
 * "Did you mean" candidates per diagnostic index, for unresolved names that were meant to be an
 * engineering parameter: either written after `EngineeringParameter.`, or an unqualified
 * UPPER_CASE name.
 */
@KtrizInternalApi
public fun suggestionsFor(
    diagnostics: List<ScriptDiagnosticView>,
    source: String,
): Map<Int, List<EngineeringParameter>> {
    val lineStarts = mutableListOf(0)
    source.forEachIndexed { index, c -> if (c == '\n') lineStarts += index + 1 }
    val result = LinkedHashMap<Int, List<EngineeringParameter>>()
    diagnostics.take(MAX_DIAGNOSTICS_WITH_SUGGESTIONS).forEachIndexed { index, diagnostic ->
        val name = UNRESOLVED_REFERENCE.find(diagnostic.message)?.groupValues?.get(1) ?: return@forEachIndexed
        val lineStart = diagnostic.line?.let { lineStarts.getOrNull(it - 1) } ?: return@forEachIndexed
        val column = diagnostic.column ?: return@forEachIndexed
        val offset = (lineStart + column - 1).coerceIn(0, source.length)
        // A window is enough to see the qualifier and keeps the regex cheap.
        val before = source.substring(maxOf(0, offset - QUALIFIER_WINDOW), offset).trimEnd()
        val meant =
            PARAMETER_QUALIFIER.containsMatchIn(before) ||
                (PARAMETER_LIKE_NAME.matches(name) && !before.endsWith("."))
        if (!meant) return@forEachIndexed
        val suggestions = suggestParameters(name)
        if (suggestions.isNotEmpty()) result[index] = suggestions
    }
    return result
}

/** True if [diagnosticsJson] with the same limits leaves something out. */
@KtrizInternalApi
public fun diagnosticsTruncated(
    diagnostics: List<ScriptDiagnosticView>,
    maxDiagnostics: Int,
    maxMessageChars: Int,
): Boolean = diagnostics.size > maxDiagnostics || diagnostics.any { it.message.length > maxMessageChars }

private fun cut(
    text: String,
    max: Int,
): String {
    if (text.length <= max) return text
    // Never leave half a surrogate pair behind.
    val end = if (max > 0 && text[max - 1].isHighSurrogate()) max - 1 else max
    return text.substring(0, end)
}

/**
 * Same element shape as in `ktriz run --output json`. [suggestions] is keyed by the index in
 * [diagnostics]. Beyond [maxDiagnostics], errors are kept before warnings; the kept ones stay in
 * their original order.
 */
@KtrizInternalApi
public fun diagnosticsJson(
    diagnostics: List<ScriptDiagnosticView>,
    suggestions: Map<Int, List<EngineeringParameter>>,
    maxDiagnostics: Int = Int.MAX_VALUE,
    maxMessageChars: Int = Int.MAX_VALUE,
): JsonArray {
    val kept =
        if (diagnostics.size <= maxDiagnostics) {
            diagnostics.indices.toList()
        } else {
            diagnostics.indices
                .sortedBy { if (diagnostics[it].severity == "WARNING") 1 else 0 }
                .take(maxDiagnostics)
                .sorted()
        }
    return buildJsonArray {
        for (index in kept) {
            val d = diagnostics[index]
            add(
                buildJsonObject {
                    put("severity", d.severity)
                    put("message", cut(d.message, maxMessageChars))
                    put("line", d.line)
                    put("column", d.column)
                    suggestions[index]?.let { candidates ->
                        put("suggestions", buildJsonArray { candidates.forEach { add(it.toJson()) } })
                    }
                },
            )
        }
    }
}

/** The human-readable list of compile diagnostics, including the "Did you mean" lines. */
@KtrizInternalApi
public fun compilationErrorText(
    diagnostics: List<ScriptDiagnosticView>,
    suggestions: Map<Int, List<EngineeringParameter>>,
): String =
    buildString {
        appendLine("Script failed to compile:")
        diagnostics.forEachIndexed { index, d ->
            val location =
                if (d.line != null) {
                    " (line ${d.line}${d.column?.let { ", column $it" } ?: ""})"
                } else {
                    ""
                }
            appendLine("  [${d.severity}]$location ${d.message}")
            suggestions[index]?.let { candidates ->
                val names = candidates.joinToString(", ") { "${it.name} (${it.labelEn} / ${it.labelDe})" }
                appendLine("      Did you mean: $names?")
            }
        }
    }.trimEnd()
