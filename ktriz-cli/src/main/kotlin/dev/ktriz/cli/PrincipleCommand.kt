package dev.ktriz.cli

import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.label
import dev.ktriz.core.text
import dev.ktriz.mcp.PrincipleResolution
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.resolvePrinciple
import dev.ktriz.mcp.toDescribedJson
import dev.ktriz.mcp.toJson
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** `ktriz principle`: what one inventive principle, given as id, symbol or name, means. */
fun runPrinciple(command: CliCommand.Principle): Int =
    when (val resolution = resolvePrinciple(command.value)) {
        is PrincipleResolution.Resolved -> {
            show(resolution.principle, command)
            0
        }
        is PrincipleResolution.Malformed ->
            failPrinciple("malformed_input", null, resolution.reason, emptyList(), command.jsonOutput)
        is PrincipleResolution.Unknown -> {
            val shown = echoSafe(resolution.rawValue)
            val trimmed = resolution.rawValue.trim()
            val message =
                if (trimmed.toIntOrNull() != null) {
                    "id ${echoSafe(trimmed)} is out of range; valid ids are 1..${InventivePrinciple.entries.size}"
                } else {
                    "unknown principle '$shown'"
                }
            failPrinciple("unknown_principle", shown, message, resolution.suggestions, command.jsonOutput)
        }
    }

private fun show(
    principle: InventivePrinciple,
    command: CliCommand.Principle,
) {
    val language = command.lang.toTextLanguage()
    if (command.jsonOutput) {
        writeJson(
            buildJsonObject {
                put("status", "success")
                put("lang", language.code)
                put(
                    "principle",
                    buildJsonObject {
                        principle.toDescribedJson(language, full = true).forEach { (key, value) -> put(key, value) }
                        put("label", principle.label(language))
                    },
                )
            },
        )
        return
    }
    val description = principle.text(language)
    val german = command.lang == Lang.DE
    val lines = mutableListOf<String>()
    lines += "#${principle.id}  ${principle.label(language)}  (${principle.name})"
    lines += description.summary
    lines += if (german) "Vorgehen:" else "What to do:"
    description.actions.forEach { lines += "  - $it" }
    lines += if (german) "Beispiele:" else "Examples:"
    description.examples.forEach { lines += "  - $it" }
    println(lines.joinToString("\n"))
}

private fun failPrinciple(
    errorKind: String,
    value: String?,
    message: String,
    suggestions: List<InventivePrinciple>,
    jsonOutput: Boolean,
): Int {
    if (jsonOutput) {
        writeJson(
            buildJsonObject {
                put("status", "error")
                put("errorKind", errorKind)
                put(
                    "errors",
                    buildJsonArray {
                        add(
                            buildJsonObject {
                                put("errorKind", errorKind)
                                put("field", "principle")
                                value?.let { put("value", it) }
                                put("message", message)
                                if (errorKind == "unknown_principle") {
                                    put("suggestions", buildJsonArray { suggestions.forEach { add(it.toJson()) } })
                                }
                            },
                        )
                    },
                )
            },
        )
    } else {
        System.err.println("error: $message")
        if (suggestions.isNotEmpty()) {
            System.err.println("Did you mean:")
            suggestions.forEach { System.err.println("  ${it.name} (id ${it.id}, ${it.labelEn} / ${it.labelDe})") }
        }
        System.err.println("Run 'ktriz list principles' to see all principles.")
    }
    return 1
}
