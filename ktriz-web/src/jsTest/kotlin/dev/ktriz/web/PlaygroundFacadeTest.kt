package dev.ktriz.web

import dev.ktriz.analysis.emptyCellNotice
import dev.ktriz.analysis.emptyCellQuestions
import dev.ktriz.core.ContradictionMatrix
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.contradiction
import dev.ktriz.core.label
import dev.ktriz.core.text
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.StandardSolutionClass
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val HEAD = """{"format":"ktriz-model","version":1,"kind":"""

private fun parse(answer: String): JsonObject = Json.parseToJsonElement(answer).jsonObject

private fun JsonElement.field(name: String): JsonElement = jsonObject.getValue(name)

private fun JsonElement.string(name: String): String = field(name).jsonPrimitive.content

private fun JsonElement.number(name: String): Int = field(name).jsonPrimitive.int

private fun JsonElement.objects(name: String): List<JsonObject> = field(name).jsonArray.map { it.jsonObject }

private fun JsonElement.strings(name: String): List<String> = field(name).jsonArray.map { it.jsonPrimitive.content }

private fun failed(
    code: String,
    answer: String,
): JsonObject {
    val json = parse(answer)
    assertEquals(setOf("ok", "error"), json.keys, answer)
    assertEquals(false, json.field("ok").jsonPrimitive.boolean, answer)
    val error = json.field("error").jsonObject
    assertEquals(code, error.string("code"), answer)
    assertTrue(error.string("message").length in 1..1_000, answer)
    return error
}

private fun succeeded(answer: String): JsonObject {
    val json = parse(answer)
    assertEquals(true, json.field("ok").jsonPrimitive.boolean, answer)
    return json
}

/** What a JavaScript caller can pass despite the TypeScript types. */
private fun notStrings(): List<dynamic> {
    val values: Array<dynamic> = js("[undefined, null, 1, true, {}, []]")
    return values.toList()
}

private fun notNumbers(): List<dynamic> {
    val values: Array<dynamic> = js("[undefined, null, '1', true, {}, []]")
    return values.toList()
}

class PlaygroundFacadeTest {
    @Test
    fun catalogHoldsTheLibraryCatalogues() {
        for (language in TextLanguage.entries) {
            val de = language == TextLanguage.DE
            val json = succeeded(catalog(language.code))
            assertEquals(
                setOf(
                    "ok",
                    "language",
                    "parameters",
                    "principles",
                    "separationPrinciples",
                    "standardSolutionClasses",
                ),
                json.keys,
            )
            assertEquals(language.code, json.string("language"))

            val parameters = json.objects("parameters")
            assertEquals((1..39).toList(), parameters.map { it.number("id") })
            for (item in parameters) {
                assertEquals(setOf("id", "symbol", "name"), item.keys)
                val parameter = EngineeringParameter.ofId(item.number("id"))
                assertEquals(parameter.name, item.string("symbol"))
                assertEquals(if (de) parameter.labelDe else parameter.labelEn, item.string("name"))
            }

            val principles = json.objects("principles")
            assertEquals((1..40).toList(), principles.map { it.number("id") })
            for (item in principles) {
                assertEquals(setOf("id", "symbol", "name", "summary", "actions", "examples"), item.keys)
                val principle = InventivePrinciple.ofId(item.number("id"))
                val text = principle.text(language)
                assertEquals(principle.name, item.string("symbol"))
                assertEquals(principle.label(language), item.string("name"))
                assertEquals(text.summary, item.string("summary"))
                assertEquals(text.actions, item.strings("actions"))
                assertEquals(text.examples, item.strings("examples"))
            }

            val separations = json.objects("separationPrinciples")
            assertEquals((1..4).toList(), separations.map { it.number("id") })
            for (item in separations) {
                assertEquals(setOf("id", "symbol", "name"), item.keys)
                val principle = SeparationPrinciple.ofId(item.number("id"))
                assertEquals(principle.name, item.string("symbol"))
                assertEquals(if (de) principle.labelDe else principle.labelEn, item.string("name"))
            }

            val classes = json.objects("standardSolutionClasses")
            assertEquals((1..5).toList(), classes.map { it.number("id") })
            assertEquals(76, classes.sumOf { it.number("solutionCount") })
            for (item in classes) {
                assertEquals(setOf("id", "symbol", "name", "description", "solutionCount"), item.keys)
                val solutionClass = StandardSolutionClass.ofId(item.number("id"))
                assertEquals(solutionClass.name, item.string("symbol"))
                assertEquals(if (de) solutionClass.labelDe else solutionClass.labelEn, item.string("name"))
                if (de) {
                    assertEquals(JsonNull, item.field("description"))
                } else {
                    assertEquals(solutionClass.description, item.string("description"))
                }
            }
        }
    }

