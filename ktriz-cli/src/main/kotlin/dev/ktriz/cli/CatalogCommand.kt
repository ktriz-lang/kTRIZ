package dev.ktriz.cli

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.text
import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.StandardSolutionClass
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private const val NO_GERMAN_LABELS = "No German labels are available for this list; showing English."

private class Entry(
    val id: Int?,
    val code: String?,
    val symbol: String,
    val labelEn: String,
    val labelDe: String?,
    val extra: Map<String, JsonElement> = emptyMap(),
    val standardClass: StandardSolutionClass? = null,
) {
    fun label(lang: Lang): String = if (lang == Lang.DE) labelDe ?: labelEn else labelEn
}

private fun entries(
    kind: CatalogKind,
    lang: Lang,
): List<Entry> =
    when (kind) {
        CatalogKind.PARAMETERS ->
            EngineeringParameter.entries.map { Entry(it.id, null, it.name, it.labelEn, it.labelDe) }
        CatalogKind.PRINCIPLES ->
            InventivePrinciple.entries.map {
                val summary = it.text(lang.toTextLanguage()).summary
                Entry(it.id, null, it.name, it.labelEn, it.labelDe, mapOf("summary" to JsonPrimitive(summary)))
            }
        CatalogKind.FIELDS ->
            FieldType.entries.map {
                Entry(
                    it.id,
                    null,
                    it.name,
                    it.labelEn,
                    it.labelDe,
                    mapOf(
                        "abbreviation" to JsonPrimitive(it.abbreviation),
                    ),
                )
            }
        CatalogKind.SEPARATIONS ->
            SeparationPrinciple.entries.map { Entry(it.id, null, it.name, it.labelEn, it.labelDe) }
        CatalogKind.LAWS ->
            EvolutionLaw.entries.map {
                val extra =
                    mapOf("group" to JsonPrimitive(it.group.name), "description" to JsonPrimitive(it.description))
                Entry(it.id, null, it.name, it.labelEn, null, extra)
            }
        CatalogKind.SOLUTIONS ->
            StandardSolution.entries.map {
                val extra =
                    mapOf<String, JsonElement>(
                        "standardClass" to
                            buildJsonObject {
                                put("id", it.standardClass.id)
                                put("symbol", it.standardClass.name)
                                put("labelEn", it.standardClass.labelEn)
                                put("labelDe", it.standardClass.labelDe)
                            },
                    )
                Entry(null, it.code, it.name, it.labelEn, null, extra, it.standardClass)
            }
    }

/** One line per entry: `id/code  SYMBOL  Label`; standard solutions are grouped by class. */
fun renderCatalogText(
    kind: CatalogKind,
    lang: Lang,
): String {
    val all = entries(kind, lang)
    val lines = mutableListOf<String>()
    if (lang == Lang.DE && all.any { it.labelDe == null }) lines += NO_GERMAN_LABELS
    var currentClass: StandardSolutionClass? = null
    all.forEach { entry ->
        val standardClass = entry.standardClass
        if (standardClass != null && standardClass != currentClass) {
            currentClass = standardClass
            val heading = if (lang == Lang.DE) "Klasse" else "Class"
            val title = if (lang == Lang.DE) standardClass.labelDe else standardClass.labelEn
            lines += "$heading ${standardClass.id}: $title"
        }
        lines += "${entry.code ?: entry.id}  ${entry.symbol}  ${entry.label(lang)}"
    }
    return lines.joinToString("\n")
}

/** The same catalogue as [renderCatalogText], as one JSON document. */
fun catalogJson(
    kind: CatalogKind,
    lang: Lang,
): JsonObject =
    buildJsonObject {
        put("status", "success")
        put("kind", kind.cliName)
        put("lang", lang.code)
        put(
            "items",
            buildJsonArray {
                entries(kind, lang).forEach { entry ->
                    add(
                        buildJsonObject {
                            entry.id?.let { put("id", it) }
                            entry.code?.let { put("code", it) }
                            put("symbol", entry.symbol)
                            put("label", entry.label(lang))
                            put("labelLang", if (lang == Lang.DE && entry.labelDe != null) "de" else "en")
                            put("labelEn", entry.labelEn)
                            put("labelDe", entry.labelDe)
                            entry.extra.forEach { (key, value) -> put(key, value) }
                        },
                    )
                }
            },
        )
    }

internal fun runList(command: CliCommand.ListCatalog): Int {
    if (command.jsonOutput) {
        writeJson(catalogJson(command.kind, command.lang))
    } else {
        println(renderCatalogText(command.kind, command.lang))
    }
    return 0
}
