package dev.ktriz.tests

import dev.ktriz.analysis.MAX_ANALYSIS_ENTRIES
import dev.ktriz.analysis.TrizAnalysis
import dev.ktriz.analysis.TrizAnalysisBuilder
import dev.ktriz.analysis.toMarkdown
import dev.ktriz.analysis.toText
import dev.ktriz.analysis.trizAnalysis
import dev.ktriz.core.TextLanguage
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun chain(
    s1: String = "Workpiece",
    s2: String = "Wheel",
    s3: String = "Spindle",
) = chainSuField(
    s1 = s1,
    s2 = s2,
    s3 = s3,
    field1 = FieldType.MECHANICAL,
    quality1 = ActionQuality.INSUFFICIENT,
    field2 = FieldType.ELECTRIC,
    quality2 = ActionQuality.HARMFUL,
)

private fun double() =
    doubleSuField(
        s1 = "Workpiece",
        s2 = "Wheel",
        field1 = FieldType.MECHANICAL,
        quality1 = ActionQuality.COMPLETE,
        field2 = FieldType.MAGNETIC,
        quality2 = ActionQuality.EXCESSIVE,
    )

private fun analysis(block: TrizAnalysisBuilder.() -> Unit): TrizAnalysis =
    trizAnalysis(title = "T", description = "D", block = block)

private val both =
    analysis {
        add(chain())
        add(double())
    }

class ExtendedSuFieldReportTest :
    StringSpec({
        "the text report lists chain and double models with their actions in English" {
            both.toText() shouldBe
                listOf(
                    "TRIZ analysis: T",
                    "",
                    "Problem",
                    "  D",
                    "",
                    "Extended Su-Field models",
                    "  1. Chain Su-Field model",
                    "     S1: Workpiece",
                    "     S2: Wheel",
                    "     S3: Spindle",
                    "     S2 acts on S1 through F1 (Mechanical): insufficient",
                    "     S3 acts on S2 through F2 (Electric): harmful",
                    "  2. Double Su-Field model",
                    "     S1: Workpiece",
                    "     S2: Wheel",
                    "     S2 acts on S1 through F1 (Mechanical): complete",
                    "     S2 acts on S1 through F2 (Magnetic): excessive",
                    "  Which of the 76 standard solutions are worth reading for these Su-Field models? None is selected here. The five classes ('ktriz list solutions' lists them all):",
                    "    - Class 1: Building and destruction of Su-Fields",
                    "    - Class 2: Development of Su-Fields",
                    "    - Class 3: Transition to the supersystem and to the micro-level",
                    "    - Class 4: Standard solutions for measuring and detecting",
                    "    - Class 5: Application strategies for standard solutions",
                ).joinToString("\n")
        }

        "the text report in German" {
            val text = both.toText(TextLanguage.DE)
            text shouldContain "\nErweiterte Stoff-Feld-Modelle\n  1. Verkettetes Stoff-Feld-Modell\n"
            text shouldContain "     S2 wirkt über F1 (Mechanisch) auf S1: unzureichend\n"
            text shouldContain "     S3 wirkt über F2 (Elektrisch) auf S2: schädlich\n"
            text shouldContain "  2. Doppeltes Stoff-Feld-Modell\n"
            text shouldContain "     S2 wirkt über F2 (Magnetisch) auf S1: übermäßig"
        }

        "the Markdown report has one heading and list per model, numbered on their own" {
            both.toMarkdown() shouldContain
                listOf(
                    "## Extended Su-Field models",
                    "",
                    "### Chain Su-Field model 1",
                    "",
                    "- S1: Workpiece",
                    "- S2: Wheel",
                    "- S3: Spindle",
                    "- S2 acts on S1 through F1 (Mechanical): insufficient",
                    "- S3 acts on S2 through F2 (Electric): harmful",
                    "",
                    "### Double Su-Field model 2",
                ).joinToString("\n")
            val german = both.toMarkdown(TextLanguage.DE)
            german shouldContain "### Verkettetes Stoff-Feld-Modell 1"
            german shouldContain "- S3 wirkt über F2 (Elektrisch) auf S2: schädlich"
        }

        "names with line breaks stay inside their entry and are escaped in Markdown" {
            val a = analysis { add(chain(s1 = "a\nb", s2 = "# x [y](z)", s3 = "<i>")) }
            a.toText() shouldContain "     S1: a\n       b\n"
            val markdown = a.toMarkdown()
            markdown shouldContain "- S1: a b"
            markdown shouldContain "- S2: \\# x \\[y\\](z)"
            markdown shouldContain "- S3: \\<i\\>"
        }

        "a report without extended models has no such section" {
            val plain = analysis {}
            plain.toText() shouldNotContain "Extended"
            plain.toMarkdown() shouldNotContain "Extended"
            plain.toText(TextLanguage.DE) shouldNotContain "Erweiterte"
        }

        "the list takes $MAX_ANALYSIS_ENTRIES extended models and no more" {
            analysis { repeat(MAX_ANALYSIS_ENTRIES) { add(chain()) } }.extendedSuFields.size shouldBe
                MAX_ANALYSIS_ENTRIES
            shouldThrow<IllegalArgumentException> {
                analysis { repeat(MAX_ANALYSIS_ENTRIES + 1) { add(double()) } }
            }.message shouldContain "extended Su-Field models"
        }
    })
