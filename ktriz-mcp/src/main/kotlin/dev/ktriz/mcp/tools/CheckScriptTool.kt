package dev.ktriz.mcp.tools

import dev.ktriz.mcp.CHECK_TIMEOUT_MS
import dev.ktriz.mcp.CheckWorkerOutcome
import dev.ktriz.mcp.MAX_CHECK_SOURCE_CHARS
import dev.ktriz.mcp.ToolInputException
import dev.ktriz.mcp.checkBusyError
import dev.ktriz.mcp.checkFailedError
import dev.ktriz.mcp.checkTimeoutError
import dev.ktriz.mcp.guardedCheck
import dev.ktriz.mcp.mcpToolCall
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

private const val TOOL_NAME = "check_script"

private const val MAX_TEXT_DIAGNOSTICS = 10

internal val CHECK_SCRIPT_INPUT_SCHEMA: ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                putJsonObject("source") {
                    put("type", "string")
                    put(
                        "description",
                        "The complete text of the *.ktriz.kts script (at most $MAX_CHECK_SOURCE_CHARS " +
                            "characters). File paths are not accepted.",
                    )
                }
            },
        required = listOf("source"),
    )

private fun parseSource(arguments: JsonObject?): String {
    val primitive = arguments?.get("source") as? JsonPrimitive
    if (primitive == null || !primitive.isString) throw ToolInputException("field 'source' is required (a string)")
    requireNonBlank("source", primitive.content)
    if (primitive.content.length > MAX_CHECK_SOURCE_CHARS) {
        throw ToolInputException(
            "field 'source' exceeds the maximum allowed length of $MAX_CHECK_SOURCE_CHARS characters",
        )
    }
    return primitive.content
}

private fun JsonObject.field(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

/** A short readable version of the worker's document. */
private fun summary(document: JsonObject): String {
    val valid = (document["valid"] as? JsonPrimitive)?.booleanOrNull == true
    val count = (document["diagnosticCount"] as? JsonPrimitive)?.intOrNull ?: 0
    if (valid) {
        return "Script compiles; it was not executed." + if (count > 0) " $count warning(s)." else ""
    }
    val lines = mutableListOf("Script does not compile ($count diagnostic(s)); it was not executed.")
    val diagnostics = (document["diagnostics"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
    // Errors first: the warnings are of no use in a short text.
    for (d in diagnostics.sortedBy { if (it.field("severity") == "WARNING") 1 else 0 }.take(MAX_TEXT_DIAGNOSTICS)) {
        val location = d.field("line")?.let { "line $it, column ${d.field("column")}: " } ?: ""
        lines += "[${d.field("severity")}] $location${d.field("message")}"
        val suggestions = (d["suggestions"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
        if (suggestions.isNotEmpty()) {
            lines += "  Did you mean: ${suggestions.joinToString(", ") { it.field("symbol").orEmpty() }}?"
        }
    }
    if (count > MAX_TEXT_DIAGNOSTICS) lines += "... see structuredContent for more."
    return lines.joinToString("\n")
}

/**
 * Handler of `check_script`. A script with compile errors is a **successful** call
 * (`valid: false`); `isError` is reserved for bad input, timeout, busy and compiler failure.
 * Blocks while the compiler process runs.
 */
internal fun checkScriptHandler(
    arguments: JsonObject?,
    timeoutMs: Long = CHECK_TIMEOUT_MS,
): CallToolResult =
    mcpToolCall(TOOL_NAME) {
        when (val outcome = guardedCheck(parseSource(arguments), timeoutMs)) {
            is CheckWorkerOutcome.Done ->
                CallToolResult(
                    content = listOf(TextContent(text = summary(outcome.document))),
                    structuredContent = outcome.document,
                )
            CheckWorkerOutcome.TimedOut -> checkTimeoutError(TOOL_NAME, timeoutMs)
            CheckWorkerOutcome.Busy -> checkBusyError(TOOL_NAME)
            is CheckWorkerOutcome.Failed -> checkFailedError(TOOL_NAME, outcome.reason)
        }
    }

internal fun registerCheckScriptTool(server: Server) {
    server.addTool(
        name = TOOL_NAME,
        description =
            "Compiles a *.ktriz.kts script WITHOUT running it. Always call this before asking the user to run " +
                "a script or presenting it as finished; repair the reported diagnostics and check again. A valid " +
                "result means the script compiles, not that it is safe or that runtime rules hold (for example " +
                "improving == worsening, or two identical states of a physical contradiction). A missing " +
                "argument is a compile error.",
        inputSchema = CHECK_SCRIPT_INPUT_SCHEMA,
    ) { request ->
        // Interruptible: a cancelled call also kills the compiler process.
        runInterruptible(Dispatchers.IO) { checkScriptHandler(request.arguments) }
    }
}
