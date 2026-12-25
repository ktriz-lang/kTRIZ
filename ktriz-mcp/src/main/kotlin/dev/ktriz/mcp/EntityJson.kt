package dev.ktriz.mcp

import dev.ktriz.KtrizInternalApi
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.text
import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.StandardSolutionClass
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Compact `{id, symbol, labelEn, labelDe}` representation shared by every MCP tool response that
 * surfaces an [EngineeringParameter]. `symbol` is always the raw Kotlin enum member name -- the
 * exact identifier a caller must use verbatim as `EngineeringParameter.<symbol>` for generated
 * Kotlin code to compile. This is the Typed Domain Grounding few-shot catalogue described in the
 * vault note "kTRIZ - DSL-Surface (Hello World)", section 5: `list_engineering_parameters`
 * exposes it so a caller never has to guess a symbol from its own knowledge of TRIZ literature.
 */
@KtrizInternalApi
public fun EngineeringParameter.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("labelDe", labelDe)
    }

/** Same shape as [EngineeringParameter.toJson], for [InventivePrinciple]. */
@KtrizInternalApi
public fun InventivePrinciple.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("labelDe", labelDe)
    }

/**
 * [InventivePrinciple.toJson] plus `summary` in [language]; with [full], also `actions` and
 * `examples`.
 */
@KtrizInternalApi
public fun InventivePrinciple.toDescribedJson(
    language: TextLanguage,
    full: Boolean,
): JsonObject {
    val description = text(language)
    val base = toJson()
    return buildJsonObject {
        base.forEach { (key, value) -> put(key, value) }
        put("summary", description.summary)
        if (full) {
            put("actions", buildJsonArray { description.actions.forEach { add(JsonPrimitive(it)) } })
            put("examples", buildJsonArray { description.examples.forEach { add(JsonPrimitive(it)) } })
        }
    }
}

/** Same shape as [EngineeringParameter.toJson], plus `abbreviation`, for [FieldType]. */
@KtrizInternalApi
public fun FieldType.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("labelDe", labelDe)
        put("abbreviation", abbreviation)
    }

/** Same shape as [EngineeringParameter.toJson], plus `description` and `solutionCount`, for
 *  [StandardSolutionClass]. */
@KtrizInternalApi
public fun StandardSolutionClass.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("labelDe", labelDe)
        put("description", description)
        put("solutionCount", solutionCount)
    }

/** `{code, symbol, standardClass:{...}, labelEn}` for one of the 76 [StandardSolution]s. */
@KtrizInternalApi
public fun StandardSolution.toJson(): JsonObject =
    buildJsonObject {
        put("code", code)
        put("symbol", name)
        put("standardClass", standardClass.toJson())
        put("labelEn", labelEn)
    }

/** Same shape as [EngineeringParameter.toJson], for [SeparationPrinciple]. */
@KtrizInternalApi
public fun SeparationPrinciple.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("labelDe", labelDe)
    }

/** `{id, symbol, labelEn, group, description}` for one of the eight classical [EvolutionLaw]s. */
@KtrizInternalApi
public fun EvolutionLaw.toJson(): JsonObject =
    buildJsonObject {
        put("id", id)
        put("symbol", name)
        put("labelEn", labelEn)
        put("group", group.name)
        put("description", description)
    }
