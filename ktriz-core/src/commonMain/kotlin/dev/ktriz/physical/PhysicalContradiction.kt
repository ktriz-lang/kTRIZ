package dev.ktriz.physical

import dev.ktriz.KtrizInternalApi
import dev.ktriz.core.ContradictionStatement
import dev.ktriz.dsl.NamedArgumentsOnly
import dev.ktriz.function.Component
import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.function.requireModelText

/** Maximum length of [PhysicalContradiction.property], [PhysicalContradiction.state] and
 *  [PhysicalContradiction.oppositeState]; the same limit as [MAX_MODEL_TEXT_LENGTH]. */
public const val MAX_PHYSICAL_TEXT_LENGTH: Int = MAX_MODEL_TEXT_LENGTH

/** Maximum length of the optional because-texts (below the MCP module's 512 string cap). */
public const val MAX_PHYSICAL_REASON_LENGTH: Int = 500

private const val ECHO_LIMIT = 64

private fun String.echo(): String = if (length <= ECHO_LIMIT) this else take(ECHO_LIMIT) + "..."

/**
 * A *physical* contradiction: one [property] of one [element] must be in [state] and, at the
 * same time, in the opposite state [oppositeState] (classically: "the knife must be hot and
 * cold"). The analyst may record which [SeparationPrinciple] is meant to resolve it.
 *
 * Two enforcement levels, as with [dev.ktriz.core.Contradiction]:
 *  1. **Existence** lives in the type system -- only a real [SeparationPrinciple] compiles.
 *  2. **Well-formedness** is checked at runtime in [init], with messages that double as repair
 *     signals for the generate-compile-repair loop.
 *
 * kTRIZ cannot check whether two free-text states are semantically *opposite*. It only checks
 * that they are *different* (compared trimmed and case-insensitively). A synonym check would be
 * invented precision.
 *
 * [separation] is a choice declared by the analyst, never computed. [element] reuses
 * [Component] one-way, like [dev.ktriz.sufield.SuField]. This class is not rendered in this wave.
 * The deferral of physical contradictions is recorded in the DSL-surface design note, not in
 * kTRIZ-ADR-0001.
 *
 * Error messages never echo more than 64 characters of a user value.
 *
 * @throws IllegalArgumentException if a text is blank or too long, or if [state] and
 * [oppositeState] are the same.
 */
@OptIn(KtrizInternalApi::class)
public data class PhysicalContradiction(
    val element: Component,
    val property: String,
    val state: String,
    val oppositeState: String,
    val stateBecause: String? = null,
    val oppositeStateBecause: String? = null,
    val separation: SeparationPrinciple? = null,
) : ContradictionStatement {
    init {
        checkText("property", property, MAX_PHYSICAL_TEXT_LENGTH)
        checkText("state", state, MAX_PHYSICAL_TEXT_LENGTH)
        checkText("oppositeState", oppositeState, MAX_PHYSICAL_TEXT_LENGTH)
        stateBecause?.let { checkText("stateBecause", it, MAX_PHYSICAL_REASON_LENGTH) }
        oppositeStateBecause?.let { checkText("oppositeStateBecause", it, MAX_PHYSICAL_REASON_LENGTH) }
        require(state.trim().lowercase() != oppositeState.trim().lowercase()) {
            "A physical contradiction needs two *different* states, but both were " +
                "'${state.echo()}'. State the opposite requirement (e.g. 'high' vs. 'low')."
        }
    }

    private fun checkText(
        field: String,
        value: String,
        max: Int,
    ) = requireModelText("PhysicalContradiction.$field", value, max)
}

/**
 * DSL entry point. All arguments must be named (see [NamedArgumentsOnly]); the four first ones
 * are required.
 *
 * ```kotlin
 * val pc = physicalContradiction(
 *     element = "Landing gear",
 *     property = "Presence",
 *     state = "present",
 *     stateBecause = "needed for landing",
 *     oppositeState = "absent",
 *     oppositeStateBecause = "causes drag in flight",
 *     separation = SeparationPrinciple.IN_TIME,
 * )
 * ```
 *
 * @throws IllegalArgumentException see [PhysicalContradiction].
 */
@Suppress("UNUSED_PARAMETER")
public fun physicalContradiction(
    vararg useNamedArguments: NamedArgumentsOnly,
    element: String,
    property: String,
    state: String,
    oppositeState: String,
    stateBecause: String? = null,
    oppositeStateBecause: String? = null,
    separation: SeparationPrinciple? = null,
): PhysicalContradiction =
    PhysicalContradiction(
        element = Component(element),
        property = property,
        state = state,
        oppositeState = oppositeState,
        stateBecause = stateBecause,
        oppositeStateBecause = oppositeStateBecause,
        separation = separation,
    )
