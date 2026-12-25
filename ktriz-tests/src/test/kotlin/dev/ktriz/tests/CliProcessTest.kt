package dev.ktriz.tests

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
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
    mainClass: String = "dev.ktriz.cli.MainKt",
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
                mainClass,
            ) + args
    val process = ProcessBuilder(command).redirectOutput(out).redirectError(err).start()
    // No input for the child: a started MCP server would otherwise wait for a client forever.
    process.outputStream.close()
    if (!process.waitFor(3, TimeUnit.MINUTES)) {
        process.destroyForcibly()
        error("ktriz ${args.joinToString(" ")} did not finish in time")
    }
    return ProcessResult(process.exitValue(), out.readBytes(), err.readText())
}

// A property of the child process: the matrix of the test JVM is loaded once and stays untouched.
private val BROKEN_MATRIX = listOf("-Dktriz.matrix.file=/nonexistent.csv")

private const val MATRIX_FAILURE = "could not load the contradiction matrix: "

private val MCP_ENTRY_POINTS =
    listOf("dev.ktriz.cli.MainKt" to arrayOf("mcp"), "dev.ktriz.mcp.KtrizMcpServerKt" to emptyArray<String>())

private const val IMPORT_EXIT = "import kotlin.system.exitProcess\n"

private const val EIGHT_MIB = 8 * 1024 * 1024

private val IS_WINDOWS = System.getProperty("os.name").startsWith("Windows")

/** Runs [source] in JSON mode and returns the single document of its stdout. */
private fun jsonRun(
    source: String,
    expectedExit: Int,
): Pair<JsonObject, ProcessResult> {
    val result = ktriz("run", tempScript(source).path, "--output", "json")
    result.exitCode shouldBe expectedExit
    result.text
        .trimEnd('\n')
        .lines()
        .size shouldBe 1
    return Json.parseToJsonElement(result.text).jsonObject to result
}

private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content

private fun JsonObject.shouldReportExit() {
    string("status") shouldBe "error"
    string("errorKind") shouldBe "runtime_error"
    string("code") shouldBe "KTRIZ-S-002"
    string("exceptionClass") shouldBe "kotlin.system.exitProcess"
    string("message") shouldContain "exitProcess"
    string("exitCalled") shouldBe "true"
}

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

        "an MCP server start with an unloadable matrix exits 1 with a message and an empty stdout" {
            for ((mainClass, args) in MCP_ENTRY_POINTS) {
                val result = ktriz(*args, jvmArgs = BROKEN_MATRIX, mainClass = mainClass)
                result.exitCode shouldBe 1
                result.text shouldBe ""
                result.err shouldContain "error: $MATRIX_FAILURE"
                result.err shouldContain "nonexistent.csv"
                result.err shouldNotContain "Exception"
                result.err shouldNotContain "\tat "
            }
        }

        "an MCP server start with a valid external matrix exits 0 and writes nothing to stdout" {
            val matrix = File.createTempFile("ktriz-matrix", ".csv").apply { deleteOnExit() }
            matrix.writeText("improving,worsening,principles,sources\n1,3,15 8,TEST\n")
            for ((mainClass, args) in MCP_ENTRY_POINTS) {
                val result =
                    ktriz(*args, jvmArgs = listOf("-Dktriz.matrix.file=${matrix.absolutePath}"), mainClass = mainClass)
                result.exitCode shouldBe 0
                result.text shouldBe ""
            }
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

        "exitProcess in JSON mode still yields one error document and exit 1" {
            for (status in listOf(0, 3)) {
                val (document, _) = jsonRun("${IMPORT_EXIT}println(\"hi\"); exitProcess($status)\n", 1)
                document.shouldReportExit()
                document.string("stdout") shouldContain "hi"
            }
        }

        "exitProcess from a returned value's toString or from a second thread is reported too" {
            val fromToString = "${IMPORT_EXIT}object { override fun toString(): String = exitProcess(0) }\n"
            jsonRun(fromToString, 1).first.shouldReportExit()
            val fromThread = "${IMPORT_EXIT}val t = Thread { exitProcess(0) }; t.start(); t.join(); 1\n"
            jsonRun(fromThread, 1).first.shouldReportExit()
        }

        "output of a thread outliving the script does not follow the JSON document" {
            val script = "Thread { Thread.sleep(500); println(\"late\") }.start()\n"
            val (document, result) = jsonRun(script, 0)
            document.string("status") shouldBe "success"
            result.err shouldContain "late"
        }

        "a huge output is cut so that the whole document stays below 8 MiB" {
            for (character in listOf("y", "\\u0001", "ä")) {
                val script = "val chunk = \"$character\".repeat(1024 * 1024); repeat(20) { print(chunk) }\n"
                val (document, result) = jsonRun(script, 0)
                document.string("stdoutTruncated") shouldBe "true"
                (result.out.size < EIGHT_MIB) shouldBe true
            }
        }

        "SIGTERM on a running script writes no document".config(enabled = !IS_WINDOWS) {
            val marker = File.createTempFile("ktriz-running", ".txt").apply { delete() }
            val script =
                tempScript("java.io.File(\"${marker.absolutePath}\").writeText(\"x\"); Thread.sleep(600_000)\n")
            val out = File.createTempFile("ktriz-out", ".txt").apply { deleteOnExit() }
            val process =
                ProcessBuilder(
                    File(System.getProperty("java.home"), "bin/java").path,
                    "-cp",
                    System.getProperty("java.class.path"),
                    "dev.ktriz.cli.MainKt",
                    "run",
                    script.path,
                    "--output",
                    "json",
                ).redirectOutput(out).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                val deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3)
                while (!marker.exists() && System.nanoTime() < deadline) Thread.sleep(50)
                marker.exists() shouldBe true
                process.destroy()
                process.waitFor(1, TimeUnit.MINUTES) shouldBe true
                (process.exitValue() != 0) shouldBe true
                out.length() shouldBe 0L
            } finally {
                process.destroyForcibly()
                marker.delete()
            }
        }

        "text mode keeps the script's exit status and output" {
            val result = ktriz("run", tempScript("${IMPORT_EXIT}println(\"hi\"); exitProcess(3)\n").path)
            result.exitCode shouldBe 3
            result.text shouldBe "hi" + System.lineSeparator()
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

        "check executes nothing: one JSON document, exit 0, no output of the script" {
            val script = tempScript("${IMPORT_EXIT}println(\"must-not-appear\"); exitProcess(7)\n").path
            val result = ktriz("check", script, "--output", "json")
            result.exitCode shouldBe 0
            result.text
                .trimEnd('\n')
                .lines()
                .size shouldBe 1
            val document = Json.parseToJsonElement(result.text).jsonObject
            document.string("status") shouldBe "success"
            document.string("executed") shouldBe "false"
            result.text shouldNotContain "must-not-appear"
            result.err shouldNotContain "must-not-appear"
        }
    })
