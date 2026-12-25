package dev.ktriz.tests

import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.InventivePrincipleTexts
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.label
import dev.ktriz.core.text
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotBeBlank

private val GENDER_FORMS = Regex("""[*:_]in(nen)?\b|/-?innen""")

private fun source(edit: (MutableList<String>) -> Unit = {}): String {
    val lines =
        InventivePrinciple.entries
            .flatMap { listOf("[${it.id}] ${it.name}", "summary: s${it.id}", "do: d", "example: e", "") }
            .toMutableList()
    edit(lines)
    return lines.joinToString("\n")
}

private fun parseFailure(edit: (MutableList<String>) -> Unit): String =
    shouldThrow<IllegalStateException> { InventivePrincipleTexts.parse(source(edit), "test") }.message.orEmpty()

private fun bundledSource(language: TextLanguage): String =
    InventivePrincipleTexts::class.java
        .getResourceAsStream("inventive-principles-${language.code}.txt")!!
        .use { it.readBytes().toString(Charsets.UTF_8) }

class InventivePrincipleTextTest :
    StringSpec({
        "all 40 principles are described in both languages within the limits" {
            TextLanguage.entries.forEach { language ->
                InventivePrinciple.entries.forEach { principle ->
                    val text = principle.text(language)
                    text.summary.length shouldBeLessThanOrEqual InventivePrincipleTexts.MAX_SUMMARY_LENGTH
                    text.actions.size shouldBeInRange 1..5
                    text.examples.size shouldBeInRange 1..2
                    (text.actions + text.examples + text.summary).forEach {
                        it.shouldNotBeBlank()
                        it.length shouldBeLessThanOrEqual InventivePrincipleTexts.MAX_LINE_LENGTH
                    }
                }
                InventivePrinciple.entries.map { it.text(language).summary }.shouldBeUnique()
            }
        }

        "English and German have the same structure and different wording" {
            InventivePrinciple.entries.forEach {
                val en = it.text(TextLanguage.EN)
                val de = it.text(TextLanguage.DE)
                de.actions.size shouldBe en.actions.size
                de.examples.size shouldBe en.examples.size
                de.summary shouldNotBe en.summary
            }
        }

        "text defaults to English and label follows the language" {
            val principle = InventivePrinciple.SEGMENTATION
            principle.text() shouldBe principle.text(TextLanguage.EN)
            principle.label(TextLanguage.DE) shouldBe "Segmentierung"
            principle.label(TextLanguage.EN) shouldBe "Segmentation"
        }

        "the German texts use umlauts and no gender forms" {
            val german = bundledSource(TextLanguage.DE)
            listOf("ä", "ö", "ü", "ß").forEach { german shouldContain it }
            GENDER_FORMS.containsMatchIn(german) shouldBe false
        }

        "a script can read a description" {
            val outcome = KtrizScriptHost.evalSource("InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary")
            (outcome as KtrizScriptOutcome.Success).returnValue shouldBe
                InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary
        }

        "a well-formed source parses, also with CRLF line ends and a byte order mark" {
            InventivePrincipleTexts.parse(source(), "test").size shouldBe 40
            val crlf = "\uFEFF# comment\r\n" + source().replace("\n", "\r\n")
            InventivePrincipleTexts
                .parse(crlf, "test")
                .getValue(InventivePrinciple.SEGMENTATION)
                .summary shouldBe "s1"
        }

        "a missing block is rejected" {
            parseFailure { lines -> repeat(5) { lines.removeAt(lines.lastIndex) } } shouldContain
                "missing principles: 40 COMPOSITE_MATERIALS"
        }

        "a duplicate principle is rejected" {
            parseFailure { it += listOf("[1] SEGMENTATION", "summary: s", "do: d", "example: e") } shouldContain
                "test, line 201: principle SEGMENTATION given twice"
        }

        "an id and symbol that do not belong together are rejected" {
            parseFailure { it[0] = "[2] SEGMENTATION" } shouldContain "line 1: id 2 and symbol SEGMENTATION"
            parseFailure { it[0] = "[1 SEGMENTATION" } shouldContain "line 1: expected '[id] SYMBOL'"
        }

        "an empty value is rejected" {
            parseFailure { it[2] = "do:   " } shouldContain "line 3: empty value for 'do'"
        }

        "an unknown key and a line without a key are rejected" {
            parseFailure { it[2] = "note: x" } shouldContain "line 3: unknown key 'note'"
            parseFailure { it[2] = "just text" } shouldContain "line 3: expected 'key: value'"
        }

        "a wrong number of fields is rejected" {
            parseFailure { it[2] = "summary: again" } shouldContain "line 1: SEGMENTATION needs exactly one 'summary'"
            parseFailure { it[2] = "" } shouldContain "needs 1 to 5 'do'"
            parseFailure { it.add(3, List(5) { "do: d" }.joinToString("\n")) } shouldContain "needs 1 to 5 'do'"
            parseFailure { it[3] = "" } shouldContain "needs 1 to 2 'example'"
            parseFailure { it.add(3, "example: a\nexample: b") } shouldContain "needs 1 to 2 'example'"
        }

        "an over-long line is rejected" {
            parseFailure { it[1] = "summary: " + "x".repeat(121) } shouldContain "longer than 120"
            parseFailure { it[2] = "do: " + "x".repeat(221) } shouldContain "longer than 220"
        }

        "text before the first block is rejected" {
            parseFailure { it.add(0, "summary: early") } shouldContain "line 1: text before the first principle block"
        }
    })
