package dev.ktriz.json

import dev.ktriz.core.Contradiction
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.contradiction
import dev.ktriz.function.Component
import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.FunctionQuality
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val KIND_CONTRADICTION = "contradiction"
private const val KIND_PHYSICAL = "physical_contradiction"
private const val KIND_FUNCTION_MODEL = "function_model"
private const val KIND_SU_FIELD = "su_field"

private val HEADER = setOf("format", "version", "kind")
private val EDGE_FIELDS = setOf("from", "to", "quality", "verb")

/**
 * The versioned `ktriz-model` JSON format, version 1 (see `docs/model-json.adoc`). Import is
 * strict: unknown fields, duplicate keys, `null` and mistyped values are errors. Whatever [encode]
 * writes, [decode] reads back.
 */
public object KtrizModelJson {
    public const val FORMAT: String = "ktriz-model"
    public const val VERSION: Int = 1
    public const val MAX_DOCUMENT_BYTES: Int = 4 * 1024 * 1024
    public const val MAX_COMPONENTS: Int = 1_200
    public const val MAX_EDGES: Int = 500

    /**
     * @throws ModelFormatException if the model cannot be written in this format: too many
     * components or edges, duplicate component names, an edge endpoint that is not a declared
     * component, or an unpaired surrogate.
     */
    public fun encode(document: ModelDocument): JsonObject =
        when (document) {
            is ModelDocument.OfContradiction -> encodeContradiction(document.value)
            is ModelDocument.OfPhysicalContradiction -> encodePhysical(document.value)
            is ModelDocument.OfFunctionModel -> encodeFunctionModel(document.value)
            is ModelDocument.OfSuField -> encodeSuField(document.value)
        }

