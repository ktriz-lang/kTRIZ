package dev.ktriz.cli

import dev.ktriz.analysis.TrizAnalysis
import dev.ktriz.analysis.toText
import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.CauseChainAnalysis
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.core.Contradiction
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.resolve
import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.TrimmingAnalysis
import dev.ktriz.mcp.matrixLoadFailure
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ChainSuField
import dev.ktriz.sufield.DoubleSuField
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.StandardSolutionClass
import dev.ktriz.sufield.SuField

/** Longest return value printed in text mode. */
const val MAX_TEXT_RETURN_VALUE_CHARS = 1_048_576

/** Longest `returnValue` put into the JSON document. */
const val MAX_JSON_RETURN_VALUE_CHARS = 65_536

private const val MAX_ENTRIES = 1000

internal const val EMPTY_CELL_EN = "No recommendation: the classical contradiction matrix leaves this cell empty."

data class RenderedValue(
    val text: String,
    val truncated: Boolean,
)

/**
 * A readable form of a script's return value, at most [maxChars] long. Never throws for a broken
 * `toString()`, and anything it prints goes to stderr.
 */
fun renderReturnValue(
    value: Any?,
    returnTypeName: String?,
    maxChars: Int,
): RenderedValue =
    withStdoutToStderr {
        try {
            truncate(describe(value, returnTypeName, maxChars), maxChars)
        } catch (e: Throwable) {
            unrenderable(e, maxChars)
        }
    }

// The throwable's message is deliberately not read: it is script-controlled.
private fun unrenderable(
    failure: Throwable,
    maxChars: Int,
): RenderedValue = truncate("<could not render the value: ${failure::class.simpleName}>", maxChars)

internal fun truncate(
    text: String,
    maxChars: Int,
): RenderedValue {
    if (text.length <= maxChars) return RenderedValue(text, false)
    // Never cut a surrogate pair in half.
    val end = if (maxChars > 0 && text[maxChars - 1].isHighSurrogate()) maxChars - 1 else maxChars
    return RenderedValue(text.substring(0, end), true)
}

// May return more than [budget] characters; the caller truncates. The budget only stops huge or
// self-referencing collections early.
private fun describe(
    value: Any?,
    returnTypeName: String?,
    budget: Int,
): String =
    when (value) {
        null -> "null"
        is String -> value
        is TrizAnalysis -> value.toText()
        is Contradiction -> describeContradiction(value)
        is FunctionModel -> describeFunctionModel(value)
        is TrimmingAnalysis -> value.toText()
        is CauseChain -> value.causeAnalysis().toText()
        is CauseChainAnalysis -> value.toText()
        is SuField -> describeSuField(value)
        is ExtendedSuField -> describeExtendedSuField(value)
        is PhysicalContradiction -> describePhysical(value)
        is EngineeringParameter -> "#${value.id}  ${value.labelEn}"
        is InventivePrinciple -> "#${value.id}  ${value.labelEn}"
        is FieldType -> "#${value.id}  ${value.labelEn} (${value.abbreviation})"
        is SeparationPrinciple -> "#${value.id}  ${value.labelEn}"
        is StandardSolutionClass -> "#${value.id}  ${value.labelEn}"
        is StandardSolution -> "${value.code}  ${value.labelEn}"
        is EvolutionLaw -> "#${value.id}  ${value.labelEn} (${value.group.labelEn})"
        is Map<*, *> -> describeMap(value, budget)
        is Collection<*> ->
            // An empty list has no element type at runtime; only the declared type tells that
            // this is an empty matrix cell.
            if (value.isEmpty() && returnTypeName?.contains("InventivePrinciple>") == true) {
                EMPTY_CELL_EN
            } else {
                describeEntries(value.size, value.iterator(), budget)
            }
        is Array<*> -> describeEntries(value.size, value.iterator(), budget)
        else ->
            if (value.javaClass.isArray) {
                val size =
                    java.lang.reflect.Array
                        .getLength(value)
                val entries =
                    (0 until size).asSequence().map {
                        java.lang.reflect.Array
                            .get(value, it)
                    }
                describeEntries(size, entries.iterator(), budget)
            } else {
                // Java code may return null from toString().
                val text: String? = value.toString()
                text ?: "null"
            }
    }

