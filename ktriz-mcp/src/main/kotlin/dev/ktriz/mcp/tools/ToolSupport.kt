package dev.ktriz.mcp.tools

import dev.ktriz.core.TextLanguage
import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.json.ModelFormatException
import dev.ktriz.mcp.ToolInputException
import dev.ktriz.mcp.echoSafe
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** The core's [MAX_MODEL_TEXT_LENGTH] under this package's name; well under
 *  [dev.ktriz.mcp.MAX_STRING_FIELD_LENGTH]. The tools check it themselves before building a model,
 *  so that a caller gets a `malformed_input` naming the field. */
internal const val MAX_NAME_LENGTH = MAX_MODEL_TEXT_LENGTH

/** @throws ToolInputException if [value] exceeds [MAX_NAME_LENGTH]. */
internal fun requireBoundedName(
    field: String,
    value: String,
) {
    if (value.length > MAX_NAME_LENGTH) {
        throw ToolInputException("field '$field' exceeds the maximum allowed length of $MAX_NAME_LENGTH characters")
    }
}

/** @throws ToolInputException if [value] is blank -- shared by every tool's string-field input
 *  path so a name/verb rejected as meaningless via one field can't slip through another (OF-6
 *  initially only fixed this for `build_function_model`'s `edges`, leaving `components`
 *  accepting `[""]`/`["   "]` while the exact same string was rejected coming through
 *  `edges[].from`). */
internal fun requireNonBlank(
    field: String,
    value: String,
) {
    if (value.isBlank()) {
        throw ToolInputException("field '$field' must not be blank")
    }
}

/**
 * `model`: the built model in the versioned `ktriz-model` JSON format. The one input the format
 * cannot carry (an unpaired surrogate in a text) gives `modelOmitted` instead; the rest of the
 * result is unaffected.
 */
internal fun JsonObjectBuilder.putModel(document: ModelDocument) {
    try {
        put("model", KtrizModelJson.encode(document))
    } catch (e: ModelFormatException) {
        put("modelOmitted", e.message)
    }
}

/** Schema of an optional string argument with a fixed set of values. */
internal fun enumPropertySchema(
    description: String,
    values: List<String>,
): JsonObject =
    buildJsonObject {
        put("type", "string")
        put("description", description)
        putJsonArray("enum") { values.forEach { add(it) } }
    }

/** Schema of the argument [parseLanguage] reads. */
internal fun languagePropertySchema(): JsonObject =
    enumPropertySchema(
        "Language of the principle texts; default \"en\".",
        TextLanguage.entries.map { it.code },
    )

/**
 * The optional `language` argument: `"en"` (also when missing or null) or `"de"`.
 *
 * @throws ToolInputException for every other value.
 */
internal fun parseLanguage(arguments: JsonObject?): TextLanguage {
    val value = arguments?.get("language")
    if (value == null || value is JsonNull) return TextLanguage.EN
    val content = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
    return TextLanguage.entries.firstOrNull { it.code == content }
        ?: throw ToolInputException(
            "field 'language' must be \"en\" or \"de\", got '${echoSafe(content ?: value.toString())}'",
        )
}

/** Escapes [this] into a Kotlin string-template literal: backslash and quote first (so later
 *  escaping never doubles up the ones just inserted), then `$` (template-interpolation trigger --
 *  the SDK's own commit message promises a "directly compilable" snippet, which a component named
 *  e.g. `"Cost $total"` would otherwise silently break, either as a compile error or as a
 *  wrongly-interpolated string), then the control characters that would otherwise land as literal
 *  bytes inside the source and either break compilation (a raw newline mid-literal) or round-trip
 *  wrong (raw tab/CR). */
internal fun String.kotlinStringLiteral(): String =
    buildString {
        append('"')
        for (c in this@kotlinStringLiteral) {
            when (c) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '$' -> append("\\$")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(c)
            }
        }
        append('"')
    }
