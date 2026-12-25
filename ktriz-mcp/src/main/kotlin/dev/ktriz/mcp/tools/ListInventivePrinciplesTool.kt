package dev.ktriz.mcp.tools

import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.text
import dev.ktriz.mcp.PrincipleResolution
import dev.ktriz.mcp.ToolInputException
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.mcpToolCall
import dev.ktriz.mcp.resolvePrinciple
import dev.ktriz.mcp.toDescribedJson
import dev.ktriz.mcp.unknownPrincipleError
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val TOOL_NAME = "list_inventive_principles"

private const val DETAIL_SUMMARY = "summary"
private const val DETAIL_FULL = "full"

private val INPUT_SCHEMA =
    ToolSchema(
        properties =
            buildJsonObject {
                put("language", languagePropertySchema())
                put(
                    "detail",
                    enumPropertySchema(
                        "\"summary\" (default) gives one line per principle; \"full\" adds actions and examples.",
                        listOf(DETAIL_SUMMARY, DETAIL_FULL),
                    ),
                )
                put(
                    "principle",
                    buildJsonObject {
                        put(
                            "description",
                            "Return only this principle, always in full: its Kotlin symbol, English or " +
                                "German label, or 1..40 id.",
                        )
                        putJsonArray("anyOf") {
                            add(buildJsonObject { put("type", "string") })
                            add(buildJsonObject { put("type", "integer") })
                        }
                    },
                )
            },
        required = emptyList(),
    )

/** Pure handler -- directly unit-testable, no server/transport involved. */
internal fun listInventivePrinciplesHandler(arguments: JsonObject?): CallToolResult =
    mcpToolCall(TOOL_NAME) {
        val language = parseLanguage(arguments)
        var full = parseFullDetail(arguments)
        var principles = InventivePrinciple.entries.sortedBy { it.id }

        val requested = arguments?.get("principle")
        if (requested != null && requested !is JsonNull) {
            val raw =
                (requested as? JsonPrimitive)?.takeIf { it.isString || it.booleanOrNull == null }?.content
                    ?: throw ToolInputException("field 'principle' must be a string or integer")
            when (val resolution = resolvePrinciple(raw)) {
                is PrincipleResolution.Resolved -> principles = listOf(resolution.principle)
                is PrincipleResolution.Malformed ->
                    throw ToolInputException("field 'principle': ${resolution.reason}")
                is PrincipleResolution.Unknown ->
                    return@mcpToolCall unknownPrincipleError(resolution.rawValue, resolution.suggestions)
            }
            full = true
        }

        val text =
            principles.joinToString("\n") { p ->
                "#${p.id}  ${p.name} — ${p.labelEn} / ${p.labelDe}\n      ${p.text(language).summary}"
            }
        CallToolResult(
            content = listOf(TextContent(text = text)),
            structuredContent =
                buildJsonObject {
                    put("count", principles.size)
                    put("language", language.code)
                    put(
                        "principles",
                        buildJsonArray { principles.forEach { add(it.toDescribedJson(language, full)) } },
                    )
                },
        )
    }

private fun parseFullDetail(arguments: JsonObject?): Boolean {
    val value = arguments?.get("detail")
    if (value == null || value is JsonNull) return false
    return when ((value as? JsonPrimitive)?.takeIf { it.isString }?.content) {
        DETAIL_SUMMARY -> false
        DETAIL_FULL -> true
        else ->
            throw ToolInputException(
                "field 'detail' must be \"$DETAIL_SUMMARY\" or \"$DETAIL_FULL\", got '${echoSafe(value.toString())}'",
            )
    }
}

internal fun registerListInventivePrinciplesTool(server: Server) {
    server.addTool(
        name = TOOL_NAME,
        description =
            "Lists the 40 classical TRIZ inventive principles (Altshuller) with their exact Kotlin enum " +
                "symbol, English and German label, and a one-line summary of what each means. Optional " +
                "arguments: `language` (\"en\" or \"de\") for the texts, `detail: \"full\"` to add actions " +
                "and examples to all of them, or `principle` to get one principle in full. " +
                "resolve_contradiction already returns the full description of the principles it " +
                "recommends. Unrecognized arguments are ignored, not rejected.",
        inputSchema = INPUT_SCHEMA,
    ) { request ->
        listInventivePrinciplesHandler(request.arguments)
    }
}