    @Test
    fun catalogRejectsOtherLanguages() {
        for (language in listOf("fr", "", "EN", "de ", "__proto__")) failed("invalid_language", catalog(language))
        for (value in notStrings()) failed("invalid_input", catalog(value))
    }

    @Test
    fun lookupKeepsTheRankOrder() {
        for (language in TextLanguage.entries) {
            val json = succeeded(lookupMatrix(1.0, 14.0, language.code))
            assertEquals(setOf("ok", "language", "improving", "worsening", "empty", "principles"), json.keys)
            assertEquals(1, json.field("improving").number("id"))
            assertEquals("STRENGTH", json.field("worsening").string("symbol"))
            assertEquals(false, json.field("empty").jsonPrimitive.boolean)
            val principles = json.objects("principles")
            assertEquals(listOf(28, 27, 18, 40), principles.map { it.number("id") })
            assertEquals(listOf(1, 2, 3, 4), principles.map { it.number("rank") })
            for (item in principles) {
                assertEquals(setOf("rank", "id", "symbol", "name", "summary"), item.keys)
                val principle = InventivePrinciple.ofId(item.number("id"))
                assertEquals(principle.label(language), item.string("name"))
                assertEquals(principle.text(language).summary, item.string("summary"))
            }
        }
    }

    @Test
    fun lookupOfAnEmptyCell() {
        val (improving, worsening) =
            EngineeringParameter.entries
                .flatMap { a -> EngineeringParameter.entries.map { b -> a to b } }
                .first { (a, b) ->
                    a != b && ContradictionMatrix.lookup(contradiction(improving = a, worsening = b)).isEmpty()
                }
        for (language in TextLanguage.entries) {
            val json = succeeded(lookupMatrix(improving.id.toDouble(), worsening.id.toDouble(), language.code))
            assertEquals(true, json.field("empty").jsonPrimitive.boolean)
            assertTrue(json.objects("principles").isEmpty())
            assertEquals(emptyCellNotice(language), json.string("notice"))
            assertEquals(3, json.strings("followUpQuestions").size)
            assertEquals(emptyCellQuestions(language), json.strings("followUpQuestions"))
        }
        assertNotEquals(emptyCellNotice(TextLanguage.EN), emptyCellNotice(TextLanguage.DE))
    }

    @Test
    fun lookupRejectsBadInput() {
        val outOfRange =
            listOf(0.0, 40.0, -1.0, 1.5, 4_294_967_297.0, Double.NaN, Double.POSITIVE_INFINITY, -1e308)
        for (value in outOfRange) {
            failed("unknown_parameter", lookupMatrix(value, 2.0, "en"))
            failed("unknown_parameter", lookupMatrix(2.0, value, "en"))
        }
        for (value in notNumbers()) {
            failed("invalid_input", lookupMatrix(value, 2.0, "en"))
            failed("invalid_input", lookupMatrix(2.0, value, "en"))
        }
        for (value in notStrings()) failed("invalid_input", lookupMatrix(1.0, 2.0, value))
        failed("invalid_language", lookupMatrix(1.0, 2.0, "fr"))
        val self = failed("self_contradiction", lookupMatrix(3.0, 3.0, "de"))
        assertTrue("cannot contradict itself" in self.string("message"))
    }

