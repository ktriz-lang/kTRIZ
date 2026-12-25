package dev.ktriz.mcp

import dev.ktriz.mcp.tools.analyzeCauseChainHandler
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private fun strings(values: List<String>): JsonElement = buildJsonArray { values.forEach { add(it) } }

private fun link(
    effect: String,
    vararg causes: String,
    logic: String? = null,
): JsonObject =
    buildJsonObject {
        put("effect", effect)
        put("causes", strings(causes.toList()))
        if (logic != null) put("logic", logic)
    }

private fun end(
    cause: String,
    end: String,
): JsonObject =
    buildJsonObject {
        put("cause", cause)
        put("end", end)
    }

private fun arguments(
    vararg links: JsonElement,
    target: String = "Leak",
    ends: JsonElement? = null,
): JsonObject =
    buildJsonObject {
        put("target", target)
        put("links", buildJsonArray { links.forEach { add(it) } })
        if (ends != null) put("ends", ends)
    }

private fun list(vararg entries: JsonElement): JsonElement = buildJsonArray { entries.forEach { add(it) } }

private fun JsonObject.objects(key: String): List<JsonObject> = getValue(key).jsonArray.map { it.jsonObject }

private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

private fun JsonObject.texts(key: String): List<String> = getValue(key).jsonArray.map { it.jsonPrimitive.content }

private fun result(arguments: JsonObject?): JsonObject {
    val result = analyzeCauseChainHandler(arguments)
    result.isError shouldBe null
    return result.structuredContent!!
}

private fun malformed(arguments: JsonObject?): String {
    val result: CallToolResult = analyzeCauseChainHandler(arguments)
    result.isError shouldBe true
    result.structuredContent!!.text("errorKind") shouldBe "malformed_input"
    return result.structuredContent!!.text("message")
}

/** The target and [count] causes under it. */
private fun wide(count: Int): JsonObject = arguments(link("Leak", *Array(count) { "c$it" }, logic = "OR"))

/** [links] links: 90 root causes under three effects, one more effect and the target. */
private fun linked(links: Int): JsonObject {
    val roots = Array(90) { "r$it" }
    return arguments(
        link("Leak", "a", "b", "c", "d", logic = "OR"),
        link("a", *roots, logic = "OR"),
        link("b", *roots, logic = "OR"),
        link("c", *roots, logic = "OR"),
        link("d", *roots.copyOfRange(0, links - 274), logic = "OR"),
    )
}

