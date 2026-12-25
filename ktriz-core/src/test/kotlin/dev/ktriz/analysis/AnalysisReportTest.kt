package dev.ktriz.analysis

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
    })
