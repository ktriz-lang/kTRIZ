package dev.ktriz.tests

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.text
import dev.ktriz.function.Component
import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.mcp.tools.MAX_NAME_LENGTH
import dev.ktriz.mcp.tools.buildFunctionModelHandler
import dev.ktriz.mcp.tools.buildSuFieldHandler
import dev.ktriz.mcp.tools.listEngineeringParametersHandler
import dev.ktriz.mcp.tools.listFieldTypesHandler
import dev.ktriz.mcp.tools.listInventivePrinciplesHandler
import dev.ktriz.mcp.tools.listStandardSolutionClassesHandler
import dev.ktriz.mcp.tools.resolveContradictionHandler
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolutionClass
import dev.ktriz.sufield.SuFieldQuality
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.inspectors.forAll
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private fun CallToolResult.errorKind(): String? = structuredContent?.get("errorKind")?.jsonPrimitive?.content

private fun CallToolResult.structured(): JsonObject = structuredContent ?: error("no structuredContent on $this")

private fun args(vararg pairs: Pair<String, Any?>): JsonObject =
    buildJsonObject {
        for ((key, value) in pairs) {
            when (value) {
                null -> put(key, JsonNull)
                is Int -> put(key, value)
                is Double -> put(key, value)
                is Boolean -> put(key, value)
                is String -> put(key, value)
                is JsonElement -> put(key, value)
                else -> error("unsupported arg type: $value")
            }
        }
    }

