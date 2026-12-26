package dev.ktriz.cause

import dev.ktriz.core.TextLanguage
import dev.ktriz.function.oneLine
import kotlin.jvm.JvmOverloads

/** Maximum number of paths listed for one root cause; a chain can have exponentially many. */
public const val MAX_PATHS_PER_ROOT_CAUSE: Int = 5

/** Which question a [KeyDisadvantageQuestion] asks; it follows from the kind of the cause. */
public enum class KeyQuestionKind {
    /** For an intermediate cause. */
    ELIMINATE_DIRECTLY,

    /** For a root cause that is a natural phenomenon. */
    PREVENT_EFFECT_OF_PHENOMENON,

    /** For a root cause beyond the control of the project. */
    CHECK_PROJECT_LIMIT,

    /** For a root cause that was not examined further. */
    ASK_WHY_AGAIN,
}

/**
 * A root cause with its paths to the target. Each path starts at the root cause and ends with a
 * direct cause of the target; the target itself is not included. [morePaths] says that there are
 * more than the [MAX_PATHS_PER_ROOT_CAUSE] listed.
 */
@ConsistentCopyVisibility
public data class RootCausePaths internal constructor(
    val cause: Cause.Root,
    val paths: List<List<Cause>>,
    val morePaths: Boolean,
)

/**
 * The question to ask about one cause when looking for a key disadvantage. [breaksChainAlone]
 * says that, as modelled, the target falls away if only this cause is removed. It is a statement
 * about the model, not a recommendation.
 */
@ConsistentCopyVisibility
public data class KeyDisadvantageQuestion internal constructor(
    val cause: Cause,
    val kind: KeyQuestionKind,
    val breaksChainAlone: Boolean,
    val text: String,
)

/**
 * The result of [causeAnalysis]: the root causes with their paths, and one question per cause in
 * the order of [CauseChain.causes]. It selects no key disadvantage.
 */
@ConsistentCopyVisibility
public data class CauseChainAnalysis internal constructor(
    val chain: CauseChain,
    val rootCauses: List<RootCausePaths>,
    val questions: List<KeyDisadvantageQuestion>,
) {
    /**
     * A plain-text report in [language]. Texts you wrote are not translated, and
     * [KeyDisadvantageQuestion.text] stays English.
     */
    @JvmOverloads
    public fun toText(language: TextLanguage = TextLanguage.EN): String = renderCauseChainText(this, language)

    /** The report of [toText]. */
    override fun toString(): String = toText()
}

/**
 * Lists the root causes of this chain with their paths to the target, and asks about every cause
 * whether it is a key disadvantage. These are questions to answer, not decisions.
 */
public fun CauseChain.causeAnalysis(): CauseChainAnalysis {
    val graph = CauseGraph(this)
    return CauseChainAnalysis(
        chain = this,
        rootCauses = causes.filterIsInstance<Cause.Root>().map { graph.paths(it) },
        questions =
            causes.map { cause ->
                val kind = questionKind(cause)
                KeyDisadvantageQuestion(
                    cause = cause,
                    kind = kind,
                    breaksChainAlone = graph.breaksChainAlone(cause),
                    text = englishKeyQuestion(kind, oneLine(cause.text)),
                )
            },
    )
}

private fun questionKind(cause: Cause): KeyQuestionKind =
    when (cause) {
        is Cause.Intermediate -> KeyQuestionKind.ELIMINATE_DIRECTLY
        is Cause.Root ->
            when (cause.end) {
                ChainEnd.NATURAL_PHENOMENON -> KeyQuestionKind.PREVENT_EFFECT_OF_PHENOMENON
                ChainEnd.BEYOND_PROJECT_CONTROL -> KeyQuestionKind.CHECK_PROJECT_LIMIT
                ChainEnd.OPEN -> KeyQuestionKind.ASK_WHY_AGAIN
            }
    }

/** The reversed links of a chain. Nothing here recurses over the graph. */
private class CauseGraph(
    private val chain: CauseChain,
) {
    private val directCauses: Set<Cause> = chain.because.causes.toHashSet()

    /** For every cause the causes it leads to, in chain order. */
    private val effects: Map<Cause, List<Cause>> =
        buildMap<Cause, MutableList<Cause>> {
            chain.causes.filterIsInstance<Cause.Intermediate>().forEach { effect ->
                effect.because.causes.forEach { getOrPut(it) { mutableListOf() }.add(effect) }
            }
        }

    // Depth first; every cause leads to the target, so there are no dead ends.
    fun paths(root: Cause.Root): RootCausePaths {
        val found = mutableListOf<List<Cause>>()
        val path = mutableListOf<Cause>()
        val open = mutableListOf<Iterator<Cause>>()

        fun enter(cause: Cause) {
            path.add(cause)
            if (cause in directCauses) found.add(path.toList())
            open.add(effects[cause].orEmpty().iterator())
        }

        enter(root)
        while (open.isNotEmpty() && found.size <= MAX_PATHS_PER_ROOT_CAUSE) {
            val next = open.last()
            if (next.hasNext()) {
                enter(next.next())
            } else {
                open.removeAt(open.lastIndex)
                path.removeAt(path.lastIndex)
            }
        }
        return RootCausePaths(
            cause = root,
            paths = found.take(MAX_PATHS_PER_ROOT_CAUSE),
            morePaths = found.size > MAX_PATHS_PER_ROOT_CAUSE,
        )
    }

    fun breaksChainAlone(removed: Cause): Boolean {
        val present = HashSet<Cause>()

        fun holds(group: CauseGroup): Boolean =
            when (group.logic) {
                CauseLogic.SINGLE, CauseLogic.AND -> group.causes.all { it in present }
                CauseLogic.OR -> group.causes.any { it in present }
            }

        // The order of declaration is topological: causes before their effects.
        chain.declared.forEach { cause ->
            val occurs =
                when (cause) {
                    is Cause.Root -> true
                    is Cause.Intermediate -> holds(cause.because)
                }
            if (cause !== removed && occurs) present.add(cause)
        }
        return !holds(chain.because)
    }
}
