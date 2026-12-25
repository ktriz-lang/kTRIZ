package dev.ktriz.tests

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.contradiction
import dev.ktriz.function.Component
import dev.ktriz.function.FunctionEdge
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.FunctionQuality
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument
import dev.ktriz.json.ModelFormatException
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private fun roundTrip(document: ModelDocument) {
    val encoded = KtrizModelJson.encode(document).toString()
    KtrizModelJson.decode(encoded) shouldBe document
    KtrizModelJson.decode(encoded.toByteArray(Charsets.UTF_8)) shouldBe document
}

private const val HEAD = """{"format":"ktriz-model","version":1,"""

private fun functionModelText(
    components: String = """"A","B"""",
    edges: String = "",
) = """$HEAD"kind":"function_model","components":[$components],"edges":[$edges]}"""

private fun suFieldText(body: String) = """$HEAD"kind":"su_field",$body}"""

private fun edge(
    from: String = "A",
    to: String = "B",
    quality: String = "USEFUL",
    verb: String = "v",
) = """{"from":"$from","to":"$to","quality":"$quality","verb":"$verb"}"""

private fun names(count: Int) = (1..count).joinToString(",") { "\"c$it\"" }

private val hostile: List<Triple<String, String, String>> =
    listOf(
        Triple("not an object", "[1]", "$"),
        Triple("not JSON", "{", "$"),
        Triple("text after the document", functionModelText() + "x", "$"),
        Triple("byte order mark", "\uFEFF" + functionModelText(), "$"),
        Triple("a million brackets", "[".repeat(1_000_000), "$"),
        Triple("too large", " ".repeat(KtrizModelJson.MAX_DOCUMENT_BYTES) + functionModelText(), "$"),
        Triple("missing format", """{"version":1,"kind":"su_field"}""", "format"),
        Triple("wrong format", """{"format":"other","version":1}""", "format"),
        Triple("version 2", """{"format":"ktriz-model","version":2,"kind":"x","new":1}""", "version"),
        Triple("version as string", """{"format":"ktriz-model","version":"1"}""", "version"),
        Triple("version 1.0", """{"format":"ktriz-model","version":1.0}""", "version"),
        Triple("version null", """{"format":"ktriz-model","version":null}""", "version"),
        Triple("unknown kind", """$HEAD"kind":"poem"}""", "kind"),
        Triple("unknown field", suFieldText(""""s1":"a","quality":"INCOMPLETE","x":1"""), "x"),
        Triple("unknown edge field", functionModelText(edges = edge().dropLast(1) + ""","w":1}"""), "edges[0].w"),
        Triple("duplicate key", suFieldText(""""s1":"a","s1":"b","quality":"INCOMPLETE""""), "s1"),
        Triple("duplicate edge key", functionModelText(edges = edge().dropLast(1) + ""","to":"A"}"""), "edges[0].to"),
        Triple("escaped key", suFieldText(""""s1":"a","s\u0031":"b","quality":"INCOMPLETE""""), """s\u0031"""),
        Triple("null", suFieldText(""""s1":"a","s2":null,"quality":"INCOMPLETE""""), "s2"),
        Triple("number for string", suFieldText(""""s1":5,"quality":"INCOMPLETE""""), "s1"),
        Triple("unquoted literal", suFieldText(""""s1":abc,"quality":"INCOMPLETE""""), "s1"),
        Triple("lowercase enum", suFieldText(""""s1":"a","quality":"incomplete""""), "quality"),
        Triple("missing field", suFieldText(""""s1":"a""""), "quality"),
        Triple("duplicate component", functionModelText(components = """"A","A""""), "components[1]"),
        Triple("undeclared endpoint", functionModelText(edges = edge(to = "C")), "edges[0].to"),
        Triple("too many components", functionModelText(components = names(1_201)), "components"),
        Triple(
            "too many edges",
            functionModelText(edges = List(501) { edge() }.joinToString(",")),
            "edges",
        ),
        Triple("name too long", functionModelText(components = "\"${"a".repeat(201)}\""), "components[0]"),
        Triple("blank name", functionModelText(components = "\"  \""), "components[0]"),
        Triple("blank verb", functionModelText(edges = edge(verb = " ")), "edges[0].verb"),
        Triple("unpaired surrogate", functionModelText(components = "\"\\ud800\""), "components[0]"),
        Triple(
            "improving == worsening",
            """$HEAD"kind":"contradiction","improving":"SPEED","worsening":"SPEED"}""",
            "worsening",
        ),
        Triple("su-field contradiction", suFieldText(""""s1":"a","quality":"COMPLETE""""), "quality"),
        Triple(
            "same states",
            """$HEAD"kind":"physical_contradiction","element":"e","property":"p","state":"a","oppositeState":"A"}""",
            "oppositeState",
        ),
        Triple(
            "blank property",
            """$HEAD"kind":"physical_contradiction","element":"e","property":" ","state":"a","oppositeState":"b"}""",
            "property",
        ),
    )

class KtrizModelJsonTest :
    FunSpec({
        test("chain and double Su-Field models are no ktriz-model documents") {
            val chain =
                chainSuField(
                    s1 = "a",
                    s2 = "b",
                    s3 = "c",
                    field1 = FieldType.MECHANICAL,
                    quality1 = ActionQuality.COMPLETE,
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
                    quality2 = ActionQuality.HARMFUL,
                )
            ModelDocument.of(chain) shouldBe null
            ModelDocument.of(double) shouldBe null
        }

        test("golden documents of version 1") {
            val golden =
                mapOf(
                    """$HEAD"kind":"contradiction","improving":"SPEED","worsening":"STRENGTH"}""" to
                        ModelDocument.of(
                            contradiction(
                                improving = EngineeringParameter.SPEED,
                                worsening = EngineeringParameter.STRENGTH,
                            ),
                        ),
                    """$HEAD"kind":"physical_contradiction","element":"Landing gear","property":"Presence",""" +
                        """"state":"present","oppositeState":"absent","stateBecause":"Landung",""" +
                        """"oppositeStateBecause":"Widerstand","separation":"IN_TIME"}""" to
                        ModelDocument.of(
                            PhysicalContradiction(
                                Component("Landing gear"),
                                "Presence",
                                "present",
                                "absent",
                                "Landung",
                                "Widerstand",
                                SeparationPrinciple.IN_TIME,
                            ),
                        ),
                    functionModelText(""""Engine","Coolant"""", edge("Coolant", "Engine", "USEFUL", "cools")) to
                        ModelDocument.of(
                            FunctionModel(
                                listOf(Component("Engine"), Component("Coolant")),
                                listOf(
                                    FunctionEdge(
                                        Component("Coolant"),
                                        Component("Engine"),
                                        FunctionQuality.USEFUL,
                                        "cools",
                                    ),
                                ),
                            ),
                        ),
                    suFieldText(""""s1":"Workpiece","s2":"Tool","fieldType":"MECHANICAL","quality":"INSUFFICIENT"""") to
                        ModelDocument.of(
                            SuField.of(
                                Component("Workpiece"),
                                Component("Tool"),
                                FieldType.MECHANICAL,
                                SuFieldQuality.INSUFFICIENT,
                            ),
                        ),
                )
            golden.forEach { (text, document) ->
                KtrizModelJson.decode(text) shouldBe document
                KtrizModelJson.encode(document!!).toString() shouldBe text
            }
        }

        test("round trip of every enum value, optional fields, umlauts, self-loop and empty model") {
            EngineeringParameter.entries.zipWithNext().forEach { (a, b) ->
                roundTrip(ModelDocument.OfContradiction(contradiction(improving = a, worsening = b)))
            }
            (SeparationPrinciple.entries + null).forEach { separation ->
                roundTrip(
                    ModelDocument.OfPhysicalContradiction(
                        PhysicalContradiction(Component("Ä 🚀"), "p", "a", "b", separation = separation),
                    ),
                )
            }
            val a = Component("Kühlmittel \"x\" \\ \n")
            roundTrip(
                ModelDocument.OfFunctionModel(
                    FunctionModel(listOf(a), FunctionQuality.entries.map { FunctionEdge(a, a, it, "kühlt") }),
                ),
            )
            roundTrip(ModelDocument.OfFunctionModel(FunctionModel(emptyList(), emptyList())))
            roundTrip(ModelDocument.OfSuField(SuField.of(a, null, null, SuFieldQuality.INCOMPLETE)))
            FieldType.entries.forEach { field ->
                SuFieldQuality.entries.filter { it != SuFieldQuality.INCOMPLETE }.forEach { quality ->
                    roundTrip(ModelDocument.OfSuField(SuField.of(a, Component("b"), field, quality)))
                }
            }
        }

        test("the limits themselves are accepted") {
            KtrizModelJson.decode(functionModelText(components = names(1_200)))
            KtrizModelJson.decode(functionModelText(edges = List(500) { edge() }.joinToString(",")))
            KtrizModelJson.decode(functionModelText(components = "\"${"a".repeat(200)}\""))
        }

        hostile.forEach { (name, text, path) ->
            test("rejects $name") {
                shouldThrow<ModelFormatException> { KtrizModelJson.decode(text) }.path shouldBe path
            }
        }

        test("rejects invalid UTF-8 and echoes at most 64 characters") {
            val bytes = suFieldText(""""s1":"X","quality":"INCOMPLETE"""").toByteArray()
            bytes[bytes.indexOf('X'.code.toByte())] = 0xff.toByte()
            shouldThrow<ModelFormatException> { KtrizModelJson.decode(bytes) }.message!! shouldContain "UTF-8"

            val long = "z".repeat(200)
            listOf(
                suFieldText(""""s1":"a","s2":"$long","quality":"INCOMPLETE","fieldType":"MECHANICAL""""),
                suFieldText(""""s1":"a","quality":"$long""""),
                suFieldText(""""$long":1"""),
                functionModelText(edges = edge(to = long)),
            ).forEach { text ->
                val message = shouldThrow<ModelFormatException> { KtrizModelJson.decode(text) }.message!!
                message.contains("z".repeat(65)) shouldBe false
            }
        }

        test("export rejects what could not be read back") {
            val a = Component("a")
            val undeclared =
                FunctionModel(listOf(a), listOf(FunctionEdge(a, Component("b"), FunctionQuality.USEFUL, "v")))
            val duplicate = FunctionModel(listOf(a, Component("a")), emptyList())
            val surrogate = FunctionModel(listOf(Component("\uD800")), emptyList())
            listOf(undeclared, duplicate, surrogate, FunctionModel(List(1_201) { Component("c$it") }, emptyList()))
                .forEach {
                    shouldThrow<ModelFormatException> { KtrizModelJson.encode(ModelDocument.OfFunctionModel(it)) }
                }
        }

        test("an endless or throwing list iterator is read only up to the limit") {
            var reads = 0
            val endless =
                object : AbstractList<Component>() {
                    override val size = 1

                    override fun get(index: Int) = Component("a")

                    override fun iterator() =
                        object : Iterator<Component> {
                            override fun hasNext() = true

                            override fun next() = Component("c${reads++}")
                        }
                }
            shouldThrow<ModelFormatException> {
                KtrizModelJson.encode(ModelDocument.OfFunctionModel(FunctionModel(endless, emptyList())))
            }
            reads shouldBe 1_201

            val throwing =
                object : AbstractList<Component>() {
                    override val size = 1

                    override fun get(index: Int): Component = error("boom")
                }
            shouldThrow<IllegalStateException> {
                KtrizModelJson.encode(ModelDocument.OfFunctionModel(FunctionModel(throwing, emptyList())))
            }
        }

        test("other values have no document") {
            ModelDocument.of("x").shouldBeNull()
            ModelDocument.of(null).shouldBeNull()
        }
    })
