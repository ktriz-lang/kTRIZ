package dev.ktriz.cli

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.contradiction
import dev.ktriz.core.resolve
import dev.ktriz.core.text
import dev.ktriz.mcp.ParameterResolution
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.matrixLoadFailure
import dev.ktriz.mcp.resolveParameter
import dev.ktriz.mcp.toJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private val INTEGER = Regex("-?\\d+")

// The same questions as in the analysis report of ktriz-core, where they are not public API; a
// test keeps both in step.
private val EMPTY_CELL_QUESTIONS_EN =
    listOf(
        "Can the conflict be stated as a physical contradiction (one property, two opposite states)?",
        "Do neighbouring engineering parameters describe the conflict differently ('ktriz list parameters')?",
        "What if the other side were the one to improve? That is a different question and a different cell.",
    )

private val EMPTY_CELL_QUESTIONS_DE =
    listOf(
        "Lässt sich der Konflikt als physikalischer Widerspruch fassen " +
            "(eine Eigenschaft, zwei entgegengesetzte Zustände)?",
        "Beschreiben benachbarte Parameter den Konflikt anders ('ktriz list parameters --lang de')?",
        "Was wäre, wenn die andere Seite verbessert werden sollte? " +
            "Das ist eine andere Frage und eine andere Zelle.",
    )

private class Problem(
    val errorKind: String,
    val field: String?,
    val value: String?,
    val message: String,
    val suggestions: List<EngineeringParameter> = emptyList(),
)

private fun problemOf(resolution: ParameterResolution): Problem? =
    when (resolution) {
        is ParameterResolution.Resolved -> null
        is ParameterResolution.Missing ->
            Problem("malformed_input", resolution.field, null, "--${resolution.field} is required")
        is ParameterResolution.Malformed ->
            Problem("malformed_input", resolution.field, null, "--${resolution.field}: ${resolution.reason}")
        is ParameterResolution.Unknown -> {
            val shown = echoSafe(resolution.rawValue)
            val trimmed = resolution.rawValue.trim()
            val message =
                if (INTEGER.matches(trimmed)) {
                    "id ${echoSafe(trimmed)} is out of range; valid ids are 1..${EngineeringParameter.entries.size}" +
                        " (--${resolution.field})"
                } else {
                    "unknown parameter '$shown' for --${resolution.field}"
                }
            Problem("unknown_parameter", resolution.field, shown, message, resolution.suggestions)
        }
    }

private fun fail(
    problems: List<Problem>,
    jsonOutput: Boolean,
): Int {
    if (jsonOutput) {
        writeJson(errorDocument(problems))
    } else {
        problems.forEach { problem ->
            System.err.println("error: ${problem.message}")
            if (problem.suggestions.isNotEmpty()) {
                System.err.println("Did you mean:")
                problem.suggestions.forEach {
                    System.err.println("  ${it.name} (id ${it.id}, ${it.labelEn} / ${it.labelDe})")
                }
            }
        }
        if (problems.any { it.errorKind == "unknown_parameter" }) {
            System.err.println("Run 'ktriz list parameters' to see all parameters.")
        }
    }
    return 1
}

private fun errorDocument(problems: List<Problem>): JsonObject =
    buildJsonObject {
        put("status", "error")
        put("errorKind", problems.first().errorKind)
        put(
            "errors",
            buildJsonArray {
                problems.forEach { problem ->
                    add(
                        buildJsonObject {
                            put("errorKind", problem.errorKind)
                            problem.field?.let { put("field", it) }
                            problem.value?.let { put("value", it) }
                            put("message", problem.message)
                            if (problem.errorKind == "unknown_parameter") {
                                put("suggestions", buildJsonArray { problem.suggestions.forEach { add(it.toJson()) } })
                            }
                        },
                    )
                }
            },
        )
    }

