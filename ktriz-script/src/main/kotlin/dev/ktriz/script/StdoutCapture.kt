package dev.ktriz.script

import dev.ktriz.KtrizInternalApi
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Default cap on the captured stdout of a script (bytes). */
@KtrizInternalApi
public const val MAX_CAPTURED_STDOUT_BYTES: Int = 6 * 1024 * 1024

/** What a [StdoutCapture] holds: [text], and whether output had to be dropped. */
@KtrizInternalApi
public data class CapturedStdout(
    val text: String,
    val truncated: Boolean,
)

/**
 * A bounded sink for a script's UTF-8 output. At most [maxBytes] bytes are kept. After the first
 * dropped byte nothing more is appended (the kept text has no gaps), and the cut falls on a UTF-8
 * character boundary.
 *
 * [snapshot] may be called at any time from any thread. It takes only this object's own short lock,
 * never anything a running script holds while it blocks.
 */
@KtrizInternalApi
public class StdoutCapture(
    public val maxBytes: Int = MAX_CAPTURED_STDOUT_BYTES,
) : OutputStream() {
    private class Buffer : ByteArrayOutputStream() {
        fun byteAt(index: Int): Int = buf[index].toInt() and 0xFF

        fun cutTo(length: Int) {
            count = length
        }
    }

    private val lock = Any()
    private val buffer = Buffer()
    private var truncated = false

    override fun write(b: Int): Unit = write(byteArrayOf(b.toByte()), 0, 1)

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        synchronized(lock) {
            if (truncated || len <= 0) return
            val room = maxBytes - buffer.size()
            if (len <= room) {
                buffer.write(b, off, len)
            } else {
                buffer.write(b, off, maxOf(room, 0))
                truncated = true
                dropIncompleteCharacter()
            }
        }
    }

    /** The output captured so far. */
    public fun snapshot(): CapturedStdout {
        val (bytes, cut) = synchronized(lock) { buffer.toByteArray() to truncated }
        return CapturedStdout(String(bytes, Charsets.UTF_8), cut)
    }

    // The cut may have split a multi-byte character; it may also have started in an earlier write.
    private fun dropIncompleteCharacter() {
        val size = buffer.size()
        var lead = size - 1
        while (lead > 0 && size - lead < 4 && buffer.byteAt(lead) and 0xC0 == 0x80) lead--
        if (lead < 0) return
        val first = buffer.byteAt(lead)
        val expected =
            when {
                first and 0xE0 == 0xC0 -> 2
                first and 0xF0 == 0xE0 -> 3
                first and 0xF8 == 0xF0 -> 4
                else -> 1
            }
        if (size - lead < expected) buffer.cutTo(lead)
    }
}
