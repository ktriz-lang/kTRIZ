package dev.ktriz.mcp

import dev.ktriz.KtrizInternalApi
import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.ScriptDiagnosticView
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.PrintStream
import kotlin.system.exitProcess

// Longer than CHECK_TIMEOUT_MS: the parent kills first; this only ends an orphan.
private const val WATCHDOG_MS = 60_000L

// UTF-8 takes at most three bytes per UTF-16 unit.
private const val MAX_INPUT_BYTES = MAX_CHECK_SOURCE_CHARS * 3

/**
 * Child process of `check_script` (see [guardedCheck]): reads one script from stdin, compiles it
 * **without running it** and writes one JSON document to stdout.
 */
@KtrizInternalApi
public fun main() {
    // First: stdout carries the result only.
    val out: PrintStream = System.out
    System.setOut(System.err)
    KotlinLoggingConfiguration.logStartupMessage = false
    Thread {
        Thread.sleep(WATCHDOG_MS)
        Runtime.getRuntime().halt(CheckWorkerExit.WATCHDOG)
    }.apply { isDaemon = true }.start()

    val input = System.`in`.readNBytes(MAX_INPUT_BYTES + 1)
    if (input.size > MAX_INPUT_BYTES) exitProcess(CheckWorkerExit.INPUT_TOO_LARGE)
    val source = input.toString(Charsets.UTF_8)

    val document =
        when (val outcome = KtrizScriptHost.checkSource(source)) {
            is KtrizCheckOutcome.Ok -> checkDocument(true, outcome.warnings, source)
            is KtrizCheckOutcome.CompilationError -> checkDocument(false, outcome.diagnostics, source)
            is KtrizCheckOutcome.CompilerFailure -> exitProcess(CheckWorkerExit.COMPILER_FAILURE)
            // checkSource has no source gate.
            is KtrizCheckOutcome.SourceRejected -> exitProcess(CheckWorkerExit.COMPILER_FAILURE)
        }
    val bytes = document.toString().toByteArray(Charsets.UTF_8)
    out.write(bytes, 0, bytes.size)
    out.flush()
    exitProcess(0)
}

private fun checkDocument(
    valid: Boolean,
    diagnostics: List<ScriptDiagnosticView>,
    source: String,
): JsonObject =
    buildJsonObject {
        put("valid", valid)
        put("executed", false)
        put("diagnosticCount", diagnostics.size)
        put(
            "diagnostics",
            diagnosticsJson(
                diagnostics,
                suggestionsFor(diagnostics, source),
                MAX_CHECK_DIAGNOSTICS,
                MAX_CHECK_MESSAGE_CHARS,
            ),
        )
        if (diagnosticsTruncated(diagnostics, MAX_CHECK_DIAGNOSTICS, MAX_CHECK_MESSAGE_CHARS)) {
            put("diagnosticsTruncated", true)
        }
    }
