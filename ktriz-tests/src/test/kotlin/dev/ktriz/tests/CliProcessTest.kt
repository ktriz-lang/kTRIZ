package dev.ktriz.tests

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.TimeUnit

private class ProcessResult(
    val exitCode: Int,
    val out: ByteArray,
    val err: String,
) {
    val text get() = out.toString(Charsets.UTF_8)
}

// The real process boundary: main(), exit codes and the separation of stdout and stderr.
private fun ktriz(
    vararg args: String,
    jvmArgs: List<String> = emptyList(),
): ProcessResult {
    val out = File.createTempFile("ktriz-out", ".txt").apply { deleteOnExit() }
    val err = File.createTempFile("ktriz-err", ".txt").apply { deleteOnExit() }
    val command =
        listOf(
            File(System.getProperty("java.home"), "bin/java").path,
            "-Dstdout.encoding=UTF-8",
            "-Djava.awt.headless=true",
        ) + jvmArgs +
            listOf(
                "-cp",
                System.getProperty("java.class.path"),
                "dev.ktriz.cli.MainKt",
            ) + args
    val process = ProcessBuilder(command).redirectOutput(out).redirectError(err).start()
    if (!process.waitFor(3, TimeUnit.MINUTES)) {
        process.destroyForcibly()
        error("ktriz ${args.joinToString(" ")} did not finish in time")
    }
    return ProcessResult(process.exitValue(), out.readBytes(), err.readText())
}

// A property of the child process: the matrix of the test JVM is loaded once and stays untouched.
private val BROKEN_MATRIX = listOf("-Dktriz.matrix.file=/nonexistent.csv")

private const val MATRIX_FAILURE = "could not load the contradiction matrix: "

class CliProcessTest :
    StringSpec({
        "a usage error exits 1 and writes only to stderr" {
            val result = ktriz("bogus")
            result.exitCode shouldBe 1
            result.text shouldBe ""
            result.err shouldContain "error: unknown command 'bogus'"
        }

        "--version exits 0 with the build version" {
            val result = ktriz("--version")
            result.exitCode shouldBe 0
            result.text.trim() shouldBe "ktriz ${System.getProperty("ktriz.expected.version")}"
        }

        "a printing script's output passes through byte for byte" {
            val result = ktriz("run", tempScript("print(\"Grüße ↑ Länge\"); 42\n").path)
            result.exitCode shouldBe 0
            result.out.toList() shouldBe "Grüße ↑ Länge".toByteArray(Charsets.UTF_8).toList()
        }

        "a silent script is not mistaken for a printing one" {
            val result = ktriz("run", tempScript("val x = 1\n").path)
            result.exitCode shouldBe 0
            result.text shouldBe ""
            result.err shouldContain "printed nothing and returned no value"
        }

        "resolve with an unloadable matrix exits 1 with a message, not a stack trace" {
            val args = arrayOf("resolve", "--improving", "STRENGTH", "--worsening", "SPEED")
            val text = ktriz(*args, jvmArgs = BROKEN_MATRIX)
            text.exitCode shouldBe 1
            text.text shouldBe ""
            text.err shouldContain "error: $MATRIX_FAILURE"
            text.err shouldContain "nonexistent.csv"
            text.err shouldNotContain "Exception"

            val json = ktriz(*args, "--output", "json", jvmArgs = BROKEN_MATRIX)
            json.exitCode shouldBe 1
            val document = Json.parseToJsonElement(json.text).jsonObject
            document.getValue("status").jsonPrimitive.content shouldBe "error"
            document.getValue("errorKind").jsonPrimitive.content shouldBe "matrix_unavailable"
            json.text shouldContain "nonexistent.csv"
        }

        "run names the cause when the matrix of a returned contradiction cannot be loaded" {
            val script =
                tempScript(
                    "contradiction(improving = EngineeringParameter.STRENGTH, " +
                        "worsening = EngineeringParameter.SPEED)\n",
                ).path
            val text = ktriz("run", script, jvmArgs = BROKEN_MATRIX)
            text.exitCode shouldBe 0
            text.text shouldContain "Improving: #14  Strength"
            text.text shouldContain MATRIX_FAILURE
            text.text shouldContain "nonexistent.csv"
            text.text shouldNotContain "could not render"

            val json = ktriz("run", script, "--output", "json", jvmArgs = BROKEN_MATRIX)
            json.exitCode shouldBe 0
            val returnValue =
                Json
                    .parseToJsonElement(json.text)
                    .jsonObject
                    .getValue("returnValue")
                    .jsonPrimitive
                    .content
            returnValue shouldContain MATRIX_FAILURE
            returnValue shouldContain "nonexistent.csv"
        }

        "a compile error exits 1; text goes to stderr, JSON is exactly one document" {
            val script = tempScript("EngineeringParameter.STRENGHT\n").path
            val text = ktriz("run", script)
            text.exitCode shouldBe 1
            text.text shouldBe ""
            text.err shouldContain "Did you mean: STRENGTH"

            val json = ktriz("run", script, "--output", "json")
            json.exitCode shouldBe 1
            json.text
                .trim()
                .lines()
                .size shouldBe 1
            Json.parseToJsonElement(json.text).jsonObject.containsKey("diagnostics") shouldBe true
        }
    })
