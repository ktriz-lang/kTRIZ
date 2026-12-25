package dev.ktriz.cli

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.mcp.compilationErrorText
import dev.ktriz.mcp.diagnosticsJson
import dev.ktriz.mcp.diagnosticsTruncated
import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcomeCodes
import dev.ktriz.script.ScriptDiagnosticView
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val MAX_JSON_DIAGNOSTICS = 1_000
private const val MAX_JSON_DIAGNOSTIC_CHARS = 4_000

private const val COMPILES = "Script compiles; it was not executed."

private fun compilerFailureMessage(exceptionClass: String) =
    "The Kotlin compiler itself failed ($exceptionClass); the script could not be checked."

/** `ktriz check`: compiles the script and reports the result. Nothing of the script is executed. */
internal fun runCheck(command: CliCommand.Check): Int =
    if (command.jsonOutput) runCheckJson(command) else runCheckText(command)

private fun runCheckText(command: CliCommand.Check): Int {
    // Anything the compiler prints belongs on stderr.
    val outcome = withStdoutToStderr { KtrizScriptHost.check(command.scriptPath) }
    val text = checkText(outcome, suggestionsFor(outcome, command.scriptPath))
    if (outcome is KtrizCheckOutcome.Ok) {
        println(text)
        if (outcome.warnings.isNotEmpty()) System.err.println(warningText(outcome.warnings))
    } else {
        System.err.println(text)
    }
    return exitCodeFor(outcome)
}

/** JSON mode: exactly one document on the original stdout. */
private fun runCheckJson(command: CliCommand.Check): Int {
    val out = System.out
    System.setOut(System.err)
    try {
        val (exitCode, document) =
            try {
                val outcome = KtrizScriptHost.check(command.scriptPath)
                exitCodeFor(outcome) to checkJson(outcome, suggestionsFor(outcome, command.scriptPath))
            } catch (e: Throwable) {
                val failure = KtrizCheckOutcome.CompilerFailure(e::class.qualifiedName ?: "unknown")
                exitCodeFor(failure) to checkJson(failure)
            }
        writeJson(document, out)
        return exitCode
    } finally {
        System.err.flush()
        System.setOut(out)
    }
}

private fun suggestionsFor(
    outcome: KtrizCheckOutcome,
    scriptPath: String,
): Map<Int, List<EngineeringParameter>> {
    if (outcome !is KtrizCheckOutcome.CompilationError) return emptyMap()
    return suggestionsForFile(outcome.diagnostics, scriptPath)
}

private fun warningText(warnings: List<ScriptDiagnosticView>): String =
    warnings.joinToString("\n") { d ->
        val location = d.line?.let { " (line $it${d.column?.let { c -> ", column $c" } ?: ""})" } ?: ""
        "[${d.severity}]$location ${d.message}"
    }

fun checkText(
    outcome: KtrizCheckOutcome,
    suggestions: Map<Int, List<EngineeringParameter>> = emptyMap(),
): String =
    when (outcome) {
        is KtrizCheckOutcome.Ok -> COMPILES
        is KtrizCheckOutcome.CompilationError -> compilationErrorText(outcome.diagnostics, suggestions)
        is KtrizCheckOutcome.SourceRejected -> "Script rejected (${outcome.code}): ${outcome.message}"
        is KtrizCheckOutcome.CompilerFailure ->
            "${compilerFailureMessage(outcome.exceptionClass)} (${KtrizScriptOutcomeCodes.COMPILER_FAILURE})"
    }

private fun JsonObjectBuilder.putDiagnostics(
    diagnostics: List<ScriptDiagnosticView>,
    suggestions: Map<Int, List<EngineeringParameter>>,
) {
    put(
        "diagnostics",
        diagnosticsJson(diagnostics, suggestions, MAX_JSON_DIAGNOSTICS, MAX_JSON_DIAGNOSTIC_CHARS),
    )
    if (diagnosticsTruncated(diagnostics, MAX_JSON_DIAGNOSTICS, MAX_JSON_DIAGNOSTIC_CHARS)) {
        put("diagnosticsTruncated", true)
    }
}

fun checkJson(
    outcome: KtrizCheckOutcome,
    suggestions: Map<Int, List<EngineeringParameter>> = emptyMap(),
): JsonObject =
    buildJsonObject {
        put("status", if (outcome is KtrizCheckOutcome.Ok) "success" else "error")
        when (outcome) {
            is KtrizCheckOutcome.Ok -> putDiagnostics(outcome.warnings, emptyMap())
            is KtrizCheckOutcome.CompilationError -> {
                put("errorKind", "compilation_error")
                put("code", KtrizScriptOutcomeCodes.COMPILATION_ERROR)
                putDiagnostics(outcome.diagnostics, suggestions)
            }
            is KtrizCheckOutcome.SourceRejected -> {
                put("errorKind", "source_rejected")
                put("code", outcome.code)
                put("message", outcome.message)
            }
            is KtrizCheckOutcome.CompilerFailure -> {
                put("errorKind", "compiler_failure")
                put("code", KtrizScriptOutcomeCodes.COMPILER_FAILURE)
                put("message", compilerFailureMessage(outcome.exceptionClass))
            }
        }
        put("executed", false)
    }

// Exhaustive on purpose, like the KtrizScriptOutcome overload in RunCommand.kt.
fun exitCodeFor(outcome: KtrizCheckOutcome): Int =
    when (outcome) {
        is KtrizCheckOutcome.Ok -> 0
        is KtrizCheckOutcome.CompilationError,
        is KtrizCheckOutcome.SourceRejected,
        is KtrizCheckOutcome.CompilerFailure,
        -> 1
    }