class AnalyzeCauseChainToolTest :
    StringSpec({
        "a chain is returned with ids, paths and questions" {
            val chain =
                result(
                    arguments(
                        link("Leak", "Seal is worn", "Seal seat is cracked", logic = "or"),
                        link("Seal is worn", "Shaft vibrates", "Particles", logic = "AND"),
                        link("Seal seat is cracked", "Frost", logic = "ignored"),
                        ends = list(end("frost", "natural_phenomenon")),
                    ),
                )
            val target = chain.getValue("target").jsonObject
            target.text("text") shouldBe "Leak"
            target.text("logic") shouldBe "OR"
            target.texts("causes") shouldContainExactly listOf("C1", "C2")
            val causes = chain.objects("causes")
            causes.map { it.text("text") } shouldContainExactly
                listOf("Seal is worn", "Seal seat is cracked", "Shaft vibrates", "Particles", "Frost")
            causes[0].text("logic") shouldBe "AND"
            causes[0].texts("causes") shouldContainExactly listOf("C3", "C4")
            causes[1].text("logic") shouldBe "SINGLE"
            causes[2].text("end") shouldBe "OPEN"
            causes[4].text("end") shouldBe "NATURAL_PHENOMENON"
            causes[4].texts("causes") shouldContainExactly emptyList()
            val frost = chain.objects("rootCauses").single { it.text("id") == "C5" }
            frost.getValue("paths").jsonArray.map { path -> path.jsonArray.map { it.jsonPrimitive.content } } shouldBe
                listOf(listOf("C5", "C2"))
            frost.getValue("morePaths").jsonPrimitive.boolean shouldBe false
            val questions = chain.objects("keyQuestions")
            questions shouldHaveSize 5
            questions[4].text("kind") shouldBe "PREVENT_EFFECT_OF_PHENOMENON"
            questions[4].getValue("breaksChainAlone").jsonPrimitive.boolean shouldBe false
            chain.text("note") shouldContain "not decisions"
            chain.containsKey("model") shouldBe false
            chain.containsKey("kotlin") shouldBe false
        }

        "texts are the same ignoring case and spaces, and the first spelling wins" {
            val chain =
                result(
                    arguments(
                        link(" leak ", "Rust", "Wear", logic = "AND"),
                        link("rust", "Water"),
                        link("WEAR", " water"),
                        target = "Leak",
                    ),
                )
            chain.getValue("target").jsonObject.text("text") shouldBe "Leak"
            chain.objects("causes").map { it.text("text") } shouldContainExactly listOf("Rust", "Wear", "Water")
        }

        "wrong shapes are malformed_input" {
            malformed(null) shouldContain "target"
            malformed(buildJsonObject { put("target", 1) }) shouldContain "'target' must be a string"
            malformed(buildJsonObject { put("target", "Leak") }) shouldContain "'links' must be an array"
            malformed(arguments(JsonPrimitive("x"))) shouldContain "must be an object"
            malformed(arguments(buildJsonObject { put("causes", strings(listOf("a"))) })) shouldContain "links.effect"
            malformed(arguments(buildJsonObject { put("effect", "Leak") })) shouldContain "links.causes"
            malformed(arguments(link("Leak"))) shouldContain "must not be empty"
            malformed(arguments(link("Leak", " "))) shouldContain "must not be blank"
            malformed(arguments(link("Leak", "a"), target = "  ")) shouldContain "must not be blank"
            malformed(arguments(link("Leak", "a"), target = "x".repeat(201))) shouldContain "200"
            malformed(arguments(link("Leak", "x".repeat(201)))) shouldContain "200"
            malformed(arguments(link("Leak", "a", "b"))) shouldContain "'links.logic' is required"
            malformed(arguments(link("Leak", "a", "b", logic = "XOR"))) shouldContain "AND or OR"
            malformed(arguments(link("Leak", "a", "b", logic = "SINGLE"))) shouldContain "AND or OR"
            val nullLogic =
                buildJsonObject {
                    put("effect", "Leak")
                    put("causes", strings(listOf("a", "b")))
                    put("logic", JsonNull)
                }
            malformed(arguments(nullLogic)) shouldContain "required"
        }

        "a broken graph is malformed_input" {
            malformed(arguments(link("Leak", "a"), link("leak", "b"))) shouldContain "more than one entry"
            malformed(arguments(link("Leak", "a", "A ", logic = "AND"))) shouldContain "lists a cause twice"
            malformed(arguments(link("other", "a"))) shouldContain "not the effect of any entry"
            malformed(arguments()) shouldContain "not the effect of any entry"
            malformed(arguments(link("Leak", "a"), link("a", "LEAK"))) shouldContain "target cannot be a cause"
            malformed(arguments(link("Leak", "leak"))) shouldContain "target cannot be a cause"
            malformed(arguments(link("Leak", "a"), link("stray", "b"))) shouldContain "'stray' is not connected"
        }

        "circles are rejected and name a cause of the circle" {
            val self = malformed(arguments(link("Leak", "a"), link("a", "a")))
            self shouldContain "circle through 'a'"
            self shouldContain "vicious circle"
            val long =
                malformed(
                    arguments(link("Leak", "a"), link("a", "b"), link("b", "c"), link("c", "a", "d", logic = "OR")),
                )
            long shouldContain "circle through 'a'"
        }

        "ends name root causes only, once" {
            val chain = arrayOf(link("Leak", "a"), link("a", "b"))
            for (name in listOf("a", "Leak", "unknown")) {
                malformed(arguments(*chain, ends = list(end(name, "OPEN")))) shouldContain "names no root cause"
            }
            malformed(arguments(*chain, ends = list(end("b", "OPEN"), end("B", "OPEN")))) shouldContain "twice"
            malformed(arguments(*chain, ends = list(end("b", "NEVER")))) shouldContain "must be one of"
            malformed(arguments(*chain, ends = JsonPrimitive("b"))) shouldContain "'ends' must be an array"
            malformed(arguments(*chain, ends = list(JsonPrimitive("b")))) shouldContain "must be an object"
            result(arguments(*chain, ends = JsonNull)).objects("causes") shouldHaveSize 2
        }

        "the limits are reached and not exceeded" {
            result(wide(100)).objects("causes") shouldHaveSize 100
            malformed(wide(101)) shouldContain "maximum allowed item count of 100"
            val spread = Array(60) { "a$it" }
            val more = Array(41) { "b$it" }
            malformed(
                arguments(link("Leak", *spread, logic = "OR"), link("a0", *more, logic = "OR")),
            ) shouldContain "at most 100 causes"
            result(linked(300)).objects("causes") shouldHaveSize 94
            malformed(linked(301)) shouldContain "at most 300 links"
            malformed(arguments(*Array(102) { link("e$it", "a") })) shouldContain "item count of 101"
            val ends = list(*Array(101) { end("a", "OPEN") })
            malformed(arguments(link("Leak", "a"), ends = ends)) shouldContain "item count of 100"
        }

        "a long value is echoed shortened" {
            val long = "y".repeat(150)
            val message = malformed(arguments(link("Leak", "a"), link(long, "b")))
            message shouldContain "y".repeat(64) + "..."
            message shouldNotContain "y".repeat(65)
        }

        "the largest chain gives a bounded answer" {
            // 50 causes of 200 characters in a row below 50 root causes: every path is long.
            val chain = List(50) { "m$it".padEnd(200, 'x') }
            val roots = Array(50) { "r$it".padEnd(200, 'x') }
            val links =
                listOf(link("Leak", chain[0])) +
                    (0 until 49).map { link(chain[it], chain[it + 1]) } +
                    link(chain[49], *roots, logic = "OR")
            val answer = result(arguments(*links.toTypedArray()))
            answer.objects("causes") shouldHaveSize 100
            answer.toString().length shouldBeGreaterThan 40_000
            answer.toString().length shouldBeLessThan 200_000
        }
    })
