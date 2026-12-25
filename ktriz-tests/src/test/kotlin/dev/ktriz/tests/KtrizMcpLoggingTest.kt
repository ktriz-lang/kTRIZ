package dev.ktriz.tests

import dev.ktriz.mcp.buildServer
import dev.ktriz.mcp.mcpToolCall
import dev.ktriz.mcp.renderTimeoutError
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.modelcontextprotocol.kotlin.sdk.ExperimentalMcpApi
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.testing.ChannelTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.util.concurrent.CancellationException

@OptIn(ExperimentalMcpApi::class)
private suspend fun connectedClient(server: Server): Client {
    val (clientTransport, serverTransport) = ChannelTransport.createLinkedPair()
    server.createSession(serverTransport)
    val client = Client(clientInfo = Implementation(name = "ktriz-mcp-logging-test-client", version = "test"))
    client.connect(clientTransport)
    return client
}

// slf4j-simple's zero-config output choice re-reads System.err on every call instead of caching
// it at class-init time, so this swap genuinely captures one call's output (same technique kSTEP
// uses in its own McpLoggingTest -- see that file's comment for the OutputChoice-caching pitfall
// a `simplelogger.properties` file would silently reintroduce; ktriz-mcp deliberately ships none).
@OptIn(ExperimentalMcpApi::class)
class KtrizMcpLoggingTest :
    StringSpec({
        "a structured tool error is logged via SLF4J on stderr, never on stdout, without the raw caller value" {
            val originalOut = System.out
            val originalErr = System.err
            val capturedOut = ByteArrayOutputStream()
            val capturedErr = ByteArrayOutputStream()
            System.setOut(PrintStream(capturedOut, true, Charsets.UTF_8))
            System.setErr(PrintStream(capturedErr, true, Charsets.UTF_8))
            try {
                val client = connectedClient(buildServer())
                client.callTool(
                    "resolve_contradiction",
                    mapOf("improving" to "STRENGTH", "worsening" to "STRUCTURAL_INTEGRITY"),
                )
            } finally {
                System.setOut(originalOut)
                System.setErr(originalErr)
            }

            val err = capturedErr.toString(Charsets.UTF_8)
            err shouldContain "resolve_contradiction"
            err shouldContain "unknown_parameter"
            err shouldNotContain "STRUCTURAL_INTEGRITY"

            // stdio protocol purity: nothing this tool call does may write to stdout -- stdout
            // *is* the JSON-RPC stream a real MCP client reads. ChannelTransport doesn't route
            // through real System.in/out, so this assertion is specifically about this module's
            // own code path (no println, no misdirected logger output), not the transport itself.
            capturedOut.toString(Charsets.UTF_8) shouldBe ""
        }

        "a build_su_field self_contradiction error is logged via SLF4J on stderr, never on stdout" {
            val originalOut = System.out
            val originalErr = System.err
            val capturedOut = ByteArrayOutputStream()
            val capturedErr = ByteArrayOutputStream()
            System.setOut(PrintStream(capturedOut, true, Charsets.UTF_8))
            System.setErr(PrintStream(capturedErr, true, Charsets.UTF_8))
            try {
                val client = connectedClient(buildServer())
                client.callTool(
                    "build_su_field",
                    mapOf("s1" to "Workpiece", "quality" to "COMPLETE"),
                )
            } finally {
                System.setOut(originalOut)
                System.setErr(originalErr)
            }

            val err = capturedErr.toString(Charsets.UTF_8)
            err shouldContain "build_su_field"
            err shouldContain "self_contradiction"

            capturedOut.toString(Charsets.UTF_8) shouldBe ""
        }

        "render and lookup tools keep stdout empty and never log raw caller values" {
            val originalOut = System.out
            val originalErr = System.err
            val capturedOut = ByteArrayOutputStream()
            val capturedErr = ByteArrayOutputStream()
            System.setOut(PrintStream(capturedOut, true, Charsets.UTF_8))
            System.setErr(PrintStream(capturedErr, true, Charsets.UTF_8))
            try {
                val client = connectedClient(buildServer())
                client.callTool(
                    "render_function_model_svg",
                    mapOf(
                        "edges" to
                            listOf(mapOf("from" to "Motor", "to" to "Shaft", "quality" to "useful", "verb" to "turns")),
                    ),
                )
                client.callTool(
                    "render_su_field_svg",
                    mapOf("s1" to "Workpiece", "s2" to "Tool", "fieldType" to "MECHANICAL", "quality" to "COMPLETE"),
                )
                client.callTool("lookup_standard_solution", mapOf("code" to "RAW_SECRET_CODE_9.9.9"))
                client.callTool(
                    "render_su_field_svg",
                    mapOf("s1" to "RAW_SECRET_S1", "quality" to "COMPLETE"),
                )
            } finally {
                System.setOut(originalOut)
                System.setErr(originalErr)
            }

            val err = capturedErr.toString(Charsets.UTF_8)
            err shouldContain "unknown_standard_solution"
            err shouldContain "self_contradiction"
            err shouldNotContain "RAW_SECRET"
            capturedOut.toString(Charsets.UTF_8) shouldBe ""
        }

        "an internal_error logs the cause on stderr and keeps it out of the response and stdout" {
            val originalOut = System.out
            val originalErr = System.err
            val capturedOut = ByteArrayOutputStream()
            val capturedErr = ByteArrayOutputStream()
            System.setOut(PrintStream(capturedOut, true, Charsets.UTF_8))
            System.setErr(PrintStream(capturedErr, true, Charsets.UTF_8))
            val result =
                try {
                    mcpToolCall("test_tool") {
                        throw IllegalStateException("outer detail", IllegalArgumentException("inner detail"))
                    }
                } finally {
                    System.setOut(originalOut)
                    System.setErr(originalErr)
                }
            val err = capturedErr.toString(Charsets.UTF_8)
            err shouldContain "outer detail"
            err shouldContain "inner detail"
            err shouldContain "Caused by"
            val response = result.toString()
            response shouldNotContain "outer detail"
            response shouldNotContain "inner detail"
            capturedOut.toString(Charsets.UTF_8) shouldBe ""
        }

        "Errors become internal_error with the class name; CancellationException is rethrown" {
            val overflow = mcpToolCall("test_tool") { throw StackOverflowError() }
            overflow.structuredContent!!["errorKind"]!!.jsonPrimitive.content shouldBe "internal_error"
            overflow.structuredContent!!["message"]!!.jsonPrimitive.content shouldBe "StackOverflowError"
            val memory = mcpToolCall("test_tool") { throw OutOfMemoryError("x") }
            memory.structuredContent!!["message"]!!.jsonPrimitive.content shouldBe "OutOfMemoryError"
            shouldThrow<CancellationException> { mcpToolCall("test_tool") { throw CancellationException("stop") } }
        }

        "a render_timeout error is logged as WARN, not ERROR" {
            val originalErr = System.err
            val capturedErr = ByteArrayOutputStream()
            System.setErr(PrintStream(capturedErr, true, Charsets.UTF_8))
            try {
                mcpToolCall("render_function_model_svg") { renderTimeoutError("render_function_model_svg", 10_000L) }
            } finally {
                System.setErr(originalErr)
            }
            val err = capturedErr.toString(Charsets.UTF_8)
            err shouldContain "render_timeout"
            err shouldContain "WARN"
            err shouldNotContain "ERROR"
        }
    })
