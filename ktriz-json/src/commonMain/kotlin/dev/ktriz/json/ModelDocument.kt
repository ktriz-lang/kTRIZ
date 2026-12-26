package dev.ktriz.json

import dev.ktriz.core.Contradiction
import dev.ktriz.function.FunctionModel
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.sufield.SuField

/** One of the four kTRIZ models the `ktriz-model` JSON format can carry. */
public sealed interface ModelDocument {
    public data class OfContradiction(
        val value: Contradiction,
    ) : ModelDocument

    public data class OfPhysicalContradiction(
        val value: PhysicalContradiction,
    ) : ModelDocument

    public data class OfFunctionModel(
        val value: FunctionModel,
    ) : ModelDocument

    public data class OfSuField(
        val value: SuField,
    ) : ModelDocument

    public companion object {
        /** The document of [value], or `null` if it is none of the four kinds. */
        public fun of(value: Any?): ModelDocument? =
            when (value) {
                is Contradiction -> OfContradiction(value)
                is PhysicalContradiction -> OfPhysicalContradiction(value)
                is FunctionModel -> OfFunctionModel(value)
                is SuField -> OfSuField(value)
                else -> null
            }
    }
}

/**
 * A model document that cannot be read or written. [path] names the place, e.g. `edges[3].verb`
 * (`$` for the document as a whole). The message echoes at most 64 characters of a value.
 */
public class ModelFormatException internal constructor(
    public val path: String,
    message: String,
) : IllegalArgumentException(message)

private const val ECHO_LIMIT = 64

internal fun echo(value: String): String = if (value.length <= ECHO_LIMIT) value else value.take(ECHO_LIMIT) + "..."

/** Fails if [value] holds a surrogate without its partner: it cannot be written as UTF-8. */
internal fun requirePairedSurrogates(
    path: String,
    value: String,
) {
    var i = 0
    while (i < value.length) {
        val c = value[i]
        if (c.isHighSurrogate() && i + 1 < value.length && value[i + 1].isLowSurrogate()) {
            i += 2
            continue
        }
        if (c.isSurrogate()) throw ModelFormatException(path, "$path: unpaired surrogate character")
        i++
    }
}
