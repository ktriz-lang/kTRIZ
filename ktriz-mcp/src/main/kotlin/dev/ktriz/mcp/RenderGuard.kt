package dev.ktriz.mcp

import kotlinx.coroutines.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.Semaphore
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/** Hard deadline for one render call. */
internal const val RENDER_TIMEOUT_MS = 10_000L

/** Max. number of render workers that may exist at the same time (running or hung). */
internal const val MAX_CONCURRENT_RENDERS = 2

/** Max. length of a produced SVG document (characters) that is returned to the caller. */
internal const val MAX_SVG_OUTPUT_CHARS = 2_000_000

/** Result of [guardedRender]. */
internal sealed interface RenderOutcome {
    data class Ok(
        val svg: String,
    ) : RenderOutcome

    data object TimedOut : RenderOutcome

    data object Busy : RenderOutcome
}

/**
 * The renderer ended with an [Error] (stack overflow, out of memory) or threw a
 * `CancellationException` of its own. Wrapped so that it is neither mistaken for a cancelled tool
 * call nor passed on as a fatal error; [cause] carries the original throwable.
 */
internal class RenderFailedException(
    override val cause: Throwable,
) : RuntimeException("render failed", cause)

private val workerCounter = AtomicInteger()

private val renderPermits = Semaphore(MAX_CONCURRENT_RENDERS)

private val renderExecutor: ExecutorService by lazy {
    Executors.newCachedThreadPool(
        ThreadFactory { task ->
            Thread(task, "ktriz-mcp-render-${workerCounter.incrementAndGet()}").apply { isDaemon = true }
        },
    )
}

/**
 * Runs [render] on a daemon worker thread with a deadline of [timeoutMs].
 *
 * Capacity: at most [MAX_CONCURRENT_RENDERS] workers exist at any time. The permit is released by
 * the **worker**, not by the caller: a layout run that hangs (ELK does not react to interrupts)
 * keeps counting against the limit until it really ends, so a flood of hostile inputs can never
 * accumulate more than [MAX_CONCURRENT_RENDERS] stuck threads. The release sits *around* the
 * [FutureTask], not inside [render]: a task cancelled before it started never calls [render], but
 * its runnable still runs and releases exactly once. A caller finding no free permit gets
 * [RenderOutcome.Busy] immediately (no queueing).
 *
 * Timeout: on expiry the caller gets [RenderOutcome.TimedOut] and the future is cancelled with
 * `cancel(true)` -- a single best-effort interrupt. This is **not** a guarantee that the worker
 * stops; it only guarantees that the *response* is released on time. The threads are daemons, so
 * they never block JVM exit.
 *
 * An [Exception] thrown by [render] is rethrown unchanged to the caller (the [ExecutionException]
 * is unwrapped), so `mcpToolCall` reports it as `internal_error` with the exception class name
 * only. An [Error] or a `CancellationException` from the renderer arrives as
 * [RenderFailedException].
 */
internal fun guardedRender(
    timeoutMs: Long = RENDER_TIMEOUT_MS,
    render: () -> String,
): RenderOutcome {
    if (!renderPermits.tryAcquire()) return RenderOutcome.Busy
    val task = FutureTask<String> { render() }
    try {
        renderExecutor.execute {
            try {
                task.run()
            } finally {
                renderPermits.release()
            }
        }
    } catch (e: Throwable) {
        // execute() failed, so the runnable never runs and never releases
        renderPermits.release()
        throw e
    }
    return try {
        RenderOutcome.Ok(task.get(timeoutMs, TimeUnit.MILLISECONDS))
    } catch (_: TimeoutException) {
        task.cancel(true)
        RenderOutcome.TimedOut
    } catch (e: ExecutionException) {
        val cause = e.cause ?: e
        if (cause is Exception && cause !is CancellationException) throw cause
        throw RenderFailedException(cause)
    } catch (e: InterruptedException) {
        task.cancel(true)
        Thread.currentThread().interrupt()
        throw CancellationException("render interrupted")
    }
}
