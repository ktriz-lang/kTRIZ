package dev.ktriz.mcp.tools

import dev.ktriz.function.FunctionQuality
import dev.ktriz.function.TrimmingAnalysis
import dev.ktriz.function.TrimmingCandidate
import dev.ktriz.function.trimmingAnalysis
import dev.ktriz.mcp.ToolInputException
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.mcpToolCall
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val TOOL_NAME = "analyze_trimming"

internal const val MAX_LISTED_CANDIDATES = 50
internal const val MAX_LISTED_CARRIERS = 10

private val FLAWED_QUALITIES =
    listOf(FunctionQuality.HARMFUL, FunctionQuality.INSUFFICIENT, FunctionQuality.EXCESSIVE)

private const val RANKING =
    "More harmful, insufficient and excessive functions performed by the component first, " +
        "then fewer functions that need a new carrier, then model order."

private const val NOTE =
    "Candidates and questions, not decisions. Each candidate is examined on its own. Check that a new " +
        "carrier has the resources it needs and that the model is complete."

private const val EMPTY_KEEP_NOTE =
    " Nothing is in 'keep', so the target product may be listed as a candidate: name it and the " +
        "supersystem components in 'keep'."

private val TRIMMING_INPUT_SCHEMA: ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                FUNCTION_MODEL_INPUT_SCHEMA.properties?.forEach { (key, value) -> put(key, value) }
                putJsonObject("keep") {
                    put(
                        "description",
                        "Component names that are no trimming candidates, typically the target product and " +
                            "supersystem components. Exact names; they can still be possible carriers.",
                    )
                    put("type", "array")
                    putJsonObject("items") { put("type", "string") }
                }
            },
        required = emptyList(),
    )

private fun TrimmingCandidate.toJson(): JsonObject =
    buildJsonObject {
        put("component", component.name)
        putJsonObject("flawedCounts") {
            FLAWED_QUALITIES.forEach { quality ->
                put(quality.name.lowercase(), flawedFunctions.count { it.quality == quality })
            }
        }
        putJsonArray("functionsToReassign") {
            functionsToReassign.forEach { reassignment ->
                add(
                    buildJsonObject {
                        put("function", reassignment.function.toJson())
                        putJsonArray("questions") {
                            reassignment.questions.forEach {
                                add(
                                    buildJsonObject {
                                        put("rule", it.rule.letter)
                                        put("question", it.text)
                                    },
                                )
                            }
                        }
                        putJsonArray("possibleCarriers") {
                            reassignment.possibleCarriers.take(MAX_LISTED_CARRIERS).forEach {
                                add(
                                    buildJsonObject {
                                        put("component", it.component.name)
                                        put("basis", it.basis.name)
                                    },
                                )
                            }
                        }
                        put(
                            "carriersOmitted",
                            (reassignment.possibleCarriers.size - MAX_LISTED_CARRIERS).coerceAtLeast(0),
                        )
                    },
                )
            }
        }
        putJsonArray("disappearingFunctions") { disappearingFunctions.forEach { add(it.toJson()) } }
    }

private fun TrimmingAnalysis.toJson(emptyKeep: Boolean): JsonObject =
    buildJsonObject {
        putJsonArray("kept") { kept.forEach { add(it.name) } }
        put("candidateCount", candidates.size)
        put("candidatesOmitted", (candidates.size - MAX_LISTED_CANDIDATES).coerceAtLeast(0))
        putJsonArray("candidates") { candidates.take(MAX_LISTED_CANDIDATES).forEach { add(it.toJson()) } }
        put("ranking", RANKING)
        put("note", if (emptyKeep) NOTE + EMPTY_KEEP_NOTE else NOTE)
    }

/** Pure handler -- directly unit-testable, no server/transport involved. */
internal fun analyzeTrimmingHandler(arguments: JsonObject?): CallToolResult =
    mcpToolCall(TOOL_NAME) {
        val model = parseFunctionModelArguments(arguments)
        val keep = parseNameList(arguments?.get("keep"), "keep", MAX_COMPONENTS).toSet()
        // Checked here: the core's IllegalArgumentException would surface as internal_error.
        val names = model.components.mapTo(HashSet()) { it.name }
        keep.firstOrNull { it !in names }?.let {
            throw ToolInputException("field 'keep' names no component of the model: '${echoSafe(it)}'")
        }

        val analysis = model.trimmingAnalysis(keep)
        val summaryText =
            "Trimming analysis: ${analysis.candidates.size} candidate(s), ${analysis.kept.size} kept. " +
                "Questions to answer, not decisions."
        CallToolResult(
            content = listOf(TextContent(text = summaryText)),
            structuredContent = analysis.toJson(keep.isEmpty()),
        )
    }

internal fun registerAnalyzeTrimmingTool(server: Server) {
    server.addTool(
        name = TOOL_NAME,
        description =
            "Lists the components of a TRIZ function model that could be examined for trimming, with the " +
                "questions of the trimming rules A (function not needed), B (the object does it itself) and C " +
                "(another component does it) and hints at possible carriers. It returns candidates and " +
                "questions, not decisions. Takes 'components' and 'edges' like build_function_model (at most " +
                "$MAX_COMPONENTS and $MAX_EDGES) and optionally 'keep' (at most $MAX_COMPONENTS names): put " +
                "the target product and supersystem components there. At most $MAX_LISTED_CANDIDATES " +
                "candidates and $MAX_LISTED_CARRIERS carriers per function are listed; the omitted counts " +
                "are reported.",
        inputSchema = TRIMMING_INPUT_SCHEMA,
    ) { request ->
        analyzeTrimmingHandler(request.arguments)
    }
}
