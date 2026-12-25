package dev.ktriz.cli

import dev.ktriz.analysis.TrizAnalysis
import dev.ktriz.analysis.toMarkdown
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.json.ModelFormatException
import dev.ktriz.mcp.compilationErrorText
import dev.ktriz.mcp.diagnosticsJson
import dev.ktriz.mcp.suggestionsFor
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import dev.ktriz.script.KtrizScriptOutcomeCodes
import dev.ktriz.script.ScriptDiagnosticView
import dev.ktriz.script.StdoutCapture
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File

// Above this much captured stdout the return value is left out of the JSON document, so that a
// script doing `println(svg); svg` does not double the output for a consumer with a size limit.
private const val MAX_STDOUT_CHARS_WITH_RETURN_VALUE = 4 * 1024 * 1024

// Size budget of the JSON document: consumers reject more than 8 MiB (bytes as encoded). stdout is
// capped by its *encoded* size (a control character takes six bytes), the other fields stay small.
private const val MAX_JSON_STDOUT_BYTES = 6 * 1024 * 1024
private const val MAX_JSON_MESSAGE_CHARS = 65_536

// Together with stdout (6 MiB) and returnValue (below 0.4 MiB) the document stays under 8 MiB.
// An analysis report takes the same budget: a result is a model or an analysis, never both.
private const val MAX_JSON_MODEL_BYTES = 1024 * 1024
private const val MAX_MODEL_OMITTED_CHARS = 256

private const val NOTHING_TO_SHOW =
    "Script ran successfully but printed nothing and returned no value. " +
        "End the script with an expression or use println(...)."

// Capturing is load-bearing in JSON mode: without it, a script's own println output would
// land on stdout ahead of the JSON document. In text mode, capture stays off -- the script's output
// streams directly to stdout as it runs, matching `kotlinc -script`; it is only watched so that a
// script which printed nothing can have its return value shown instead.
internal fun runScript(command: CliCommand.Run): Int {
    if (command.jsonOutput) return runScriptJson(command.scriptPath)
    val (outcome, printed) = trackingStdout { KtrizScriptHost.eval(command.scriptPath, captureStdout = false) }
    if (outcome is KtrizScriptOutcome.Success) {
        if (!printed) showReturnValue(outcome)
    } else {
        System.err.println(errorText(outcome, suggestionsFor(outcome, command.scriptPath)))
    }
    return exitCodeFor(outcome)
}

/**
 * JSON mode: exactly one document on stdout, whatever the script does. `System.out` is pointed at
 * stderr and deliberately left there (this process runs one script and ends): output of a thread
 * the script left behind must not follow the document.
 */
private fun runScriptJson(scriptPath: String): Int {
    val capture = StdoutCapture()
    val report = JsonRunResult(capture)
    System.setOut(System.err)
    report.install()
    val (exitCode, document) =
        try {
            val outcome = KtrizScriptHost.eval(scriptPath, capture)
            val json =
                if (outcome is KtrizScriptOutcome.Success) {
                    successJson(outcome)
                } else {
                    errorJson(outcome, suggestionsFor(outcome, scriptPath))
                }
            exitCodeFor(outcome) to encodeJson(json)
        } catch (e: Throwable) {
            1 to failureDocument(e, capture)
        }
    report.write(document)
    report.remove()
    return exitCode
}

// The CLI's own failure while building the result. The message is not read: it may be script code.
private fun failureDocument(
    failure: Throwable,
    capture: StdoutCapture,
): ByteArray =
    try {
        val captured = capture.snapshot()
        val name = failure::class.qualifiedName ?: "unknown"
        encodeJson(errorJson(KtrizScriptOutcome.RuntimeError(name, name, captured.text, captured.truncated)))
    } catch (_: Throwable) {
        MINIMAL_ERROR_DOCUMENT
    }

/**
 * Number of leading chars of [text] whose JSON string encoding takes at most [maxBytes] UTF-8
 * bytes; never splits a surrogate pair.
 */
private fun jsonPrefixLength(
    text: String,
    maxBytes: Int,
): Int {
    var bytes = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        var chars = 1
        val cost =
            when {
                c == '"' || c == '\\' || c == '\n' || c == '\r' || c == '\t' || c == '\b' || c == '\u000c' -> 2
                c < ' ' -> 6
                c.code < 0x80 -> 1
                c.code < 0x800 -> 2
                c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> {
                    chars = 2
                    4
                }
                else -> 3
            }
        if (bytes + cost > maxBytes) break
        bytes += cost
        i += chars
    }
    return i
}