/** `ktriz resolve`: the matrix lookup for two parameters given as symbol, id or name. */
fun runResolve(command: CliCommand.Resolve): Int {
    val improving = resolveParameter("improving", JsonPrimitive(command.improving))
    val worsening = resolveParameter("worsening", JsonPrimitive(command.worsening))
    val problems = listOfNotNull(problemOf(improving), problemOf(worsening))
    if (problems.isNotEmpty()) return fail(problems, command.jsonOutput)
    val improvingParameter = (improving as ParameterResolution.Resolved).parameter
    val worseningParameter = (worsening as ParameterResolution.Resolved).parameter

    val problem =
        try {
            contradiction(improving = improvingParameter, worsening = worseningParameter)
        } catch (e: IllegalArgumentException) {
            val message = e.message ?: "A parameter cannot contradict itself."
            return fail(listOf(Problem("self_contradiction", null, null, message)), command.jsonOutput)
        }
    // A broken ktriz.matrix.file surfaces here; its message is kTRIZ's own text, never a trace.
    val principles =
        try {
            problem.resolve()
        } catch (e: Exception) {
            val problemList = listOf(Problem("matrix_unavailable", null, null, matrixLoadFailure(e)))
            return fail(problemList, command.jsonOutput)
        }
    val kotlin =
        "contradiction(improving = EngineeringParameter.${improvingParameter.name}, " +
            "worsening = EngineeringParameter.${worseningParameter.name}).resolve()"
    if (command.jsonOutput) {
        writeJson(successDocument(improvingParameter, worseningParameter, principles, kotlin, command.lang))
    } else {
        println(successText(improvingParameter, worseningParameter, principles, kotlin, command.lang))
    }
    return 0
}

private fun successDocument(
    improving: EngineeringParameter,
    worsening: EngineeringParameter,
    principles: List<InventivePrinciple>,
    kotlin: String,
    lang: Lang,
): JsonObject =
    buildJsonObject {
        put("status", "success")
        put("improving", improving.toJson())
        put("worsening", worsening.toJson())
        put("empty", principles.isEmpty())
        put(
            "principles",
            buildJsonArray {
                principles.forEachIndexed { index, principle ->
                    add(
                        buildJsonObject {
                            put("rank", index + 1)
                            principle.toJson().forEach { (key, value) -> put(key, value) }
                            put("summary", principle.text(lang.toTextLanguage()).summary)
                        },
                    )
                }
            },
        )
        put("kotlin", kotlin)
    }

private fun successText(
    improving: EngineeringParameter,
    worsening: EngineeringParameter,
    principles: List<InventivePrinciple>,
    kotlin: String,
    lang: Lang,
): String {
    val german = lang == Lang.DE

    fun parameterLine(
        heading: String,
        p: EngineeringParameter,
    ) = "$heading #${p.id}  ${p.name}  ${if (german) p.labelDe else p.labelEn}"
    val lines = mutableListOf<String>()
    lines += parameterLine(if (german) "Verbessern:    " else "Improving:", improving)
    lines += parameterLine(if (german) "Verschlechtert:" else "Worsening:", worsening)
    if (principles.isEmpty()) {
        lines +=
            if (german) {
                "Keine Empfehlung: Diese Zelle ist in der klassischen Widerspruchsmatrix leer."
            } else {
                EMPTY_CELL_EN
            }
        lines += if (german) "Fragen zur leeren Zelle:" else "Questions for an empty cell:"
        (if (german) EMPTY_CELL_QUESTIONS_DE else EMPTY_CELL_QUESTIONS_EN).forEach { lines += "  - $it" }
    } else {
        lines += if (german) "Empfohlene Prinzipien:" else "Recommended principles:"
        principles.forEach {
            lines += "  #${it.id}  ${if (german) it.labelDe else it.labelEn}"
            lines += "      ${it.text(lang.toTextLanguage()).summary}"
        }
    }
    lines += "Kotlin: $kotlin"
    return lines.joinToString("\n")
}
