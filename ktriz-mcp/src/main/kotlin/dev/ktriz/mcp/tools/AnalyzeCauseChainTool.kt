package dev.ktriz.mcp.tools

import dev.ktriz.cause.Cause
import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.CauseChainAnalysis
import dev.ktriz.cause.CauseChainBuilder
import dev.ktriz.cause.CauseGroup
import dev.ktriz.cause.CauseLogic
import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.MAX_CAUSES
import dev.ktriz.cause.MAX_CAUSE_LINKS
import dev.ktriz.cause.MAX_PATHS_PER_ROOT_CAUSE
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.cause.causeChain
import dev.ktriz.mcp.ToolInputException
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.mcpToolCall
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val TOOL_NAME = "analyze_cause_chain"

/** One link per effect: the target and at most every cause. */
private const val MAX_LINK_ENTRIES = MAX_CAUSES + 1

private val VALID_ENDS = ChainEnd.entries.joinToString(", ") { it.name }

private const val NOTE =
    "Questions to answer, not decisions: no key disadvantage is selected. 'breaksChainAlone' is a statement " +
        "about the model. A root cause without an entry in 'ends' is OPEN."

private val CAUSE_CHAIN_INPUT_SCHEMA: ToolSchema =
    ToolSchema(
        properties =
            buildJsonObject {
                putJsonObject("target") {
                    put("type", "string")
                    put("description", "The target disadvantage the chain starts from.")
                }
                putJsonObject("links") {
                    put("type", "array")
                    put(
                        "description",
                        "One entry per effect: the target and every intermediate cause. 'logic' is AND (the " +
                            "causes have to come together) or OR (each is enough on its own); it is required " +
                            "from two causes on and ignored for one.",
                    )
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("effect") { put("type", "string") }
                            putJsonObject("causes") {
                                put("type", "array")
                                putJsonObject("items") { put("type", "string") }
                            }
                            putJsonObject("logic") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            add("effect")
                            add("causes")
                        }
                    }
                }
                putJsonObject("ends") {
                    put("type", "array")
                    put(
                        "description",
                        "Why the chain stops at a root cause: one of $VALID_ENDS (case-insensitive); " +
                            "default OPEN.",
                    )
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("cause") { put("type", "string") }
                            putJsonObject("end") { put("type", "string") }
                        }
                        putJsonArray("required") {
                            add("cause")
                            add("end")
                        }
                    }
                }
            },
        required = listOf("target", "links"),
    )

/** Texts are the same if their keys are; the rule of the core. */
private fun key(text: String): String = text.trim().lowercase()

private class Link(
    val effect: String,
    val causes: List<String>,
    /** Null for one cause. */
    val logic: CauseLogic?,
)

private fun text(
    element: JsonElement?,
    field: String,
): String {
    val primitive = element as? JsonPrimitive
    if (primitive == null || !primitive.isString) throw ToolInputException("field '$field' must be a string")
    requireNonBlank(field, primitive.content)
    requireBoundedName(field, primitive.content)
    return primitive.content
}

private fun array(
    element: JsonElement?,
    field: String,
    maxItems: Int,
): JsonArray {
    val array = element as? JsonArray ?: throw ToolInputException("field '$field' must be an array")
    if (array.size > maxItems) {
        throw ToolInputException("field '$field' exceeds the maximum allowed item count of $maxItems")
    }
    return array
}

private fun entry(
    element: JsonElement,
    field: String,
): JsonObject = element as? JsonObject ?: throw ToolInputException("each entry in '$field' must be an object")

private fun parseLink(element: JsonElement): Link {
    val link = entry(element, "links")
    val effect = text(link["effect"], "links.effect")
    val causes = array(link["causes"], "links.causes", MAX_CAUSES).map { text(it, "links.causes") }
    if (causes.isEmpty()) {
        throw ToolInputException("field 'links.causes' of effect '${echoSafe(effect)}' must not be empty")
    }
    if (causes.size == 1) return Link(effect, causes, null)
    val raw =
        link["logic"]?.takeIf { it !is JsonNull }
            ?: throw ToolInputException(
                "field 'links.logic' is required for effect '${echoSafe(effect)}' with several causes: AND or OR",
            )
    val value = text(raw, "links.logic")
    val logic =
        listOf(CauseLogic.AND, CauseLogic.OR).firstOrNull { it.name.equals(value, ignoreCase = true) }
            ?: throw ToolInputException("field 'links.logic' must be AND or OR, got '${echoSafe(value)}'")
    return Link(effect, causes, logic)
}

