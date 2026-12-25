package dev.ktriz.analysis

import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.causeChain
import dev.ktriz.core.Contradiction
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.contradiction
import dev.ktriz.core.text
import dev.ktriz.function.Component
import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.FunctionQuality
import dev.ktriz.function.functionModel
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.suField
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldNotContain

private val weightVsStrength =
    contradiction(
        improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
        worsening = EngineeringParameter.STRENGTH,
    )

private val segmentation = InventivePrinciple.SEGMENTATION

private val fixedLookup: (Contradiction) -> List<InventivePrinciple> = { listOf(segmentation) }

private val small =
    trizAnalysis(
        title = "Bracket",
        description = "Too heavy.\nMust stay strong.",
        functionModel =
            functionModel {
                useful(from = component("Bracket"), to = component("Motor"), verb = "holds")
            },
    ) {
        add(weightVsStrength)
        add(
            physicalContradiction(
                element = "Wall",
                property = "thickness",
                state = "thin",
                stateBecause = "weight",
                oppositeState = "thick",
                separation = SeparationPrinciple.IN_SPACE,
            ),
        )
        add(suField(s1 = "Part", s2 = "Tool", field = FieldType.THERMAL, quality = ActionQuality.HARMFUL))
        idea(title = "Ribs", principle = segmentation, note = "cheap")
    }

private val summaryEn = segmentation.text(TextLanguage.EN).summary
private val summaryDe = segmentation.text(TextLanguage.DE).summary

private val wall =
    physicalContradiction(element = "Wall", property = "thickness", state = "thin", oppositeState = "thick")

private val speedVsStrength =
    contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH)

/** Ideas answering the first technical, second technical and first physical contradiction. */
private val linked =
    trizAnalysis(title = "t", description = "d") {
        add(weightVsStrength)
        add(speedVsStrength)
        add(weightVsStrength)
        add(wall)
        idea(title = "first", answers = weightVsStrength)
        idea(title = "second", answers = speedVsStrength, note = "n")
        idea(title = "third", principle = segmentation, answers = wall)
    }

private fun leak(): CauseChain =
    causeChain("Leak") {
        val frost = rootCause("Frost", end = ChainEnd.NATURAL_PHENOMENON)
        val dirt = rootCause("Dirt", end = ChainEnd.OPEN)
        only(cause("Seal fails", because = anyOf(frost, dirt)))
    }

