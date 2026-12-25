package dev.ktriz.function

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private fun purifier(): FunctionModel =
    functionModel {
        val pump = component("Pump")
        val filter = component("Filter")
        val valve = component("Valve")
        val bracket = component("Bracket")
        val water = component("Water")
        useful(from = pump, to = water, verb = "moves")
        useful(from = valve, to = water, verb = "stops")
        insufficient(from = filter, to = water, verb = "cleans")
        harmful(from = filter, to = water, verb = "slows")
        useful(from = bracket, to = filter, verb = "holds")
    }

private fun FunctionEdge.short(): String = "${from.name} $verb ${to.name}"

private fun TrimmingAnalysis.names(): List<String> = candidates.map { it.component.name }

private fun TrimmingAnalysis.candidate(name: String): TrimmingCandidate =
    candidates.single {
        it.component.name == name
    }

private fun TrimmingCandidate.carriers(): List<Pair<String, CarrierBasis>> =
    functionsToReassign.single().possibleCarriers.map { it.component.name to it.basis }

private val EXPECTED_TEXT =
    """
    Trimming analysis: 4 candidates, 1 kept
    Questions to answer, not decisions. Each candidate is examined on its own.
    Kept: Water

    1. Filter (2 flawed functions: 1 harmful, 1 insufficient)
       Needs a new carrier:
         Filter --cleans--> Water [insufficient]
           A: Water is kept. Is "cleans Water" no longer needed all the same?
           B: Can Water take over "cleans" on itself?
           C: Can another remaining component take over "cleans Water"?
              - Pump (already acts on Water)
              - Valve (already acts on Water)
       Falls away with it:
         Filter --slows--> Water [harmful]
         Bracket --holds--> Filter [useful]

    2. Pump (0 flawed functions)
       Needs a new carrier:
         Pump --moves--> Water [useful]
           A: Water is kept. Is "moves Water" no longer needed all the same?
           B: Can Water take over "moves" on itself?
           C: Can another remaining component take over "moves Water"?
              - Filter (already acts on Water)
              - Valve (already acts on Water)

    3. Valve (0 flawed functions)
       Needs a new carrier:
         Valve --stops--> Water [useful]
           A: Water is kept. Is "stops Water" no longer needed all the same?
           B: Can Water take over "stops" on itself?
           C: Can another remaining component take over "stops Water"?
              - Pump (already acts on Water)
              - Filter (already acts on Water)

    4. Bracket (0 flawed functions)
       Needs a new carrier:
         Bracket --holds--> Filter [useful]
           A: Is "holds Filter" no longer needed, for example because Filter is removed too?
           B: Can Filter take over "holds" on itself?
           C: Can another remaining component take over "holds Filter"?
              - no hint in the model; other components, also from outside the model, may do
    """.trimIndent()