    /** @throws ModelFormatException for anything that is not a valid version 1 document. */
    public fun decode(bytes: ByteArray): ModelDocument {
        requireSize(bytes.size)
        val text =
            try {
                bytes.decodeToString(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                throw ModelFormatException("$", "the document is not valid UTF-8")
            }
        return parse(text)
    }

    /** @throws ModelFormatException for anything that is not a valid version 1 document. */
    public fun decode(text: String): ModelDocument {
        // The length bound first: it keeps the byte count itself cheap.
        requireSize(text.length)
        requireSize(utf8Size(text))
        return parse(text)
    }

    private fun requireSize(size: Int) {
        if (size > MAX_DOCUMENT_BYTES) {
            throw ModelFormatException("$", "the document is larger than $MAX_DOCUMENT_BYTES bytes")
        }
    }

    private fun parse(text: String): ModelDocument {
        if (text.startsWith('\uFEFF')) throw ModelFormatException("$", "a byte order mark is not allowed")
        JsonPreflight.check(text)
        // The parser's message is not forwarded: it quotes the input.
        val root =
            try {
                Json.parseToJsonElement(text)
            } catch (_: IllegalArgumentException) {
                throw ModelFormatException("$", "the document is not valid JSON")
            } as? JsonObject ?: throw ModelFormatException("$", "the document must be a JSON object")

        val format = root["format"] as? JsonPrimitive
        if (format == null || !format.isString || format.content != FORMAT) {
            throw ModelFormatException("format", "format: expected \"$FORMAT\"")
        }
        val version = root["version"] as? JsonPrimitive
        if (version == null || version.isString || version.content != VERSION.toString()) {
            throw ModelFormatException("version", "version: unsupported version, this kTRIZ reads version $VERSION")
        }
        val kind = Fields(root, "").string("kind")
        return when (kind) {
            KIND_CONTRADICTION -> decodeContradiction(root)
            KIND_PHYSICAL -> decodePhysical(root)
            KIND_FUNCTION_MODEL -> decodeFunctionModel(root)
            KIND_SU_FIELD -> decodeSuField(root)
            else -> throw ModelFormatException("kind", "kind: unknown kind '${echo(kind)}'")
        }
    }

    private fun decodeContradiction(root: JsonObject): ModelDocument {
        val fields = Fields(root, "", HEADER + setOf("improving", "worsening"))
        val improving = fields.enum("improving", EngineeringParameter.entries)
        val worsening = fields.enum("worsening", EngineeringParameter.entries)
        return ModelDocument.OfContradiction(
            building("worsening") {
                contradiction(improving = improving, worsening = worsening)
            },
        )
    }

    private fun decodePhysical(root: JsonObject): ModelDocument {
        val fields =
            Fields(
                root,
                "",
                HEADER +
                    setOf(
                        "element",
                        "property",
                        "state",
                        "oppositeState",
                        "stateBecause",
                        "oppositeStateBecause",
                        "separation",
                    ),
            )
        val elementName = fields.string("element")
        val element = building("element") { Component(elementName) }
        val property = fields.string("property")
        val state = fields.string("state")
        val opposite = fields.string("oppositeState")
        val stateBecause = fields.optionalString("stateBecause")
        val oppositeBecause = fields.optionalString("oppositeStateBecause")
        val separation = fields.optionalEnum("separation", SeparationPrinciple.entries)
        val model =
            try {
                PhysicalContradiction(
                    element = element,
                    property = property,
                    state = state,
                    oppositeState = opposite,
                    stateBecause = stateBecause,
                    oppositeStateBecause = oppositeBecause,
                    separation = separation,
                )
            } catch (e: IllegalArgumentException) {
                // The core names the field as "PhysicalContradiction.<field> ..."; the only other
                // rule is that the two states differ.
                val message = e.message.orEmpty()
                val path =
                    if (message.startsWith("PhysicalContradiction.")) {
                        message.removePrefix("PhysicalContradiction.").substringBefore(' ')
                    } else {
                        "oppositeState"
                    }
                throw ModelFormatException(path, "$path: $message")
            }
        return ModelDocument.OfPhysicalContradiction(model)
    }

    private fun decodeFunctionModel(root: JsonObject): ModelDocument {
        val fields = Fields(root, "", HEADER + setOf("components", "edges"))
        val rawComponents = fields.array("components", MAX_COMPONENTS)
        val rawEdges = fields.array("edges", MAX_EDGES)
        val components = LinkedHashMap<String, Component>()
        rawComponents.forEachIndexed { i, element ->
            val path = "components[$i]"
            val name = stringValue(element, path)
            val component = building(path) { Component(name) }
            if (components.put(name, component) != null) {
                throw ModelFormatException(path, "$path: duplicate component '${echo(name)}'")
            }
        }
        val edges =
            rawEdges.mapIndexed { i, element ->
                val path = "edges[$i]"
                val edge = element as? JsonObject ?: throw ModelFormatException(path, "$path: must be an object")
                val edgeFields = Fields(edge, "$path.", EDGE_FIELDS)

                fun endpoint(key: String): Component {
                    val name = edgeFields.string(key)
                    return components[name]
                        ?: throw ModelFormatException(
                            "$path.$key",
                            "$path.$key: '${echo(name)}' is not a declared component",
                        )
                }
                val from = endpoint("from")
                val to = endpoint("to")
                val quality = edgeFields.enum("quality", FunctionQuality.entries)
                val verb = edgeFields.string("verb")
                building("$path.verb") { FunctionEdge(from, to, quality, verb) }
            }
        return ModelDocument.OfFunctionModel(FunctionModel(components.values.toList(), edges))
    }

    private fun decodeSuField(root: JsonObject): ModelDocument {
        val fields = Fields(root, "", HEADER + setOf("s1", "s2", "fieldType", "quality"))
        val s1Name = fields.string("s1")
        val s1 = building("s1") { Component(s1Name) }
        val s2 = fields.optionalString("s2")?.let { name -> building("s2") { Component(name) } }
        val fieldType = fields.optionalEnum("fieldType", FieldType.entries)
        val quality = fields.enum("quality", SuFieldQuality.entries)
        val model =
            try {
                SuField.of(s1, s2, fieldType, quality)
            } catch (e: IllegalArgumentException) {
                // The core's message quotes s2 in full.
                var message = e.message.orEmpty()
                s2?.let { message = message.replace(it.name, echo(it.name)) }
                throw ModelFormatException("quality", "quality: $message")
            }
        return ModelDocument.OfSuField(model)
    }

    private fun header(
        kind: String,
        body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): JsonObject =
        buildJsonObject {
            put("format", FORMAT)
            put("version", VERSION)
            put("kind", kind)
            body()
        }

    private fun text(
        path: String,
        value: String,
    ): String = value.also { requirePairedSurrogates(path, it) }

    private fun encodeContradiction(model: Contradiction): JsonObject =
        header(KIND_CONTRADICTION) {
            put("improving", model.improving.name)
            put("worsening", model.worsening.name)
        }

    private fun encodePhysical(model: PhysicalContradiction): JsonObject =
        header(KIND_PHYSICAL) {
            put("element", text("element", model.element.name))
            put("property", text("property", model.property))
            put("state", text("state", model.state))
            put("oppositeState", text("oppositeState", model.oppositeState))
            model.stateBecause?.let { put("stateBecause", text("stateBecause", it)) }
            model.oppositeStateBecause?.let { put("oppositeStateBecause", text("oppositeStateBecause", it)) }
            model.separation?.let { put("separation", it.name) }
        }

    // The lists of a FunctionModel may be any implementation (a script can supply its own), so
    // their iterators are read at most limit + 1 times and only the copy is used afterwards.
    private fun <T> boundedCopy(
        path: String,
        list: List<T>,
        limit: Int,
    ): List<T> {
        val copy = ArrayList<T>()
        val iterator = list.iterator()
        while (copy.size <= limit && iterator.hasNext()) copy.add(iterator.next())
        if (copy.size > limit) throw ModelFormatException(path, "$path: more than $limit entries")
        return copy
    }

    private fun encodeFunctionModel(model: FunctionModel): JsonObject {
        val components = boundedCopy("components", model.components, MAX_COMPONENTS)
        val edges = boundedCopy("edges", model.edges, MAX_EDGES)
        val names = HashSet<String>()
        components.forEachIndexed { i, component ->
            val path = "components[$i]"
            if (!names.add(text(path, component.name))) {
                throw ModelFormatException(path, "$path: duplicate component '${echo(component.name)}'")
            }
        }
        edges.forEachIndexed { i, edge ->
            listOf("from" to edge.from, "to" to edge.to).forEach { (key, component) ->
                if (component.name !in names) {
                    throw ModelFormatException(
                        "edges[$i].$key",
                        "edges[$i].$key: '${echo(component.name)}' is not a declared component",
                    )
                }
            }
            text("edges[$i].verb", edge.verb)
        }
        return header(KIND_FUNCTION_MODEL) {
            putJsonArray("components") { components.forEach { add(it.name) } }
            putJsonArray("edges") {
                edges.forEach { edge ->
                    add(
                        buildJsonObject {
                            put("from", edge.from.name)
                            put("to", edge.to.name)
                            put("quality", edge.quality.name)
                            put("verb", edge.verb)
                        },
                    )
                }
            }
        }
    }

    private fun encodeSuField(model: SuField): JsonObject =
        header(KIND_SU_FIELD) {
            put("s1", text("s1", model.s1.name))
            model.s2?.let { put("s2", text("s2", it.name)) }
            model.field?.let { put("fieldType", it.name) }
            put("quality", model.quality.name)
        }
}

/**
 * The number of bytes of [text] in UTF-8, counted like the JVM encoder does on every platform: an
 * unpaired surrogate is one byte (its replacement `?`), not the three bytes of U+FFFD.
 */
internal fun utf8Size(text: String): Int {
    var size = 0
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c.code < 0x80 -> size += 1
            c.code < 0x800 -> size += 2
            !c.isSurrogate() -> size += 3
            c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> {
                size += 4
                i++
            }
            else -> size += 1
        }
        i++
    }
    return size
}

