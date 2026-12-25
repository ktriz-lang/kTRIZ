package dev.ktriz.analysis

import dev.ktriz.cause.CauseChain
import dev.ktriz.core.Contradiction
import dev.ktriz.core.ContradictionStatement
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.function.requireModelText
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.SuField

/** Maximum length of [ProblemStatement.description]. Titles take [MAX_MODEL_TEXT_LENGTH]. */
public const val MAX_ANALYSIS_DESCRIPTION_LENGTH: Int = 2000

/** Maximum length of the optional [SolutionIdea.note]. */
public const val MAX_IDEA_NOTE_LENGTH: Int = 1000

/** Maximum number of entries in each list of a [TrizAnalysis]. */
public const val MAX_ANALYSIS_ENTRIES: Int = 100

/**
 * What is to be solved: a short [title] and a [description] of the situation.
 *
 * @throws IllegalArgumentException if a text is blank or too long.
 */
public data class ProblemStatement(
    val title: String,
    val description: String,
) {
    init {
        requireModelText("ProblemStatement.title", title)
        requireModelText("ProblemStatement.description", description, MAX_ANALYSIS_DESCRIPTION_LENGTH)
    }
}

/** Where a [SolutionIdea] comes from. An idea has at most one origin. */
public sealed interface IdeaOrigin {
    /** The idea applies one of the 40 inventive principles. */
    public data class FromInventivePrinciple(
        val principle: InventivePrinciple,
    ) : IdeaOrigin

    /** The idea applies one of the separation principles. */
    public data class FromSeparationPrinciple(
        val principle: SeparationPrinciple,
    ) : IdeaOrigin

    /** The idea applies one of the 76 standard solutions. */
    public data class FromStandardSolution(
        val solution: StandardSolution,
    ) : IdeaOrigin
}

/**
 * A solution idea with an optional [note], an optional [origin] and, optionally, the
 * contradiction it [answers]. [origin] and [answers] are independent of each other. Within a
 * [TrizAnalysis], [answers] is always equal to an entry of [TrizAnalysis.contradictions] or
 * [TrizAnalysis.physicalContradictions]; this constructor on its own does not check that.
 *
 * @throws IllegalArgumentException if a text is blank or too long.
 */
public data class SolutionIdea(
    val title: String,
    val note: String? = null,
    val origin: IdeaOrigin? = null,
    val answers: ContradictionStatement? = null,
) {
    init {
        requireModelText("SolutionIdea.title", title)
        note?.let { requireModelText("SolutionIdea.note", it, MAX_IDEA_NOTE_LENGTH) }
    }
}

/**
 * One TRIZ analysis: the problem, optionally a function model and a cause chain, the
 * contradictions and Su-Field models found (single triangles in [suFields], chain and double models in
 * [extendedSuFields]), and the solution ideas. Lists keep the order of insertion and are not
 * deduplicated. Built only by [trizAnalysis]; see [toText] and [toMarkdown] for a report. A
 * [CauseChain] is compared by identity, so two analyses with chains of the same texts differ.
 *
 * [toString] is the English report of [toText]. It reads the contradiction matrix; a failed lookup
 * is noted in the report. Use `toText(TextLanguage.DE)` for German.
 */
@ConsistentCopyVisibility
public data class TrizAnalysis internal constructor(
    val problem: ProblemStatement,
    val functionModel: FunctionModel?,
    val causeChain: CauseChain?,
    val contradictions: List<Contradiction>,
    val physicalContradictions: List<PhysicalContradiction>,
    val suFields: List<SuField>,
    val ideas: List<SolutionIdea>,
    val extendedSuFields: List<ExtendedSuField>,
) {
    override fun toString(): String = toText()
}
