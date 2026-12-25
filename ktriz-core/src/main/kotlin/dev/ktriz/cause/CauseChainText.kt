package dev.ktriz.cause

import dev.ktriz.function.oneLine

// The English wording, shared with the report of an analysis.
internal const val KEY_QUESTIONS_HEADING = "Which of these is a key disadvantage?"
internal const val BREAKS_ALONE_HEADING = "As modelled, removing one of these alone breaks the chain:"
internal const val NOT_ALONE_HEADING = "These do not break it alone, because another cause remains (OR):"

internal fun englishCauseLogic(logic: CauseLogic): String =
    when (logic) {
        CauseLogic.SINGLE -> "only cause"
        CauseLogic.AND -> "all of these are needed (AND)"
        CauseLogic.OR -> "any of these is enough (OR)"
    }

internal fun englishChainEnd(end: ChainEnd): String =
    when (end) {
        ChainEnd.NATURAL_PHENOMENON -> "chain ends: natural phenomenon"
        ChainEnd.BEYOND_PROJECT_CONTROL -> "chain ends: beyond the control of the project"
        ChainEnd.OPEN -> "chain ends: not examined further"
    }

/** The question of [kind] about [cause]; the caller makes [cause] safe for where it is shown. */
internal fun englishKeyQuestion(
    kind: KeyQuestionKind,
    cause: String,
): String =
    when (kind) {
        KeyQuestionKind.ELIMINATE_DIRECTLY ->
            "Can \"$cause\" be eliminated directly, even if its causes remain?"
        KeyQuestionKind.PREVENT_EFFECT_OF_PHENOMENON ->
            "\"$cause\" is a natural phenomenon. Can its effect be prevented instead?"
        KeyQuestionKind.CHECK_PROJECT_LIMIT ->
            "Is \"$cause\" really beyond the control of the project? If so, which of its effects can be eliminated?"
        KeyQuestionKind.ASK_WHY_AGAIN -> "Why does \"$cause\" occur? The chain was not examined further here."
    }

/** `C1`, `C2`, ... in the order of [CauseChain.causes]; not `#`, which numbers principles. */
internal fun causeIds(chain: CauseChain): Map<Cause, String> =
    chain.causes.withIndex().associate { (index, cause) -> cause to "C${index + 1}" }

/** "only cause: C1", for the causes of one effect. */
internal fun describeGroup(
    group: CauseGroup,
    ids: Map<Cause, String>,
    logic: (CauseLogic) -> String,
): String = "${logic(group.logic)}: ${group.causes.joinToString(", ") { ids.getValue(it) }}"

/** The report behind [CauseChainAnalysis.toText]. Lines end with `\n`; there is no trailing one. */
internal fun renderCauseChainText(analysis: CauseChainAnalysis): String {
    val chain = analysis.chain
    val ids = causeIds(chain)
    val lines = mutableListOf<String>()
    val roots = analysis.rootCauses.size
    lines += "Cause chain: ${counted(chain.causes.size, "cause")}, ${counted(roots, "root cause")}"
    lines += "Questions to answer, not decisions."
    lines += ""
    lines += "Target: ${oneLine(chain.target)}"
    lines += "  " + describeGroup(chain.because, ids, ::englishCauseLogic)
    chain.causes.forEach { cause ->
        lines += "${ids.getValue(cause)}. ${oneLine(cause.text)}"
        lines += "  " +
            when (cause) {
                is Cause.Root -> englishChainEnd(cause.end)
                is Cause.Intermediate -> describeGroup(cause.because, ids, ::englishCauseLogic)
            }
    }

    lines += ""
    lines += "Root causes and their paths to the target"
    analysis.rootCauses.forEach { root ->
        root.paths.forEach { path ->
            lines += "  " + path.joinToString(" -> ") { ids.getValue(it) } + " -> target"
        }
        if (root.morePaths) lines += "  ... (more paths)"
    }

    lines += ""
    lines += KEY_QUESTIONS_HEADING
    val (alone, notAlone) = analysis.questions.partition { it.breaksChainAlone }
    listOf(BREAKS_ALONE_HEADING to alone, NOT_ALONE_HEADING to notAlone).forEach { (heading, questions) ->
        if (questions.isNotEmpty()) {
            lines += heading
            questions.forEach { lines += "  ${ids.getValue(it.cause)}. ${it.text}" }
        }
    }
    return lines.joinToString("\n")
}

private fun counted(
    count: Int,
    noun: String,
): String = "$count $noun${if (count == 1) "" else "s"}"