    private fun valid(
        document: String,
        kind: String,
        summary: String,
    ) {
        val encoded = KtrizModelJson.encode(KtrizModelJson.decode(document)).toString()
        for (text in listOf(document, encoded)) {
            val json = succeeded(validateModel(text))
            assertEquals(setOf("ok", "kind", "summary"), json.keys)
            assertEquals(kind, json.string("kind"))
            assertEquals(summary, json.field("summary").toString())
        }
    }

    @Test
    fun validatesAllFourKinds() {
        valid(
            """$HEAD"contradiction","improving":"SPEED","worsening":"STRENGTH"}""",
            "contradiction",
            """{"improving":{"id":9,"symbol":"SPEED"},"worsening":{"id":14,"symbol":"STRENGTH"}}""",
        )
        val physical =
            """$HEAD"physical_contradiction","element":"secret","property":"p","state":"a",""" +
                """"oppositeState":"b""""
        valid("$physical}", "physical_contradiction", """{"separation":null}""")
        valid("""$physical,"separation":"IN_TIME"}""", "physical_contradiction", """{"separation":"IN_TIME"}""")
        valid(
            """$HEAD"function_model","components":["secret","b"],""" +
                """"edges":[{"from":"secret","to":"b","quality":"HARMFUL","verb":"v"}]}""",
            "function_model",
            """{"components":2,"edges":1}""",
        )
        valid(
            """$HEAD"su_field","s1":"secret","s2":"b","fieldType":"THERMAL","quality":"HARMFUL"}""",
            "su_field",
            """{"quality":"HARMFUL","fieldType":"THERMAL","hasS2":true}""",
        )
        valid(
            """$HEAD"su_field","s1":"secret","quality":"INCOMPLETE"}""",
            "su_field",
            """{"quality":"INCOMPLETE","fieldType":null,"hasS2":false}""",
        )
    }

    @Test
    fun namesThePlaceOfAnError() {
        val error = failed("invalid_model", validateModel("""$HEAD"contradiction","improving":"FOO"}"""))
        assertEquals(setOf("code", "path", "message"), error.keys)
        assertEquals("improving", error.string("path"))
        assertEquals("improving: unknown value 'FOO'", error.string("message"))
    }

    @Test
    fun survivesHostileInput() {
        for (value in notStrings()) failed("invalid_input", validateModel(value))

        val long = "x".repeat(100_000)
        val components = (0..1_200).joinToString(",") { "\"c$it\"" }
        val edges = (0..500).joinToString(",") { """{"from":"a","to":"a","quality":"USEFUL","verb":"v"}""" }
        val colliding =
            (0 until 20_000).joinToString(",", "{", "}") { n ->
                (0 until 15).joinToString("", "\"", "\":1") { if (n shr it and 1 == 0) "Aa" else "BB" }
            }
        val hostile =
            listOf(
                "",
                " ",
                "\uFEFF{}",
                "no json",
                "null",
                "\"abc",
                "{\"a\":\"abc",
                "[".repeat(100_000),
                "{".repeat(100_000),
                " ".repeat(KtrizModelJson.MAX_DOCUMENT_BYTES + 1),
                "ä".repeat(3_000_000),
                "\uD800",
                """$HEAD"su_field","s1":"${'\uD800'}","quality":"INCOMPLETE"}""",
                """{"a":1,"a":2}""",
                """{"__proto__":{"ok":true}}""",
                """$HEAD"contradiction","__proto__":1}""",
                """$HEAD"$long"}""",
                """$HEAD"contradiction","$long":1}""",
                """$HEAD"su_field","s1":"$long","quality":"INCOMPLETE"}""",
                """$HEAD"function_model","components":["$long"],"edges":[]}""",
                """$HEAD"function_model","components":[$components],"edges":[]}""",
                """$HEAD"function_model","components":["a"],"edges":[$edges]}""",
                colliding,
            )
        for (text in hostile) {
            val error = failed("invalid_model", validateModel(text))
            assertTrue(error.string("path").length < 700)
            assertTrue("x".repeat(65) !in error.toString(), "the input is echoed in full")
        }
    }
}