class TrimmingAnalysisTest :
    StringSpec({
        "the example model gives the ranked candidates, their functions and carriers, and the report" {
            val analysis = purifier().trimmingAnalysis(keep = setOf("Water"))

            analysis.kept shouldContainExactly listOf(Component("Water"))
            analysis.names() shouldContainExactly listOf("Filter", "Pump", "Valve", "Bracket")
            val filter = analysis.candidate("Filter")
            filter.flawedFunctions.map { it.short() } shouldContainExactly
                listOf("Filter cleans Water", "Filter slows Water")
            filter.functionsToReassign.map { it.function.short() } shouldContainExactly listOf("Filter cleans Water")
            filter.disappearingFunctions.map { it.short() } shouldContainExactly
                listOf("Filter slows Water", "Bracket holds Filter")
            filter.carriers() shouldContainExactly
                listOf("Pump" to CarrierBasis.ACTS_ON_OBJECT, "Valve" to CarrierBasis.ACTS_ON_OBJECT)
            analysis.candidate("Bracket").carriers().shouldBeEmpty()
            analysis.toText() shouldBe EXPECTED_TEXT
        }

        "useful, insufficient and excessive functions need a carrier, harmful ones do not" {
            val analysis =
                functionModel {
                    val a = component("a")
                    useful(a, component("u"), "v")
                    insufficient(a, component("i"), "v")
                    excessive(a, component("e"), "v")
                    harmful(a, component("h"), "v")
                }.trimmingAnalysis()
            val a = analysis.candidate("a")
            a.functionsToReassign.map { it.function.to.name } shouldContainExactly listOf("u", "i", "e")
            a.disappearingFunctions.map { it.to.name } shouldContainExactly listOf("h")
            a.flawedFunctions.map { it.to.name } shouldContainExactly listOf("i", "e", "h")
        }

        "more flawed functions rank first" {
            val analysis =
                functionModel {
                    val x = component("x")
                    insufficient(component("one"), x, "v")
                    val two = component("two")
                    harmful(two, x, "v")
                    excessive(two, x, "w")
                }.trimmingAnalysis(keep = setOf("x"))
            analysis.names() shouldContainExactly listOf("two", "one")
        }

        "with equal flaws, fewer functions that need a carrier rank first" {
            val analysis =
                functionModel {
                    val x = component("x")
                    val many = component("many")
                    useful(many, x, "v")
                    useful(many, x, "w")
                    useful(component("few"), x, "v")
                }.trimmingAnalysis(keep = setOf("x"))
            analysis.names() shouldContainExactly listOf("few", "many")
        }

        "a tie keeps the model order, and incoming flaws do not change the rank" {
            val analysis =
                functionModel {
                    val first = component("first")
                    val victim = component("victim")
                    val source = component("source")
                    harmful(source, victim, "v")
                    insufficient(source, victim, "w")
                    useful(first, source, "v")
                    useful(victim, source, "u")
                }.trimmingAnalysis()
            analysis.names() shouldContainExactly listOf("source", "first", "victim")
        }

        "carriers are ordered by basis, the strongest basis wins, then model order" {
            val analysis =
                functionModel {
                    val candidate = component("candidate")
                    val target = component("target")
                    val elsewhere = component("elsewhere")
                    val acts = component("acts")
                    val harms = component("harms")
                    val same = component("same")
                    useful(candidate, target, "Cools ")
                    useful(elsewhere, component("other"), "cools")
                    useful(acts, target, "holds")
                    harmful(harms, target, "cools")
                    useful(same, target, "heats")
                    useful(same, target, "  COOLS")
                    harmful(component("harmsElsewhere"), component("other"), "cools")
                    useful(target, candidate, "cools")
                }.trimmingAnalysis()
            analysis.candidate("candidate").carriers() shouldContainExactly
                listOf(
                    "same" to CarrierBasis.PERFORMS_SAME_FUNCTION,
                    "acts" to CarrierBasis.ACTS_ON_OBJECT,
                    "harms" to CarrierBasis.ACTS_ON_OBJECT,
                    "elsewhere" to CarrierBasis.PERFORMS_SAME_VERB_ELSEWHERE,
                )
        }

        "rule A reads differently for a kept object; every function has the questions A, B and C" {
            val model = functionModel { useful(component("a"), component("b"), "holds") }
            val kept =
                model
                    .trimmingAnalysis(keep = setOf("b"))
                    .candidate("a")
                    .functionsToReassign
                    .single()
            val open =
                model
                    .trimmingAnalysis()
                    .candidate("a")
                    .functionsToReassign
                    .single()

            kept.questions.map { it.rule } shouldContainExactly TrimmingRule.entries
            kept.questions.map { it.rule.letter } shouldContainExactly listOf("A", "B", "C")
            kept.questions[0].text shouldBe "b is kept. Is \"holds b\" no longer needed all the same?"
            open.questions[0].text shouldBe
                "Is \"holds b\" no longer needed, for example because b is removed too?"
        }

        "a self-loop needs no carrier, a harmful one counts as a flaw and is listed once" {
            val analysis =
                functionModel {
                    val a = component("a")
                    useful(a, a, "cleans")
                    harmful(a, a, "heats")
                }.trimmingAnalysis()
            val a = analysis.candidates.single()
            a.functionsToReassign.shouldBeEmpty()
            a.flawedFunctions.map { it.verb } shouldContainExactly listOf("heats")
            a.disappearingFunctions.map { it.verb } shouldContainExactly listOf("cleans", "heats")
        }

        "a kept component is no candidate but can be a carrier" {
            val analysis =
                functionModel {
                    val x = component("x")
                    useful(component("a"), x, "v")
                    useful(component("product"), x, "v")
                }.trimmingAnalysis(keep = setOf("product", "x"))
            analysis.names() shouldContainExactly listOf("a")
            analysis.kept.map { it.name } shouldContainExactly listOf("x", "product")
            analysis.candidate("a").carriers() shouldContainExactly
                listOf("product" to CarrierBasis.PERFORMS_SAME_FUNCTION)
        }

        "an unknown name in keep throws with a shortened echo" {
            val model = functionModel { component("Product") }
            shouldThrow<IllegalArgumentException> { model.trimmingAnalysis(keep = setOf("product")) }
            val message =
                shouldThrow<IllegalArgumentException> { model.trimmingAnalysis(keep = setOf("z".repeat(500))) }
                    .message!!
            message shouldContain "z".repeat(64) + "..."
            message shouldNotContain "z".repeat(65)
        }

        "keeping everything gives no candidates" {
            val model = purifier()
            val analysis = model.trimmingAnalysis(keep = model.components.map { it.name }.toSet())
            analysis.candidates.shouldBeEmpty()
            analysis.toText() shouldContain "Trimming analysis: 0 candidates, 5 kept"
        }

        "a component that only appears in an edge is a candidate and valid in keep" {
            val edge = FunctionEdge(Component("a"), Component("b"), FunctionQuality.USEFUL, "v")
            val model = FunctionModel(listOf(Component("c")), listOf(edge))
            model.trimmingAnalysis().names() shouldContainExactly listOf("c", "b", "a")
            model.trimmingAnalysis(keep = setOf("b")).kept shouldContainExactly listOf(Component("b"))
        }

        "identical edges count once, the same verb with another quality stays separate" {
            val analysis =
                functionModel {
                    val a = component("a")
                    val b = component("b")
                    insufficient(a, b, "v")
                    insufficient(a, b, "v")
                    excessive(a, b, "v")
                }.trimmingAnalysis(keep = setOf("b"))
            val a = analysis.candidates.single()
            a.flawedFunctions shouldHaveSize 2
            a.functionsToReassign shouldHaveSize 2
        }

        "an empty model gives no candidates and no warning about the target product" {
            functionModel { }.trimmingAnalysis().toText() shouldBe
                "Trimming analysis: 0 candidates, 0 kept\n" +
                "Questions to answer, not decisions. Each candidate is examined on its own."
        }

        "a component without a useful function is flagged, and an empty keep is warned about" {
            val text = functionModel { component("Product") }.trimmingAnalysis().toText()
            text shouldContain "Trimming analysis: 1 candidate, 0 kept"
            text shouldContain "Nothing is marked as kept, so the target product may be listed too."
            text shouldContain
                "No useful function on another component is recorded. " +
                "Check whether this is the target product or the model is incomplete."
        }

        "line breaks in names and verbs add no lines to the report or the questions" {
            val plain = functionModel { useful(component("a b"), component("c d"), "e f") }
            val broken = functionModel { useful(component("a\nb"), component("c\r\nd"), "e\rf") }
            val analysis = broken.trimmingAnalysis()

            analysis.toText() shouldBe plain.trimmingAnalysis().toText()
            val function = analysis.candidate("a\nb").functionsToReassign.single()
            function.questions.forEach { it.text shouldNotContain "\n" }
            function.function.verb shouldBe "e\rf"
        }

        "more than ten carriers are cut in the text, not in the data" {
            val analysis =
                functionModel {
                    val x = component("x")
                    repeat(13) { useful(component("c$it"), x, "v") }
                }.trimmingAnalysis(keep = setOf("x"))
            val first = analysis.candidate("c0")
            first.functionsToReassign.single().possibleCarriers shouldHaveSize 12
            val section = analysis.toText().substringAfter("\n1. ").substringBefore("\n2. ")
            section shouldContain "- c10 (already performs \"v\" on x)"
            section shouldNotContain "- c11 ("
            section shouldContain "... (2 more)"
        }

        "two calls give equal results and leave the model unchanged" {
            val model = purifier()
            val copy = model.copy(components = model.components.toList(), edges = model.edges.toList())
            model.trimmingAnalysis(setOf("Water")) shouldBe model.trimmingAnalysis(setOf("Water"))
            model shouldBe copy
        }

        "toString is the text report" {
            val analysis = purifier().trimmingAnalysis(keep = setOf("Water"))
            analysis.toString() shouldBe analysis.toText()
        }
    })
