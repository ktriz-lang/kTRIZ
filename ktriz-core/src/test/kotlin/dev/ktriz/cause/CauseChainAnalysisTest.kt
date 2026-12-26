package dev.ktriz.cause

import dev.ktriz.core.TextLanguage
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private fun CauseChainBuilder.open(text: String): Cause = rootCause(text, end = ChainEnd.OPEN)

private fun CauseChain.alone(): List<String> =
    causeAnalysis().questions.filter { it.breaksChainAlone }.map { it.cause.text }

private fun CauseChain.pathTexts(): List<List<String>> =
    causeAnalysis().rootCauses.flatMap { root -> root.paths.map { path -> path.map { it.text } } }

/** [count] causes, each caused by up to three of the next ones. */
private fun dense(count: Int): CauseChain =
    causeChain("Target") {
        val causes = ArrayDeque<Cause>()
        causes.addFirst(open("c${count - 1}"))
        for (i in count - 2 downTo 0) {
            val next = causes.take(3)
            val because =
                when (next.size) {
                    1 -> only(next[0])
                    2 -> allOf(next[0], next[1])
                    else -> allOf(next[0], next[1], next[2])
                }
            causes.addFirst(cause("c$i", because))
        }
        only(causes.first())
    }

class CauseChainAnalysisTest :
    StringSpec({
        "with one cause or AND every cause breaks the chain alone, with OR none of the branches" {
            causeChain("T") { only(cause("mid", because = only(open("root")))) }.alone() shouldContainExactly
                listOf("mid", "root")
            causeChain("T") { allOf(open("a"), open("b")) }.alone() shouldContainExactly listOf("a", "b")
            causeChain("T") { anyOf(open("a"), open("b")) }.alone() shouldContainExactly emptyList()
        }

        "nested logic is evaluated from the bottom up" {
            val chain =
                causeChain("T") {
                    val either = cause("either", because = anyOf(open("a"), open("b")))
                    allOf(either, open("c"))
                }
            chain.alone() shouldContainExactly listOf("either", "c")
        }

        "a cause shared by both OR branches breaks the chain alone, although the branches do not" {
            val chain =
                causeChain("T") {
                    val shared = open("shared")
                    anyOf(cause("left", because = only(shared)), cause("right", because = only(shared)))
                }
            chain.alone() shouldContainExactly listOf("shared")
        }

        "a diamond gives both paths, and a direct cause that also has an effect gives two" {
            val diamond =
                causeChain("T") {
                    val root = open("root")
                    only(cause("top", because = allOf(cause("l", only(root)), cause("r", only(root)))))
                }
            diamond.pathTexts() shouldContainExactly listOf(listOf("root", "l", "top"), listOf("root", "r", "top"))

            val direct =
                causeChain("T") {
                    val root = open("root")
                    allOf(root, cause("mid", because = only(root)))
                }
            direct.pathTexts() shouldContainExactly listOf(listOf("root"), listOf("root", "mid"))
        }

        "the question follows the kind of the cause" {
            val analysis =
                causeChain("T") {
                    val nature = rootCause("n", end = ChainEnd.NATURAL_PHENOMENON)
                    val limit = rootCause("l", end = ChainEnd.BEYOND_PROJECT_CONTROL)
                    only(cause("mid", because = allOf(nature, limit, open("o"))))
                }.causeAnalysis()
            analysis.questions.map { it.cause.text to it.kind } shouldContainExactly
                listOf(
                    "mid" to KeyQuestionKind.ELIMINATE_DIRECTLY,
                    "n" to KeyQuestionKind.PREVENT_EFFECT_OF_PHENOMENON,
                    "l" to KeyQuestionKind.CHECK_PROJECT_LIMIT,
                    "o" to KeyQuestionKind.ASK_WHY_AGAIN,
                )
            analysis.questions.map { it.text } shouldContainExactly
                listOf(
                    "Can \"mid\" be eliminated directly, even if its causes remain?",
                    "\"n\" is a natural phenomenon. Can its effect be prevented instead?",
                    "Is \"l\" really beyond the control of the project? If so, which of its effects can be eliminated?",
                    "Why does \"o\" occur? The chain was not examined further here.",
                )
        }

        "an exponential number of paths is cut at five" {
            val analysis = dense(MAX_CAUSES).causeAnalysis()
            val root = analysis.rootCauses.single()
            root.paths shouldHaveSize 5
            root.morePaths shouldBe true
            analysis.questions shouldHaveSize 100
            analysis.toText() shouldContain "  ... (more paths)"
        }

        "exactly five paths are not reported as more" {
            val root =
                causeChain("T") {
                    val shared = open("root")
                    val all = List(5) { cause("m$it", only(shared)) }
                    anyOf(all[0], all[1], all[2], all[3], all[4])
                }.causeAnalysis().rootCauses.single()
            root.paths shouldHaveSize 5
            root.morePaths shouldBe false
        }

        "a linear chain of 100 causes has one path of 100 steps" {
            val chain =
                causeChain("T") {
                    var last = open("c0")
                    for (i in 1 until MAX_CAUSES) last = cause("c$i", only(last))
                    only(last)
                }
            chain.pathTexts().single() shouldHaveSize 100
            chain.alone() shouldHaveSize 100
        }

        "the report lists causes, paths and questions in two groups" {
            val text =
                causeChain("Leak") {
                    val frost = rootCause("Frost", end = ChainEnd.NATURAL_PHENOMENON)
                    val dirt = rootCause("Dirt", end = ChainEnd.BEYOND_PROJECT_CONTROL)
                    only(cause("Seal fails", because = anyOf(frost, dirt)))
                }.causeAnalysis().toText()
            text shouldBe
                """
                Cause chain: 3 causes, 2 root causes
                Questions to answer, not decisions.

                Target: Leak
                  only cause: C1
                C1. Seal fails
                  any of these is enough (OR): C2, C3
                C2. Frost
                  chain ends: natural phenomenon
                C3. Dirt
                  chain ends: beyond the control of the project

                Root causes and their paths to the target
                  C2 -> C1 -> target
                  C3 -> C1 -> target

                Which of these is a key disadvantage?
                As modelled, removing one of these alone breaks the chain:
                  C1. Can "Seal fails" be eliminated directly, even if its causes remain?
                These do not break it alone, because another cause remains (OR):
                  C2. "Frost" is a natural phenomenon. Can its effect be prevented instead?
                  C3. Is "Dirt" really beyond the control of the project? If so, which of its effects can be eliminated?
                """.trimIndent()
        }

        "empty groups are left out, and a line break in a text forges no line" {
            val one = causeChain("T") { only(open("a")) }.causeAnalysis().toText()
            one shouldContain "Cause chain: 1 cause, 1 root cause\n"
            one.contains("do not break it alone") shouldBe false
            val none = causeChain("T") { anyOf(open("a"), open("b")) }.causeAnalysis().toText()
            none.contains("alone breaks the chain") shouldBe false

            val forged = causeChain("T\nC9. fake") { only(open("a\r\nTarget: fake")) }.causeAnalysis()
            val lines = forged.toText().lines()
            lines.count { it.startsWith("Target:") } shouldBe 1
            lines.none { it.startsWith("C9.") } shouldBe true
            forged.questions.single().text shouldContain "\"a Target: fake\""
        }

        "the German report translates every fixed line and keeps the written texts" {
            val analysis =
                causeChain("Leak") {
                    val frost = rootCause("Frost", end = ChainEnd.NATURAL_PHENOMENON)
                    val dirt = rootCause("Dirt", end = ChainEnd.BEYOND_PROJECT_CONTROL)
                    only(cause("Seal fails", because = anyOf(frost, dirt)))
                }.causeAnalysis()
            analysis.toText(TextLanguage.DE) shouldBe
                """
                Ursachenkette: 3 Ursachen, 2 Grundursachen
                Fragen zum Beantworten, keine Entscheidungen.

                Ziel-Nachteil: Leak
                  einzige Ursache: C1
                C1. Seal fails
                  jede für sich genügt (ODER): C2, C3
                C2. Frost
                  Ende der Kette: Naturphänomen
                C3. Dirt
                  Ende der Kette: außerhalb der Kontrolle des Projekts

                Grundursachen und ihre Wege zum Ziel-Nachteil
                  C2 -> C1 -> Ziel
                  C3 -> C1 -> Ziel

                Welche davon ist ein Schlüsselnachteil?
                Im Modell unterbricht es die Kette, wenn allein eine dieser Ursachen entfällt:
                  C1. Lässt sich „Seal fails“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?
                Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):
                  C2. „Frost“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?
                  C3. Liegt „Dirt“ wirklich außerhalb der Kontrolle des Projekts? Falls ja, welche der Wirkungen davon lassen sich beseitigen?
                """.trimIndent()
            val one = causeChain("T") { only(open("a")) }.causeAnalysis().toText(TextLanguage.DE)
            one shouldContain "Ursachenkette: 1 Ursache, 1 Grundursache\n"
            dense(MAX_CAUSES).causeAnalysis().toText(TextLanguage.DE) shouldContain "  ... (weitere Wege)"
        }

        "toString of the analysis is its text report" {
            val analysis = causeChain("T") { only(open("a")) }.causeAnalysis()
            analysis.toString() shouldBe analysis.toText()
        }
    })