/** `stdout`, cut to the size budget, plus `stdoutTruncated` only when something is missing. */
internal fun JsonObjectBuilder.putStdout(
    text: String,
    alreadyTruncated: Boolean,
) {
    val end = jsonPrefixLength(text, MAX_JSON_STDOUT_BYTES)
    put("stdout", if (end < text.length) text.substring(0, end) else text)
    if (alreadyTruncated || end < text.length) put("stdoutTruncated", true)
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

private fun suggestionsFor(
    outcome: KtrizScriptOutcome,
    scriptPath: String,
): Map<Int, List<EngineeringParameter>> {
    if (outcome !is KtrizScriptOutcome.CompilationError) return emptyMap()
    return suggestionsForFile(outcome.diagnostics, scriptPath)
}

/** [suggestionsFor] with the source read from [scriptPath], which has passed the host's gate. */
internal fun suggestionsForFile(
    diagnostics: List<ScriptDiagnosticView>,
    scriptPath: String,
): Map<Int, List<EngineeringParameter>> {
    // The bound only covers a file changed since the gate saw it.
    val source =
        try {
            val file = File(scriptPath)
            if (file.length() > KtrizScriptHost.MAX_SCRIPT_BYTES) return emptyMap()
            file.readText()
        } catch (e: java.io.IOException) {
            return emptyMap()
        }
    return suggestionsFor(diagnostics, source)
}

// Exhaustive `when` with no `else` branch on purpose, both here and in errorJson: a future
// KtrizScriptOutcome case must fail the compile here, not silently be treated as a success.
fun errorText(
    outcome: KtrizScriptOutcome,
    suggestions: Map<Int, List<EngineeringParameter>> = emptyMap(),
): String =
    when (outcome) {
        is KtrizScriptOutcome.Success -> error("errorText called with a Success outcome")
        is KtrizScriptOutcome.CompilationError -> compilationErrorText(outcome.diagnostics, suggestions)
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
        putStdout(stdout, outcome.stdoutTruncated)
        if (!hasReturnValue(outcome)) return@buildJsonObject
        putModel(outcome.returnValue)
        putReport(outcome.returnValue)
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

/**
 * `model` (the `ktriz-model` document) if [value] is one of the four model kinds, or `modelOmitted`
 * with the reason. Exporting reads the model's lists, which a script may implement itself: whatever
 * they print goes to stderr, and whatever they throw does not fail the run.
 */
private fun JsonObjectBuilder.putModel(value: Any?) {
    val document = ModelDocument.of(value) ?: return
    withStdoutToStderr {
        try {
            val model = KtrizModelJson.encode(document)
            if (model.toString().toByteArray(Charsets.UTF_8).size > MAX_JSON_MODEL_BYTES) {
                put("modelOmitted", "the model is larger than $MAX_JSON_MODEL_BYTES bytes")
            } else {
                put("model", model)
            }
        } catch (e: ModelFormatException) {
            put("modelOmitted", truncate(e.message.orEmpty(), MAX_MODEL_OMITTED_CHARS).text)
        } catch (e: Throwable) {
            // The message is not read: it may be script code.
            put("modelOmitted", "the model could not be exported (${e::class.simpleName})")
        }
    }
}

/**
 * `report` (Markdown, English) if [value] is a [TrizAnalysis], or `reportOmitted` with the reason.
 * The function model of an analysis may hold lists a script implements itself, hence the same
 * guards as in [putModel].
 */
private fun JsonObjectBuilder.putReport(value: Any?) {
    if (value !is TrizAnalysis) return
    withStdoutToStderr {
        try {
            val report = JsonPrimitive(value.toMarkdown())
            // Measured as encoded: a backslash or a quote takes two bytes.
            if (report.toString().toByteArray(Charsets.UTF_8).size > MAX_JSON_MODEL_BYTES) {
                put("reportOmitted", "the report is larger than $MAX_JSON_MODEL_BYTES bytes")
            } else {
                put("report", report)
            }
        } catch (e: Throwable) {
            // The message is not read: it may be script code.
            put("reportOmitted", "the report could not be rendered (${e::class.simpleName})")
        }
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
                put("diagnostics", diagnosticsJson(outcome.diagnostics, suggestions))
            }
        is KtrizScriptOutcome.RuntimeError ->
            buildJsonObject {
                put("status", "error")
                put("errorKind", "runtime_error")
                put("code", KtrizScriptOutcomeCodes.RUNTIME_ERROR)
                val message = truncate(outcome.message, MAX_JSON_MESSAGE_CHARS)
                put("message", message.text)
                if (message.truncated) put("messageTruncated", true)
                put("exceptionClass", outcome.exceptionClass)
                putStdout(outcome.capturedStdout ?: "", outcome.stdoutTruncated)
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
