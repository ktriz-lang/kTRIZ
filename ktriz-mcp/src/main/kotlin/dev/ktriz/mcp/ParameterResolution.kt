package dev.ktriz.mcp

import dev.ktriz.KtrizInternalApi
import dev.ktriz.core.EngineeringParameter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.text.Normalizer

/**
 * The outcome of resolving one `improving`/`worsening` tool argument against
 * [EngineeringParameter]. Deliberately not a single nullable result: [resolveParameter]'s callers
 * (currently only `resolve_contradiction`) need to distinguish *why* a value didn't resolve --
 * "you forgot it" (missing), "wrong JSON shape or out of bounds" (malformed), and "well-formed but
 * not a real parameter" (unknown, which alone carries "did you mean" suggestions) get different
 * response shapes.
 */
@KtrizInternalApi
public sealed interface ParameterResolution {
    public data class Resolved(
        val parameter: EngineeringParameter,
    ) : ParameterResolution

    public data class Missing(
        val field: String,
    ) : ParameterResolution

    public data class Malformed(
        val field: String,
        val reason: String,
    ) : ParameterResolution

    public data class Unknown(
        val field: String,
        val rawValue: String,
        val suggestions: List<EngineeringParameter>,
    ) : ParameterResolution
}

/**
 * Resolves one [field]'s raw JSON [value] against [EngineeringParameter]. Accepts, in this order
 * (first match wins, deterministic):
 *  - a numeric id, `1..39`, either as a JSON integer or a numeric string (`"14"`);
 *  - the exact Kotlin enum symbol, case-insensitive, with spaces/hyphens accepted in place of
 *    underscores and apostrophes ignored (`"stability of the object's composition"` resolves
 *    [EngineeringParameter.STABILITY_OF_THE_OBJECTS_COMPOSITION] -- see [normalizeParameterKey]);
 *  - `labelEn` or `labelDe`, same normalization.
 *
 * An unresolved name carries the [suggestParameters] candidates; a numeric id outside `1..39`
 * resolves to [ParameterResolution.Unknown] with an empty suggestion list.
 *
 * Inventive principles are resolved by [resolvePrinciple].
 */
@KtrizInternalApi
public fun resolveParameter(
    field: String,
    value: JsonElement?,
): ParameterResolution {
    if (value == null || value is JsonNull) return ParameterResolution.Missing(field)
    if (value !is JsonPrimitive) {
        return ParameterResolution.Malformed(field, "expected a string or integer, got ${describeJsonShape(value)}")
    }
    if (value.isString) {
        val raw = value.content
        if (raw.length > MAX_STRING_FIELD_LENGTH) {
            return ParameterResolution.Malformed(
                field,
                "value exceeds the maximum allowed length of $MAX_STRING_FIELD_LENGTH characters",
            )
        }
        val asId = raw.trim().toIntOrNull()
        return if (asId != null) resolveById(field, asId, raw) else resolveBySymbolOrLabel(field, raw)
    }
    val asId = value.intOrNull
    if (asId != null) return resolveById(field, asId, value.content)
    val looksNumeric = value.content.toDoubleOrNull() != null
    return ParameterResolution.Malformed(
        field,
        if (looksNumeric) {
            "expected an integer id, got a non-integer number '${echoSafe(value.content)}'"
        } else {
            "expected a string or integer, got a boolean"
        },
    )
}

private fun describeJsonShape(value: JsonElement): String =
    when (value) {
        is JsonArray -> "an array"
        is JsonObject -> "an object"
        else -> value::class.simpleName ?: "an unsupported value"
    }

private fun resolveById(
    field: String,
    id: Int,
    raw: String,
): ParameterResolution {
    if (id < 1 || id > EngineeringParameter.entries.size) {
        // A number outside the id range is not a misspelt name: nothing sensible to suggest.
        return ParameterResolution.Unknown(field, raw, emptyList())
    }
    return ParameterResolution.Resolved(EngineeringParameter.ofId(id))
}

private fun resolveBySymbolOrLabel(
    field: String,
    raw: String,
): ParameterResolution {
    val normalized = normalizeParameterKey(raw)
    val bySymbol = EngineeringParameter.entries.firstOrNull { it.name.lowercase() == normalized }
    if (bySymbol != null) return ParameterResolution.Resolved(bySymbol)
    val byLabel =
        EngineeringParameter.entries.firstOrNull {
            normalizeParameterKey(it.labelEn) == normalized || normalizeParameterKey(it.labelDe) == normalized
        }
    if (byLabel != null) return ParameterResolution.Resolved(byLabel)
    return ParameterResolution.Unknown(field, raw, suggestParameters(raw))
}

/**
 * Normalizes free-text parameter input for comparison: Unicode NFC (macOS terminals may deliver
 * decomposed umlauts), trim, lowercase, apostrophes stripped, runs of whitespace/hyphens collapsed
 * to a single underscore. [String.lowercase] (locale-invariant), never
 * `toLowerCase(Locale.getDefault())` -- the latter breaks under a Turkish default locale (`I` maps
 * to `ı`, not `i`), which would silently break symbol resolution for every parameter whose name
 * contains an `I`.
 */
internal fun normalizeParameterKey(raw: String): String =
    Normalizer
        .normalize(raw, Normalizer.Form.NFC)
        .trim()
        .lowercase()
        .replace("'", "")
        .replace("’", "") // typographic right single quotation mark
        .replace(Regex("[-\\s]+"), "_")
        .replace(Regex("_+"), "_")
        .trim('_')

