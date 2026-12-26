package dev.ktriz.function

import dev.ktriz.core.TextLanguage
import kotlin.jvm.JvmOverloads

/** The three classical trimming rules: a function carrier may be removed if one of them applies. */
public enum class TrimmingRule(
    public val letter: String,
) {
    /** The object of the function is removed too, or the function is not needed. */
    OBJECT_NOT_NEEDED("A"),

    /** The object of the function performs it itself. */
    OBJECT_PERFORMS_ITSELF("B"),

    /** Another component performs the function. */
    OTHER_COMPONENT_PERFORMS("C"),
}

/** Why the model hints that a component could carry a function, strongest first. */
public enum class CarrierBasis {
    /** It already performs a useful function with the same verb on the same object. */
    PERFORMS_SAME_FUNCTION,

    /** It already has some function, possibly a harmful one, on the same object. */
    ACTS_ON_OBJECT,

    /** It performs a useful function with the same verb on another object. */
    PERFORMS_SAME_VERB_ELSEWHERE,
}

/** A component the model hints at as a new carrier. A hint only: the model knows no resources. */
@ConsistentCopyVisibility
public data class PossibleCarrier internal constructor(
    val component: Component,
    val basis: CarrierBasis,
)

/** One question of a [TrimmingRule] about one function. */
@ConsistentCopyVisibility
public data class TrimmingQuestion internal constructor(
    val rule: TrimmingRule,
    val text: String,
)

/** A useful function that needs a new carrier if the candidate is removed. */
@ConsistentCopyVisibility
public data class FunctionToReassign internal constructor(
    val function: FunctionEdge,
    val questions: List<TrimmingQuestion>,
    val possibleCarriers: List<PossibleCarrier>,
)

/**
 * A component that could be examined for trimming: the harmful, insufficient and excessive
 * functions it performs, the useful functions that need a new carrier, and all other functions at
 * the component, which go away with it.
 */
@ConsistentCopyVisibility
public data class TrimmingCandidate internal constructor(
    val component: Component,
    val flawedFunctions: List<FunctionEdge>,
    val functionsToReassign: List<FunctionToReassign>,
    val disappearingFunctions: List<FunctionEdge>,
)

/**
 * The result of [trimmingAnalysis]: ranked [candidates] with questions, and the [kept] components.
 * It decides nothing.
 */
@ConsistentCopyVisibility
public data class TrimmingAnalysis internal constructor(
    val candidates: List<TrimmingCandidate>,
    val kept: List<Component>,
) {
    /**
     * A plain-text report in [language]. Long lists are cut with a note; the data is complete.
     * Names and verbs are inserted as written; the texts in the data (e.g. [TrimmingQuestion.text]) stay English.
     */
    @JvmOverloads
    public fun toText(language: TextLanguage = TextLanguage.EN): String = renderTrimmingText(this, language)

    /** The report of [toText], in English. */
    override fun toString(): String = toText()
}

/**
 * Lists the components of this model that could be examined for trimming, with the questions of
 * the trimming rules A, B and C for every useful function that would need a new carrier. These are
 * questions to answer, not decisions.
 *
 * [keep] names components that are no candidates, typically the target product and supersystem
 * components. They can still be possible carriers. The model has no such marking of its own.
 *
 * Ranking: more harmful, insufficient and excessive functions performed by the component first,
 * then fewer functions that need a new carrier, then model order. Every candidate is examined on
 * its own, as if all other components stayed. Verbs are compared ignoring case and surrounding
 * spaces, without synonyms. Identical edges count once.
 *
 * ```kotlin
 * val fm = functionModel {
 *     useful(from = component("Pump"), to = component("Water"), verb = "moves")
 * }
 * println(fm.trimmingAnalysis(keep = setOf("Water")).toText())
 * ```
 *
 * @throws IllegalArgumentException if [keep] contains a name that is no component of this model.
 */
public fun FunctionModel.trimmingAnalysis(keep: Set<String> = emptySet()): TrimmingAnalysis {
    val functions = edges.distinct()
    val all = (components + functions.flatMap { listOf(it.from, it.to) }).distinct()
    val names = all.mapTo(HashSet()) { it.name }
    keep.firstOrNull { it !in names }?.let {
        throw IllegalArgumentException("keep names no component of the model: '${shortEcho(it)}'.")
    }

    val index = TrimmingIndex(all, functions)
    val candidates =
        all
            .filter { it.name !in keep }
            .map { index.candidate(it, keep) }
            // Stable sort: ties keep the model order.
            .sortedWith(
                compareByDescending<TrimmingCandidate> { it.flawedFunctions.size }
                    .thenBy { it.functionsToReassign.size },
            )
    return TrimmingAnalysis(candidates, all.filter { it.name in keep })
}

