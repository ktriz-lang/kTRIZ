package dev.ktriz.tests

import dev.ktriz.cli.runCli
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream

data class CliResult(
    val exitCode: Int,
    val out: String,
    val err: String,
)

/** Runs [block] with stdout/stderr captured; only for `@Isolate` specs (process-global). */
fun <T> captured(block: () -> T): Triple<T, String, String> {
    val originalOut = System.out
    val originalErr = System.err
    val out = ByteArrayOutputStream()
    val err = ByteArrayOutputStream()
    System.setOut(PrintStream(out, true, Charsets.UTF_8))
    System.setErr(PrintStream(err, true, Charsets.UTF_8))
    try {
        val value = block()
        return Triple(value, out.toString(Charsets.UTF_8), err.toString(Charsets.UTF_8))
    } finally {
        System.setOut(originalOut)
        System.setErr(originalErr)
    }
}

fun cli(vararg args: String): CliResult {
    val (exitCode, out, err) = captured { runCli(arrayOf(*args)) }
    return CliResult(exitCode, out, err)
}

fun tempScript(source: String): File =
    File.createTempFile("cli-test", ".ktriz.kts").apply {
        deleteOnExit()
        writeText(source)
    }