private fun parseEnd(element: JsonElement): Pair<String, ChainEnd> {
    val entry = entry(element, "ends")
    val cause = text(entry["cause"], "ends.cause")
    val value = text(entry["end"], "ends.end")
    val end =
        ChainEnd.entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
            ?: throw ToolInputException("field 'ends.end' must be one of $VALID_ENDS, got '${echoSafe(value)}'")
    return cause to end
}

/**
 * The checked input as a graph of keys. Everything the core would reject is rejected here first,
 * since its [IllegalArgumentException] would surface as `internal_error`.
 */
private class ChainInput(
    arguments: JsonObject?,
) {
    private val target: String = text(arguments?.get("target"), "target")
    private val targetKey = key(target)

    /** By key, the first spelling; in the order of first appearance. */
    private val texts = LinkedHashMap<String, String>()
    private val causesOf = HashMap<String, List<String>>()
    private val logicOf = HashMap<String, CauseLogic>()
    private val ends = HashMap<String, ChainEnd>()

    /** Every key after all of its causes. */
    private val order: List<String>

    init {
        val linkArray = array(arguments?.get("links"), "links", MAX_LINK_ENTRIES)
        val endArray =
            arguments?.get("ends")?.takeIf { it !is JsonNull }?.let { array(it, "ends", MAX_CAUSES) }
        texts[targetKey] = target
        addLinks(linkArray)
        endArray?.forEach { addEnd(it) }
        order = topologicalOrder()
        requireConnected()
    }

    private fun known(value: String): String = key(value).also { texts.putIfAbsent(it, value) }

    private fun addLinks(links: JsonArray) {
        val causeKeys = HashSet<String>()
        var count = 0
        links.forEach { element ->
            val link = parseLink(element)
            val effect = known(link.effect)
            if (effect in causesOf) {
                throw ToolInputException("effect '${echoSafe(link.effect)}' has more than one entry in 'links'")
            }
            val causes = link.causes.map { known(it) }
            if (causes.toHashSet().size != causes.size) {
                throw ToolInputException("effect '${echoSafe(link.effect)}' lists a cause twice")
            }
            if (targetKey in causes) throw ToolInputException("the target cannot be a cause")
            count += causes.size
            causeKeys.addAll(causes)
            if (causeKeys.size > MAX_CAUSES) {
                throw ToolInputException("a cause chain takes at most $MAX_CAUSES causes")
            }
            if (count > MAX_CAUSE_LINKS) {
                throw ToolInputException("a cause chain takes at most $MAX_CAUSE_LINKS links")
            }
            causesOf[effect] = causes
            link.logic?.let { logicOf[effect] = it }
        }
        if (targetKey !in causesOf) throw ToolInputException("the target is not the effect of any entry in 'links'")
    }

    private fun addEnd(element: JsonElement) {
        val (cause, end) = parseEnd(element)
        val key = key(cause)
        if (key !in texts || key == targetKey || key in causesOf) {
            throw ToolInputException("field 'ends.cause' names no root cause: '${echoSafe(cause)}'")
        }
        if (ends.put(key, end) != null) {
            throw ToolInputException("field 'ends' names '${echoSafe(cause)}' twice")
        }
    }

    /** Kahn's algorithm, from the root causes to the target. */
    private fun topologicalOrder(): List<String> {
        val open = HashMap<String, Int>()
        val effects = HashMap<String, MutableList<String>>()
        texts.keys.forEach { effect ->
            val causes = causesOf[effect].orEmpty()
            open[effect] = causes.size
            causes.forEach { effects.getOrPut(it) { mutableListOf() }.add(effect) }
        }
        val ready = ArrayDeque(texts.keys.filter { open[it] == 0 })
        val order = mutableListOf<String>()
        while (ready.isNotEmpty()) {
            val next = ready.removeFirst()
            order.add(next)
            effects[next].orEmpty().forEach {
                val left = open.getValue(it) - 1
                open[it] = left
                if (left == 0) ready.addLast(it)
            }
        }
        if (order.size < texts.size) rejectCircle(order.toHashSet())
        return order
    }

    // Every unprocessed effect has an unprocessed cause, so walking down must repeat one.
    private fun rejectCircle(done: Set<String>): Nothing {
        var node = texts.keys.first { it !in done }
        val seen = HashSet<String>()
        while (seen.add(node)) node = causesOf.getValue(node).first { it !in done }
        throw ToolInputException(
            "'links' contain a circle through '${echoSafe(texts.getValue(node))}'; a cause chain cannot " +
                "express a vicious circle. End the chain at the repetition and note the circle yourself.",
        )
    }

    private fun requireConnected() {
        val reached = hashSetOf(targetKey)
        val queue = ArrayDeque(reached)
        while (queue.isNotEmpty()) {
            causesOf[queue.removeFirst()].orEmpty().forEach { if (reached.add(it)) queue.addLast(it) }
        }
        texts.entries.firstOrNull { it.key !in reached }?.let {
            throw ToolInputException("'${echoSafe(it.value)}' is not connected to the target")
        }
    }

    fun build(): CauseChain =
        causeChain(target) {
            val built = HashMap<String, Cause>()
            order.filter { it != targetKey }.forEach { key ->
                val text = texts.getValue(key)
                built[key] =
                    if (key in causesOf) {
                        cause(text, group(key, built))
                    } else {
                        rootCause(text, ends[key] ?: ChainEnd.OPEN)
                    }
            }
            group(targetKey, built)
        }

    private fun CauseChainBuilder.group(
        effect: String,
        built: Map<String, Cause>,
    ): CauseGroup {
        val causes = causesOf.getValue(effect).map { built.getValue(it) }
        if (causes.size == 1) return only(causes[0])
        val more = causes.drop(2).toTypedArray()
        return if (logicOf[effect] == CauseLogic.AND) {
            allOf(causes[0], causes[1], *more)
        } else {
            anyOf(causes[0], causes[1], *more)
        }
    }
}

