package dev.ktriz.analysis

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.contradiction
import dev.ktriz.function.functionModel
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.sufield.incompleteSuField
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private fun headings(markdown: String): List<String> =
    markdown.lines().filter { it.trimStart().startsWith("#") }.map { it.trimStart().takeWhile { c -> c == '#' } }

private fun analysis(text: String) =
    trizAnalysis(
        title = text,
        description = text,
        functionModel =
            functionModel {
                useful(from = component("$text a"), to = component("$text b"), verb = text)
            },
    ) {
        add(
            contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH),
        )
        add(
            physicalContradiction(
                element = text,
                property = text,
                state = "$text a",
                stateBecause = text,
                oppositeState = "$text b",
                oppositeStateBecause = text,
            ),
        )
        add(incompleteSuField(s1 = text, s2 = text))
        idea(title = text, note = text)
    }

class MarkdownEscapeTest :
    StringSpec({
        "block starts are escaped" {
            escapeInline("# x") shouldBe "\\# x"
            escapeInline("- x") shouldBe "\\- x"
            escapeInline("+ x") shouldBe "\\+ x"
            escapeInline(": x") shouldBe "\\: x"
            escapeInline("1. x") shouldBe "1\\. x"
            escapeInline("12) x") shouldBe "12\\) x"
            escapeInline("---") shouldBe "\\---"
            escapeInline("===") shouldBe "\\==="
            escapeBlock("text\n===\n- - -") shouldBe "text\n\\===\n\\- - -"
        }

        "indentation cannot make a code block and fences are inert" {
            escapeBlock("    code") shouldBe "code"
            escapeBlock("\tcode") shouldBe "code"
            escapeBlock("```kt\nx\n~~~") shouldBe "\\`\\`\\`kt\nx\n\\~\\~\\~"
        }

        "HTML, entities, links, pipes and backslashes are escaped" {
            escapeInline("<script>") shouldBe "\\<script\\>"
            escapeInline("&amp;") shouldBe "\\&amp;"
            escapeInline("[a](javascript:x)") shouldBe "\\[a\\](javascript:x)"
            escapeInline("a | b") shouldBe "a \\| b"
            escapeInline("a\\*b") shouldBe "a\\\\\\*b"
        }

        "line breaks and control characters cannot leave the line" {
            escapeInline(" a\r\n# b\tc ") shouldBe "a \\# b c"
            escapeInline("a\u001b[31mb") shouldBe "a \\[31mb"
            escapeInline("a\u2028b\u0085c") shouldBe "a b c"
            escapeBlock("a\r\nb\rc\u001bd") shouldBe "a\nb\nc d"
        }

        "hostile text in every user field adds no heading, HTML or link" {
            val expected = headings(analysis("plain").toMarkdown())
            listOf(
                "x\n# injected",
                "x\r## injected <b> [l](u)",
                "# injected",
                "x\n===",
                "x\n---",
                "    # injected\n\t## injected",
                "x\u2028# injected",
            ).forEach { hostile ->
                val markdown = analysis(hostile).toMarkdown()
                headings(markdown) shouldBe expected
                markdown shouldNotContain "<b>"
                markdown shouldNotContain "[l]"
                markdown.lines().none { it == "===" || it == "---" } shouldBe true
            }
        }
    })
