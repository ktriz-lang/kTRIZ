package dev.ktriz.tests

import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

@Isolate
class CliMcpCheckScriptTest :
    StringSpec({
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
