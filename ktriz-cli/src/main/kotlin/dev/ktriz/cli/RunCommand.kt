package dev.ktriz.cli

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.mcp.suggestParameters
import dev.ktriz.mcp.toJson
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import dev.ktriz.script.KtrizScriptOutcomeCodes
import dev.ktriz.script.ScriptDiagnosticView
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File

// Above this much captured stdout the return value is left out of the JSON document, so that a
// script doing `println(svg); svg` does not double the output for a consumer with a size limit.
private const val MAX_STDOUT_CHARS_WITH_RETURN_VALUE = 4 * 1024 * 1024

private const val MAX_DIAGNOSTICS_WITH_SUGGESTIONS = 20

private const val NOTHING_TO_SHOW =
    "Script ran successfully but printed nothing and returned no value. " +
        "End the script with an expression or use println(...)."

// `captureStdout` is load-bearing in JSON mode: without it, a script's own println output would
// land on stdout ahead of the JSON document. In text mode, capture stays off -- the script's output
// streams directly to stdout as it runs, matching `kotlinc -script`; it is only watched so that a
// script which printed nothing can have its return value shown instead.
internal fun runScript(command: CliCommand.Run): Int {
    if (command.jsonOutput) {
        val outcome = KtrizScriptHost.eval(command.scriptPath, captureStdout = true)
        writeJson(
            if (outcome is KtrizScriptOutcome.Success) {
                successJson(outcome)
            } else {
                errorJson(outcome, suggestionsFor(outcome, command.scriptPath))
            },
        )
        return exitCodeFor(outcome)
    }
    val (outcome, printed) = trackingStdout { KtrizScriptHost.eval(command.scriptPath, captureStdout = false) }
    if (outcome is KtrizScriptOutcome.Success) {
        if (!printed) showReturnValue(outcome)
    } else {
        System.err.println(errorText(outcome, suggestionsFor(outcome, command.scriptPath)))
    }
    return exitCodeFor(outcome)
}

private fun hasReturnValue(outcome: KtrizScriptOutcome.Success) =
    outcome.returnTypeName != null && outcome.returnValue !== Unit

private fun showReturnValue(outcome: KtrizScriptOutcome.Success) {
    if (!hasReturnValue(outcome)) {
        System.err.println(NOTHING_TO_SHOW)
        return
    }
    val rendered = renderReturnValue(outcome.returnValue, outcome.returnTypeName, MAX_TEXT_RETURN_VALUE_CHARS)
    println(rendered.text)
    if (rendered.truncated) {
        System.out.flush()
        System.err.println("Return value truncated to $MAX_TEXT_RETURN_VALUE_CHARS characters.")
    }
}

// The exit-code half of `ktriz run`'s contract: Success is exit 0, every other KtrizScriptOutcome
// variant -- including SourceRejected, the security gate's own outcome -- is exit 1.
// Public, not internal: ktriz-tests is a separate Gradle module.
fun exitCodeFor(outcome: KtrizScriptOutcome): Int =
    when (outcome) {
        is KtrizScriptOutcome.Success -> 0
        is KtrizScriptOutcome.CompilationError,
        is KtrizScriptOutcome.RuntimeError,
        is KtrizScriptOutcome.NotEvaluated,
        is KtrizScriptOutcome.SourceRejected,
        -> 1
    }

private val UNRESOLVED_REFERENCE = Regex("Unresolved reference '([^']+)'")
private val PARAMETER_LIKE_NAME = Regex("[A-Z][A-Z0-9_]{3,}")
private val PARAMETER_QUALIFIER = Regex("(^|[^A-Za-z0-9_])EngineeringParameter\\s*\\.$")

private fun suggestionsFor(
    outcome: KtrizScriptOutcome,
    scriptPath: String,
): Map<Int, List<EngineeringParameter>> {
    if (outcome !is KtrizScriptOutcome.CompilationError) return emptyMap()
    // The path has passed the host's gate already; the bound only covers a file changed since.
    val source =
        try {
            val file = File(scriptPath)
            if (file.length() > KtrizScriptHost.MAX_SCRIPT_BYTES) return emptyMap()
            file.readText()
        } catch (e: java.io.IOException) {
            return emptyMap()
        }
    return suggestionsFor(outcome.diagnostics, source)
}

