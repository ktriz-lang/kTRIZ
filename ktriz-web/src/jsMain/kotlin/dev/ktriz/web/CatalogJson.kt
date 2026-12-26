package dev.ktriz.web

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.label
import dev.ktriz.core.text
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.StandardSolutionClass
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal fun JsonObjectBuilder.parameterFields(
    parameter: EngineeringParameter,
    language: TextLanguage,
) {
    put("id", parameter.id)
    put("symbol", parameter.name)
    put(
        "name",
        when (language) {
            TextLanguage.EN -> parameter.labelEn
            TextLanguage.DE -> parameter.labelDe
        },
    )
}

/**
 * The four catalogues. Deliberately no field that maps separation principles to inventive
 * principles, or a Su-Field quality to standard solutions: kTRIZ bundles no such mapping.
 */
internal fun catalogJson(language: TextLanguage): JsonObject =
    buildJsonObject {
        put("ok", true)
        put("language", language.code)
        putJsonArray("parameters") {
            EngineeringParameter.entries.forEach { addJsonObject { parameterFields(it, language) } }
        }
        putJsonArray("principles") {
            InventivePrinciple.entries.forEach { principle ->
                val text = principle.text(language)
                addJsonObject {
                    put("id", principle.id)
                    put("symbol", principle.name)
                    put("name", principle.label(language))
                    put("summary", text.summary)
                    putJsonArray("actions") { text.actions.forEach { add(it) } }
                    putJsonArray("examples") { text.examples.forEach { add(it) } }
                }
            }
        }
        putJsonArray("separationPrinciples") {
            SeparationPrinciple.entries.forEach { principle ->
                addJsonObject {
                    put("id", principle.id)
                    put("symbol", principle.name)
                    put(
                        "name",
                        when (language) {
                            TextLanguage.EN -> principle.labelEn
                            TextLanguage.DE -> principle.labelDe
                        },
                    )
                }
            }
        }
        putJsonArray("standardSolutionClasses") {
            StandardSolutionClass.entries.forEach { solutionClass ->
                addJsonObject {
                    put("id", solutionClass.id)
                    put("symbol", solutionClass.name)
                    put(
                        "name",
                        when (language) {
                            TextLanguage.EN -> solutionClass.labelEn
                            TextLanguage.DE -> solutionClass.labelDe
                        },
                    )
                    // The descriptions exist in English only.
                    put("description", solutionClass.description.takeIf { language == TextLanguage.EN })
                    put("solutionCount", solutionClass.solutionCount)
                }
            }
        }
    }
