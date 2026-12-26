package dev.ktriz.sufield

import dev.ktriz.dsl.NamedArgumentsOnly
import dev.ktriz.function.Component

/** The judgement of a complete triangle. */
public enum class ActionQuality(
    public val quality: SuFieldQuality,
) {
    COMPLETE(SuFieldQuality.COMPLETE),
    INSUFFICIENT(SuFieldQuality.INSUFFICIENT),
    EXCESSIVE(SuFieldQuality.EXCESSIVE),
    HARMFUL(SuFieldQuality.HARMFUL),
}

/**
 * A TRIZ substance-field (Su-Field) model: an object substance [s1], optionally acted on by
 * a second substance [s2] through a [field], judged overall by [quality].
 *
 * `dev.ktriz.sufield` depends on `dev.ktriz.function` for [Component] -- a deliberate,
 * one-way reuse (no cycle back the other way) rather than a duplicate `Component`-shaped
 * type.
 *
 * ## Four shapes, so that an inconsistent model cannot be written
 *
 * Classical Su-Field analysis starts from an *incomplete* triangle -- often just S1, with no
 * second substance and no field yet identified -- and treats "what to add" as the analytical
 * question. The shape of the triangle is therefore part of the type:
 *
 *  * [Complete] has S2 and the field and is judged by an [ActionQuality] -- judging the
 *    *strength* or *harmfulness* of an effect presupposes a structurally complete triangle.
 *  * [ObjectOnly], [WithoutField] and [WithoutSecondSubstance] are the [Incomplete] shapes;
 *    their [quality] is always [SuFieldQuality.INCOMPLETE].
 *
 * Kotlin code uses the DSL functions [suField] and [incompleteSuField]; untyped input (JSON,
 * MCP) goes through [SuField.of].
 */
public sealed class SuField {
    public abstract val s1: Component
    public abstract val s2: Component?
    public abstract val field: FieldType?
    public abstract val quality: SuFieldQuality

    /** A complete S1-S2-Field triangle with a judged action. */
    public data class Complete(
        override val s1: Component,
        override val s2: Component,
        override val field: FieldType,
        val action: ActionQuality,
    ) : SuField() {
        override val quality: SuFieldQuality get() = action.quality
    }

    /** A structurally incomplete triangle: S2 or the field (or both) is missing. */
    public sealed class Incomplete : SuField() {
        override val quality: SuFieldQuality get() = SuFieldQuality.INCOMPLETE
    }

    /** Only the object substance S1 is known. */
    public data class ObjectOnly(
        override val s1: Component,
    ) : Incomplete() {
        override val s2: Component? get() = null
        override val field: FieldType? get() = null
    }

    /** Both substances are known, the field is not. */
    public data class WithoutField(
        override val s1: Component,
        override val s2: Component,
    ) : Incomplete() {
        override val field: FieldType? get() = null
    }

    /** The object substance and the field are known, the second substance is not. */
    public data class WithoutSecondSubstance(
        override val s1: Component,
        override val field: FieldType,
    ) : Incomplete() {
        override val s2: Component? get() = null
    }

    public companion object {
        /**
         * For untyped input (JSON, MCP).
         *
         * @throws IllegalArgumentException on a quality/s2/field mismatch.
         */
        public fun of(
            s1: Component,
            s2: Component?,
            field: FieldType?,
            quality: SuFieldQuality,
        ): SuField {
            if (quality == SuFieldQuality.INCOMPLETE) {
                require(s2 == null || field == null) {
                    "SuFieldQuality.INCOMPLETE requires the triangle to actually be incomplete " +
                        "(s2 == null or field == null), but both s2='${s2?.name}' and " +
                        "field=$field were set. Use SuFieldQuality.COMPLETE (or one of " +
                        "INSUFFICIENT/EXCESSIVE/HARMFUL) if the triangle really is complete, or " +
                        "actually leave s2/field unset if it is not."
                }
                return when {
                    s2 != null -> WithoutField(s1, s2)
                    field != null -> WithoutSecondSubstance(s1, field)
                    else -> ObjectOnly(s1)
                }
            }
            require(s2 != null && field != null) {
                "quality=$quality requires a structurally complete triangle (both s2 and " +
                    "field set), but s2=${s2?.name} and field=$field. Judging strength or " +
                    "harmfulness presupposes a complete S1-S2-Field triangle to judge -- " +
                    "either set both s2 and field, or use " +
                    "SuFieldQuality.INCOMPLETE if the triangle really is incomplete."
            }
            return Complete(s1, s2, field, ActionQuality.entries.first { it.quality == quality })
        }
    }
}

/**
 * DSL entry point for a complete triangle. All four arguments are required and must be named
 * (see [NamedArgumentsOnly]). For a triangle with a missing part use [incompleteSuField].
 *
 * ```kotlin
 * val sf = suField(
 *     s1 = "Workpiece",
 *     s2 = "Grinding wheel",
 *     field = FieldType.MECHANICAL,
 *     quality = ActionQuality.INSUFFICIENT,
 * )
 * ```
 *
 * @throws IllegalArgumentException if a substance name breaks the model text rule.
 */
@Suppress("UNUSED_PARAMETER")
public fun suField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
    s2: String,
    field: FieldType,
    quality: ActionQuality,
): SuField = SuField.Complete(Component(s1), Component(s2), field, quality)

/** An incomplete triangle of which only S1 is known. */
@Suppress("UNUSED_PARAMETER")
public fun incompleteSuField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
): SuField = SuField.ObjectOnly(Component(s1))

/** An incomplete triangle without a field. */
@Suppress("UNUSED_PARAMETER")
public fun incompleteSuField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
    s2: String,
): SuField = SuField.WithoutField(Component(s1), Component(s2))

/** An incomplete triangle without a second substance. */
@Suppress("UNUSED_PARAMETER")
public fun incompleteSuField(
    vararg useNamedArguments: NamedArgumentsOnly,
    s1: String,
    field: FieldType,
): SuField = SuField.WithoutSecondSubstance(Component(s1), field)
