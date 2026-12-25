package dev.ktriz.cli

import dev.ktriz.script.CapturedStdout
import dev.ktriz.script.KtrizScriptOutcomeCodes
import dev.ktriz.script.StdoutCapture
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val EXIT_CLASS = "kotlin.system.exitProcess"

private const val EXIT_MESSAGE =
    "The script ended the process itself. Remove the call to exitProcess/System.exit; " +
        "end the script with an expression instead."

// Encoded up front: the last resort must not allocate or serialise anything.
internal val MINIMAL_ERROR_DOCUMENT: ByteArray =
    (
        """{"status":"error","errorKind":"runtime_error","code":"${KtrizScriptOutcomeCodes.RUNTIME_ERROR}",""" +
            """"message":"The result could not be reported.","exceptionClass":"unknown","stdout":""}""" + "\n"
    ).toByteArray(Charsets.UTF_8)

private fun exitDocument(captured: CapturedStdout): JsonObject =
    buildJsonObject {
        put("status", "error")
        put("errorKind", "runtime_error")
        put("code", KtrizScriptOutcomeCodes.RUNTIME_ERROR)
        put("message", EXIT_MESSAGE)
        put("exceptionClass", EXIT_CLASS)
        putStdout(captured.text, captured.truncated)
        put("exitCalled", true)
    }

// SIGTERM/SIGINT run the shutdown hooks too, from a thread inside java.lang.Terminator.
private fun endedBySignal(): Boolean =
    Thread.getAllStackTraces().values.any { trace ->
        trace.any { it.className.startsWith("java.lang.Terminator") }
    }

/**
 * The one JSON document of `ktriz run --output json`. Whoever comes first writes it: the normal
 * path through [write], or the shutdown hook when the script ends the process itself. Meant for
 * the one-shot CLI process.
 *
 * Create it before stdout is redirected: it keeps the real stream. The hook never needs a monitor
 * a running script holds, and documents are serialised outside the lock (a script's `toString()`
 * may end the process).
 */
internal class JsonRunResult(
    private val capture: StdoutCapture,
) {
    private val out = System.out
    private val lock = Any()
    private var written = false
    private val hook = Thread(::reportExit, "ktriz-exit-report")

    fun install() = Runtime.getRuntime().addShutdownHook(hook)

    fun remove() {
        try {
            Runtime.getRuntime().removeShutdownHook(hook)
        } catch (_: IllegalStateException) {
            // The shutdown is already running; the hook finds the document written.
        }
    }

    /** Writes [bytes] unless a document has been written already. */
    fun write(bytes: ByteArray): Boolean =
        synchronized(lock) {
            if (written) {
                false
            } else {
                written = true
                out.write(bytes, 0, bytes.size)
                out.flush()
                true
            }
        }

    // A signal (a consumer's timeout) is not the script's doing: stay silent and keep the status.
    private fun reportExit() {
        if (endedBySignal()) return
        val bytes =
            try {
                encodeJson(exitDocument(capture.snapshot()))
            } catch (_: Throwable) {
                MINIMAL_ERROR_DOCUMENT
            }
        // The status the script asked for (possibly 0) must not stand next to an error document.
        // Only when this hook wrote: otherwise the status of a finished run is left alone.
        if (write(bytes)) Runtime.getRuntime().halt(1)
    }
}