private val FunctionEdge.isUseful: Boolean
    get() = quality != FunctionQuality.HARMFUL

private fun normalizedVerb(verb: String): String = verb.trim().lowercase()

/** An edge with its endpoints as positions in the component list and its verb normalised. */
private class IndexedEdge(
    val edge: FunctionEdge,
    val from: Int,
    val to: Int,
    val verb: String,
)

/**
 * The edges of a model, grouped once. Components are looked up by their position: names can be
 * chosen to share one hash code, and [Component] is not Comparable, so a hash map keyed by
 * components would fall back to a linear search in the inner loop.
 */
private class TrimmingIndex(
    private val components: List<Component>,
    functions: List<FunctionEdge>,
) {
    /** Keyed by the name, which is Comparable: colliding names stay cheap to find. */
    private val position: Map<String, Int> = components.withIndex().associate { it.value.name to it.index }

    private val indexed: List<IndexedEdge> =
        functions.map { IndexedEdge(it, positionOf(it.from), positionOf(it.to), normalizedVerb(it.verb)) }
    private val byTo: Map<Int, List<IndexedEdge>> = indexed.groupBy { it.to }
    private val usefulByVerb: Map<String, List<IndexedEdge>> =
        indexed.filter { it.edge.isUseful }.groupBy { it.verb }

    /** Every edge at a component, in edge order; a self-loop once. */
    private val touching: Map<Int, List<IndexedEdge>> =
        indexed
            .flatMap { edge -> listOf(edge.from, edge.to).distinct().map { it to edge } }
            .groupBy({ it.first }, { it.second })

    private fun positionOf(component: Component): Int = position.getValue(component.name)

    fun candidate(
        component: Component,
        keep: Set<String>,
    ): TrimmingCandidate {
        val self = positionOf(component)
        val atComponent = touching[self].orEmpty()
        val (reassign, disappearing) =
            atComponent.partition { it.from == self && it.to != self && it.edge.isUseful }
        return TrimmingCandidate(
            component = component,
            flawedFunctions =
                atComponent
                    .filter { it.from == self && it.edge.quality != FunctionQuality.USEFUL }
                    .map { it.edge },
            functionsToReassign =
                reassign.map { FunctionToReassign(it.edge, questions(it.edge, keep), carriers(it)) },
            disappearingFunctions = disappearing.map { it.edge },
        )
    }

    private fun questions(
        function: FunctionEdge,
        keep: Set<String>,
    ): List<TrimmingQuestion> {
        val target = oneLine(function.to.name)
        val verb = oneLine(function.verb)
        val notNeeded =
            if (function.to.name in keep) {
                "$target is kept. Is \"$verb $target\" no longer needed all the same?"
            } else {
                "Is \"$verb $target\" no longer needed, for example because $target is removed too?"
            }
        return listOf(
            TrimmingQuestion(TrimmingRule.OBJECT_NOT_NEEDED, notNeeded),
            TrimmingQuestion(TrimmingRule.OBJECT_PERFORMS_ITSELF, "Can $target take over \"$verb\" on itself?"),
            TrimmingQuestion(
                TrimmingRule.OTHER_COMPONENT_PERFORMS,
                "Can another remaining component take over \"$verb $target\"?",
            ),
        )
    }

    private fun carriers(function: IndexedEdge): List<PossibleCarrier> {
        val found = HashMap<Int, CarrierBasis>()

        fun add(
            component: Int,
            basis: CarrierBasis,
        ) {
            // Neither the candidate itself nor the object (that would be rule B).
            if (component == function.from || component == function.to) return
            val known = found[component]
            if (known == null || basis < known) found[component] = basis
        }

        byTo[function.to].orEmpty().forEach {
            val same = it.edge.isUseful && it.verb == function.verb
            add(it.from, if (same) CarrierBasis.PERFORMS_SAME_FUNCTION else CarrierBasis.ACTS_ON_OBJECT)
        }
        usefulByVerb[function.verb].orEmpty().forEach {
            if (it.to != function.to) add(it.from, CarrierBasis.PERFORMS_SAME_VERB_ELSEWHERE)
        }
        // The HashMap order never leaves this function: the positions are unique.
        return found.entries
            .sortedWith(compareBy<Map.Entry<Int, CarrierBasis>> { it.value }.thenBy { it.key })
            .map { PossibleCarrier(components[it.key], it.value) }
    }
}