private fun describeEntries(
    size: Int,
    entries: Iterator<Any?>,
    budget: Int,
): String {
    if (size == 0) return "[]"
    // Nesting has used up the budget (a list that contains itself, for instance).
    if (budget <= 0) return "..."
    val out = StringBuilder()
    var shown = 0
    while (entries.hasNext() && shown < MAX_ENTRIES && out.length <= budget) {
        val entry = describe(entries.next(), null, budget - out.length - 2)
        if (shown > 0) out.append('\n')
        out.append(entry.prependIndent("  "))
        shown++
    }
    if (entries.hasNext() && shown == MAX_ENTRIES) out.append("\n  ... (${size - shown} more entries)")
    return out.toString()
}

private fun describeMap(
    map: Map<*, *>,
    budget: Int,
): String {
    if (map.isEmpty()) return "{}"
    if (budget <= 0) return "..."
    val out = StringBuilder()
    var shown = 0
    val entries = map.entries.iterator()
    while (entries.hasNext() && shown < MAX_ENTRIES && out.length <= budget) {
        val (key, value) = entries.next()
        val remaining = budget - out.length - 2
        if (shown > 0) out.append('\n')
        out.append("  ${describe(key, null, remaining)} = ${describe(value, null, remaining)}")
        shown++
    }
    if (entries.hasNext() && shown == MAX_ENTRIES) out.append("\n  ... (${map.size - shown} more entries)")
    return out.toString()
}

private fun recommendationFor(contradiction: Contradiction): String {
    // Caught here, or the catch-all of renderReturnValue would swallow the cause.
    val principles =
        try {
            contradiction.resolve()
        } catch (e: Exception) {
            return matrixLoadFailure(e)
        }
    if (principles.isEmpty()) return EMPTY_CELL_EN
    return "Recommended principles:\n" + principles.joinToString("\n") { "  #${it.id}  ${it.labelEn}" }
}

private fun describeContradiction(contradiction: Contradiction): String {
    val recommendation = recommendationFor(contradiction)
    return "Improving: #${contradiction.improving.id}  ${contradiction.improving.labelEn}\n" +
        "Worsening: #${contradiction.worsening.id}  ${contradiction.worsening.labelEn}\n" +
        recommendation
}

private fun counted(
    count: Int,
    noun: String,
): String = "$count $noun${if (count == 1) "" else "s"}"

private fun describeFunctionModel(model: FunctionModel): String =
    buildString {
        append(
            "Function model: ${counted(model.components.size, "component")}, ${counted(model.edges.size, "function")}",
        )
        model.components.take(MAX_ENTRIES).forEach { append("\n  ${it.name}") }
        model.edges.take(MAX_ENTRIES).forEach {
            append("\n  ${it.from.name} --${it.verb}--> ${it.to.name} [${it.quality.name.lowercase()}]")
        }
    }

private fun describeSuField(suField: SuField): String =
    "Su-Field (${suField.quality.name.lowercase()})\n" +
        "  S1: ${suField.s1.name}\n" +
        "  S2: ${suField.s2?.name ?: "-"}\n" +
        "  Field: ${suField.field?.labelEn ?: "-"}"

private fun describeExtendedSuField(model: ExtendedSuField): String {
    val (kind, third) =
        when (model) {
            is ChainSuField -> "Chain" to model.s3.name
            is DoubleSuField -> "Double" to null
        }
    return buildString {
        append("$kind Su-Field model\n  S1: ${model.s1.name}\n  S2: ${model.s2.name}")
        if (third != null) append("\n  S3: $third")
        model.actions.forEach {
            append("\n  ${it.sourceSymbol} acts on ${it.targetSymbol} through F${it.index} ")
            append("(${it.field.labelEn}): ${it.action.name.lowercase()}")
        }
    }
}

private fun describePhysical(contradiction: PhysicalContradiction): String {
    fun withReason(
        state: String,
        reason: String?,
    ) = if (reason == null) state else "$state (because: $reason)"
    return "Physical contradiction\n" +
        "  element: ${contradiction.element.name}\n" +
        "  property: ${contradiction.property}\n" +
        "  state: ${withReason(contradiction.state, contradiction.stateBecause)}\n" +
        "  opposite state: ${withReason(contradiction.oppositeState, contradiction.oppositeStateBecause)}\n" +
        "  separation: ${contradiction.separation?.labelEn ?: "-"}"
}
