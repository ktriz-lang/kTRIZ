package dev.ktriz.analysis

import dev.ktriz.cause.CauseChain
import dev.ktriz.core.Contradiction
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.dsl.KtrizDsl
import dev.ktriz.dsl.NamedArgumentsOnly
import dev.ktriz.function.FunctionModel
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.SuField

/**
 * Collects the repeatable parts of a [TrizAnalysis] inside [trizAnalysis]. `add` takes finished
 * values (from `contradiction`, `physicalContradiction`, `suField`, `incompleteSuField`,
 * `chainSuField` or `doubleSuField`), and
 * `idea` records a solution idea with at most one origin. Each list takes at most
 * [MAX_ANALYSIS_ENTRIES] entries; one more throws [IllegalArgumentException].
 */
@KtrizDsl
public class TrizAnalysisBuilder internal constructor() {
    private val contradictions = mutableListOf<Contradiction>()
    private val physicalContradictions = mutableListOf<PhysicalContradiction>()
    private val suFields = mutableListOf<SuField>()
    private val ideas = mutableListOf<SolutionIdea>()
    private val extendedSuFields = mutableListOf<ExtendedSuField>()

    /** Adds a technical contradiction. */
    public fun add(contradiction: Contradiction) {
        contradictions.addLimited(contradiction, "technical contradictions")
    }

    /** Adds a physical contradiction. */
    public fun add(contradiction: PhysicalContradiction) {
        physicalContradictions.addLimited(contradiction, "physical contradictions")
    }

    /** Adds a Su-Field model. */
    public fun add(suField: SuField) {
        suFields.addLimited(suField, "Su-Field models")
    }

    /** Adds a chain or double Su-Field model. */
    public fun add(model: ExtendedSuField) {
        extendedSuFields.addLimited(model, "extended Su-Field models")
    }

    /** Records an idea without an origin. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        note: String? = null,
    ) {
        addIdea(title, note, null)
    }

    /** Records an idea that applies an inventive principle. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        principle: InventivePrinciple,
        note: String? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromInventivePrinciple(principle))
    }

    /** Records an idea that applies a separation principle. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        separation: SeparationPrinciple,
        note: String? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromSeparationPrinciple(separation))
    }

    /** Records an idea that applies a standard solution. */
    @Suppress("UNUSED_PARAMETER")
    public fun idea(
        vararg useNamedArguments: NamedArgumentsOnly,
        title: String,
        standardSolution: StandardSolution,
        note: String? = null,
    ) {
        addIdea(title, note, IdeaOrigin.FromStandardSolution(standardSolution))
    }

    private fun addIdea(
        title: String,
        note: String?,
        origin: IdeaOrigin?,
    ) {
        ideas.addLimited(SolutionIdea(title, note, origin), "solution ideas")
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
 *     add(
 *         contradiction(
 *             improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
 *             worsening = EngineeringParameter.STRENGTH,
 *         ),
 *     )
 *     idea(title = "Ribbed structure", principle = InventivePrinciple.SEGMENTATION)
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
