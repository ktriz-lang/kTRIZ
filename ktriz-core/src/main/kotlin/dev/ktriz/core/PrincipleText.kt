package dev.ktriz.core

import java.nio.charset.StandardCharsets

/** Languages the principle descriptions exist in. */
enum class TextLanguage(
    val code: String,
) {
    EN("en"),
    DE("de"),
}

/**
 * What an [InventivePrinciple] means: a one-line [summary], the [actions] (sub-principles) and
 * technical [examples]. All texts are original wording written for kTRIZ.
 */
data class PrincipleText(
    val summary: String,
    val actions: List<String>,
    val examples: List<String>,
)

/**
 * The bundled descriptions of the 40 principles, one classpath resource per [TextLanguage].
 *
 * Format: one block per principle, started by `[id] SYMBOL`, followed by one `key: value` line per
 * field (`summary` exactly once, `do` 1 to 5 times, `example` 1 to 2 times). Lines starting with
 * `#` and blank lines are ignored.
 */
object InventivePrincipleTexts {
    const val MAX_SUMMARY_LENGTH: Int = 120
    const val MAX_LINE_LENGTH: Int = 220

    private const val MAX_ACTIONS = 5
    private const val MAX_EXAMPLES = 2

    private val HEADER = Regex("""\[(\d{1,3})] ([A-Z_]+)""")
    private val FIELD = Regex("""([a-z]+):(.*)""")

    private val english by lazy { load(TextLanguage.EN) }
    private val german by lazy { load(TextLanguage.DE) }

    /** The description of [principle] in [language]. */
    fun of(
        principle: InventivePrinciple,
        language: TextLanguage,
    ): PrincipleText {
        val texts =
            when (language) {
                TextLanguage.EN -> english
                TextLanguage.DE -> german
            }
        return texts.getValue(principle)
    }

    /**
     * Parses a description source; [origin] names it in error messages. Public because
     * `ktriz-tests` is a separate module.
     *
     * @throws IllegalStateException if the source breaks the format or does not describe each of
     *   the 40 principles exactly once; the message names [origin] and the line.
     */
    fun parse(
        source: String,
        origin: String,
    ): Map<InventivePrinciple, PrincipleText> {
        val result = LinkedHashMap<InventivePrinciple, PrincipleText>()
        var block: Block? = null

        fun finish() {
            val current = block ?: return
            result[current.principle] = current.build(origin)
        }

        source.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
            val number = index + 1
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            if (line.startsWith("[")) {
                finish()
                val next = header(line, origin, number)
                if (next.principle in result) fail(origin, number, "principle ${next.principle.name} given twice")
                block = next
            } else {
                val current = block ?: fail(origin, number, "text before the first principle block")
                current.add(line, origin, number)
            }
        }
        finish()

        val missing = InventivePrinciple.entries.filter { it !in result }
        check(missing.isEmpty()) {
            "$origin: missing principles: ${missing.joinToString(", ") { "${it.id} ${it.name}" }}"
        }
        return result
    }

    private fun header(
        line: String,
        origin: String,
        number: Int,
    ): Block {
        val match = HEADER.matchEntire(line) ?: fail(origin, number, "expected '[id] SYMBOL'")
        val (id, symbol) = match.destructured
        val principle =
            InventivePrinciple.entries.firstOrNull { it.id == id.toInt() && it.name == symbol }
                ?: fail(origin, number, "id $id and symbol $symbol do not belong together")
        return Block(principle, number)
    }

    private class Block(
        val principle: InventivePrinciple,
        val line: Int,
    ) {
        private val summaries = mutableListOf<String>()
        private val actions = mutableListOf<String>()
        private val examples = mutableListOf<String>()

        fun add(
            text: String,
            origin: String,
            number: Int,
        ) {
            val match = FIELD.matchEntire(text) ?: fail(origin, number, "expected 'key: value'")
            val (key, rawValue) = match.destructured
            val value = rawValue.trim()
            val target =
                when (key) {
                    "summary" -> summaries
                    "do" -> actions
                    "example" -> examples
                    else -> fail(origin, number, "unknown key '$key'")
                }
            if (value.isEmpty()) fail(origin, number, "empty value for '$key'")
            val limit = if (key == "summary") MAX_SUMMARY_LENGTH else MAX_LINE_LENGTH
            if (value.length > limit) fail(origin, number, "'$key' is longer than $limit characters")
            target += value
        }

        fun build(origin: String): PrincipleText {
            if (summaries.size != 1) fail(origin, line, "${principle.name} needs exactly one 'summary'")
            if (actions.size !in 1..MAX_ACTIONS) fail(origin, line, "${principle.name} needs 1 to $MAX_ACTIONS 'do'")
            if (examples.size !in 1..MAX_EXAMPLES) {
                fail(origin, line, "${principle.name} needs 1 to $MAX_EXAMPLES 'example'")
            }
            return PrincipleText(summaries.single(), actions.toList(), examples.toList())
        }
    }

    private fun fail(
        origin: String,
        line: Int,
        message: String,
    ): Nothing = error("$origin, line $line: $message")

    private fun load(language: TextLanguage): Map<InventivePrinciple, PrincipleText> {
        val name = "inventive-principles-${language.code}.txt"
        val stream =
            InventivePrincipleTexts::class.java.getResourceAsStream(name)
                ?: error("Bundled resource '$name' is missing from the classpath. This is a packaging bug.")
        return parse(stream.reader(StandardCharsets.UTF_8).use { it.readText() }, name)
    }
}

/** The description of this principle; English unless [language] says otherwise. */
fun InventivePrinciple.text(language: TextLanguage = TextLanguage.EN): PrincipleText =
    InventivePrincipleTexts.of(this, language)

/** [InventivePrinciple.labelEn] or [InventivePrinciple.labelDe]. */
fun InventivePrinciple.label(language: TextLanguage): String =
    when (language) {
        TextLanguage.EN -> labelEn
        TextLanguage.DE -> labelDe
    }
