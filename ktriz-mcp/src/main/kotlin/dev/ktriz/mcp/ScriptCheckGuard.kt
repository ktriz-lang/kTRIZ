package dev.ktriz.mcp

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

/** Max. length (characters) of a script the check_script tool accepts. */
internal const val MAX_CHECK_SOURCE_CHARS = 100_000

/** Hard deadline for one check, process start included. */
internal const val CHECK_TIMEOUT_MS = 30_000L

/** Max. number of compiler processes that may exist at the same time. */
internal const val MAX_CONCURRENT_CHECKS = 2

/** Max. number of diagnostics returned by check_script. */
internal const val MAX_CHECK_DIAGNOSTICS = 50

/** Max. length of one diagnostic message returned by check_script. */
internal const val MAX_CHECK_MESSAGE_CHARS = 1_000

private const val MAX_WORKER_OUTPUT_BYTES = 1024 * 1024
private const val WORKER_HEAP = "-Xmx512m"

// Variables through which the parent environment would inject JVM options into the worker.
private val JVM_OPTION_VARIABLES = listOf("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS")

/** Exit codes of the worker process (`ScriptCheckWorker`) besides 0. */
internal object CheckWorkerExit {
    /** `-XX:+ExitOnOutOfMemoryError`. */
    const val OUT_OF_MEMORY = 3
    const val WATCHDOG = 4
    const val COMPILER_FAILURE = 5
    const val INPUT_TOO_LARGE = 6
}

/** Result of [guardedCheck]. */
internal sealed interface CheckWorkerOutcome {
    data class Done(
        val document: JsonObject,
    ) : CheckWorkerOutcome

    data object TimedOut : CheckWorkerOutcome

    data object Busy : CheckWorkerOutcome

    /** [reason] is a fixed text of kTRIZ, never a raw message of the compiler or the process. */
    data class Failed(
        val reason: String,
    ) : CheckWorkerOutcome
}

private val checkPermits = Semaphore(MAX_CONCURRENT_CHECKS)

/**
 * The command of the worker process: the running JVM and classpath, with a bounded heap. An
 * argument list, never a shell; the script text is not part of it. An embedding application with
 * its own class loader has no usable `java.class.path`; a check then ends as
 * [CheckWorkerOutcome.Failed].
 */
internal fun checkWorkerCommand(): List<String> {
    val executable = if (System.getProperty("os.name").startsWith("Windows")) "java.exe" else "java"
    return listOf(
        File(File(System.getProperty("java.home"), "bin"), executable).path,
        WORKER_HEAP,
        "-XX:+ExitOnOutOfMemoryError",
        "-XX:TieredStopAtLevel=1",
        "-Djava.awt.headless=true",
        "-cp",
        System.getProperty("java.class.path"),
        "dev.ktriz.mcp.ScriptCheckWorkerKt",
    )
}

private fun <T> daemon(
    name: String,
    task: () -> T,
): FutureTask<T> {
    val future = FutureTask { task() }
    Thread(future, name).apply { isDaemon = true }.start()
    return future
}

/**
 * Compiles [source] in a supervised child process: the compiler cannot be interrupted and may use
 * up stack and heap on a hostile script, so neither may happen inside this process.
 *
 * At most [MAX_CONCURRENT_CHECKS] children exist at a time; without a free permit the caller gets
 * [CheckWorkerOutcome.Busy] immediately. The permit is released when the child has **really**
 * ended ([Process.onExit]), not when the caller returns. [source] is passed on stdin only. The
 * child is killed on timeout, on interrupt and when it writes too much.
 */
internal fun guardedCheck(
    source: String,
    timeoutMs: Long = CHECK_TIMEOUT_MS,
    command: List<String> = checkWorkerCommand(),
): CheckWorkerOutcome {
    if (!checkPermits.tryAcquire()) return CheckWorkerOutcome.Busy
    val process =
        try {
            ProcessBuilder(command)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .apply { environment().keys.removeAll(JVM_OPTION_VARIABLES.toSet()) }
                .start()
        } catch (e: Throwable) {
            checkPermits.release()
            if (e !is Exception) throw e
            return CheckWorkerOutcome.Failed("the compiler process could not be started")
        }
    val released = AtomicBoolean()
    val release = { if (released.compareAndSet(false, true)) checkPermits.release() }
    process.onExit().whenComplete { _, _ -> release() }
    try {
        return supervise(process, source, timeoutMs)
    } catch (e: InterruptedException) {
        Thread.currentThread().interrupt()
        throw CancellationException("check interrupted")
    } finally {
        // onExit runs asynchronously: a child that has ended frees its permit before the return,
        // so the next check is not answered with Busy.
        if (process.isAlive) process.destroyForcibly() else release()
    }
}

private fun supervise(
    process: Process,
    source: String,
    timeoutMs: Long,
): CheckWorkerOutcome {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    // Own threads for both pipes: a script larger than the pipe buffer must not block the caller
    // beyond its deadline.
    daemon("ktriz-check-stdin") {
        try {
            process.outputStream.use { it.write(source.toByteArray(Charsets.UTF_8)) }
        } catch (_: IOException) {
            // The child has ended already; its exit status tells why.
        }
    }
    val reader =
        daemon("ktriz-check-stdout") {
            process.inputStream.use { it.readNBytes(MAX_WORKER_OUTPUT_BYTES + 1) }
        }
    val output =
        try {
            reader.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            return CheckWorkerOutcome.TimedOut
        } catch (_: ExecutionException) {
            return CheckWorkerOutcome.Failed("the output of the compiler process could not be read")
        }
    if (output.size > MAX_WORKER_OUTPUT_BYTES) {
        return CheckWorkerOutcome.Failed("the compiler process wrote too much output")
    }
    if (!process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) return CheckWorkerOutcome.TimedOut
    return when (process.exitValue()) {
        0 ->
            parseWorkerDocument(output)?.let { CheckWorkerOutcome.Done(it) }
                ?: CheckWorkerOutcome.Failed("the compiler process returned no result")
        CheckWorkerExit.OUT_OF_MEMORY ->
            CheckWorkerOutcome.Failed("the compiler ran out of memory; make the script smaller")
        CheckWorkerExit.COMPILER_FAILURE ->
            CheckWorkerOutcome.Failed("the compiler failed internally; make the script simpler")
        CheckWorkerExit.WATCHDOG -> CheckWorkerOutcome.TimedOut
        else -> CheckWorkerOutcome.Failed("the compiler process ended unexpectedly")
    }
}

private fun parseWorkerDocument(output: ByteArray): JsonObject? {
    val document =
        try {
            Json.parseToJsonElement(output.toString(Charsets.UTF_8)) as? JsonObject
        } catch (_: Exception) {
            null
        } catch (_: StackOverflowError) {
            null
        } ?: return null
    val complete =
        (document["valid"] as? JsonPrimitive)?.booleanOrNull != null &&
            (document["diagnosticCount"] as? JsonPrimitive)?.intOrNull != null &&
            document["diagnostics"] is JsonArray
    return document.takeIf { complete }
}
