package dev.ktriz.function

private const val MAX_TEXT_CANDIDATES = 1000
private const val MAX_TEXT_CARRIERS = 10
private const val MAX_TEXT_FUNCTIONS = 1000
private const val MAX_TEXT_KEPT = 1000

private val LINE_BREAKS = Regex("[\\r\\n]+")

/** A name or verb on one line, so that it cannot forge lines of a report or a question. */
internal fun oneLine(text: String): String = text.replace(LINE_BREAKS, " ")

/** The report behind [TrimmingAnalysis.toText]. Lines end with `\n`; there is no trailing one. */
internal fun renderTrimmingText(analysis: TrimmingAnalysis): String {
    val lines = mutableListOf<String>()
    val count = analysis.candidates.size
    lines += "Trimming analysis: $count candidate${plural(count)}, ${analysis.kept.size} kept"
    lines += "Questions to answer, not decisions. Each candidate is examined on its own."
    if (analysis.kept.isNotEmpty()) {
        val shown = analysis.kept.take(MAX_TEXT_KEPT).joinToString(", ") { oneLine(it.name) }
        val more = analysis.kept.size - MAX_TEXT_KEPT
        lines += "Kept: $shown" + if (more > 0) ", ... ($more more)" else ""
    } else if (count > 0) {
        lines += "Nothing is marked as kept, so the target product may be listed too."
    }
    analysis.candidates.take(MAX_TEXT_CANDIDATES).forEachIndexed { i, candidate ->
        lines += ""
        appendCandidate(lines, i + 1, candidate)
    }
    if (count > MAX_TEXT_CANDIDATES) {
        lines += ""
        lines += "... (${count - MAX_TEXT_CANDIDATES} more)"
    }
    return lines.joinToString("\n")
}

private fun appendCandidate(
    lines: MutableList<String>,
    number: Int,
    candidate: TrimmingCandidate,
) {
    lines += "$number. ${oneLine(candidate.component.name)} (${flaws(candidate.flawedFunctions)})"
    val reassign = candidate.functionsToReassign.take(MAX_TEXT_FUNCTIONS)
    val disappearing = candidate.disappearingFunctions.take(MAX_TEXT_FUNCTIONS - reassign.size)
    if (candidate.functionsToReassign.isEmpty()) {
        lines += "   No useful function on another component is recorded. " +
            "Check whether this is the target product or the model is incomplete."
    } else {
        lines += "   Needs a new carrier:"
        reassign.forEach { appendReassignment(lines, it) }
        appendMore(lines, "     ", candidate.functionsToReassign.size - reassign.size)
    }
    if (candidate.disappearingFunctions.isNotEmpty()) {
        lines += "   Falls away with it:"
        disappearing.forEach { lines += "     ${describeEdge(it)}" }
        appendMore(lines, "     ", candidate.disappearingFunctions.size - disappearing.size)
    }
}

private fun appendReassignment(
    lines: MutableList<String>,
    reassignment: FunctionToReassign,
) {
    lines += "     ${describeEdge(reassignment.function)}"
    reassignment.questions.forEach { lines += "       ${it.rule.letter}: ${it.text}" }
    val carriers = reassignment.possibleCarriers
    if (carriers.isEmpty()) {
        lines += "          - no hint in the model; other components, also from outside the model, may do"
    }
    carriers.take(MAX_TEXT_CARRIERS).forEach {
        lines += "          - ${oneLine(it.component.name)} (${reason(it.basis, reassignment.function)})"
    }
    appendMore(lines, "          ", carriers.size - MAX_TEXT_CARRIERS)
}

private fun appendMore(
    lines: MutableList<String>,
    indent: String,
    more: Int,
) {
    if (more > 0) lines += "$indent... ($more more)"
}

private fun reason(
    basis: CarrierBasis,
    function: FunctionEdge,
): String =
    when (basis) {
        CarrierBasis.PERFORMS_SAME_FUNCTION ->
            "already performs \"${oneLine(function.verb)}\" on ${oneLine(function.to.name)}"
        CarrierBasis.ACTS_ON_OBJECT -> "already acts on ${oneLine(function.to.name)}"
        CarrierBasis.PERFORMS_SAME_VERB_ELSEWHERE -> "performs \"${oneLine(function.verb)}\" on something else"
    }

private fun describeEdge(edge: FunctionEdge): String =
    "${oneLine(edge.from.name)} --${oneLine(edge.verb)}--> ${oneLine(edge.to.name)} [${edge.quality.name.lowercase()}]"

private fun flaws(functions: List<FunctionEdge>): String {
    val total = "${functions.size} flawed function${plural(functions.size)}"
    val parts =
        listOf(FunctionQuality.HARMFUL, FunctionQuality.INSUFFICIENT, FunctionQuality.EXCESSIVE)
            .mapNotNull { quality ->
                val n = functions.count { it.quality == quality }
                if (n == 0) null else "$n ${quality.name.lowercase()}"
            }
    return if (parts.isEmpty()) total else "$total: ${parts.joinToString(", ")}"
}

private fun plural(count: Int): String = if (count == 1) "" else "s"
