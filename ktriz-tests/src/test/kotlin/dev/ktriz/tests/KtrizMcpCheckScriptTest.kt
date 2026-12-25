package dev.ktriz.tests

import dev.ktriz.mcp.CheckWorkerOutcome
import dev.ktriz.mcp.MAX_CHECK_SOURCE_CHARS
import dev.ktriz.mcp.MAX_CONCURRENT_CHECKS
import dev.ktriz.mcp.buildServer
import dev.ktriz.mcp.guardedCheck
import dev.ktriz.mcp.tools.checkScriptHandler
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.testing.ChannelTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.seconds

private fun source(value: String): JsonObject = buildJsonObject { put("source", value) }

private fun check(value: String): CallToolResult = checkScriptHandler(source(value))

private fun CallToolResult.kind(): String? = structuredContent?.get("errorKind")?.jsonPrimitive?.content

private fun CallToolResult.field(key: String): JsonElement = structuredContent!!.getValue(key)

private fun CallToolResult.valid() = field("valid").jsonPrimitive.boolean

private fun CallToolResult.text() = (content.first() as TextContent).text

// Both permits are free again once a check and a parallel one are not answered with Busy.
private suspend fun permitsAreFree() {
    eventually(30.seconds) {
        val results = arrayOfNulls<CheckWorkerOutcome>(MAX_CONCURRENT_CHECKS)
        val threads =
            results.indices.map { i ->
                thread { results[i] = guardedCheck("", command = FakeCheckWorker.command("sleep", "1000")) }
            }
        threads.forEach { it.join() }
        results.count { it == CheckWorkerOutcome.Busy } shouldBe 0
    }
}