/**
 * "Did you mean" candidates per diagnostic index, for unresolved names that were meant to be an
 * engineering parameter: either written after `EngineeringParameter.`, or an unqualified
 * UPPER_CASE name.
 */
fun suggestionsFor(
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

private const val QUALIFIER_WINDOW = 200

// Exhaustive `when` with no `else` branch on purpose, both here and in errorJson: a future
// KtrizScriptOutcome case must fail the compile here, not silently be treated as a success.
fun errorText(
    outcome: KtrizScriptOutcome,
    suggestions: Map<Int, List<EngineeringParameter>> = emptyMap(),
): String =
    when (outcome) {
        is KtrizScriptOutcome.Success -> error("errorText called with a Success outcome")
        is KtrizScriptOutcome.CompilationError ->
            buildString {
                appendLine("Script failed to compile:")
                outcome.diagnostics.forEachIndexed { index, d ->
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
        is KtrizScriptOutcome.RuntimeError ->
            "Script threw at runtime (${outcome.exceptionClass}): ${outcome.message}"
        is KtrizScriptOutcome.NotEvaluated -> "Script did not evaluate: ${outcome.message}"
        is KtrizScriptOutcome.SourceRejected -> "Script rejected (${outcome.code}): ${outcome.message}"
    }

fun successJson(outcome: KtrizScriptOutcome.Success): JsonObject =
    buildJsonObject {
        val stdout = outcome.capturedStdout ?: ""
        put("status", "success")
        put("returnType", outcome.returnTypeName)
        put("stdout", stdout)
        if (!hasReturnValue(outcome)) return@buildJsonObject
        if (stdout.length > MAX_STDOUT_CHARS_WITH_RETURN_VALUE) {
            put("returnValue", JsonNull)
            put("returnValueTruncated", true)
        } else if (outcome.returnValue == null) {
            put("returnValue", JsonNull)
        } else {
            val rendered = renderReturnValue(outcome.returnValue, outcome.returnTypeName, MAX_JSON_RETURN_VALUE_CHARS)
            put("returnValue", rendered.text)
            if (rendered.truncated) put("returnValueTruncated", true)
        }
    }

fun errorJson(
    outcome: KtrizScriptOutcome,
    suggestions: Map<Int, List<EngineeringParameter>> = emptyMap(),
): JsonObject =
    when (outcome) {
        is KtrizScriptOutcome.Success -> error("errorJson called with a Success outcome")
        is KtrizScriptOutcome.CompilationError ->
            buildJsonObject {
                put("status", "error")
                put("errorKind", "compilation_error")
                put("code", KtrizScriptOutcomeCodes.COMPILATION_ERROR)
                putJsonArray("diagnostics") {
                    outcome.diagnostics.forEachIndexed { index, d ->
                        add(
                            buildJsonObject {
                                put("severity", d.severity)
                                put("message", d.message)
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
        is KtrizScriptOutcome.RuntimeError ->
            buildJsonObject {
                put("status", "error")
                put("errorKind", "runtime_error")
                put("code", KtrizScriptOutcomeCodes.RUNTIME_ERROR)
                put("message", outcome.message)
                put("exceptionClass", outcome.exceptionClass)
                put("stdout", outcome.capturedStdout ?: "")
            }
        is KtrizScriptOutcome.NotEvaluated ->
            buildJsonObject {
                put("status", "error")
                put("errorKind", "not_evaluated")
                put("code", KtrizScriptOutcomeCodes.NOT_EVALUATED)
                put("message", outcome.message)
            }
        is KtrizScriptOutcome.SourceRejected ->
            buildJsonObject {
                put("status", "error")
                put("errorKind", "source_rejected")
                put("code", outcome.code)
                put("message", outcome.message)
            }
    }
