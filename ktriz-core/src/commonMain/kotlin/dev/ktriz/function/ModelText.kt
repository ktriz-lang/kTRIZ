package dev.ktriz.function

/** Maximum length of a component name, an edge verb and the other short texts of a model. */
public const val MAX_MODEL_TEXT_LENGTH: Int = 200

private const val ECHO_LIMIT = 64

/**
 * The one rule for short model texts: not blank, at most [max] characters (inclusive). The message
 * echoes at most 64 characters of the value.
 *
 * @throws IllegalArgumentException if the rule is broken.
 */
internal fun requireModelText(
    what: String,
    value: String,
    max: Int = MAX_MODEL_TEXT_LENGTH,
) {
    require(value.isNotBlank()) { "$what must not be blank." }
    require(value.length <= max) {
        val echo = shortEcho(value)
        "$what exceeds the maximum length of $max characters (got ${value.length}; starts with '$echo')."
    }
}

/** At most 64 characters of [value] (plus "..."), for echoing caller input in an error message. */
internal fun shortEcho(value: String): String =
    if (value.length <= ECHO_LIMIT) value else value.take(ECHO_LIMIT) + "..."