@OptIn(ExperimentalMcpApi::class)
@Isolate
class KtrizMcpCheckScriptTest :
    StringSpec({
        "a valid script is reported as compiling and not executed" {
            val marker = File.createTempFile("ktriz-check", ".ran").apply { delete() }
            val result = check("java.io.File(\"${marker.invariantSeparatorsPath}\").createNewFile()")
            result.isError shouldBe null
            result.valid() shouldBe true
            result.field("executed").jsonPrimitive.boolean shouldBe false
            result.field("diagnosticCount").jsonPrimitive.int shouldBe 0
            result.text() shouldContain "not executed"
            marker.exists() shouldBe false
        }

        "a compile error is a successful call with valid=false and suggestions" {
            val result = check("val a = 1\nEngineeringParameter.STRENGHT")
            result.isError shouldBe null
            result.valid() shouldBe false
            val first =
                result
                    .field("diagnostics")
                    .jsonArray
                    .first()
                    .jsonObject
            first.getValue("line").jsonPrimitive.int shouldBe 2
            first.getValue("suggestions").toString() shouldContain "STRENGTH"
            result.text() shouldContain "Did you mean: STRENGTH"
        }

        "many diagnostics are capped" {
            val result = check((1..80).joinToString("\n") { "val x$it = unknown$it" })
            result.field("diagnostics").jsonArray.size shouldBe 50
            result.field("diagnosticCount").jsonPrimitive.int shouldBe 80
            result.field("diagnosticsTruncated").jsonPrimitive.boolean shouldBe true
        }

        "a missing, mistyped, blank or oversized source is malformed_input" {
            listOf(
                null,
                JsonObject(emptyMap()),
                JsonObject(mapOf("source" to JsonPrimitive(1))),
                source("  \n "),
                source("x".repeat(MAX_CHECK_SOURCE_CHARS + 1)),
            ).forEach { arguments ->
                val result = checkScriptHandler(arguments)
                result.isError shouldBe true
                result.kind() shouldBe "malformed_input"
            }
        }

        "a source near the limit (larger than a pipe buffer) with umlauts and emoji is checked" {
            val line = "val s = \"Grüße 🚀 Länge\"\n"
            val code = "fun a() {\n" + "    run { $line }\n".repeat(20) + "}\n"
            val source = code + "// " + "ü".repeat(MAX_CHECK_SOURCE_CHARS - code.length - 3)
            source.length shouldBe MAX_CHECK_SOURCE_CHARS
            check(source).valid() shouldBe true
        }

        "a compiler out of memory is check_failed, and the next check works" {
            val constants =
                "const val a0 = \"xxxxxxxxxx\"\n" +
                    (1..29).joinToString("\n") { "const val a$it = a${it - 1} + a${it - 1}" }
            val result = check(constants)
            result.isError shouldBe true
            result.kind() shouldBe "check_failed"
            result.text() shouldContain "out of memory"
            check("val x = 1").valid() shouldBe true
        }

        "a compiler stack overflow is check_failed" {
            val result = check("val x = " + "(".repeat(20_000) + "1" + ")".repeat(20_000))
            result.kind() shouldBe "check_failed"
        }

        "a timeout is check_timeout and frees the permits" {
            repeat(MAX_CONCURRENT_CHECKS) {
                val result = checkScriptHandler(source("val x = 1"), timeoutMs = 1)
                result.kind() shouldBe "check_timeout"
            }
            permitsAreFree()
        }

        "a check beyond the capacity is check_busy" {
            permitsAreFree()
            val holders =
                List(MAX_CONCURRENT_CHECKS) {
                    thread { guardedCheck("", command = FakeCheckWorker.command("sleep", "15000")) }
                }
            try {
                eventually(10.seconds) {
                    guardedCheck("", command = FakeCheckWorker.command("exit", "0")) shouldBe CheckWorkerOutcome.Busy
                }
                check("val x = 1").kind() shouldBe "check_busy"
            } finally {
                holders.forEach { it.join() }
            }
            permitsAreFree()
        }

        "a child that never reads a large source times out in time" {
            val started = System.nanoTime()
            guardedCheck(
                "x".repeat(MAX_CHECK_SOURCE_CHARS),
                timeoutMs = 2_000,
                command = FakeCheckWorker.command("sleep", "600000"),
            ) shouldBe CheckWorkerOutcome.TimedOut
            (System.nanoTime() - started < TimeUnit.SECONDS.toNanos(30)) shouldBe true
            permitsAreFree()
        }

        "garbage, too much output, a bad exit status and an unstartable command are failures" {
            listOf(
                FakeCheckWorker.command("garbage"),
                FakeCheckWorker.command("incomplete"),
                FakeCheckWorker.command("flood"),
                FakeCheckWorker.command("exit", "1"),
                FakeCheckWorker.command("exit", "3"),
                listOf("/nonexistent/java"),
            ).forEach { command ->
                repeat(MAX_CONCURRENT_CHECKS + 1) {
                    eventually(30.seconds) {
                        guardedCheck("val x = 1", command = command).shouldBeInstanceOf<CheckWorkerOutcome.Failed>()
                    }
                }
            }
            permitsAreFree()
        }

        "check_script over a client/server session, description says it does not run the script" {
            val (clientTransport, serverTransport) = ChannelTransport.createLinkedPair()
            buildServer().createSession(serverTransport)
            val client = Client(clientInfo = Implementation(name = "test", version = "test"))
            client.connect(clientTransport)
            val tool = client.listTools().tools.first { it.name == "check_script" }
            tool.description!! shouldContain "WITHOUT running"
            val result = client.callTool("check_script", mapOf("source" to "val x = 1"))
            result.structuredContent!!
                .getValue("valid")
                .jsonPrimitive.boolean shouldBe true
        }

        "ktriz mcp keeps stdout pure JSON-RPC during a check" {
            val process =
                ProcessBuilder(
                    File(System.getProperty("java.home"), "bin/java").path,
                    "-cp",
                    System.getProperty("java.class.path"),
                    "dev.ktriz.cli.MainKt",
                    "mcp",
                ).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            val watchdog =
                thread(isDaemon = true) {
                    if (!process.waitFor(3, TimeUnit.MINUTES)) process.destroyForcibly()
                }
            try {
                val input = process.outputStream.bufferedWriter()
                val output = process.inputStream.bufferedReader()

                fun send(message: String) {
                    input.write(message + "\n")
                    input.flush()
                }

                fun receive(): JsonObject = Json.parseToJsonElement(output.readLine()).jsonObject

                send(
                    """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2024-11-05",""" +
                        """"capabilities":{},"clientInfo":{"name":"t","version":"1"}}}""",
                )
                receive().getValue("id").jsonPrimitive.int shouldBe 1
                send("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
                send(
                    """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"check_script",""" +
                        """"arguments":{"source":"println(1)\nval x: Int = \"a\""}}}""",
                )
                val response = receive()
                response.getValue("jsonrpc").jsonPrimitive.content shouldBe "2.0"
                response.getValue("id").jsonPrimitive.int shouldBe 2
                val structured =
                    response
                        .getValue("result")
                        .jsonObject
                        .getValue("structuredContent")
                        .jsonObject
                structured.getValue("valid").jsonPrimitive.boolean shouldBe false
                input.close()
                output.readLines().forEach { Json.parseToJsonElement(it) }
            } finally {
                process.destroyForcibly()
                watchdog.join()
            }
        }
    })
