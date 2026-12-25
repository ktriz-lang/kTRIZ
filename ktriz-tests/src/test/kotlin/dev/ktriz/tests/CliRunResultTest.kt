package dev.ktriz.tests

import dev.ktriz.analysis.toMarkdown
import dev.ktriz.analysis.toText
import dev.ktriz.analysis.trizAnalysis
import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.cause.causeChain
import dev.ktriz.cli.MAX_JSON_RETURN_VALUE_CHARS
import dev.ktriz.cli.errorJson
import dev.ktriz.cli.renderReturnValue
import dev.ktriz.cli.successJson
import dev.ktriz.cli.trackingStdout
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.contradiction
import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.function.Component
import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.FunctionQuality
import dev.ktriz.function.functionModel
import dev.ktriz.function.trimmingAnalysis
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.script.KtrizScriptOutcome
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolution
import dev.ktriz.sufield.StandardSolutionClass
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import dev.ktriz.sufield.incompleteSuField
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val PRINCIPLE_LIST_TYPE = "kotlin.collections.List<dev.ktriz.core.InventivePrinciple>"

private fun render(
    value: Any?,
    type: String = "Any",
): String = renderReturnValue(value, type, 10_000).text

private fun success(
    value: Any?,
    stdout: String = "",
    type: String? = "kotlin.Any",
) = KtrizScriptOutcome.Success(value, type, stdout)

private const val ANALYSIS_SCRIPT =
    "trizAnalysis(title = \"Bracket\", description = \"Too heavy.\") { idea(title = \"Ribs\") }\n"

