@file:OptIn(ExperimentalJsExport::class)

package dev.ktriz.web

import dev.ktriz.analysis.emptyCellNotice
import dev.ktriz.analysis.emptyCellQuestions
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.contradiction
import dev.ktriz.core.label
import dev.ktriz.core.resolve
import dev.ktriz.core.text
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.json.ModelFormatException
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.floor

// The JavaScript facade of the playground, see docs/web-bundle.adoc. Every function takes plain
// values, returns a JSON text and never throws. The TypeScript types are not enforced at run time,
// so every argument is checked here.

private const val INVALID_INPUT = "invalid_input"
private const val MAX_MESSAGE_LENGTH = 1_000

/** The catalogues in `"en"` or `"de"`. */
@JsExport
public fun catalog(language: String): String = answer { withLanguage(language) { catalogJson(it) } }

/** The cell of the contradiction matrix for two parameter ids (1..39). */
@JsExport
public fun lookupMatrix(
    improving: Double,
    worsening: Double,
    language: String,
): String = answer { withLanguage(language) { lookup(improving, worsening, it) } }

/** Checks a `ktriz-model` JSON document. */
@JsExport
public fun validateModel(json: String): String = answer { validate(json) }

private inline fun answer(block: () -> JsonObject): String =
    try {
        block().toString()
    } catch (_: Throwable) {
        // A fixed text: no stack trace and nothing of the input leaves the library this way.
        error("internal", "The request could not be processed.").toString()
    }

private fun error(
    code: String,
    message: String,
    path: String? = null,
): JsonObject =
    buildJsonObject {
        put("ok", false)
        putJsonObject("error") {
            put("code", code)
            if (path != null) put("path", path)
            put("message", message.take(MAX_MESSAGE_LENGTH))
        }
    }

private fun success(body: JsonObjectBuilder.() -> Unit): JsonObject =
    buildJsonObject {
        put("ok", true)
        body()
    }

private fun isString(value: Any?): Boolean = jsTypeOf(value) == "string"

private fun isNumber(value: Any?): Boolean = jsTypeOf(value) == "number"

private inline fun withLanguage(
    code: String,
    block: (TextLanguage) -> JsonObject,
): JsonObject {
    if (!isString(code)) return error(INVALID_INPUT, "language must be a string.")
    val language =
        TextLanguage.entries.firstOrNull { it.code == code }
            ?: return error("invalid_language", "language must be \"en\" or \"de\".")
    return block(language)
}

private fun parameter(id: Double): EngineeringParameter? =
    if (id >= 1 && id <= EngineeringParameter.entries.size && floor(id) == id) {
        EngineeringParameter.ofId(id.toInt())
    } else {
        null
    }

private fun unknownParameter(name: String): JsonObject =
    error("unknown_parameter", "$name must be a whole number from 1 to ${EngineeringParameter.entries.size}.")

private fun lookup(
    improvingId: Double,
    worseningId: Double,
    language: TextLanguage,
): JsonObject {
    if (!isNumber(improvingId) || !isNumber(worseningId)) {
        return error(INVALID_INPUT, "improving and worsening must be numbers.")
    }
    val improving = parameter(improvingId) ?: return unknownParameter("improving")
    val worsening = parameter(worseningId) ?: return unknownParameter("worsening")
    val problem =
        try {
            contradiction(improving = improving, worsening = worsening)
        } catch (e: IllegalArgumentException) {
            return error("self_contradiction", e.message.orEmpty())
        }
    val principles = problem.resolve()
    return success {
        put("language", language.code)
        putJsonObject("improving") { parameterFields(improving, language) }
        putJsonObject("worsening") { parameterFields(worsening, language) }
        put("empty", principles.isEmpty())
        putJsonArray("principles") {
            principles.forEachIndexed { i, principle ->
                addJsonObject {
                    put("rank", i + 1)
                    put("id", principle.id)
                    put("symbol", principle.name)
                    put("name", principle.label(language))
                    put("summary", principle.text(language).summary)
                }
            }
        }
        if (principles.isEmpty()) {
            put("notice", emptyCellNotice(language))
            putJsonArray("followUpQuestions") { emptyCellQuestions(language).forEach { add(it) } }
        }
    }
}

private fun validate(json: String): JsonObject {
    if (!isString(json)) return error(INVALID_INPUT, "json must be a string.")
    val document =
        try {
            KtrizModelJson.decode(json)
        } catch (e: ModelFormatException) {
            return error("invalid_model", e.message.orEmpty(), e.path)
        }
    // Numbers and symbols only: no free text of the document is handed back.
    return success {
        when (document) {
            is ModelDocument.OfContradiction -> {
                put("kind", "contradiction")
                putJsonObject("summary") {
                    putParameter("improving", document.value.improving)
                    putParameter("worsening", document.value.worsening)
                }
            }
            is ModelDocument.OfPhysicalContradiction -> {
                put("kind", "physical_contradiction")
                putJsonObject("summary") {
                    put("separation", document.value.separation?.let { it.name })
                }
            }
            is ModelDocument.OfFunctionModel -> {
                put("kind", "function_model")
                putJsonObject("summary") {
                    put("components", document.value.components.size)
                    put("edges", document.value.edges.size)
                }
            }
            is ModelDocument.OfSuField -> {
                put("kind", "su_field")
                putJsonObject("summary") {
                    put("quality", document.value.quality.name)
                    val field = document.value.field
                    if (field == null) put("fieldType", JsonNull) else put("fieldType", field.name)
                    put("hasS2", document.value.s2 != null)
                }
            }
        }
    }
}

private fun JsonObjectBuilder.putParameter(
    key: String,
    parameter: EngineeringParameter,
) {
    putJsonObject(key) {
        put("id", parameter.id)
        put("symbol", parameter.name)
    }
}
