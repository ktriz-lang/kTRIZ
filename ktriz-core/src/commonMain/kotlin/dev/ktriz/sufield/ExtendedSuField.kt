package dev.ktriz.sufield

import dev.ktriz.dsl.NamedArgumentsOnly
import dev.ktriz.function.Component

/**
 * One judged action of an [ExtendedSuField]: [source] acts on [target] through [field].
 *
 * [index] is the field number (1 for F1, 2 for F2); [sourceSymbol] and [targetSymbol] are the
 * substance symbols (`S1`, `S2`, `S3`) the diagram and the reports show. Built only by the
 * models themselves, so that the direction of an action always follows the shape of the model.
 */
@ConsistentCopyVisibility
public data class SuFieldAction internal constructor(
    val index: Int,
    val sourceSymbol: String,
    val source: Component,
    val targetSymbol: String,
    val target: Component,
    val field: FieldType,
    val action: ActionQuality,
)

/**
 * A Su-Field model with two fields: a [ChainSuField] or a [DoubleSuField]. Both are complete
 * models, each action judged on its own; there is no overall judgement.
 *
 * It is deliberately not a subtype of [SuField]: an extended model has its own report, its own
 * renderer, and no `ktriz-model` JSON representation.
 */
public sealed interface ExtendedSuField {
    public val s1: Component
    public val s2: Component

    /** F1 first, then F2. */
    public val actions: List<SuFieldAction>
}

/**
 * A chain Su-Field model (standard solution 2.1.1): S3 acts on S2 through F2, and S2 acts on the
 * object S1 through F1. F1 is always the action on S1. Use [chainSuField] to build one.
 *
 * The catalogue text of 2.1.1 numbers the middle substance and the fields the other way round
 * (S2 -F1-> S3 -F2-> S1).
 */
public data class ChainSuField(
    override val s1: Component,
    override val s2: Component,
    val s3: Component,
    val field1: FieldType,
    val action1: ActionQuality,
    val field2: FieldType,
    val action2: ActionQuality,
) : ExtendedSuField {
    override val actions: List<SuFieldAction>
        get() =
            listOf(
                SuFieldAction(1, "S2", s2, "S1", s1, field1, action1),
                SuFieldAction(2, "S3", s3, "S2", s2, field2, action2),
            )
}

/**
 * A double Su-Field model (standard solution 2.1.2): S2 acts on S1 through two fields, F1 the one
 * that is present and F2 the one that is added. Use [doubleSuField] to build one.
 */
public data class DoubleSuField(
    override val s1: Component,
    override val s2: Component,
    val field1: FieldType,
    val action1: ActionQuality,
    val field2: FieldType,
    val action2: ActionQuality,
) : ExtendedSuField {
    override val actions: List<SuFieldAction>
        get() =
            listOf(
                SuFieldAction(1, "S2", s2, "S1", s1, field1, action1),
                SuFieldAction(2, "S2", s2, "S1", s1, field2, action2),
            )
}

/**
 * A chain Su-Field model (standard solution 2.1.1): S3 -F2-> S2 -F1-> S1. All arguments are
 * required and must be named (see [NamedArgumentsOnly]).
 *
 * ```kotlin
 * import dev.ktriz.sufield.ActionQuality
 * import dev.ktriz.sufield.FieldType
 * import dev.ktriz.sufield.chainSuField
 *
 * val chain = chainSuField(
 *     s1 = "Workpiece",
 *     s2 = "Grinding wheel",
 *     s3 = "Spindle",
 *     field1 = FieldType.MECHANICAL,
 *     quality1 = ActionQuality.INSUFFICIENT,
 *     field2 = FieldType.ELECTRIC,
 *     quality2 = ActionQuality.COMPLETE,
 * )
 * ```
 *
 * @throws IllegalArgumentException if a substance name breaks the model text rule.
 */
@Suppress("UNUSED_PARAMETER")
public fun chainSuField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
    s2: String,
    s3: String,
    field1: FieldType,
    quality1: ActionQuality,
    field2: FieldType,
    quality2: ActionQuality,
): ChainSuField = ChainSuField(Component(s1), Component(s2), Component(s3), field1, quality1, field2, quality2)

/**
 * A double Su-Field model (standard solution 2.1.2): S2 acts on S1 through F1 (present) and
 * through F2 (added). All arguments are required and must be named (see [NamedArgumentsOnly]).
 *
 * ```kotlin
 * import dev.ktriz.sufield.ActionQuality
 * import dev.ktriz.sufield.FieldType
 * import dev.ktriz.sufield.doubleSuField
 *
 * val model = doubleSuField(
 *     s1 = "Workpiece",
 *     s2 = "Grinding wheel",
 *     field1 = FieldType.MECHANICAL,
 *     quality1 = ActionQuality.INSUFFICIENT,
 *     field2 = FieldType.MAGNETIC,
 *     quality2 = ActionQuality.COMPLETE,
 * )
 * ```
 *
 * @throws IllegalArgumentException if a substance name breaks the model text rule.
 */
@Suppress("UNUSED_PARAMETER")
public fun doubleSuField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
    s2: String,
    field1: FieldType,
    quality1: ActionQuality,
    field2: FieldType,
    quality2: ActionQuality,
): DoubleSuField = DoubleSuField(Component(s1), Component(s2), field1, quality1, field2, quality2)
