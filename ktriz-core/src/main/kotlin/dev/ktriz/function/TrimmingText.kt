package dev.ktriz.function

import dev.ktriz.core.TextLanguage

private const val MAX_TEXT_CANDIDATES = 1000
private const val MAX_TEXT_CARRIERS = 10
private const val MAX_TEXT_FUNCTIONS = 1000
private const val MAX_TEXT_KEPT = 1000

private val LINE_BREAKS = Regex("[\\r\\n]+")

/** A name or verb on one line, so that it cannot forge lines of a report or a question. */
internal fun oneLine(text: String): String = text.replace(LINE_BREAKS, " ")

/** The report behind [TrimmingAnalysis.toText]. Lines end with `\n`; there is no trailing one. */
internal fun renderTrimmingText(
    analysis: TrimmingAnalysis,
    language: TextLanguage,
): String {
    val s = trimmingStrings(language)
    val lines = mutableListOf<String>()
    val count = analysis.candidates.size
    lines += s.heading(count, analysis.kept.size)
    lines += s.intro
    if (analysis.kept.isNotEmpty()) {
        val shown = analysis.kept.take(MAX_TEXT_KEPT).joinToString(", ") { oneLine(it.name) }
        val more = analysis.kept.size - MAX_TEXT_KEPT
        lines += s.keptLabel + shown + if (more > 0) ", " + s.moreKept(more) else ""
    } else if (count > 0) {
        lines += s.nothingKept
    }
    // All kept names, not only the shown ones: the questions of rule A depend on them.
    val keptNames = analysis.kept.mapTo(HashSet()) { it.name }
    analysis.candidates.take(MAX_TEXT_CANDIDATES).forEachIndexed { i, candidate ->
        lines += ""
        appendCandidate(lines, s, i + 1, candidate, keptNames)
    }
    if (count > MAX_TEXT_CANDIDATES) {
        lines += ""
        lines += s.moreCandidates(count - MAX_TEXT_CANDIDATES)
    }
    return lines.joinToString("\n")
}

private fun appendCandidate(
    lines: MutableList<String>,
    s: TrimmingStrings,
    number: Int,
    candidate: TrimmingCandidate,
    keptNames: Set<String>,
) {
    lines += "$number. ${oneLine(candidate.component.name)} (${flaws(s, candidate.flawedFunctions)})"
    val reassign = candidate.functionsToReassign.take(MAX_TEXT_FUNCTIONS)
    val disappearing = candidate.disappearingFunctions.take(MAX_TEXT_FUNCTIONS - reassign.size)
    if (candidate.functionsToReassign.isEmpty()) {
        lines += "   " + s.noUsefulFunction
    } else {
        lines += "   " + s.needsCarrier
        reassign.forEach { appendReassignment(lines, s, it, keptNames) }
        appendMore(lines, "     ", candidate.functionsToReassign.size - reassign.size, s.moreFunctions)
    }
    if (candidate.disappearingFunctions.isNotEmpty()) {
        lines += "   " + s.fallsAway
        disappearing.forEach { lines += "     ${describeEdge(s, it)}" }
        appendMore(lines, "     ", candidate.disappearingFunctions.size - disappearing.size, s.moreFunctions)
    }
}

private fun appendReassignment(
    lines: MutableList<String>,
    s: TrimmingStrings,
    reassignment: FunctionToReassign,
    keptNames: Set<String>,
) {
    val function = reassignment.function
    lines += "     ${describeEdge(s, function)}"
    val objectKept = function.to.name in keptNames
    reassignment.questions.forEach { lines += "       ${it.rule.letter}: ${s.question(it, function, objectKept)}" }
    val carriers = reassignment.possibleCarriers
    if (carriers.isEmpty()) {
        lines += "          - " + s.noHint
    }
    carriers.take(MAX_TEXT_CARRIERS).forEach {
        lines += "          - ${oneLine(it.component.name)} (${s.reason(it.basis, function)})"
    }
    appendMore(lines, "          ", carriers.size - MAX_TEXT_CARRIERS, s.moreCarriers)
}

private fun appendMore(
    lines: MutableList<String>,
    indent: String,
    more: Int,
    text: (Int) -> String,
) {
    if (more > 0) lines += indent + text(more)
}

private fun describeEdge(
    s: TrimmingStrings,
    edge: FunctionEdge,
): String =
    "${oneLine(edge.from.name)} --${oneLine(edge.verb)}--> ${oneLine(edge.to.name)} [${s.quality(edge.quality)}]"

private fun flaws(
    s: TrimmingStrings,
    functions: List<FunctionEdge>,
): String {
    val total = s.flawed(functions.size)
    val parts =
        listOf(FunctionQuality.HARMFUL, FunctionQuality.INSUFFICIENT, FunctionQuality.EXCESSIVE)
            .mapNotNull { quality ->
                val n = functions.count { it.quality == quality }
                if (n == 0) null else "$n ${s.quality(quality)}"
            }
    return if (parts.isEmpty()) total else "$total: ${parts.joinToString(", ")}"
}
