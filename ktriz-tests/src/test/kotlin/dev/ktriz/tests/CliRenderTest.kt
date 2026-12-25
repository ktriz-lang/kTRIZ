package dev.ktriz.tests

import dev.ktriz.cli.CliCommand
import dev.ktriz.cli.USAGE_TEXT
import dev.ktriz.cli.resolveCommand
import dev.ktriz.function.Component
import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.FunctionQuality
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.mcp.tools.buildFunctionModelHandler
import dev.ktriz.mcp.tools.buildPhysicalContradictionHandler
import dev.ktriz.mcp.tools.buildSuFieldHandler
import dev.ktriz.render.kuml.renderSvg
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.File
import java.util.concurrent.TimeUnit

private val component = Component("Kühlmittel <script>alert(1)</script> & Öl")

private val functionModel =
    FunctionModel(
        listOf(component, Component("Motor")),
        listOf(FunctionEdge(component, Component("Motor"), FunctionQuality.USEFUL, "kühlt")),
    )

private val suField =
    SuField.of(
        Component("Werkstück"),
        Component("Tool"),
        FieldType.MECHANICAL,
        SuFieldQuality.COMPLETE,
    )

private fun modelFile(content: String): File =
    File.createTempFile("model", ".json").apply {
        deleteOnExit()
        writeText(content)
    }

private fun modelFile(document: ModelDocument) = modelFile(KtrizModelJson.encode(document).toString())

private fun JsonObject.model() = KtrizModelJson.decode(getValue("model").toString())

@Isolate
class CliRenderTest :
    StringSpec({
        "render parses exactly one path and no option" {
            resolveCommand(arrayOf("render", "m.json")) shouldBe CliCommand.Render("m.json")
            listOf(
                arrayOf("render"),
                arrayOf("render", "a", "b"),
                arrayOf("render", "a", "--output", "json"),
            ).forEach { resolveCommand(it).shouldBeInstanceOf<CliCommand.UsageError>() }
            USAGE_TEXT shouldContain "ktriz render"
        }

        "the SVG equals renderSvg() for a function model and a Su-Field, with names escaped" {
            val function = cli("render", modelFile(ModelDocument.OfFunctionModel(functionModel)).path)
            function.exitCode shouldBe 0
            function.out shouldBe functionModel.renderSvg()
            function.out shouldNotContain "<script>"
            function.out shouldContain "&lt;script&gt;"
            function.out shouldContain "&amp;"

            val su = cli("render", modelFile(ModelDocument.OfSuField(suField)).path)
            su.exitCode shouldBe 0
            su.out shouldBe suField.renderSvg()
        }

        "errors go to stderr with exit 1 and an empty stdout" {
            val contradiction =
                """{"format":"ktriz-model","version":1,"kind":"contradiction",""" +
                    """"improving":"SPEED","worsening":"STRENGTH"}"""
            val script = tempScript("error(\"ran\")\n")
            listOf(
                "/nonexistent/model.json",
                "https://example.invalid/model.json",
                System.getProperty("java.io.tmpdir"),
                modelFile("{").path,
                modelFile(" ".repeat(KtrizModelJson.MAX_DOCUMENT_BYTES + 1)).path,
                modelFile(contradiction).path,
                script.path,
            ).forEach { path ->
                val result = cli("render", path)
                result.exitCode shouldBe 1
                result.out shouldBe ""
                result.err shouldContain "error: "
                result.err shouldNotContain "\tat "
            }
            cli("render", modelFile(contradiction).path).err shouldContain "cannot be rendered"
        }

        "a real process writes the SVG as UTF-8 bytes" {
            val out = File.createTempFile("ktriz-svg", ".svg").apply { deleteOnExit() }
            val process =
                ProcessBuilder(
                    File(System.getProperty("java.home"), "bin/java").path,
                    "-Dfile.encoding=US-ASCII",
                    "-Dstdout.encoding=US-ASCII",
                    "-Djava.awt.headless=true",
                    "-cp",
                    System.getProperty("java.class.path"),
                    "dev.ktriz.cli.MainKt",
                    "render",
                    modelFile(ModelDocument.OfSuField(suField)).absolutePath,
                ).redirectOutput(out).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            process.waitFor(3, TimeUnit.MINUTES) shouldBe true
            process.exitValue() shouldBe 0
            out.readText(Charsets.UTF_8) shouldContain "Werkstück"
        }

        "the build tools return a decodable model" {
            val function =
                buildFunctionModelHandler(
                    buildJsonObject {
                        putJsonArray("edges") {
                            addJsonObject {
                                put("from", "A")
                                put("to", "B")
                                put("quality", "useful")
                                put("verb", "v")
                            }
                        }
                    },
                ).structuredContent!!
            function.keys shouldBe setOf("components", "edges", "kotlin", "model")
            function
                .model()
                .shouldBeInstanceOf<ModelDocument.OfFunctionModel>()
                .value.components.size shouldBe 2

            val su =
                buildSuFieldHandler(
                    buildJsonObject {
                        put("s1", "A")
                        put("quality", "incomplete")
                    },
                ).structuredContent!!
            su.keys shouldBe setOf("s1", "s2", "fieldType", "quality", "kotlin", "model")
            su.model().shouldBeInstanceOf<ModelDocument.OfSuField>()

            val physical =
                buildPhysicalContradictionHandler(
                    buildJsonObject {
                        put("element", "e")
                        put("property", "p")
                        put("state", "a")
                        put("oppositeState", "b")
                    },
                ).structuredContent!!
            physical.model().shouldBeInstanceOf<ModelDocument.OfPhysicalContradiction>()
        }

        "build_function_model exports its largest result, 1200 components" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        putJsonArray("components") { repeat(200) { add("c$it") } }
                        putJsonArray("edges") {
                            repeat(500) {
                                addJsonObject {
                                    put("from", "f$it")
                                    put("to", "t$it")
                                    put("quality", "useful")
                                    put("verb", "v")
                                }
                            }
                        }
                    },
                ).structuredContent!!
            result.getValue("components").jsonArray.size shouldBe 1_200
            result
                .model()
                .shouldBeInstanceOf<ModelDocument.OfFunctionModel>()
                .value.components.size shouldBe 1_200
        }

        "a text the format cannot carry omits the model but keeps the result" {
            val result =
                buildSuFieldHandler(
                    buildJsonObject {
                        put("s1", "\uD800")
                        put("quality", "incomplete")
                    },
                )
            result.isError shouldBe null
            result.structuredContent!!.containsKey("model") shouldBe false
            result.structuredContent!!.containsKey("modelOmitted") shouldBe true
        }
    })
