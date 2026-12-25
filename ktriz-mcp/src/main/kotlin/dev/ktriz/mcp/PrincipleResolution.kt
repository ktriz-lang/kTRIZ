package dev.ktriz.mcp

import dev.ktriz.KtrizInternalApi
import dev.ktriz.core.InventivePrinciple

/** The outcome of resolving free text against [InventivePrinciple]; shared by the CLI and MCP. */
@KtrizInternalApi
public sealed interface PrincipleResolution {
    public data class Resolved(
        val principle: InventivePrinciple,
    ) : PrincipleResolution

    public data class Malformed(
        val reason: String,
    ) : PrincipleResolution

    public data class Unknown(
        val rawValue: String,
        val suggestions: List<InventivePrinciple>,
    ) : PrincipleResolution
}

// The labels contain "/" and dashes ("Kugelähnlichkeit / Krümmung", "Spheroidality – curvature"),
// which normalizeParameterKey alone keeps, so a typed "-" would never match.
private val LABEL_SEPARATORS = Regex("[/–—]")

private fun separated(raw: String): String = raw.replace(LABEL_SEPARATORS, " ")

private fun principleKey(raw: String): String = normalizeParameterKey(separated(raw))

private val PRINCIPLES_BY_KEY: Map<String, InventivePrinciple> by lazy {
    InventivePrinciple.entries
        .flatMap { p -> listOf(p.name, p.labelEn, p.labelDe).map { principleKey(it) to p } }
        .toMap()
}

private val PRINCIPLE_SUGGESTION_KEYS: Map<InventivePrinciple, List<SuggestionKey>> by lazy {
    InventivePrinciple.entries.associateWith {
        suggestionKeys(it.name, separated(it.labelEn), separated(it.labelDe))
    }
}

/**
 * Resolves [raw] as an id (`1..40`), the Kotlin symbol, or the English or German label
 * (case-insensitive, normalized like parameter names).
 */
@KtrizInternalApi
public fun resolvePrinciple(raw: String): PrincipleResolution {
    if (raw.length > MAX_STRING_FIELD_LENGTH) {
        return PrincipleResolution.Malformed(
            "value exceeds the maximum allowed length of $MAX_STRING_FIELD_LENGTH characters",
        )
    }
    if (raw.isBlank()) return PrincipleResolution.Malformed("value must not be blank")
    val id = raw.trim().toIntOrNull()
    if (id != null) {
        val byId = InventivePrinciple.entries.firstOrNull { it.id == id }
        // A number outside the id range is not a misspelt name: nothing sensible to suggest.
        return byId?.let { PrincipleResolution.Resolved(it) } ?: PrincipleResolution.Unknown(raw, emptyList())
    }
    val byName = PRINCIPLES_BY_KEY[principleKey(raw)]
    return byName?.let { PrincipleResolution.Resolved(it) }
        ?: PrincipleResolution.Unknown(raw, suggestPrinciples(raw))
}

/** "Did you mean" candidates, ranked like [suggestParameters]. */
internal fun suggestPrinciples(input: String): List<InventivePrinciple> =
    suggestByKeys(separated(input), PRINCIPLE_SUGGESTION_KEYS) { it.id }
