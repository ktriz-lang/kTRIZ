package dev.ktriz.tests

import dev.ktriz.analysis.IdeaOrigin
import dev.ktriz.analysis.TrizAnalysis
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private val script =
    """
    val analysis = trizAnalysis(
        title = "Lighter bracket",
        description = "The bracket must lose weight without losing strength.",
        functionModel = functionModel {
            useful(from = component("Bracket"), to = component("Motor"), verb = "holds")
        },
    ) {
        add(
            contradiction(
                improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                worsening = EngineeringParameter.STRENGTH,
            ),
        )
        add(incompleteSuField(s1 = "Bracket"))
        idea(title = "Ribbed structure", principle = InventivePrinciple.SEGMENTATION)
    }
    println(analysis.toMarkdown(TextLanguage.DE))
    analysis
    """.trimIndent()

// @Isolate: evaluates with captureStdout = true, which swaps System.out (see SuFieldScriptRenderTest).
@Isolate
class AnalysisScriptTest :
    StringSpec({
        "a script builds an analysis and its report without imports".config(timeout = TIMEOUT) {
            val outcome = KtrizScriptHost.evalSource(script, captureStdout = true)
            outcome.shouldBeInstanceOf<KtrizScriptOutcome.Success>()
            val analysis = outcome.returnValue.shouldBeInstanceOf<TrizAnalysis>()
            analysis.problem.title shouldBe "Lighter bracket"
            analysis.ideas.single().origin shouldBe
                IdeaOrigin.FromInventivePrinciple(InventivePrinciple.SEGMENTATION)
            outcome.capturedStdout.orEmpty() shouldContain "## Technische Widersprüche"
        }
    })