class AnalysisReportTest :
    StringSpec({
        "text report in English" {
            renderText(small, TextLanguage.EN, fixedLookup) shouldBe
                """
                |TRIZ analysis: Bracket
                |
                |Problem
                |  Too heavy.
                |    Must stay strong.
                |
                |Function model
                |  Components:
                |    - Bracket
                |    - Motor
                |  Functions:
                |    - Bracket --holds--> Motor [useful]
                |
                |Technical contradictions
                |  1. Improving: #1 Weight of moving object
                |     Worsening: #14 Strength
                |     Recommended principles:
                |       #1 Segmentation: $summaryEn
                |
                |Physical contradictions
                |  1. Element: Wall
                |     Property: thickness
                |     State: thin (because: weight)
                |     Opposite state: thick
                |     Separation: Separation in space
                |
                |Su-Field models
                |  1. S1: Part
                |     S2: Tool
                |     Field: Thermal
                |     Quality: harmful
                |
                |Solution ideas
                |  1. Ribs
                |     Source: Inventive principle #1 Segmentation: $summaryEn
                |     Note: cheap
                """.trimMargin()
        }

        "text report in German" {
            renderText(small, TextLanguage.DE, fixedLookup) shouldBe
                """
                |TRIZ-Analyse: Bracket
                |
                |Problem
                |  Too heavy.
                |    Must stay strong.
                |
                |Funktionsmodell
                |  Komponenten:
                |    - Bracket
                |    - Motor
                |  Funktionen:
                |    - Bracket --holds--> Motor [nützlich]
                |
                |Technische Widersprüche
                |  1. Verbessert: #1 Gewicht eines beweglichen Objekts
                |     Verschlechtert: #14 Festigkeit
                |     Empfohlene Prinzipien:
                |       #1 ${segmentation.labelDe}: $summaryDe
                |
                |Physikalische Widersprüche
                |  1. Element: Wall
                |     Eigenschaft: thickness
                |     Zustand: thin (weil: weight)
                |     Gegenzustand: thick
                |     Separation: Trennung im Raum
                |
                |Stoff-Feld-Modelle
                |  1. S1: Part
                |     S2: Tool
                |     Feld: Thermisch
                |     Qualität: schädlich
                |
                |Lösungsideen
                |  1. Ribs
                |     Herkunft: Erfinderisches Prinzip #1 ${segmentation.labelDe}: $summaryDe
                |     Notiz: cheap
                """.trimMargin()
        }

        "Markdown report in English" {
            renderMarkdown(small, TextLanguage.EN, fixedLookup) shouldBe
                """
                |# TRIZ analysis: Bracket
                |
                |## Problem
                |
                |Too heavy.
                |Must stay strong.
                |
                |## Function model
                |
                |**Components**
                |
                |- Bracket
                |- Motor
                |
                |**Functions**
                |
                |- Bracket → holds → Motor (useful)
                |
                |## Technical contradictions
                |
                |### Contradiction 1
                |
                |- Improving: #1 Weight of moving object
                |- Worsening: #14 Strength
                |- Recommended principles:
                |  - #1 Segmentation: $summaryEn
                |
                |## Physical contradictions
                |
                |### Physical contradiction 1
                |
                |- Element: Wall
                |- Property: thickness
                |- State: thin (because: weight)
                |- Opposite state: thick
                |- Separation: Separation in space
                |
                |## Su-Field models
                |
                |### Su-Field 1
                |
                |- S1: Part
                |- S2: Tool
                |- Field: Thermal
                |- Quality: harmful
                |
                |## Solution ideas
                |
                |### Ribs
                |
                |- Source: Inventive principle #1 Segmentation: $summaryEn
                |
                |Note:
                |
                |cheap
                """.trimMargin()
        }

        "Markdown report in German has the translated headings and keeps user texts" {
            val markdown = renderMarkdown(small, TextLanguage.DE, fixedLookup)
            listOf(
                "# TRIZ-Analyse: Bracket",
                "## Funktionsmodell",
                "## Technische Widersprüche",
                "### Widerspruch 1",
                "## Physikalische Widersprüche",
                "## Stoff-Feld-Modelle",
                "## Lösungsideen",
                "- Verbessert: #1 Gewicht eines beweglichen Objekts",
                "- Zustand: thin (weil: weight)",
                "Too heavy.\nMust stay strong.",
            ).forEach { markdown shouldContain it }
        }

        "empty sections are left out and there is no trailing line break" {
            val empty = trizAnalysis(title = "t", description = "d\n", functionModel = functionModel {})
            empty.toText() shouldBe "TRIZ analysis: t\n\nProblem\n  d"
            empty.toMarkdown() shouldBe "# TRIZ analysis: t\n\n## Problem\n\nd"
        }

        "the public functions use the matrix" {
            small.toText() shouldContain "  #28 Mechanics substitution: "
            small.toMarkdown(TextLanguage.DE) shouldContain "  - #28 "
            small.toText() shouldNotContain "\r"
        }

        "standard solutions are English in both languages" {
            val solution = StandardSolution.entries.first()
            val analysis =
                trizAnalysis(title = "t", description = "d") { idea(title = "i", standardSolution = solution) }
            analysis.toText(TextLanguage.DE) shouldContain "Standardlösung ${solution.code} ${solution.labelEn}"
        }

        "an empty matrix cell is explained" {
            val none: (Contradiction) -> List<InventivePrinciple> = { emptyList() }
            renderText(small, TextLanguage.EN, none) shouldContain
                "     No recommendation: the classical contradiction matrix leaves this cell empty."
            renderText(small, TextLanguage.DE, none) shouldContain "Keine Empfehlung:"
            renderMarkdown(small, TextLanguage.EN, none) shouldContain
                "- No recommendation: the classical contradiction matrix leaves this cell empty."
        }

        "a failing lookup is reported per contradiction and the rest stays" {
            val failing: (Contradiction) -> List<InventivePrinciple> = { error("broken *matrix* " + "x".repeat(500)) }
            val text = renderText(small, TextLanguage.EN, failing)
            text shouldContain "Principles could not be determined: broken *matrix* xxx"
            text shouldContain "xxx..."
            text shouldNotContain "x".repeat(200)
            text shouldContain "Solution ideas"
            val markdown = renderMarkdown(small, TextLanguage.DE, failing)
            markdown shouldContain "- Prinzipien konnten nicht ermittelt werden: broken \\*matrix\\*"
            markdown shouldContain "## Lösungsideen"
        }

        "a huge function model is listed up to 1000 entries each" {
            val component = Component("c")
            val model =
                FunctionModel(
                    List(1_002) { Component("c$it") },
                    List(1_003) { FunctionEdge(component, component, FunctionQuality.USEFUL, "v$it") },
                )
            val analysis = trizAnalysis(title = "t", description = "d", functionModel = model)
            val text = analysis.toText()
            text shouldContain "    - c999\n    ... (2 more entries)"
            text shouldNotContain "c1000"
            text shouldEndWith "... (3 more entries)"
            analysis.toMarkdown(TextLanguage.DE) shouldContain "... (2 weitere Einträge)"
        }

        "a cause chain is a section after the function model, in English text" {
            val analysis =
                trizAnalysis(title = "t", description = "d", causeChain = leak()) { idea(title = "i") }
            renderText(analysis, TextLanguage.EN, fixedLookup) shouldContain
                """
                |Cause chain
                |  Target: Leak
                |    only cause: C1
                |  C1. Seal fails
                |    any of these is enough (OR): C2, C3
                |  C2. Frost
                |    chain ends: natural phenomenon
                |  C3. Dirt
                |    chain ends: not examined further
                |  Which of these is a key disadvantage?
                |  As modelled, removing one of these alone breaks the chain:
                |    C1. Can "Seal fails" be eliminated directly, even if its causes remain?
                |  These do not break it alone, because another cause remains (OR):
                |    C2. "Frost" is a natural phenomenon. Can its effect be prevented instead?
                |    C3. Why does "Dirt" occur? The chain was not examined further here.
                |
                |Solution ideas
                """.trimMargin()
        }

        "the cause chain section in German" {
            val analysis = trizAnalysis(title = "t", description = "d", causeChain = leak())
            renderText(analysis, TextLanguage.DE, fixedLookup) shouldEndWith
                """
                |Ursachenkette
                |  Ziel-Nachteil: Leak
                |    einzige Ursache: C1
                |  C1. Seal fails
                |    jede für sich genügt (ODER): C2, C3
                |  C2. Frost
                |    Ende der Kette: Naturphänomen
                |  C3. Dirt
                |    Ende der Kette: nicht weiter untersucht
                |  Welche davon ist ein Schlüsselnachteil?
                |  Im Modell unterbricht es die Kette, wenn allein eine dieser Ursachen entfällt:
                |    C1. Lässt sich „Seal fails“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?
                |  Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):
                |    C2. „Frost“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?
                |    C3. Warum tritt „Dirt“ auf? Die Kette wurde hier nicht weiter untersucht.
                """.trimMargin()
        }

        "the cause chain section in Markdown" {
            val analysis = trizAnalysis(title = "t", description = "d", causeChain = leak())
            renderMarkdown(analysis, TextLanguage.EN, fixedLookup) shouldEndWith
                """
                |## Cause chain
                |
                |- Target: Leak — only cause: C1
                |- C1: Seal fails — any of these is enough (OR): C2, C3
                |- C2: Frost — chain ends: natural phenomenon
                |- C3: Dirt — chain ends: not examined further
                |
                |**Which of these is a key disadvantage?**
                |
                |As modelled, removing one of these alone breaks the chain:
                |
                |- C1: Can "Seal fails" be eliminated directly, even if its causes remain?
                |
                |These do not break it alone, because another cause remains (OR):
                |
                |- C2: "Frost" is a natural phenomenon. Can its effect be prevented instead?
                |- C3: Why does "Dirt" occur? The chain was not examined further here.
                """.trimMargin()
            val german = renderMarkdown(analysis, TextLanguage.DE, fixedLookup)
            german shouldContain "## Ursachenkette\n\n- Ziel-Nachteil: Leak — einzige Ursache: C1"
            german shouldContain "**Welche davon ist ein Schlüsselnachteil?**"
        }

        "hostile texts in a cause chain stay escaped, in the questions too" {
            val hostile = "[x](http://e) <script>\n# heading"
            val chain =
                causeChain(hostile) { only(rootCause("cause $hostile", end = ChainEnd.OPEN)) }
            val analysis = trizAnalysis(title = "t", description = "d", causeChain = chain)
            for (language in TextLanguage.entries) {
                val markdown = renderMarkdown(analysis, language, fixedLookup)
                val escaped = "\\[x\\](http://e) \\<script\\> \\# heading"
                markdown shouldContain escaped
                markdown shouldNotContain "<script>"
                markdown shouldNotContain " [x]"
                markdown.lines().none { it.startsWith("# heading") } shouldBe true
                markdown.lines().count { it.contains("cause $escaped") } shouldBe 2

                val text = renderText(analysis, language, fixedLookup)
                text.lines().none { it.trimStart().startsWith("# heading") } shouldBe true
            }
        }

        "without a cause chain there is no section" {
            renderText(small, TextLanguage.EN, fixedLookup) shouldNotContain "Cause chain"
            renderMarkdown(small, TextLanguage.EN, fixedLookup) shouldNotContain "Cause chain"
            renderText(small, TextLanguage.DE, fixedLookup) shouldNotContain "Ursachenkette"
        }

        "the text report names the contradiction an idea answers" {
            renderText(linked, TextLanguage.EN, fixedLookup) shouldEndWith
                """
                |Solution ideas
                |  1. first
                |     Answers: Technical contradiction 1
                |  2. second
                |     Answers: Technical contradiction 2
                |     Note: n
                |  3. third
                |     Answers: Physical contradiction 1
                |     Source: Inventive principle #1 Segmentation: $summaryEn
                """.trimMargin()
            renderText(linked, TextLanguage.DE, fixedLookup) shouldEndWith
                """
                |Lösungsideen
                |  1. first
                |     Antwort auf: Technischer Widerspruch 1
                |  2. second
                |     Antwort auf: Technischer Widerspruch 2
                |     Notiz: n
                |  3. third
                |     Antwort auf: Physikalischer Widerspruch 1
                |     Herkunft: Erfinderisches Prinzip #1 ${segmentation.labelDe}: $summaryDe
                """.trimMargin()
        }

        "the Markdown report names the contradiction an idea answers, in one list with the source" {
            renderMarkdown(linked, TextLanguage.EN, fixedLookup) shouldEndWith
                """
                |## Solution ideas
                |
                |### first
                |
                |- Answers: Technical contradiction 1
                |
                |### second
                |
                |- Answers: Technical contradiction 2
                |
                |Note:
                |
                |n
                |
                |### third
                |
                |- Answers: Physical contradiction 1
                |- Source: Inventive principle #1 Segmentation: $summaryEn
                """.trimMargin()
            renderMarkdown(linked, TextLanguage.DE, fixedLookup) shouldEndWith
                """
                |### third
                |
                |- Antwort auf: Physikalischer Widerspruch 1
                |- Herkunft: Erfinderisches Prinzip #1 ${segmentation.labelDe}: $summaryDe
                """.trimMargin()
            renderMarkdown(linked, TextLanguage.DE, fixedLookup) shouldContain
                "- Antwort auf: Technischer Widerspruch 2"
        }

        "the link stays visible when the matrix lookup fails" {
            val failing: (Contradiction) -> List<InventivePrinciple> = { error("broken") }
            renderText(linked, TextLanguage.EN, failing) shouldContain "Answers: Technical contradiction 2"
            renderMarkdown(linked, TextLanguage.EN, failing) shouldContain "- Answers: Technical contradiction 2"
        }

        "toString is the English text report" {
            linked.toString() shouldBe linked.toText()
            small.toString() shouldBe small.toText()
        }
    })
