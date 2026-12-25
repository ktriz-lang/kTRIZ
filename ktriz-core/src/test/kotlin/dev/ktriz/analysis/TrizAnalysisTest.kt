package dev.ktriz.analysis

import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.causeChain
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.contradiction
import dev.ktriz.function.functionModel
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.incompleteSuField
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private val speedVsStrength =
    contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH)
private val physical = physicalContradiction(element = "e", property = "p", state = "x", oppositeState = "y")
private val suField = incompleteSuField(s1 = "s")

private fun minimal(block: TrizAnalysisBuilder.() -> Unit = {}) =
    trizAnalysis(title = "t", description = "d", block = block)

class TrizAnalysisTest :
    StringSpec({
        "title and description are enough" {
            val analysis = trizAnalysis(title = "t", description = "d")
            analysis.problem shouldBe ProblemStatement("t", "d")
            analysis.functionModel shouldBe null
            analysis.causeChain shouldBe null
            analysis.contradictions.shouldBeEmpty()
            analysis.physicalContradictions.shouldBeEmpty()
            analysis.suFields.shouldBeEmpty()
            analysis.ideas.shouldBeEmpty()
        }

        "all parts keep the order of insertion and are not deduplicated" {
            val model = functionModel { component("c") }
            val other =
                contradiction(improving = EngineeringParameter.STRENGTH, worsening = EngineeringParameter.SPEED)
            val analysis =
                trizAnalysis(title = "t", description = "d", functionModel = model) {
                    add(speedVsStrength)
                    add(other)
                    add(speedVsStrength)
                    add(physical)
                    add(suField)
                    idea(title = "plain")
                    idea(title = "noted", note = "n")
                    idea(title = "principle", principle = InventivePrinciple.SEGMENTATION)
                    idea(title = "separation", separation = SeparationPrinciple.IN_TIME, note = "n")
                    idea(title = "standard", standardSolution = StandardSolution.entries.first())
                }
            analysis.functionModel shouldBe model
            analysis.contradictions shouldBe listOf(speedVsStrength, other, speedVsStrength)
            analysis.physicalContradictions shouldBe listOf(physical)
            analysis.suFields shouldBe listOf(suField)
            analysis.ideas shouldBe
                listOf(
                    SolutionIdea("plain"),
                    SolutionIdea("noted", "n"),
                    SolutionIdea(
                        "principle",
                        origin = IdeaOrigin.FromInventivePrinciple(InventivePrinciple.SEGMENTATION),
                    ),
                    SolutionIdea("separation", "n", IdeaOrigin.FromSeparationPrinciple(SeparationPrinciple.IN_TIME)),
                    SolutionIdea(
                        "standard",
                        origin = IdeaOrigin.FromStandardSolution(StandardSolution.entries.first()),
                    ),
                )
        }

        "a cause chain is taken over" {
            val chain = causeChain("t") { only(rootCause("a", end = ChainEnd.OPEN)) }
            trizAnalysis(title = "t", description = "d", causeChain = chain).causeChain shouldBe chain
        }

        "texts must not be blank or longer than their limit" {
            val cases: List<Pair<Int, (String) -> Any>> =
                listOf(
                    200 to { text -> trizAnalysis(title = text, description = "d") },
                    MAX_ANALYSIS_DESCRIPTION_LENGTH to { text -> trizAnalysis(title = "t", description = text) },
                    200 to { text -> minimal { idea(title = text) } },
                    MAX_IDEA_NOTE_LENGTH to { text -> minimal { idea(title = "i", note = text) } },
                )
            cases.forEach { (limit, build) ->
                build("a".repeat(limit))
                shouldThrow<IllegalArgumentException> { build("a".repeat(limit + 1)) }
                    .message
                    .orEmpty() shouldContain "maximum length of $limit"
                shouldThrow<IllegalArgumentException> { build("  ") }.message.orEmpty() shouldContain "blank"
            }
        }

        "every list takes $MAX_ANALYSIS_ENTRIES entries and not one more" {
            val adders: List<TrizAnalysisBuilder.() -> Unit> =
                listOf({ add(speedVsStrength) }, { add(physical) }, { add(suField) }, { idea(title = "i") })
            adders.forEach { adder ->
                minimal { repeat(MAX_ANALYSIS_ENTRIES) { adder() } }
                shouldThrow<IllegalArgumentException> { minimal { repeat(MAX_ANALYSIS_ENTRIES + 1) { adder() } } }
                    .message
                    .orEmpty() shouldContain "at most $MAX_ANALYSIS_ENTRIES"
            }
        }
    })
