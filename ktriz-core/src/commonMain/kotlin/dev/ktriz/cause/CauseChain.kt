package dev.ktriz.cause

import dev.ktriz.dsl.KtrizDsl
import dev.ktriz.function.requireModelText
import dev.ktriz.function.shortEcho

/** Maximum number of causes in a [CauseChain]; the target does not count. */
public const val MAX_CAUSES: Int = 100

/** Maximum number of links in a [CauseChain], those of the target included. */
public const val MAX_CAUSE_LINKS: Int = 300

/** Why a chain stops at a root cause. */
public enum class ChainEnd {
    /** A law of nature or a natural phenomenon. */
    NATURAL_PHENOMENON,

    /** Outside the control of the project. */
    BEYOND_PROJECT_CONTROL,

    /** The chain was not examined further here. */
    OPEN,
}

/** How the causes of one effect work together. */
public enum class CauseLogic {
    /** There is one cause. */
    SINGLE,

    /** All causes have to come together; removing one is enough. */
    AND,

    /** Each cause is enough on its own; all of them have to be removed. */
    OR,
}

/**
 * One node of a cause chain. Causes are compared by identity: the same [val] is the same cause,
 * also where it is a cause of several effects.
 */
public sealed class Cause(
    public val text: String,
) {
    /** A cause at which the chain ends. */
    public class Root internal constructor(
        text: String,
        public val end: ChainEnd,
    ) : Cause(text)

    /** A cause that has causes of its own. */
    public class Intermediate internal constructor(
        text: String,
        public val because: CauseGroup,
    ) : Cause(text)

    final override fun toString(): String = text
}

/** The causes of one effect and how they work together. */
public class CauseGroup internal constructor(
    public val logic: CauseLogic,
    public val causes: List<Cause>,
)

/**
 * A cause-effect chain: a directed acyclic graph from one [target] disadvantage down to its root
 * causes. Built by [causeChain]. Circles cannot be expressed.
 *
 * [causes] holds every cause once, in breadth-first order from the target. Chains are compared by
 * identity, also as part of a `TrizAnalysis`: two chains with the same texts are not equal.
 */
public class CauseChain internal constructor(
    public val target: String,
    public val because: CauseGroup,
    public val causes: List<Cause>,
    /** The causes in the order of declaration, which puts every cause before its effects. */
    internal val declared: List<Cause>,
) {
    override fun toString(): String = "CauseChain(target=$target, causes=${causes.size})"
}

/**
 * Builds a [CauseChain] from the bottom up: a cause can only refer to causes that already exist, so
 * a circle cannot be written. Keep a cause in a `val` to use it for several effects.
 */
@KtrizDsl
public class CauseChainBuilder internal constructor(
    private val target: String,
) {
    /** By normalised text, in the order of declaration. */
    private val declared = LinkedHashMap<String, Cause>()
    private var links = 0

    init {
        requireModelText("Cause chain target", target)
    }

    /** A cause at which the chain ends, and why it ends there. */
    public fun rootCause(
        text: String,
        end: ChainEnd,
    ): Cause {
        requireNewText(text)
        return Cause.Root(text, end).also { declared[key(text)] = it }
    }

    /** A cause with causes of its own, given by [only], [allOf] or [anyOf]. */
    public fun cause(
        text: String,
        because: CauseGroup,
    ): Cause {
        requireNewText(text)
        addLinks(because)
        return Cause.Intermediate(text, because).also { declared[key(text)] = it }
    }

    /** One cause. */
    public fun only(cause: Cause): CauseGroup = CauseGroup(CauseLogic.SINGLE, listOf(cause))

    /** Causes that have to come together (AND). */
    public fun allOf(
        first: Cause,
        second: Cause,
        vararg more: Cause,
    ): CauseGroup = group(CauseLogic.AND, listOf(first, second) + more)

    /** Causes each of which is enough on its own (OR). */
    public fun anyOf(
        first: Cause,
        second: Cause,
        vararg more: Cause,
    ): CauseGroup = group(CauseLogic.OR, listOf(first, second) + more)

    internal fun build(because: CauseGroup): CauseChain {
        addLinks(because)
        val causes = breadthFirst(because)
        val reached = causes.toHashSet()
        declared.values.firstOrNull { it !in reached }?.let {
            throw IllegalArgumentException(
                "The cause '${shortEcho(it.text)}' is not connected to the target: " +
                    "use it in a 'because' or in the result of the block.",
            )
        }
        return CauseChain(target, because, causes, declared.values.toList())
    }

    private fun breadthFirst(start: CauseGroup): List<Cause> {
        val seen = LinkedHashSet<Cause>(start.causes)
        val queue = ArrayDeque(start.causes)
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst() as? Cause.Intermediate ?: continue
            next.because.causes.forEach { if (seen.add(it)) queue.addLast(it) }
        }
        return seen.toList()
    }

    private fun group(
        logic: CauseLogic,
        causes: List<Cause>,
    ): CauseGroup {
        val seen = HashSet<Cause>()
        causes.firstOrNull { !seen.add(it) }?.let {
            throw IllegalArgumentException("The cause '${shortEcho(it.text)}' is listed twice in one group.")
        }
        return CauseGroup(logic, causes)
    }

    private fun requireNewText(text: String) {
        requireModelText("Cause", text)
        val key = key(text)
        require(key != key(target)) { "The cause '${shortEcho(text)}' repeats the target." }
        require(key !in declared) {
            "The cause '${shortEcho(text)}' is already declared: reuse its val. " +
                "If a circle is meant, a cause chain cannot express it."
        }
        require(declared.size < MAX_CAUSES) { "A cause chain takes at most $MAX_CAUSES causes." }
    }

    /** Checks that the causes are from this builder, then counts the links of [group]. */
    private fun addLinks(group: CauseGroup) {
        group.causes.firstOrNull { declared[key(it.text)] !== it }?.let {
            throw IllegalArgumentException("The cause '${shortEcho(it.text)}' belongs to another cause chain.")
        }
        require(links + group.causes.size <= MAX_CAUSE_LINKS) {
            "A cause chain takes at most $MAX_CAUSE_LINKS links."
        }
        links += group.causes.size
    }

    private fun key(text: String): String = text.trim().lowercase()
}

/**
 * DSL entry point for a cause-effect chain. The [block] declares causes and returns the causes of
 * the [target] disadvantage.
 *
 * ```kotlin
 * val chain = causeChain(target = "Water leaks out of the pump") {
 *     val worn = rootCause("Seal is worn", end = ChainEnd.OPEN)
 *     val frost = rootCause("Water expands when it freezes", end = ChainEnd.NATURAL_PHENOMENON)
 *     anyOf(worn, cause("Seal seat is cracked", because = only(frost)))
 * }
 * println(chain.causeAnalysis().toText())
 * ```
 *
 * @throws IllegalArgumentException if a text is blank, too long or used twice, a group names a cause
 *   twice, a cause belongs to another chain or is not connected to the target, or a limit
 *   ([MAX_CAUSES], [MAX_CAUSE_LINKS]) is exceeded.
 */
public fun causeChain(
    target: String,
    block: CauseChainBuilder.() -> CauseGroup,
): CauseChain {
    val builder = CauseChainBuilder(target)
    return builder.build(builder.block())
}
