package dev.ktriz.analysis

import dev.ktriz.cause.CauseChain
import dev.ktriz.core.Contradiction
import dev.ktriz.core.ContradictionStatement
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.dsl.KtrizDsl
import dev.ktriz.dsl.NamedArgumentsOnly
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.oneLine
import dev.ktriz.function.shortEcho
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.SuField

/**
 * Collects the repeatable parts of a [TrizAnalysis] inside [trizAnalysis]. `add` takes finished
 * values (from `contradiction`, `physicalContradiction`, `suField`, `incompleteSuField`,
 * `chainSuField` or `doubleSuField`) and returns them, and
 * `idea` records a solution idea with at most one origin and, optionally, the contradiction it
 * `answers`, which has to be added first. Each list takes at most
 * [MAX_ANALYSIS_ENTRIES] entries; one more throws [IllegalArgumentException].
 */
@KtrizDsl
public class TrizAnalysisBuilder internal constructor() {
    private val contradictions = mutableListOf<Contradiction>()
    private val physicalContradictions = mutableListOf<PhysicalContradiction>()
    private val suFields = mutableListOf<SuField>()
    private val ideas = mutableListOf<SolutionIdea>()
    private val extendedSuFields = mutableListOf<ExtendedSuField>()

    /** Adds a technical contradiction. Returns it. */
    public fun add(contradiction: Contradiction): Contradiction {
        contradictions.addLimited(contradiction, "technical contradictions")
        return contradiction
    }

    /** Adds a physical contradiction. Returns it. */
    public fun add(contradiction: PhysicalContradiction): PhysicalContradiction {
        physicalContradictions.addLimited(contradiction, "physical contradictions")
        return contradiction
    }

    /** Adds a Su-Field model. Returns it. */
    public fun add(suField: SuField): SuField {
        suFields.addLimited(suField, "Su-Field models")
        return suField
    }

    /** Adds a chain or double Su-Field model. Returns it. */
    public fun add(model: ExtendedSuField): ExtendedSuField {
        extendedSuFields.addLimited(model, "extended Su-Field models")
        return model
    }

    /** Records an idea without an origin. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        note: String? = null,
        answers: ContradictionStatement? = null,
    ) {
        addIdea(title, note, null, answers)
    }

    /** Records an idea that applies an inventive principle. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        principle: InventivePrinciple,
        note: String? = null,
        answers: ContradictionStatement? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromInventivePrinciple(principle), answers)
    }

    /** Records an idea that applies a separation principle. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        separation: SeparationPrinciple,
        note: String? = null,
        answers: ContradictionStatement? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromSeparationPrinciple(separation), answers)
    }

    /** Records an idea that applies a standard solution. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        standardSolution: StandardSolution,
        note: String? = null,
        answers: ContradictionStatement? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromStandardSolution(standardSolution), answers)
    }

    private fun addIdea(
        title: String,
        note: String?,
        origin: IdeaOrigin?,
        answers: ContradictionStatement?,
    ) {
        // The constructor checks the texts first.
        val idea = SolutionIdea(title, note, origin, answers)
        require(answers == null || isPartOfAnalysis(answers)) {
            "The solution idea '${oneLine(shortEcho(title))}' answers a contradiction that is not part of this " +
                "analysis. Add it with add(...) before this idea and pass the value add(...) returns."
        }
        ideas.addLimited(idea, "solution ideas")
    }

    private fun isPartOfAnalysis(statement: ContradictionStatement): Boolean =
        when (statement) {
            is Contradiction -> statement in contradictions
            is PhysicalContradiction -> statement in physicalContradictions
            else -> false
        }

    private fun <T> MutableList<T>.addLimited(
        entry: T,
        what: String,
    ) {
        require(size < MAX_ANALYSIS_ENTRIES) { "A TRIZ analysis takes at most $MAX_ANALYSIS_ENTRIES $what." }
        add(entry)
    }

    internal fun build(
        problem: ProblemStatement,
        functionModel: FunctionModel?,
        causeChain: CauseChain?,
    ): TrizAnalysis =
        TrizAnalysis(
            problem = problem,
            functionModel = functionModel,
            causeChain = causeChain,
            contradictions = contradictions.toList(),
            physicalContradictions = physicalContradictions.toList(),
            suFields = suFields.toList(),
            ideas = ideas.toList(),
            extendedSuFields = extendedSuFields.toList(),
        )
}

/**
 * DSL entry point for a whole analysis. All arguments must be named (see [NamedArgumentsOnly]);
 * [title] and [description] are required.
 *
 * ```kotlin
 * val analysis = trizAnalysis(
 *     title = "Lighter bracket",
 *     description = "The bracket must lose weight without losing strength.",
 *     functionModel = functionModel {
 *         useful(from = component("Bracket"), to = component("Motor"), verb = "holds")
 *     },
 * ) {
 *     val weight =
 *         add(
 *             contradiction(
 *                 improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
 *                 worsening = EngineeringParameter.STRENGTH,
 *             ),
 *         )
 *     idea(title = "Ribbed structure", principle = InventivePrinciple.SEGMENTATION, answers = weight)
 * }
 * analysis
 * ```
 *
 * @throws IllegalArgumentException if a text is blank or too long, or a list is full.
 */
@Suppress("UNUSED_PARAMETER")
public fun trizAnalysis(
    vararg useNamedArguments: NamedArgumentsOnly,
    title: String,
    description: String,
    functionModel: FunctionModel? = null,
    causeChain: CauseChain? = null,
    block: TrizAnalysisBuilder.() -> Unit = {},
): TrizAnalysis {
    val problem = ProblemStatement(title, description)
    return TrizAnalysisBuilder().apply(block).build(problem, functionModel, causeChain)
}