@Isolate
class CliRunResultTest :
    StringSpec({
        "a contradiction shows both parameters and the principles" {
            val text =
                render(
                    contradiction(
                        improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                        worsening = EngineeringParameter.STRENGTH,
                    ),
                )
            text shouldContain "Improving: #1  Weight of moving object"
            text shouldContain "Worsening: #14  Strength"
            text shouldContain "  #28  Mechanics substitution"
        }

        "a principle list has one line per principle and an empty matrix cell is explained" {
            render(listOf(InventivePrinciple.MECHANICS_SUBSTITUTION), PRINCIPLE_LIST_TYPE) shouldBe
                "  #28  Mechanics substitution"
            render(emptyList<Any>(), PRINCIPLE_LIST_TYPE) shouldBe
                "No recommendation: the classical contradiction matrix leaves this cell empty."
            render(emptyList<Any>(), "kotlin.collections.List<kotlin.String>") shouldBe "[]"
        }

        "a function model lists components and edges" {
            val model =
                functionModel {
                    val engine = component("Engine")
                    val coolant = component("Coolant")
                    useful(from = coolant, to = engine, verb = "cools")
                }
            val text = render(model)
            text shouldContain "Function model: 2 components, 1 function"
            text shouldContain "  Coolant --cools--> Engine [useful]"
        }

        "a trimming analysis shows its report, and in JSON is a returnValue without model or report" {
            val analysis =
                functionModel { useful(component("Pump"), component("Water"), "moves") }
                    .trimmingAnalysis(keep = setOf("Water"))
            render(analysis) shouldBe analysis.toText()

            val json = successJson(success(analysis))
            json.keys shouldBe setOf("status", "returnType", "stdout", "returnValue")
            json.getValue("returnValue").jsonPrimitive.content shouldBe analysis.toText()
        }

        "a cause chain and its analysis show the same report, and in JSON are a returnValue only" {
            val chain = causeChain("Leak") { only(rootCause("Seal is worn", end = ChainEnd.OPEN)) }
            val report = chain.causeAnalysis().toText()
            listOf(chain, chain.causeAnalysis()).forEach { value ->
                render(value) shouldBe report
                val json = successJson(success(value))
                json.keys shouldBe setOf("status", "returnType", "stdout", "returnValue")
                json.getValue("returnValue").jsonPrimitive.content shouldBe report
            }
        }

        "chain and double models show their actions; in JSON they are a returnValue without model" {
            val chain =
                chainSuField(
                    s1 = "a",
                    s2 = "b",
                    s3 = "c",
                    field1 = FieldType.MECHANICAL,
                    quality1 = ActionQuality.INSUFFICIENT,
                    field2 = FieldType.THERMAL,
                    quality2 = ActionQuality.HARMFUL,
                )
            val double =
                doubleSuField(
                    s1 = "a",
                    s2 = "b",
                    field1 = FieldType.MECHANICAL,
                    quality1 = ActionQuality.COMPLETE,
                    field2 = FieldType.THERMAL,
                    quality2 = ActionQuality.EXCESSIVE,
                )
            render(chain) shouldBe
                "Chain Su-Field model\n  S1: a\n  S2: b\n  S3: c\n" +
                "  S2 acts on S1 through F1 (Mechanical): insufficient\n" +
                "  S3 acts on S2 through F2 (Thermal): harmful"
            render(double) shouldBe
                "Double Su-Field model\n  S1: a\n  S2: b\n" +
                "  S2 acts on S1 through F1 (Mechanical): complete\n" +
                "  S2 acts on S1 through F2 (Thermal): excessive"
            listOf(chain, double).forEach { value ->
                val json = successJson(success(value))
                json.keys shouldBe setOf("status", "returnType", "stdout", "returnValue")
                json.getValue("returnValue").jsonPrimitive.content shouldBe render(value)
            }

            val analysis =
                trizAnalysis(title = "T", description = "D") {
                    add(chain)
                    add(double)
                }
            val json = successJson(success(analysis))
            json.getValue("report").jsonPrimitive.content shouldContain "### Chain Su-Field model 1"
        }

        "a Su-Field shows quality, substances and field, with a dash for missing parts" {
            val incomplete =
                incompleteSuField(s1 = "Part")
            render(incomplete) shouldBe "Su-Field (incomplete)\n  S1: Part\n  S2: -\n  Field: -"
        }

        "a physical contradiction shows element, property, states and separation" {
            val problem =
                physicalContradiction(
                    element = "Wing",
                    property = "area",
                    state = "large",
                    stateBecause = "lift",
                    oppositeState = "small",
                    separation = SeparationPrinciple.IN_TIME,
                )
            val text = render(problem)
            text shouldContain "element: Wing"
            text shouldContain "state: large (because: lift)"
            text shouldContain "opposite state: small"
            text shouldContain "separation: Separation in time"
        }

        "catalogue enums are readable, alone and as list elements" {
            render(EngineeringParameter.STRENGTH) shouldBe "#14  Strength"
            render(InventivePrinciple.SEGMENTATION) shouldBe "#1  Segmentation"
            render(FieldType.THERMAL) shouldBe "#2  Thermal (Th)"
            render(SeparationPrinciple.IN_SPACE) shouldBe "#1  Separation in space"
            render(StandardSolutionClass.DEVELOPMENT) shouldBe "#2  Development of Su-Fields"
            render(StandardSolution.entries.first()) shouldContain "1.1.1  "
            render(EvolutionLaw.COMPLETENESS_OF_PARTS) shouldBe "#1  Law of completeness of parts (Statics)"
            render(listOf(EngineeringParameter.FORCE, EngineeringParameter.SHAPE)) shouldBe
                "  #10  Force\n  #12  Shape"
        }

        "strings stay unchanged, null and other values use toString" {
            render("<svg/>\n") shouldBe "<svg/>\n"
            render(null) shouldBe "null"
            render(42) shouldBe "42"
            render(intArrayOf(1, 2)) shouldBe "  1\n  2"
            render(mapOf("a" to 1)) shouldBe "  a = 1"
        }

        "a failing, recursive or printing toString never breaks the caller or stdout" {
            val failing =
                object {
                    override fun toString(): String = error("secret")
                }
            render(failing) shouldBe "<could not render the value: IllegalStateException>"

            val recursive =
                object {
                    override fun toString(): String = "$this"
                }
            render(recursive) shouldBe "<could not render the value: StackOverflowError>"

            val selfContaining = mutableListOf<Any>()
            selfContaining.add(selfContaining)
            renderReturnValue(selfContaining, "Any", 1_000).text.length shouldBe 1_000

            val printing =
                object {
                    override fun toString(): String {
                        println("noise")
                        return "value"
                    }
                }
            val (text, out, err) = captured { render(printing) }
            text shouldBe "value"
            out shouldBe ""
            err shouldContain "noise"
        }

        "a huge value is cut without splitting a surrogate pair, and huge collections are capped" {
            val cut = renderReturnValue("a".repeat(9) + "😀", "kotlin.String", 10)
            cut.text shouldBe "a".repeat(9)
            cut.truncated shouldBe true
            render(List(1500) { 1 }) shouldContain "... (500 more entries)"
        }

        "the JSON return value is capped and flagged" {
            val json = successJson(success("x".repeat(MAX_JSON_RETURN_VALUE_CHARS + 1)))
            json["returnValue"]!!.jsonPrimitive.content.length shouldBe MAX_JSON_RETURN_VALUE_CHARS
            json["returnValueTruncated"]!!.jsonPrimitive.boolean shouldBe true
        }

        "with more than 4 MiB of stdout the return value is left out" {
            val json = successJson(success("x", stdout = "y".repeat(4 * 1024 * 1024 + 1)))
            json["returnValue"] shouldBe JsonNull
            json["returnValueTruncated"]!!.jsonPrimitive.boolean shouldBe true
        }

        "a toString that throws a NotImplementedError does not escape" {
            val unfinished =
                object {
                    override fun toString(): String = TODO()
                }
            render(unfinished) shouldBe "<could not render the value: NotImplementedError>"
        }

        "a huge runtime error message is cut and flagged; normal results carry no truncation flags" {
            val long = KtrizScriptOutcome.RuntimeError("x".repeat(100_000), "E", "out")
            val json = errorJson(long)
            json["message"]!!.jsonPrimitive.content.length shouldBe 65_536
            json["messageTruncated"]!!.jsonPrimitive.boolean shouldBe true
            json.containsKey("stdoutTruncated") shouldBe false

            val short = errorJson(KtrizScriptOutcome.RuntimeError("m", "E", "out"))
            short.containsKey("messageTruncated") shouldBe false
            successJson(success("v", stdout = "out")).containsKey("stdoutTruncated") shouldBe false
        }

        "a capture cut is flagged in both documents" {
            val cutSuccess = KtrizScriptOutcome.Success(null, null, "a", stdoutTruncated = true)
            successJson(cutSuccess)["stdoutTruncated"]!!.jsonPrimitive.boolean shouldBe true
            val cutError = KtrizScriptOutcome.RuntimeError("m", "E", "a", stdoutTruncated = true)
            errorJson(cutError)["stdoutTruncated"]!!.jsonPrimitive.boolean shouldBe true
        }

        "a Kotlin null is a JSON null and Unit adds no field" {
            successJson(success(null))["returnValue"] shouldBe JsonNull
            successJson(success(null, type = null)).containsKey("returnValue") shouldBe false
        }

        "text mode shows the return value when the script printed nothing" {
            val result = cli("run", tempScript("EngineeringParameter.STRENGTH\n").path)
            result.exitCode shouldBe 0
            result.out.trim() shouldBe "#14  Strength"
        }

        "text mode adds nothing when the script printed, even via System.out.write or an empty line" {
            cli("run", tempScript("print(\"hello\"); 42\n").path).out shouldBe "hello"
            cli("run", tempScript("System.out.write(\"raw\".toByteArray()); 42\n").path).out shouldBe "raw"
            cli("run", tempScript("println(\"\"); 42\n").path).out shouldNotContain "42"
        }

        "an empty print counts as nothing, and a Unit script gets a hint on stderr" {
            val result = cli("run", tempScript("print(\"\")\n").path)
            result.exitCode shouldBe 0
            result.out shouldBe ""
            result.err shouldContain "printed nothing and returned no value"
        }

        "stdout is restored after a script or block threw" {
            val before = System.out
            cli("run", tempScript("error(\"boom\")\n").path).err shouldContain "boom"
            System.out shouldBe before
            runCatching { trackingStdout { error("x") } }
            System.out shouldBe before
        }

        "JSON mode stays one document even when toString prints" {
            val script = "object { override fun toString(): String { println(\"noise\"); return \"v\" } }\n"
            val result = cli("run", tempScript(script).path, "--output", "json")
            val document = Json.parseToJsonElement(result.out).jsonObject
            document["returnValue"]!!.jsonPrimitive.content shouldBe "v"
        }

        "misspelt parameters get suggestions, other unresolved names do not" {
            val source =
                """
                val a = EngineeringParameter.STRENGHT
                val b = EngineeringParameter
                    .Gewicht
                foo()
                val c = InventivePrinciple.XXXX
                """.trimIndent()
            val result = cli("run", tempScript(source).path)
            result.exitCode shouldBe 1
            result.out shouldBe ""
            result.err shouldContain "Did you mean: STRENGTH (Strength / Festigkeit)?"
            result.err shouldContain "Did you mean: WEIGHT_OF_MOVING_OBJECT"
            result.err.split("Did you mean").size shouldBe 3

            val json = cli("run", tempScript(source).path, "--output", "json")
            json.out shouldContain "\"symbol\":\"STRENGTH\""
        }

        "a model return value is also exported as model; other values are not" {
            val a = Component("a")
            val values =
                listOf(
                    contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH),
                    physicalContradiction(element = "e", property = "p", state = "x", oppositeState = "y"),
                    FunctionModel(listOf(a), listOf(FunctionEdge(a, a, FunctionQuality.USEFUL, "v"))),
                    SuField.of(a, null, null, SuFieldQuality.INCOMPLETE),
                )
            values.forEach { value ->
                val json = successJson(success(value))
                KtrizModelJson.decode(json.getValue("model").toString()) shouldBe ModelDocument.of(value)
                json.keys shouldBe setOf("status", "returnType", "stdout", "model", "returnValue")
            }
            listOf("x", listOf(1), Unit, null).forEach { value ->
                val json = successJson(success(value))
                json.containsKey("model") shouldBe false
                json.containsKey("modelOmitted") shouldBe false
            }
        }

        "text mode shows the report of an analysis, unless the script printed" {
            val shown = cli("run", tempScript(ANALYSIS_SCRIPT).path)
            shown.exitCode shouldBe 0
            shown.out shouldContain "TRIZ analysis: Bracket"
            shown.out shouldContain "Solution ideas"

            val printed = cli("run", tempScript("println(\"own\")\n$ANALYSIS_SCRIPT").path)
            printed.out.trim() shouldBe "own"
        }

        "an analysis has returnValue and report in JSON, but no model" {
            val analysis = trizAnalysis(title = "t", description = "d")
            val json = successJson(success(analysis))
            json.keys shouldBe setOf("status", "returnType", "stdout", "report", "returnValue")
            json.getValue("report").jsonPrimitive.content shouldBe analysis.toMarkdown()
            json.getValue("returnValue").jsonPrimitive.content shouldBe analysis.toText()

            val model = functionModel { component("c") }
            listOf(
                model,
                contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH),
                "x",
                null,
            ).forEach { value ->
                val other = successJson(success(value))
                other.containsKey("report") shouldBe false
                other.containsKey("reportOmitted") shouldBe false
            }
        }

        "the report in JSON names the contradiction an idea answers, with the same keys" {
            val analysis =
                trizAnalysis(title = "t", description = "d") {
                    val speed =
                        add(
                            contradiction(
                                improving = EngineeringParameter.SPEED,
                                worsening = EngineeringParameter.STRENGTH,
                            ),
                        )
                    idea(title = "i", answers = speed)
                }
            val json = successJson(success(analysis))
            json.keys shouldBe setOf("status", "returnType", "stdout", "report", "returnValue")
            json.getValue("report").jsonPrimitive.content shouldContain "Answers: Technical contradiction 1"
        }

        "a huge report is omitted with a reason and the return value is cut" {
            // Backslashes: two characters in Markdown, four bytes in JSON.
            val names = List(1_000) { Component("\\".repeat(190) + it) }
            val edges = names.map { FunctionEdge(it, it, FunctionQuality.USEFUL, it.name) }
            val analysis =
                trizAnalysis(title = "t", description = "d", functionModel = FunctionModel(names, edges))
            val json = successJson(success(analysis, stdout = "\u0001".repeat(4 * 1024 * 1024)))
            json.containsKey("report") shouldBe false
            json.getValue("reportOmitted").jsonPrimitive.content shouldContain "larger than"
            json.getValue("returnValueTruncated").jsonPrimitive.boolean shouldBe true
            (json.toString().toByteArray().size < 8 * 1024 * 1024) shouldBe true
        }

        "a report that cannot be rendered does not fail the run or echo the script" {
            val throwing =
                object : AbstractList<Component>() {
                    override val size = 1

                    override fun get(index: Int): Component = error("secret")

                    override fun iterator(): Iterator<Component> = error("secret")
                }
            val analysis =
                trizAnalysis(title = "t", description = "d", functionModel = FunctionModel(throwing, emptyList()))
            val json = successJson(success(analysis))
            json.getValue("status").jsonPrimitive.content shouldBe "success"
            val reason = json.getValue("reportOmitted").jsonPrimitive.content
            reason shouldContain "could not be rendered"
            reason shouldNotContain "secret"
        }

        "a model that cannot be exported is omitted with a reason" {
            val a = Component("a")
            val undeclared =
                FunctionModel(listOf(a), listOf(FunctionEdge(a, Component("b"), FunctionQuality.USEFUL, "v")))
            val tooLarge = FunctionModel(List(1_200) { Component("\u0001".repeat(195) + it) }, emptyList())
            val endless =
                object : AbstractList<Component>() {
                    override val size = 1

                    override fun get(index: Int) = a

                    override fun iterator() =
                        object : Iterator<Component> {
                            var n = 0

                            override fun hasNext() = true

                            override fun next(): Component {
                                println("printed by the iterator")
                                return Component("c${n++}")
                            }
                        }
                }
            val throwing =
                object : AbstractList<Component>() {
                    override val size = 1

                    override fun get(index: Int) = a

                    override fun iterator(): Iterator<Component> = error("secret")
                }
            val models =
                listOf(undeclared, tooLarge) +
                    listOf(endless, throwing).map { FunctionModel(it, emptyList()) }
            models.forEach { model ->
                val (json, out, _) = captured { successJson(success(model)) }
                out shouldBe ""
                json.containsKey("model") shouldBe false
                val reason = json.getValue("modelOmitted").jsonPrimitive.content
                reason shouldNotContain "secret"
                (reason.length <= 256) shouldBe true
                json.getValue("status").jsonPrimitive.content shouldBe "success"
            }
        }

        "the largest document with stdout, return value and model stays under 8 MiB" {
            val model = FunctionModel(List(800) { Component("\u0001".repeat(195) + it) }, emptyList())
            val json = successJson(success(model, stdout = "\u0001".repeat(4 * 1024 * 1024)))
            json.containsKey("model") shouldBe true
            json.containsKey("returnValue") shouldBe true
            (json.toString().toByteArray().size < 8 * 1024 * 1024) shouldBe true
        }
    })