/** Runs a `ktriz-core` constructor and names [path] if it rejects its input. */
private fun <T> building(
    path: String,
    build: () -> T,
): T =
    try {
        build()
    } catch (e: IllegalArgumentException) {
        throw ModelFormatException(path, "$path: ${e.message}")
    }

private fun stringValue(
    element: JsonElement,
    path: String,
): String {
    if (element is JsonNull) throw ModelFormatException(path, "$path: null is not allowed, omit the field")
    val primitive = element as? JsonPrimitive
    if (primitive == null || !primitive.isString) throw ModelFormatException(path, "$path: must be a string")
    requirePairedSurrogates(path, primitive.content)
    return primitive.content
}

/** Strict access to one JSON object; [prefix] is the path of the object including its dot. */
private class Fields(
    private val json: JsonObject,
    private val prefix: String,
    allowed: Set<String>? = null,
) {
    init {
        if (allowed != null) {
            json.keys.firstOrNull { it !in allowed }?.let {
                val path = prefix + echo(it)
                throw ModelFormatException(path, "$path: unknown field")
            }
            json.entries.firstOrNull { it.value is JsonNull }?.let {
                val path = prefix + it.key
                throw ModelFormatException(path, "$path: null is not allowed, omit the field")
            }
        }
    }

    private fun required(key: String): JsonElement =
        json[key] ?: throw ModelFormatException(prefix + key, "$prefix$key: required field is missing")

    fun string(key: String): String = stringValue(required(key), prefix + key)

    fun optionalString(key: String): String? = json[key]?.let { stringValue(it, prefix + key) }

    fun <E : Enum<E>> enum(
        key: String,
        values: List<E>,
    ): E = symbol(prefix + key, string(key), values)

    fun <E : Enum<E>> optionalEnum(
        key: String,
        values: List<E>,
    ): E? = optionalString(key)?.let { symbol(prefix + key, it, values) }

    private fun <E : Enum<E>> symbol(
        path: String,
        value: String,
        values: List<E>,
    ): E =
        values.firstOrNull { it.name == value }
            ?: throw ModelFormatException(path, "$path: unknown value '${echo(value)}'")

    fun array(
        key: String,
        limit: Int,
    ): JsonArray {
        val array =
            required(key) as? JsonArray
                ?: throw ModelFormatException(prefix + key, "$prefix$key: must be an array")
        if (array.size > limit) throw ModelFormatException(prefix + key, "$prefix$key: more than $limit entries")
        return array
    }
}