private const val MAX_SUGGESTION_INPUT_LENGTH = 64
private const val MIN_PREFIX_LENGTH = 4
private const val MIN_CONTAINED_LENGTH = 6
private const val MIN_PHRASE_KEY_LENGTH = 5

// Words that carry no information about which parameter is meant ("weight of the object").
private val STOPWORDS =
    setOf(
        "of",
        "the",
        "a",
        "an",
        "on",
        "by",
        "object",
        "objects",
        "moving",
        "stationary",
        "or",
        "der",
        "die",
        "das",
        "des",
        "ein",
        "eine",
        "eines",
        "einer",
        "und",
        "oder",
        "von",
        "auf",
        "objekt",
        "objekts",
        "beweglichen",
        "unbeweglichen",
    )

// Only for suggestions: resolution itself stays exact, so "Lange" never resolves silently.
internal fun foldForSuggestion(key: String): String =
    key
        .replace("ä", "ae")
        .replace("ö", "oe")
        .replace("ü", "ue")
        .replace("ß", "ss")

internal class SuggestionKey(
    val whole: String,
) {
    val words: List<String> = whole.split('_')
}

private val SUGGESTION_KEYS: Map<EngineeringParameter, List<SuggestionKey>> by lazy {
    EngineeringParameter.entries.associateWith { suggestionKeys(it.name, it.labelEn, it.labelDe) }
}

/** The comparison keys of one catalogue entry, built from its symbol and labels. */
internal fun suggestionKeys(vararg names: String): List<SuggestionKey> =
    names.map { SuggestionKey(foldForSuggestion(normalizeParameterKey(it))) }

private data class Candidate<T>(
    val entry: T,
    val rank: Int,
    val stopwordHits: Int,
    val id: Int,
)

/**
 * Up to [MAX_SUGGESTIONS] "did you mean" candidates for a free-text [input] that did not resolve to
 * an [EngineeringParameter]. Compares against the symbol, the English and the German label of every
 * parameter. Candidates whose whole key is within a small typo distance come first, then those
 * where every meaningful word of the input hits a word of a key (equal, prefix, contained or within
 * typo distance); only if neither matches, a key that appears as whole words inside the input.
 *
 * Returns an empty list for blank input, input longer than 64 characters (a DoS guard), input
 * without letters (ids, numbers) and input consisting of filler words only.
 */
internal fun suggestParameters(input: String): List<EngineeringParameter> =
    suggestByKeys(input, SUGGESTION_KEYS) { it.id }

/** The ranking behind [suggestParameters], for any catalogue given as [catalogue] of keys. */
internal fun <T> suggestByKeys(
    input: String,
    catalogue: Map<T, List<SuggestionKey>>,
    idOf: (T) -> Int,
): List<T> {
    if (input.length > MAX_SUGGESTION_INPUT_LENGTH) return emptyList()
    val query = foldForSuggestion(normalizeParameterKey(input))
    if (query.length > MAX_SUGGESTION_INPUT_LENGTH || query.none { it.isLetter() }) return emptyList()
    val words = query.split('_').filter { it.isNotEmpty() }
    val content = words.filter { it !in STOPWORDS }
    if (content.isEmpty()) return emptyList()
    val stopwords = words.filter { it in STOPWORDS }

    val direct =
        catalogue.mapNotNull { (entry, keys) ->
            val whole = keys.any { distance(query, it.whole) <= maxEdits(query.length) }
            val wordMatches = keys.filter { key -> content.all { word -> matchesAnyWord(word, key) } }
            if (!whole && wordMatches.isEmpty()) return@mapNotNull null
            val hits = wordMatches.maxOfOrNull { key -> stopwords.count { it in key.words } } ?: 0
            Candidate(entry, if (whole) 1 else 2, hits, idOf(entry))
        }
    val candidates =
        direct.ifEmpty {
            catalogue.mapNotNull { (entry, keys) ->
                val contained =
                    keys.any { it.whole.length >= MIN_PHRASE_KEY_LENGTH && "_${it.whole}_" in "_${query}_" }
                if (contained) Candidate(entry, 3, 0, idOf(entry)) else null
            }
        }
    return candidates
        .sortedWith(compareBy<Candidate<T>> { it.rank }.thenByDescending { it.stopwordHits }.thenBy { it.id })
        .take(MAX_SUGGESTIONS)
        .map { it.entry }
}

internal fun matchesAnyWord(
    word: String,
    key: SuggestionKey,
): Boolean =
    key.words.any { keyWord ->
        keyWord == word ||
            (word.length >= MIN_PREFIX_LENGTH && keyWord.startsWith(word)) ||
            (word.length >= MIN_CONTAINED_LENGTH && word in keyWord) ||
            distance(word, keyWord) <= maxEdits(word.length)
    }

internal fun maxEdits(length: Int): Int =
    when {
        length < 4 -> 0
        length < 6 -> 1
        length < 10 -> 2
        else -> minOf(4, length / 4)
    }

// Damerau-Levenshtein in the "optimal string alignment" variant: swapping two neighbours costs 1.
internal fun distance(
    a: String,
    b: String,
): Int {
    val dp = Array(a.length + 1) { IntArray(b.length + 1) }
    for (i in 0..a.length) dp[i][0] = i
    for (j in 0..b.length) dp[0][j] = j
    for (i in 1..a.length) {
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var best = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                best = minOf(best, dp[i - 2][j - 2] + 1)
            }
            dp[i][j] = best
        }
    }
    return dp[a.length][b.length]
}
