package dev.ktriz.tests

import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

/** A script that must not compile, the same intent written correctly, and what the diagnostic names. */
private data class Guard(
    val name: String,
    val bad: String,
    val good: String,
    val expected: String,
)

private const val A = "EngineeringParameter.SPEED"
private const val B = "EngineeringParameter.STRENGTH"
private const val GOOD_CONTRADICTION = "contradiction(improving = $A, worsening = $B)"

private const val S1 = "s1 = \"a\""
private const val S2 = "s2 = \"b\""
private const val FIELD = "field = FieldType.MECHANICAL"
private const val QUALITY = "quality = ActionQuality.COMPLETE"
private const val GOOD_SU_FIELD = "suField($S1, $S2, $FIELD, $QUALITY)"

private val physicalArguments =
    mapOf(
        "element" to "element = \"e\"",
        "property" to "property = \"p\"",
        "state" to "state = \"x\"",
        "oppositeState" to "oppositeState = \"y\"",
    )
private val goodPhysical = "physicalContradiction(${physicalArguments.values.joinToString(", ")})"

private const val GOOD_ANALYSIS = "trizAnalysis(title = \"t\", description = \"d\")"

private fun inAnalysis(call: String) = "$GOOD_ANALYSIS { $call }"

private val analysisGuards: List<Guard> =
    listOf(
        Guard("trizAnalysis without title", "trizAnalysis(description = \"d\")", GOOD_ANALYSIS, "'title'"),
        Guard("trizAnalysis without description", "trizAnalysis(title = \"t\")", GOOD_ANALYSIS, "'description'"),
        Guard("positional trizAnalysis", "trizAnalysis(\"t\", \"d\")", GOOD_ANALYSIS, "NamedArgumentsOnly"),
        Guard("idea without title", inAnalysis("idea()"), inAnalysis("idea(title = \"i\")"), "idea"),
        Guard(
            "idea with principle and separation",
            inAnalysis(
                "idea(title = \"i\", principle = InventivePrinciple.SEGMENTATION, " +
                    "separation = SeparationPrinciple.IN_TIME)",
            ),
            inAnalysis("idea(title = \"i\", principle = InventivePrinciple.SEGMENTATION)"),
            "idea",
        ),
        Guard(
            "the TrizAnalysis constructor",
            "TrizAnalysis(ProblemStatement(\"t\", \"d\"), null, null, listOf(), listOf(), listOf(), listOf())",
            GOOD_ANALYSIS,
            "TrizAnalysis",
        ),
    )

private fun chain(block: String) = "causeChain(\"t\") { $block }"

private const val ROOT = "rootCause(\"a\", end = ChainEnd.OPEN)"
private val goodChain = chain("only($ROOT)")

private val causeChainGuards: List<Guard> =
    listOf(
        Guard("causeChain block without a result", chain("val a = $ROOT"), goodChain, "CauseGroup"),
        Guard("cause without because", chain("only(cause(\"x\"))"), goodChain, "'because'"),
        Guard("rootCause without end", chain("only(rootCause(\"a\"))"), goodChain, "'end'"),
        Guard("allOf with one cause", chain("allOf($ROOT)"), goodChain, "'second'"),
        Guard(
            "the CauseChain constructor",
            "CauseChain(\"t\", $goodChain.because, listOf(), listOf())",
            goodChain,
            "CauseChain",
        ),
    )

private val guards: List<Guard> =
    listOf(
        Guard("positional contradiction", "contradiction($A, $B)", GOOD_CONTRADICTION, "NamedArgumentsOnly"),
        Guard("half positional contradiction", "contradiction(improving = $A, $B)", GOOD_CONTRADICTION, "worsening"),
        Guard(
            "the Contradiction constructor",
            "Contradiction(improving = $A, worsening = $B)",
            GOOD_CONTRADICTION,
            "Contradiction",
        ),
        Guard(
            "Contradiction.copy",
            "$GOOD_CONTRADICTION.copy(worsening = EngineeringParameter.FORCE_INTENSITY)",
            "$GOOD_CONTRADICTION.worsening",
            "copy",
        ),
        Guard("suField without s1", "suField($S2, $FIELD, $QUALITY)", GOOD_SU_FIELD, "'s1'"),
        Guard("suField without s2", "suField($S1, $FIELD, $QUALITY)", GOOD_SU_FIELD, "'s2'"),
        Guard("suField without field", "suField($S1, $S2, $QUALITY)", GOOD_SU_FIELD, "'field'"),
        Guard("suField without quality", "suField($S1, $S2, $FIELD)", GOOD_SU_FIELD, "'quality'"),
        Guard(
            "positional suField",
            "suField(\"a\", \"b\", FieldType.MECHANICAL, ActionQuality.COMPLETE)",
            GOOD_SU_FIELD,
            "NamedArgumentsOnly",
        ),
        Guard(
            "INCOMPLETE as the quality of a complete triangle",
            "suField($S1, $S2, $FIELD, quality = SuFieldQuality.INCOMPLETE)",
            GOOD_SU_FIELD,
            "SuFieldQuality",
        ),
        Guard(
            "incompleteSuField with both s2 and field",
            "incompleteSuField($S1, $S2, $FIELD)",
            "incompleteSuField($S1, $S2)",
            "field",
        ),
        Guard(
            "positional incompleteSuField",
            "incompleteSuField(\"a\")",
            "incompleteSuField($S1)",
            "NamedArgumentsOnly",
        ),
        Guard(
            "positional physicalContradiction",
            "physicalContradiction(\"e\", \"p\", \"x\", \"y\")",
            goodPhysical,
            "NamedArgumentsOnly",
        ),
        Guard("the old suField block", "suField { }", GOOD_SU_FIELD, "'s1'"),
        Guard("the old physicalContradiction block", "physicalContradiction { }", goodPhysical, "'element'"),
    ) +
        analysisGuards +
        causeChainGuards +
        physicalArguments.keys.map { missing ->
            Guard(
                "physicalContradiction without $missing",
                "physicalContradiction(${physicalArguments.filterKeys { it != missing }.values.joinToString(", ")})",
                goodPhysical,
                "'$missing'",
            )
        }

class CompileTimeGuardTest :
    FunSpec({
        // One script for all counterparts: the compiler is the slow part.
        test("every correct counterpart compiles").config(timeout = TIMEOUT) {
            val source = guards.joinToString("\n") { "run { ${it.good} }" }
            KtrizScriptHost.checkSource(source).shouldBeInstanceOf<KtrizCheckOutcome.Ok>()
        }

        guards.forEach { guard ->
            test("does not compile: ${guard.name}").config(timeout = TIMEOUT) {
                val outcome =
                    KtrizScriptHost
                        .checkSource(guard.bad)
                        .shouldBeInstanceOf<KtrizCheckOutcome.CompilationError>()
                outcome.diagnostics.joinToString("\n") { it.message } shouldContain guard.expected
            }
        }
    })