class KtrizMcpToolHandlersTest :
    StringSpec({
        // -- list_engineering_parameters --------------------------------------------------

        "list_engineering_parameters returns exactly the 39 parameters with unique, complete ids" {
            val result = listEngineeringParametersHandler(null)
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["count"]!!.jsonPrimitive.int shouldBe 39
            val ids = structured["parameters"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids.toSet() shouldHaveSize 39
            ids.sorted() shouldContainExactly (1..39).toList()
        }

        "list_engineering_parameters' symbol field is exactly the Kotlin enum name" {
            val structured = listEngineeringParametersHandler(null).structured()
            structured["parameters"]!!.jsonArray.forAll { entry ->
                val obj = entry.jsonObject
                val id = obj["id"]!!.jsonPrimitive.int
                val symbol = obj["symbol"]!!.jsonPrimitive.content
                symbol shouldBe EngineeringParameter.ofId(id).name
            }
        }

        "list_engineering_parameters ignores unrecognized arguments instead of rejecting them" {
            val result = listEngineeringParametersHandler(args("bogus" to "value"))
            result.isError.shouldBeNull()
        }

        // -- list_inventive_principles ---------------------------------------------------

        "list_inventive_principles returns exactly the 40 principles with unique, complete ids" {
            val result = listInventivePrinciplesHandler(null)
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["count"]!!.jsonPrimitive.int shouldBe 40
            val ids = structured["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids.toSet() shouldHaveSize 40
            ids.sorted() shouldContainExactly (1..40).toList()
        }

        "list_inventive_principles' symbol field is exactly the Kotlin enum name" {
            val structured = listInventivePrinciplesHandler(null).structured()
            structured["principles"]!!.jsonArray.forAll { entry ->
                val obj = entry.jsonObject
                val id = obj["id"]!!.jsonPrimitive.int
                val symbol = obj["symbol"]!!.jsonPrimitive.content
                symbol shouldBe InventivePrinciple.ofId(id).name
            }
        }

        "list_inventive_principles adds summaries and keeps the previous fields" {
            val result = listInventivePrinciplesHandler(null)
            val structured = result.structured()
            structured["language"]!!.jsonPrimitive.content shouldBe "en"
            val first = structured["principles"]!!.jsonArray.first().jsonObject
            first.keys shouldContainExactly setOf("id", "symbol", "labelEn", "labelDe", "summary")
            first["labelEn"]!!.jsonPrimitive.content shouldBe "Segmentation"
            structured.toString().length shouldBeLessThan 16_000
            val text = (result.content.single() as TextContent).text
            text shouldContain "#1  SEGMENTATION — Segmentation / Segmentierung\n      "
        }

        "list_inventive_principles honours language, detail and principle" {
            val german = listInventivePrinciplesHandler(args("language" to "de", "detail" to "full")).structured()
            german["language"]!!.jsonPrimitive.content shouldBe "de"
            german["principles"]!!.jsonArray.forAll {
                it.jsonObject["actions"]!!.jsonArray.shouldNotBeEmpty()
                it.jsonObject["examples"]!!.jsonArray.shouldNotBeEmpty()
            }
            for (value in listOf<Any>(28, "28", "MECHANICS_SUBSTITUTION", "Mechanics substitution")) {
                val one = listInventivePrinciplesHandler(args("principle" to value)).structured()
                one["count"]!!.jsonPrimitive.int shouldBe 1
                val entry = one["principles"]!!.jsonArray.single().jsonObject
                entry["id"]!!.jsonPrimitive.int shouldBe 28
                entry["actions"]!!.jsonArray.shouldNotBeEmpty()
            }
        }

        "list_inventive_principles rejects invalid values with a structured error" {
            val unknown = listInventivePrinciplesHandler(args("principle" to "Segmentaton"))
            unknown.isError shouldBe true
            unknown.errorKind() shouldBe "unknown_principle"
            unknown.structured()["suggestions"]!!.jsonArray.shouldNotBeEmpty()
            val long = listInventivePrinciplesHandler(args("principle" to "x".repeat(400)))
            long.structured()["value"]!!.jsonPrimitive.content shouldEndWith "..."
            for (bad in listOf(
                args("language" to "fr"),
                args("language" to 1),
                args("detail" to "all"),
                args("principle" to true),
                args("principle" to JsonArray(emptyList())),
                args("principle" to " "),
            )) {
                listInventivePrinciplesHandler(bad).errorKind() shouldBe "malformed_input"
            }
            listInventivePrinciplesHandler(args("language" to null, "detail" to null)).isError.shouldBeNull()
        }

        "resolve_contradiction describes each principle in the chosen language" {
            val result = resolveContradictionHandler(args("improving" to 1, "worsening" to 14, "language" to "de"))
            val structured = result.structured()
            structured["language"]!!.jsonPrimitive.content shouldBe "de"
            val first = structured["principles"]!!.jsonArray.first().jsonObject
            first["summary"]!!.jsonPrimitive.content shouldBe
                InventivePrinciple.MECHANICS_SUBSTITUTION.text(TextLanguage.DE).summary
            first["actions"]!!.jsonArray.shouldNotBeEmpty()
            first["examples"]!!.jsonArray.shouldNotBeEmpty()
            first["rank"]!!.jsonPrimitive.int shouldBe 1
            structured.toString().length shouldBeLessThan 8_000
            val lines = (result.content.single() as TextContent).text.lines()
            lines.first() shouldContain "Recommended principles, in TRIZ rank order: #28 MECHANICS_SUBSTITUTION"
            lines shouldHaveSize 5
            resolveContradictionHandler(
                args("improving" to 1, "worsening" to 14, "language" to "x"),
            ).errorKind() shouldBe
                "malformed_input"
        }

        // -- resolve_contradiction: happy path --------------------------------------------

        "resolve_contradiction with symbols returns the classical rank-ordered recommendation" {
            val result =
                resolveContradictionHandler(
                    args(
                        "improving" to "WEIGHT_OF_MOVING_OBJECT",
                        "worsening" to "STRENGTH",
                    ),
                )
            result.isError.shouldBeNull()
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction with numeric ids matches the symbol lookup" {
            val result = resolveContradictionHandler(args("improving" to 1, "worsening" to 14))
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction with numeric-string ids matches the symbol lookup" {
            val result = resolveContradictionHandler(args("improving" to "1", "worsening" to "14"))
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction with English labels matches the symbol lookup" {
            val result =
                resolveContradictionHandler(
                    args("improving" to "Weight of moving object", "worsening" to "Strength"),
                )
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction with German labels matches the symbol lookup" {
            val result =
                resolveContradictionHandler(
                    args("improving" to "Gewicht eines beweglichen Objekts", "worsening" to "Festigkeit"),
                )
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction is case/whitespace/hyphen-insensitive" {
            val result =
                resolveContradictionHandler(
                    args("improving" to "  weight of moving-object ", "worsening" to "STRENGTH"),
                )
            result.isError.shouldBeNull()
            val ids = result.structured()["principles"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids shouldContainExactly listOf(28, 27, 18, 40)
        }

        "resolve_contradiction resolves an apostrophe label to its symbol" {
            val result =
                resolveContradictionHandler(
                    args("improving" to "Stability of the object's composition", "worsening" to "STRENGTH"),
                )
            result.isError.shouldBeNull()
            result
                .structured()["improving"]!!
                .jsonObject["symbol"]!!
                .jsonPrimitive.content shouldBe
                "STABILITY_OF_THE_OBJECTS_COMPOSITION"
        }

        "resolve_contradiction direction matters: swapping poles yields a different result" {
            val forward = resolveContradictionHandler(args("improving" to 1, "worsening" to 14))
            val backward = resolveContradictionHandler(args("improving" to 14, "worsening" to 1))
            val forwardIds =
                forward.structured()["principles"]!!.jsonArray.map {
                    it.jsonObject["id"]!!
                        .jsonPrimitive.int
                }
            val backwardIds =
                backward.structured()["principles"]!!.jsonArray.map {
                    it.jsonObject["id"]!!
                        .jsonPrimitive.int
                }
            forwardIds shouldNotBe backwardIds
        }

        "resolve_contradiction's kotlin field is a directly usable contradiction(...) snippet" {
            // The other snippet-producing tool covered by OF-5: unlike build_function_model's,
            // this snippet interpolates only EngineeringParameter enum symbols (always valid
            // Kotlin identifiers by construction), so there is no escaping bug to pin here -- but
            // the field itself had zero coverage before, so a future refactor could silently break
            // its shape without any test going red.
            val result =
                resolveContradictionHandler(
                    args(
                        "improving" to "WEIGHT_OF_MOVING_OBJECT",
                        "worsening" to "STRENGTH",
                    ),
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "contradiction("
            kotlin shouldContain "improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT"
            kotlin shouldContain "worsening = EngineeringParameter.STRENGTH"
            kotlin.trim() shouldEndWith ")"
        }

        "resolve_contradiction on an unpopulated cell is a valid empty result, not an error" {
            val result = resolveContradictionHandler(args("improving" to 1, "worsening" to 2))
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["empty"]!!.jsonPrimitive.boolean shouldBe true
            structured["principleCount"]!!.jsonPrimitive.int shouldBe 0
            structured["principles"]!!.jsonArray.shouldBeEmpty()
        }

        // -- resolve_contradiction: error paths --------------------------------------------

        "resolve_contradiction with an invented symbol returns unknown_parameter naming the field and hint" {
            val result =
                resolveContradictionHandler(
                    args(
                        "improving" to "STRENGTH",
                        "worsening" to "STRUCTURAL_INTEGRITY",
                    ),
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "unknown_parameter"
            val errorEntry =
                result
                    .structured()["errors"]!!
                    .jsonArray
                    .single()
                    .jsonObject
            errorEntry["field"]!!.jsonPrimitive.content shouldBe "worsening"
            errorEntry["value"]!!.jsonPrimitive.content shouldBe "STRUCTURAL_INTEGRITY"
            errorEntry["hint"]!!.jsonPrimitive.content shouldContain "list_engineering_parameters"
            (errorEntry["suggestions"]!!.jsonArray.size <= 5) shouldBe true
        }

        "resolve_contradiction with a near-miss typo of a real symbol suggests that symbol" {
            // "STRENGHT" is STRENGTH with its last two letters transposed (Levenshtein distance 2).
            val result = resolveContradictionHandler(args("improving" to "STRENGHT", "worsening" to "SPEED"))
            result.isError shouldBe true
            result.errorKind() shouldBe "unknown_parameter"
            val errorEntry =
                result
                    .structured()["errors"]!!
                    .jsonArray
                    .single()
                    .jsonObject
            val suggestions = errorEntry["suggestions"]!!.jsonArray
            suggestions.shouldNotBeEmpty()
            (suggestions.size <= 5) shouldBe true
            suggestions.map { it.jsonObject["symbol"]!!.jsonPrimitive.content } shouldContain "STRENGTH"
        }

        "resolve_contradiction with an out-of-range id returns unknown_parameter for every boundary case" {
            listOf(0, 40, 99, -1).forAll { badId ->
                val result = resolveContradictionHandler(args("improving" to badId, "worsening" to 14))
                result.isError shouldBe true
                result.errorKind() shouldBe "unknown_parameter"
            }
        }

        "resolve_contradiction with an out-of-range id names the valid range and suggests nothing" {
            val result = resolveContradictionHandler(args("improving" to 40, "worsening" to 14))
            val errorEntry =
                result
                    .structured()["errors"]!!
                    .jsonArray
                    .single()
                    .jsonObject
            errorEntry["message"]!!.jsonPrimitive.content shouldBe "id 40 is out of range (valid ids: 1..39)"
            errorEntry["suggestions"]!!.jsonArray.shouldBeEmpty()
        }

        "resolve_contradiction rejects a self-contradiction using ktriz-core's own message" {
            val result = resolveContradictionHandler(args("improving" to "STRENGTH", "worsening" to "STRENGTH"))
            result.isError shouldBe true
            result.errorKind() shouldBe "self_contradiction"
            val text = (result.content.first() as TextContent).text
            text shouldContain "cannot contradict itself"
            text shouldContain "Strength"
        }

        "resolve_contradiction with a missing field returns malformed_input naming the field" {
            val result = resolveContradictionHandler(args("improving" to "STRENGTH"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val errorEntry =
                result
                    .structured()["errors"]!!
                    .jsonArray
                    .single()
                    .jsonObject
            errorEntry["field"]!!.jsonPrimitive.content shouldBe "worsening"
        }

        "resolve_contradiction rejects every wrong JSON shape as malformed_input, never throwing" {
            val badValues: List<Any?> =
                listOf(true, JsonNull, buildJsonArray { add(1) }, buildJsonObject { put("x", 1) })
            badValues.forAll { bad ->
                val callArgs: JsonObject =
                    when (bad) {
                        is JsonNull -> args("improving" to "STRENGTH", "worsening" to null)
                        is JsonArray -> args("improving" to "STRENGTH", "worsening" to bad)
                        is JsonObject -> args("improving" to "STRENGTH", "worsening" to bad)
                        is Boolean -> args("improving" to "STRENGTH", "worsening" to bad)
                        else -> error("unreachable")
                    }
                val result = resolveContradictionHandler(callArgs)
                result.isError shouldBe true
                result.errorKind() shouldBe "malformed_input"
            }
        }

        "resolve_contradiction rejects an oversized string field, without echoing it back in full" {
            val huge = "x".repeat(600)
            val result = resolveContradictionHandler(args("improving" to "STRENGTH", "worsening" to huge))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            text shouldNotContain huge
        }

        "resolve_contradiction rejects a non-integer number as malformed_input" {
            val result =
                resolveContradictionHandler(
                    buildJsonObject {
                        put("improving", 3.7)
                        put("worsening", "STRENGTH")
                    },
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "resolve_contradiction never throws across a sweep of malformed inputs" {
            val calls: List<() -> CallToolResult> =
                listOf(
                    { resolveContradictionHandler(null) },
                    { resolveContradictionHandler(buildJsonObject { }) },
                    { resolveContradictionHandler(args("improving" to true, "worsening" to "STRENGTH")) },
                    { resolveContradictionHandler(args("improving" to "STRENGTH", "worsening" to 0)) },
                    { resolveContradictionHandler(args("improving" to "nope", "worsening" to "nope-either")) },
                )
            calls.forAll { call ->
                val result = call()
                result.isError shouldBe true
            }
        }

        // -- build_function_model ----------------------------------------------------------

        "build_function_model builds a normalized model with all four qualities" {
            val edges =
                buildJsonArray {
                    add(edgeJson("Coolant", "Engine", "useful", "cools"))
                    add(edgeJson("Engine", "Block", "harmful", "overheats"))
                    add(edgeJson("Coolant", "Engine", "insufficient", "circulates"))
                    add(edgeJson("Engine", "Block", "EXCESSIVE", "vibrates"))
                }
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("Coolant")
                                add("Engine")
                                add("Block")
                            },
                        )
                        put("edges", edges)
                    },
                )
            result.isError.shouldBeNull()
            val structured = result.structured()
            val componentNames =
                structured["components"]!!.jsonArray.map {
                    it.jsonObject["name"]!!
                        .jsonPrimitive.content
                }
            componentNames shouldContainExactly listOf("Coolant", "Engine", "Block")
            structured["edges"]!!.jsonArray shouldHaveSize 4
        }

        "build_function_model auto-declares an edge endpoint absent from components" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("edges", buildJsonArray { add(edgeJson("A", "B", "useful", "drives")) })
                    },
                )
            result.isError.shouldBeNull()
            val componentNames =
                result.structured()["components"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
            componentNames shouldContainExactly listOf("A", "B")
        }

        "build_function_model dedups a component named twice, keeping first-seen order" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("A")
                                add("B")
                                add("A")
                            },
                        )
                    },
                )
            val componentNames =
                result.structured()["components"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
            componentNames shouldContainExactly listOf("A", "B")
        }

        "build_function_model rejects an invalid quality, listing the valid values" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("edges", buildJsonArray { add(edgeJson("A", "B", "MAGICAL", "drives")) })
                    },
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            listOf("USEFUL", "HARMFUL", "INSUFFICIENT", "EXCESSIVE").forAll { text shouldContain it }
        }

        "build_function_model rejects more than MAX_COMPONENTS components" {
            val tooMany = buildJsonArray { repeat(201) { add("C$it") } }
            val result = buildFunctionModelHandler(buildJsonObject { put("components", tooMany) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects more than MAX_EDGES edges" {
            val tooMany = buildJsonArray { repeat(501) { add(edgeJson("A", "B", "useful", "drives")) } }
            val result = buildFunctionModelHandler(buildJsonObject { put("edges", tooMany) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model accepts an empty model as valid, not an error" {
            val result = buildFunctionModelHandler(buildJsonObject { })
            result.isError.shouldBeNull()
            result.structured()["components"]!!.jsonArray.shouldBeEmpty()
            result.structured()["edges"]!!.jsonArray.shouldBeEmpty()
        }

        // -- build_function_model: the `kotlin` field itself (OF-2, OF-3) --------------------

        "build_function_model's kotlin field is directly compilable for a component name containing a dollar sign" {
            // OF-2: an un-escaped `$` in a generated string literal turns into a Kotlin string
            // template -- either a compile error ("Unresolved reference") or, worse, a silent
            // wrong-value interpolation. This is exactly the tool's own selling point breaking.
            val result =
                buildFunctionModelHandler(
                    buildJsonObject { put("components", buildJsonArray { add("Cost \$total") }) },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "component(\"Cost \\\$total\")"
            kotlin shouldNotContain "component(\"Cost \$total\")"
        }

        "build_function_model's kotlin field escapes an embedded newline, not a raw line break" {
            // OF-2: a raw newline inside a string literal does not compile ("unterminated
            // literal"); the previous implementation only escaped backslash and double-quote.
            val result =
                buildFunctionModelHandler(
                    buildJsonObject { put("components", buildJsonArray { add("Line1\nLine2") }) },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "component(\"Line1\\nLine2\")"
            // Every generated identifier/component line is exactly one line; only the surrounding
            // structural newlines (between "functionModel {", the component lines, and "}") remain.
            kotlin.lines() shouldHaveSize 3
        }

        "build_function_model's kotlin field generates a non-keyword identifier for a component named 'Object'" {
            // OF-3: `object` is a Kotlin hard keyword -- `val object = component(...)` does not
            // parse ("Expecting property name"), yet "Object" is an everyday name in classical
            // TRIZ function analysis (the passive party in an object/tool relationship).
            val result =
                buildFunctionModelHandler(
                    buildJsonObject { put("components", buildJsonArray { add("Object") }) },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldNotContain "val object ="
            kotlin shouldContain "val object_ = component(\"Object\")"
        }

        "build_function_model's kotlin field round-trips a full model into a plausible functionModel snippet" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "edges",
                            buildJsonArray { add(edgeJson("Coolant pump", "Engine", "useful", "cools")) },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "functionModel {"
            kotlin shouldContain "val coolantPump = component(\"Coolant pump\")"
            kotlin shouldContain "val engine = component(\"Engine\")"
            kotlin shouldContain "useful(from = coolantPump, to = engine, verb = \"cools\")"
            kotlin.trim() shouldEndWith "}"
        }

        // -- build_function_model: additional malformed_input paths (OF-5 test-coverage gap) ---

        "build_function_model rejects a component name over MAX_NAME_LENGTH" {
            val tooLong = "x".repeat(MAX_NAME_LENGTH + 1)
            val result =
                buildFunctionModelHandler(buildJsonObject { put("components", buildJsonArray { add(tooLong) }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects an edge field over MAX_NAME_LENGTH" {
            val tooLong = "x".repeat(MAX_NAME_LENGTH + 1)
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "edges",
                            buildJsonArray { add(edgeJson(tooLong, "B", "useful", "drives")) },
                        )
                    },
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects 'edges' when it is not an array" {
            val result = buildFunctionModelHandler(buildJsonObject { put("edges", "not-an-array") })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects an edges entry that is not an object" {
            val result =
                buildFunctionModelHandler(buildJsonObject { put("edges", buildJsonArray { add("not-an-object") }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects an edge object missing 'from'/'to'/'verb'" {
            val incomplete = buildJsonObject { put("quality", "useful") }
            val result = buildFunctionModelHandler(buildJsonObject { put("edges", buildJsonArray { add(incomplete) }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects a blank 'from'/'to'/'verb' instead of building a meaningless edge" {
            // OF-6: asNonBlankString previously only checked "is this a JSON string", not blank --
            // an all-whitespace endpoint or verb silently produced a nonsensical but "valid" model.
            val blankEdge = edgeJson("", "  ", "useful", "")
            val result = buildFunctionModelHandler(buildJsonObject { put("edges", buildJsonArray { add(blankEdge) }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects a blank/whitespace-only component name instead of building a nameless component" {
            // OF-6 follow-up: the 'components' path validated string-ness and MAX_NAME_LENGTH but,
            // unlike 'edges', never rejected blank -- so {"components":["", "   "]} previously
            // built a "valid" model with two nameless components, while the exact same strings
            // arriving via edges[].from/to were already rejected as malformed_input.
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("")
                                add("   ")
                            },
                        )
                    },
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model accepts a self-loop" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("edges", buildJsonArray { add(edgeJson("Bearing", "Bearing", "harmful", "overheats")) })
                    },
                )
            result.isError.shouldBeNull()
            val componentNames =
                result.structured()["components"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
            componentNames shouldContainExactly listOf("Bearing")
        }

        // -- build_function_model: hardening (self-loop, quality casing, duplicates, identifiers) --

        "build_function_model keeps a self-loop as one edge and emits from == to in the snippet" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("edges", buildJsonArray { add(edgeJson("Bearing", "Bearing", "harmful", "overheats")) })
                    },
                )
            result.isError.shouldBeNull()
            val edges = result.structured()["edges"]!!.jsonArray
            edges shouldHaveSize 1
            edges[0].jsonObject["from"]!!.jsonPrimitive.content shouldBe "Bearing"
            edges[0].jsonObject["to"]!!.jsonPrimitive.content shouldBe "Bearing"
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "harmful(from = bearing, to = bearing, verb = \"overheats\")"
        }

        "build_function_model accepts a mixed-case quality and normalizes it to upper case" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("edges", buildJsonArray { add(edgeJson("A", "B", "hArMfUl", "burns")) })
                    },
                )
            result.isError.shouldBeNull()
            result
                .structured()["edges"]!!
                .jsonArray[0]
                .jsonObject["quality"]!!
                .jsonPrimitive.content shouldBe "HARMFUL"
        }

        "build_function_model keeps two identical edges, because the DSL core does not deduplicate edges" {
            val edge = edgeJson("A", "B", "useful", "drives")
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "edges",
                            buildJsonArray {
                                add(edge)
                                add(edge)
                            },
                        )
                    },
                )
            result.isError.shouldBeNull()
            result.structured()["edges"]!!.jsonArray shouldHaveSize 2
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin.lines().count { it.contains("useful(from = a, to = b, verb = \"drives\")") } shouldBe 2
        }

        "build_function_model gives names that differ only by punctuation unique identifiers" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("Cylinder block")
                                add("Cylinder-block")
                                add("cylinder_block")
                            },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "val cylinderBlock = component(\"Cylinder block\")"
            kotlin shouldContain "val cylinderBlock2 = component(\"Cylinder-block\")"
            kotlin shouldContain "val cylinderBlock3 = component(\"cylinder_block\")"
        }

        "build_function_model falls back to component, component2 and c1abc for letterless or digit-leading names" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("!!!")
                                add("???")
                                add("1abc")
                            },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "val component = component(\"!!!\")"
            kotlin shouldContain "val component2 = component(\"???\")"
            kotlin shouldContain "val c1abc = component(\"1abc\")"
        }

        "build_function_model emits only ASCII identifiers for non-ASCII names" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("Größe")
                                add("水")
                            },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            val identifiers = Regex("""val (\S+) = component""").findAll(kotlin).map { it.groupValues[1] }.toList()
            identifiers shouldHaveSize 2
            identifiers.toSet() shouldHaveSize 2
            identifiers.forAll { it shouldMatch Regex("[A-Za-z_][A-Za-z0-9_]*") }
        }

        "build_function_model suffixes further hard keywords with an underscore but leaves soft keywords alone" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "components",
                            buildJsonArray {
                                add("when")
                                add("In")
                                add("fun")
                                add("class")
                                add("data")
                            },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "val when_ = component(\"when\")"
            kotlin shouldContain "val in_ = component(\"In\")"
            kotlin shouldContain "val fun_ = component(\"fun\")"
            kotlin shouldContain "val class_ = component(\"class\")"
            kotlin shouldContain "val data = component(\"data\")"
        }

        "build_function_model escapes quote, backslash, tab and carriage return in names and verbs" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "edges",
                            buildJsonArray { add(edgeJson("A\"q\\b", "T\tab", "useful", "line\rbreak \"x\"")) },
                        )
                    },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "component(\"A\\\"q\\\\b\")"
            kotlin shouldContain "component(\"T\\tab\")"
            kotlin shouldContain "verb = \"line\\rbreak \\\"x\\\"\""
            kotlin shouldNotContain "\t"
            kotlin shouldNotContain "\r"
            // 2 components + 1 edge + header + closing brace -- no raw line break leaked in.
            kotlin.lines() shouldHaveSize 5
        }

        "build_function_model cannot be code-injected through a component name" {
            val hostile = "x\"); Runtime.getRuntime().exec(\"id\"); component(\""
            val result =
                buildFunctionModelHandler(
                    buildJsonObject { put("components", buildJsonArray { add(hostile) }) },
                )
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin.lines() shouldHaveSize 3
            kotlin shouldContain "component(\"x\\\"); Runtime.getRuntime().exec(\\\"id\\\"); component(\\\"\")"
        }

        "build_function_model accepts exactly MAX_COMPONENTS components and MAX_EDGES edges" {
            val components = buildJsonArray { repeat(200) { add("C$it") } }
            val edges = buildJsonArray { repeat(500) { add(edgeJson("A", "B", "useful", "drives")) } }
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("components", components)
                        put("edges", edges)
                    },
                )
            result.isError.shouldBeNull()
            result.structured()["edges"]!!.jsonArray shouldHaveSize 500
            result.structured()["components"]!!.jsonArray shouldHaveSize 202
        }

        "build_function_model accepts a name of exactly MAX_NAME_LENGTH characters" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject { put("components", buildJsonArray { add("x".repeat(MAX_NAME_LENGTH)) }) },
                )
            result.isError.shouldBeNull()
        }

        "build_function_model error text carries no stack trace and truncates a long invalid quality" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put(
                            "edges",
                            buildJsonArray { add(edgeJson("A", "B", "Q".repeat(MAX_NAME_LENGTH - 1) + "\n", "v")) },
                        )
                    },
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            text shouldNotContain "at dev.ktriz"
            text shouldNotContain "Exception"
            text shouldNotContain "Q".repeat(100)
            text shouldContain "..."
        }

        "build_function_model rejects an edge missing each required field" {
            listOf("from", "to", "verb", "quality").forAll { missing ->
                val edge =
                    buildJsonObject {
                        for (f in listOf("from", "to", "verb", "quality")) {
                            if (f != missing) put(f, if (f == "quality") "useful" else "x")
                        }
                    }
                val result =
                    buildFunctionModelHandler(buildJsonObject { put("edges", buildJsonArray { add(edge) }) })
                result.isError shouldBe true
                result.errorKind() shouldBe "malformed_input"
            }
        }

        "build_function_model treats JSON null for components and edges as an empty model" {
            val result =
                buildFunctionModelHandler(
                    buildJsonObject {
                        put("components", JsonNull)
                        put("edges", JsonNull)
                    },
                )
            result.isError.shouldBeNull()
            result.structured()["components"]!!.jsonArray.shouldBeEmpty()
            result.structured()["edges"]!!.jsonArray.shouldBeEmpty()
        }

        "build_function_model rejects a non-string primitive for from" {
            val edge =
                buildJsonObject {
                    put("from", 123)
                    put("to", "B")
                    put("quality", "useful")
                    put("verb", "drives")
                }
            val result = buildFunctionModelHandler(buildJsonObject { put("edges", buildJsonArray { add(edge) }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model rejects a non-string entry in components" {
            val result =
                buildFunctionModelHandler(buildJsonObject { put("components", buildJsonArray { add(42) }) })
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_function_model handler writes nothing to stdout, which is the JSON-RPC channel" {
            val original = System.out
            val captured = java.io.ByteArrayOutputStream()
            System.setOut(java.io.PrintStream(captured, true, Charsets.UTF_8))
            try {
                buildFunctionModelHandler(
                    buildJsonObject { put("edges", buildJsonArray { add(edgeJson("A", "B", "useful", "drives")) }) },
                )
                buildFunctionModelHandler(
                    buildJsonObject { put("edges", buildJsonArray { add(edgeJson("A", "B", "bogus", "drives")) }) },
                )
            } finally {
                System.setOut(original)
            }
            captured.toString(Charsets.UTF_8) shouldBe ""
        }

        // -- build_su_field: happy path ------------------------------------------------------

        "build_su_field with only s1 and quality=INCOMPLETE builds an incomplete triangle" {
            val result = buildSuFieldHandler(args("s1" to "Workpiece", "quality" to "INCOMPLETE"))
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["s1"]!!.jsonObject["name"]!!.jsonPrimitive.content shouldBe "Workpiece"
            structured["s2"] shouldBe JsonNull
            structured["fieldType"] shouldBe JsonNull
            structured["quality"]!!.jsonPrimitive.content shouldBe "INCOMPLETE"
            val kotlin = structured["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "suField {"
            kotlin shouldContain "s1(component("
            kotlin shouldContain "quality(SuFieldQuality.INCOMPLETE)"
            kotlin shouldNotContain "s2("
            kotlin shouldNotContain "field("
        }

        "build_su_field with s1 and s2 but no fieldType is a valid incomplete triangle" {
            val result =
                buildSuFieldHandler(
                    args("s1" to "Workpiece", "s2" to "Grinding wheel", "quality" to "INCOMPLETE"),
                )
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["s2"]!!.jsonObject["name"]!!.jsonPrimitive.content shouldBe "Grinding wheel"
            structured["fieldType"] shouldBe JsonNull
            val kotlin = structured["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "s2(component(\"Grinding wheel\"))"
            kotlin shouldNotContain "field("
        }

        "build_su_field with a full complete triangle sets all four fields" {
            val result =
                buildSuFieldHandler(
                    args(
                        "s1" to "Workpiece",
                        "s2" to "Grinding wheel",
                        "fieldType" to "MECHANICAL",
                        "quality" to "COMPLETE",
                    ),
                )
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["s1"]!!.jsonObject["name"]!!.jsonPrimitive.content shouldBe "Workpiece"
            structured["s2"]!!.jsonObject["name"]!!.jsonPrimitive.content shouldBe "Grinding wheel"
            structured["fieldType"]!!.jsonObject["symbol"]!!.jsonPrimitive.content shouldBe "MECHANICAL"
            structured["quality"]!!.jsonPrimitive.content shouldBe "COMPLETE"
            val kotlin = structured["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "field(FieldType.MECHANICAL)"
            kotlin shouldContain "quality(SuFieldQuality.COMPLETE)"
        }

        "build_su_field's fieldType and quality are case-insensitive" {
            val result =
                buildSuFieldHandler(
                    args(
                        "s1" to "Workpiece",
                        "s2" to "Grinding wheel",
                        "fieldType" to "mechanical",
                        "quality" to "complete",
                    ),
                )
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["fieldType"]!!.jsonObject["symbol"]!!.jsonPrimitive.content shouldBe "MECHANICAL"
            structured["quality"]!!.jsonPrimitive.content shouldBe "COMPLETE"
        }

        "build_su_field's kotlin field escapes a dollar sign in s1, like build_function_model's does" {
            val result = buildSuFieldHandler(args("s1" to "Cost \$total", "quality" to "INCOMPLETE"))
            result.isError.shouldBeNull()
            val kotlin = result.structured()["kotlin"]!!.jsonPrimitive.content
            kotlin shouldContain "component(\"Cost \\\$total\")"
            kotlin shouldNotContain "component(\"Cost \$total\")"
        }

        // -- build_su_field: error paths ------------------------------------------------------

        "build_su_field rejects a missing s1" {
            val result = buildSuFieldHandler(args("quality" to "INCOMPLETE"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            text shouldContain "s1"
        }

        "build_su_field rejects a missing quality" {
            val result = buildSuFieldHandler(args("s1" to "Workpiece"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            text shouldContain "quality"
        }

        "build_su_field rejects a blank s1" {
            val result = buildSuFieldHandler(args("s1" to "   ", "quality" to "INCOMPLETE"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
        }

        "build_su_field rejects an s1 over MAX_NAME_LENGTH without echoing it back" {
            val tooLong = "x".repeat(MAX_NAME_LENGTH + 1)
            val result = buildSuFieldHandler(args("s1" to tooLong, "quality" to "INCOMPLETE"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            text shouldNotContain tooLong
        }

        "build_su_field rejects an unknown fieldType, listing all valid values" {
            val result =
                buildSuFieldHandler(
                    args("s1" to "Workpiece", "fieldType" to "ACOUSTIC", "quality" to "COMPLETE"),
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            FieldType.entries.forAll { text shouldContain it.name }
        }

        "build_su_field rejects an unknown quality, listing all valid values" {
            val result = buildSuFieldHandler(args("s1" to "Workpiece", "quality" to "PERFECT"))
            result.isError shouldBe true
            result.errorKind() shouldBe "malformed_input"
            val text = (result.content.first() as TextContent).text
            SuFieldQuality.entries.forAll { text shouldContain it.name }
        }

        "build_su_field rejects every wrong JSON shape for s1, never throwing" {
            val badS1Values: List<Any?> =
                listOf(1, true, buildJsonArray { add(1) }, buildJsonObject { put("x", 1) })
            badS1Values.forAll { badS1 ->
                val callArgs = args("s1" to badS1, "quality" to "INCOMPLETE")
                val result = buildSuFieldHandler(callArgs)
                result.isError shouldBe true
                result.errorKind() shouldBe "malformed_input"
            }
        }

        "build_su_field rejects quality=COMPLETE without s2/fieldType as a self_contradiction" {
            val result = buildSuFieldHandler(args("s1" to "Workpiece", "quality" to "COMPLETE"))
            result.isError shouldBe true
            result.errorKind() shouldBe "self_contradiction"
            val text = (result.content.first() as TextContent).text
            text shouldContain "structurally complete triangle"
        }

        "build_su_field rejects quality=INCOMPLETE with both s2 and fieldType set as a self_contradiction" {
            val result =
                buildSuFieldHandler(
                    args(
                        "s1" to "Workpiece",
                        "s2" to "Grinding wheel",
                        "fieldType" to "MECHANICAL",
                        "quality" to "INCOMPLETE",
                    ),
                )
            result.isError shouldBe true
            result.errorKind() shouldBe "self_contradiction"
            val text = (result.content.first() as TextContent).text
            text shouldContain "actually be incomplete"
        }

        // -- list_field_types ------------------------------------------------------------------

        "list_field_types returns exactly the 6 field types with unique ids and matching symbols" {
            val result = listFieldTypesHandler(null)
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["count"]!!.jsonPrimitive.int shouldBe 6
            val entries = structured["fieldTypes"]!!.jsonArray
            val ids = entries.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids.toSet() shouldHaveSize 6
            ids.sorted() shouldContainExactly (1..6).toList()
            entries.forAll { entry ->
                val obj = entry.jsonObject
                val id = obj["id"]!!.jsonPrimitive.int
                obj["symbol"]!!.jsonPrimitive.content shouldBe FieldType.ofId(id).name
                obj["abbreviation"]!!.jsonPrimitive.content shouldBe FieldType.ofId(id).abbreviation
            }
        }

        "list_field_types ignores unrecognized arguments instead of rejecting them" {
            val result = listFieldTypesHandler(args("bogus" to "value"))
            result.isError.shouldBeNull()
        }

        // -- list_standard_solution_classes -----------------------------------------------------

        "list_standard_solution_classes returns exactly the 5 classes with unique ids and matching symbols" {
            val result = listStandardSolutionClassesHandler(null)
            result.isError.shouldBeNull()
            val structured = result.structured()
            structured["count"]!!.jsonPrimitive.int shouldBe 5
            val entries = structured["classes"]!!.jsonArray
            val ids = entries.map { it.jsonObject["id"]!!.jsonPrimitive.int }
            ids.toSet() shouldHaveSize 5
            ids.sorted() shouldContainExactly (1..5).toList()
            entries.forAll { entry ->
                val obj = entry.jsonObject
                val id = obj["id"]!!.jsonPrimitive.int
                obj["symbol"]!!.jsonPrimitive.content shouldBe StandardSolutionClass.ofId(id).name
            }
            val solutionCountSum = entries.sumOf { it.jsonObject["solutionCount"]!!.jsonPrimitive.int }
            solutionCountSum shouldBe 76
        }

        "list_standard_solution_classes ignores unrecognized arguments instead of rejecting them" {
            val result = listStandardSolutionClassesHandler(args("bogus" to "value"))
            result.isError.shouldBeNull()
        }
        "build_function_model has the same text limits as the core and never answers internal_error" {
            fun build(
                name: String,
                verb: String,
            ) = buildFunctionModelHandler(
                buildJsonObject {
                    put(
                        "edges",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("from", name)
                                    put("to", "B")
                                    put("quality", "useful")
                                    put("verb", verb)
                                },
                            )
                        },
                    )
                },
            )
            val max = "a".repeat(MAX_MODEL_TEXT_LENGTH)
            build(max, max).isError shouldBe null
            for (bad in listOf("", "  ", max + "a")) {
                shouldThrow<IllegalArgumentException> { Component(bad) }
                for (result in listOf(build(bad, "v"), build("A", bad))) {
                    result.structuredContent!!["errorKind"]!!.jsonPrimitive.content shouldBe "malformed_input"
                }
            }
        }
    })

private fun edgeJson(
    from: String,
    to: String,
    quality: String,
    verb: String,
): JsonObject =
    buildJsonObject {
        put("from", from)
        put("to", to)
        put("quality", quality)
        put("verb", verb)
    }
