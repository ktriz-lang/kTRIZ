package dev.ktriz.tests

import dev.ktriz.physical.physicalContradiction
import dev.ktriz.script.KtrizCheckOutcome
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.incompleteSuField
import dev.ktriz.sufield.suField
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private fun arguments(vararg pairs: Pair<String, String>): JsonObject =
    buildJsonObject { pairs.forEach { (key, value) -> put(key, value) } }

private fun CallToolResult.snippet(): String {
    isError.shouldBeNull()
    return structuredContent!!["kotlin"]!!.jsonPrimitive.content
}

private val HOSTILE = listOf("a\"b", "\$x", "\${'\$'}{System.exit(1)}", "back\\slash", "two\nlines\r\tand a tab")

// @Isolate: the CLI prints to stdout, which is captured process-wide.
@Isolate
class GeneratedSnippetCompileTest :
    FunSpec({
        test("every snippet of the build and resolve tools compiles").config(timeout = TIMEOUT) {
            val snippets = mutableListOf<String>()
            ActionQuality.entries.forEach { action ->
                snippets +=
                    callTool(
                        "build_su_field",
                        arguments(
                            "s1" to "a",
                            "s2" to "b",
                            "fieldType" to "THERMAL",
                            "quality" to action.name,
                        ),
                    ).snippet()
            }
            snippets += callTool("build_su_field", arguments("s1" to "a", "quality" to "INCOMPLETE")).snippet()
            snippets +=
                callTool("build_su_field", arguments("s1" to "a", "s2" to "b", "quality" to "INCOMPLETE")).snippet()
            snippets +=
                callTool("build_su_field", arguments("s1" to "a", "fieldType" to "CHEMICAL", "quality" to "INCOMPLETE"))
                    .snippet()
            val required = arrayOf("element" to "e", "property" to "p", "state" to "x", "oppositeState" to "y")
            snippets += callTool("build_physical_contradiction", arguments(*required)).snippet()
            snippets +=
                callTool(
                    "build_physical_contradiction",
                    arguments(
                        *required,
                        "stateBecause" to "r",
                        "oppositeStateBecause" to "s",
                        "separation" to "IN_TIME",
                    ),
                ).snippet()
            snippets +=
                callTool(
                    "resolve_contradiction",
                    arguments("improving" to "SPEED", "worsening" to "STRENGTH"),
                ).snippet()

            val result = cli("resolve", "--improving", "SPEED", "--worsening", "STRENGTH")
            result.exitCode shouldBe 0
            snippets +=
                result.out
                    .lines()
                    .single { it.startsWith("Kotlin:") }
                    .removePrefix("Kotlin:")
                    .trim()

            val source = snippets.mapIndexed { i, snippet -> "val snippet$i = $snippet" }.joinToString("\n")
            KtrizScriptHost.checkSource(source).shouldBeInstanceOf<KtrizCheckOutcome.Ok>()
        }

        test("hostile names stay data: the snippet evaluates to the same model").config(timeout = TIMEOUT) {
            HOSTILE.forEach { name ->
                val cases =
                    listOf(
                        callTool(
                            "build_su_field",
                            arguments(
                                "s1" to name,
                                "s2" to name,
                                "fieldType" to "THERMAL",
                                "quality" to "HARMFUL",
                            ),
                        ) to
                            suField(s1 = name, s2 = name, field = FieldType.THERMAL, quality = ActionQuality.HARMFUL),
                        callTool("build_su_field", arguments("s1" to name, "quality" to "INCOMPLETE")) to
                            incompleteSuField(s1 = name),
                        callTool(
                            "build_physical_contradiction",
                            arguments(
                                "element" to name,
                                "property" to name,
                                "state" to name,
                                "oppositeState" to "other",
                                "stateBecause" to name,
                                "oppositeStateBecause" to name,
                            ),
                        ) to
                            physicalContradiction(
                                element = name,
                                property = name,
                                state = name,
                                oppositeState = "other",
                                stateBecause = name,
                                oppositeStateBecause = name,
                            ),
                    )
                cases.forEach { (result, model) ->
                    val outcome =
                        KtrizScriptHost
                            .evalSource(result.snippet())
                            .shouldBeInstanceOf<KtrizScriptOutcome.Success>()
                    outcome.returnValue shouldBe model
                }
            }
        }
    })
