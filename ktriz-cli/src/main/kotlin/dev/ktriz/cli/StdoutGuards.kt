package dev.ktriz.cli

import java.io.FilterOutputStream
import java.io.OutputStream
import java.io.PrintStream

/** [value] of a block, and whether the block wrote at least one byte to stdout. */
data class Tracked<T>(
    val value: T,
    val printed: Boolean,
)

private class CountingOutputStream(
    target: OutputStream,
) : FilterOutputStream(target) {
    @Volatile
    var written = false
        private set

    override fun write(b: Int) {
        written = true
        out.write(b)
    }

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        if (len > 0) written = true
        out.write(b, off, len)
    }

    // The process's stdout must survive a script closing the stream it sees.
    override fun close() = flush()
}

/**
 * Runs [block] and records whether it printed anything, passing every byte through unchanged.
 * Process-global (`System.setOut`): meant for the one-shot CLI process only.
 */
fun <T> trackingStdout(block: () -> T): Tracked<T> {
    val original = System.out
    val counter = CountingOutputStream(original)
    // The charset must be the original's, or the bytes of non-ASCII output would change.
    val wrapper = PrintStream(counter, false, original.charset())
    System.setOut(wrapper)
    try {
        val value = block()
        wrapper.flush()
        return Tracked(value, counter.written)
    } finally {
        wrapper.flush()
        original.flush()
        System.setOut(original)
    }
}

/** Runs [block] with `System.out` redirected to stderr, so it cannot disturb a result on stdout. */
fun <T> withStdoutToStderr(block: () -> T): T {
    val original = System.out
    System.setOut(System.err)
    try {
        return block()
    } finally {
        System.err.flush()
        System.setOut(original)
    }
}