private fun CauseChainAnalysis.toJson(): JsonObject =
    buildJsonObject {
        val ids = chain.causes.withIndex().associate { (index, cause) -> cause to "C${index + 1}" }

        fun JsonObjectBuilder.putGroup(group: CauseGroup?) {
            group?.let { put("logic", it.logic.name) }
            putJsonArray("causes") { group?.causes?.forEach { add(ids.getValue(it)) } }
        }

        putJsonObject("target") {
            put("text", chain.target)
            putGroup(chain.because)
        }
        putJsonArray("causes") {
            chain.causes.forEach { cause ->
                addJsonObject {
                    put("id", ids.getValue(cause))
                    put("text", cause.text)
                    if (cause is Cause.Root) put("end", cause.end.name)
                    putGroup((cause as? Cause.Intermediate)?.because)
                }
            }
        }
        putJsonArray("rootCauses") {
            rootCauses.forEach { root ->
                addJsonObject {
                    put("id", ids.getValue(root.cause))
                    putJsonArray("paths") {
                        root.paths.forEach { path -> addJsonArray { path.forEach { add(ids.getValue(it)) } } }
                    }
                    put("morePaths", root.morePaths)
                }
            }
        }
        putJsonArray("keyQuestions") {
            questions.forEach {
                addJsonObject {
                    put("id", ids.getValue(it.cause))
                    put("kind", it.kind.name)
                    put("breaksChainAlone", it.breaksChainAlone)
                    put("question", it.text)
                }
            }
        }
        put("note", NOTE)
    }

/** Pure handler -- directly unit-testable, no server/transport involved. */
internal fun analyzeCauseChainHandler(arguments: JsonObject?): CallToolResult =
    mcpToolCall(TOOL_NAME) {
        val analysis = ChainInput(arguments).build().causeAnalysis()
        val summaryText =
            "Cause chain: ${analysis.chain.causes.size} cause(s), ${analysis.rootCauses.size} root cause(s). " +
                "Questions to answer, not decisions."
        CallToolResult(
            content = listOf(TextContent(text = summaryText)),
            structuredContent = analysis.toJson(),
        )
    }

internal fun registerAnalyzeCauseChainTool(server: Server) {
    server.addTool(
        name = TOOL_NAME,
        description =
            "Examines a TRIZ cause-effect chain: from one target disadvantage down to its root causes. " +
                "Takes 'target', 'links' (one entry per effect with its causes and AND or OR) and optionally " +
                "'ends'. The chain has to be a directed acyclic graph of at most $MAX_CAUSES causes and " +
                "$MAX_CAUSE_LINKS links, all connected to the target; texts are compared ignoring case and " +
                "surrounding spaces. Returns the causes with ids, at most $MAX_PATHS_PER_ROOT_CAUSE paths " +
                "per root cause and one question per cause for finding a key disadvantage. It selects none.",
        inputSchema = CAUSE_CHAIN_INPUT_SCHEMA,
    ) { request ->
        analyzeCauseChainHandler(request.arguments)
    }
}
