package dev.ktriz.mcp

import dev.ktriz.mcp.tools.MAX_LISTED_CANDIDATES
import dev.ktriz.mcp.tools.MAX_LISTED_CARRIERS
import dev.ktriz.mcp.tools.analyzeTrimmingHandler
import io.kotest.core.spec.style.StringSpec
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.shouldBeEmpty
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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.PrintStream

private fun edge(
    from: String,
    to: String,
    quality: String = "useful",
    verb: String = "v",
): JsonObject =
    buildJsonObject {
        put("from", from)
        put("to", to)
        put("quality", quality)
        put("verb", verb)
    }

private fun strings(values: List<String>): JsonElement = buildJsonArray { values.forEach { add(it) } }

private fun arguments(
    edges: List<JsonObject> = emptyList(),
    components: List<String> = emptyList(),
    keep: JsonElement? = null,
): JsonObject =
    buildJsonObject {
        put("components", strings(components))
        put("edges", buildJsonArray { edges.forEach { add(it) } })
        if (keep != null) put("keep", keep)
    }

private fun CallToolResult.structured(): JsonObject = structuredContent!!

private fun JsonObject.array(key: String): List<JsonObject> = getValue(key).jsonArray.map { it.jsonObject }

private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

private fun JsonObject.number(key: String): Int = getValue(key).jsonPrimitive.int

private val PURIFIER =
    listOf(
        edge("Pump", "Water", verb = "moves"),
        edge("Valve", "Water", verb = "stops"),
        edge("Filter", "Water", "insufficient", "cleans"),
        edge("Filter", "Water", "harmful", "slows"),
        edge("Bracket", "Filter", verb = "holds"),
    )

private val PURIFIER_COMPONENTS = listOf("Pump", "Filter", "Valve", "Bracket", "Water")

private fun malformed(result: CallToolResult): String {
    result.isError shouldBe true
    result.structured().text("errorKind") shouldBe "malformed_input"
    return result.structured().text("message")
}

class AnalyzeTrimmingToolTest :
    StringSpec({
        "the example model gives ranked candidates with functions, questions and carriers" {
            val result = analyzeTrimmingHandler(arguments(PURIFIER, PURIFIER_COMPONENTS, strings(listOf("Water"))))
            val structured = result.structured()

            structured.getValue("kept").jsonArray.map { it.jsonPrimitive.content } shouldContainExactly listOf("Water")
            structured.number("candidateCount") shouldBe 4
            structured.number("candidatesOmitted") shouldBe 0
            structured.array("candidates").map { it.text("component") } shouldContainExactly
                listOf("Filter", "Pump", "Valve", "Bracket")
            val filter = structured.array("candidates").first()
            filter.getValue("flawedCounts").toString() shouldBe """{"harmful":1,"insufficient":1,"excessive":0}"""
            val reassignment = filter.array("functionsToReassign").single()
            reassignment.getValue("function").toString() shouldBe
                """{"from":"Filter","to":"Water","quality":"INSUFFICIENT","verb":"cleans"}"""
            reassignment.array("questions").map { it.text("rule") } shouldContainExactly listOf("A", "B", "C")
            reassignment.array("possibleCarriers").map { it.text("component") to it.text("basis") } shouldContainExactly
                listOf("Pump" to "ACTS_ON_OBJECT", "Valve" to "ACTS_ON_OBJECT")
            reassignment.number("carriersOmitted") shouldBe 0
            filter.array("disappearingFunctions").map { it.text("from") } shouldContainExactly
                listOf("Filter", "Bracket")
            structured.text("note") shouldNotContain "Nothing is in 'keep'"
        }

        "a missing or null keep is empty and the note warns about the target product" {
            listOf(null, JsonNull).forEach { keep ->
                val result = analyzeTrimmingHandler(arguments(PURIFIER, keep = keep))
                result.structured().number("candidateCount") shouldBe 5
                result.structured().text("note") shouldContain "Nothing is in 'keep'"
            }
        }

        "a keep of the wrong shape, blank, too long or too many is malformed_input" {
            listOf(
                JsonPrimitive("Water"),
                buildJsonObject { },
                buildJsonArray { add(1) },
                strings(listOf("  ")),
                strings(listOf("x".repeat(201))),
                strings(List(201) { "Water" }),
            ).forAll {
                malformed(analyzeTrimmingHandler(arguments(PURIFIER, keep = it))) shouldContain "keep"
            }
        }

        "an unknown keep name is malformed_input with a shortened echo" {
            val message =
                malformed(analyzeTrimmingHandler(arguments(PURIFIER, keep = strings(listOf("y".repeat(150))))))
            message shouldContain "y".repeat(64) + "..."
            message shouldNotContain "y".repeat(65)
        }

        "an endpoint that is only in an edge is a known keep name" {
            val result = analyzeTrimmingHandler(arguments(listOf(edge("a", "b")), keep = strings(listOf("b"))))
            result.structured().number("candidateCount") shouldBe 1
        }

        "200 components and 500 edges are accepted, one more of either is not" {
            val components = List(200) { "c$it" }
            val edges = List(500) { edge("c${it % 200}", "c${(it + 1) % 200}", verb = "v$it") }
            val keep = strings(components)
            analyzeTrimmingHandler(arguments(edges, components, keep)).isError shouldBe null
            malformed(analyzeTrimmingHandler(arguments(edges, components + "c200")))
            malformed(analyzeTrimmingHandler(arguments(edges + edge("c0", "c1"), components)))
        }

        "candidates and carriers are cut and the omitted counts are right" {
            val edges = List(60) { edge("c$it", "x") }
            val structured = analyzeTrimmingHandler(arguments(edges, keep = strings(listOf("x")))).structured()

            structured.number("candidateCount") shouldBe 60
            structured.number("candidatesOmitted") shouldBe 60 - MAX_LISTED_CANDIDATES
            val candidates = structured.array("candidates")
            candidates shouldHaveSize MAX_LISTED_CANDIDATES
            val reassignment = candidates.first().array("functionsToReassign").single()
            reassignment.array("possibleCarriers") shouldHaveSize MAX_LISTED_CARRIERS
            reassignment.number("carriersOmitted") shouldBe 59 - MAX_LISTED_CARRIERS
        }

        "the largest ASCII model stays under 5 million characters" {
            // Longest names and verbs, 500 distinct functions of 50 components on one object: every
            // function is listed, each with the full number of carriers.
            fun name(i: Int) = "n".repeat(196) + (1000 + i)
            val edges = List(500) { edge(name(it % 50), name(999), "insufficient", "v".repeat(196) + (1000 + it)) }
            val result = analyzeTrimmingHandler(arguments(edges))
            result.isError shouldBe null
            // Measured: about 2.4 million characters.
            val length = result.structured().toString().length
            length shouldBeGreaterThan 2_000_000
            length shouldBeLessThan 5_000_000
        }

        "an empty model is not an error" {
            val result = analyzeTrimmingHandler(null)
            result.isError shouldBe null
            result.structured().number("candidateCount") shouldBe 0
            result.structured().array("candidates").shouldBeEmpty()
        }

        "the tool writes nothing to stdout" {
            val original = System.out
            val out = ByteArrayOutputStream()
            System.setOut(PrintStream(out))
            try {
                analyzeTrimmingHandler(arguments(PURIFIER))
            } finally {
                System.setOut(original)
            }
            out.size() shouldBe 0
        }
    })
