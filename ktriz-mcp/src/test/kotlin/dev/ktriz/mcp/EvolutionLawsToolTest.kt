package dev.ktriz.mcp

import dev.ktriz.evolution.EvolutionLaw
import dev.ktriz.mcp.tools.listEvolutionLawsHandler
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

// @Isolate: one test swaps System.out.
@Isolate
class EvolutionLawsToolTest :
    StringSpec({
        "list_evolution_laws returns eight ordered entries with all fields and ignores unknown arguments" {
            val r = listEvolutionLawsHandler(buildJsonObject { put("bogus", "x") })
            r.isError.shouldBeNull()
            val st: JsonObject = r.structuredContent!!
            st["count"]!!.jsonPrimitive.int shouldBe 8
            val arr = st["evolutionLaws"]!!.jsonArray.map { it.jsonObject }
            arr.map { it["id"]!!.jsonPrimitive.int } shouldContainExactly (1..8).toList()
            arr.forEach {
                it.keys shouldBe setOf("id", "symbol", "labelEn", "group", "description")
                it["symbol"]!!.jsonPrimitive.content shouldBe EvolutionLaw.ofId(it["id"]!!.jsonPrimitive.int).name
            }
            st["scope"]!!.jsonPrimitive.content shouldBe "classical_laws_only"
            st["note"]!!.jsonPrimitive.content shouldContain "No evolution lines"
        }

        "list_evolution_laws writes nothing to stdout" {
            val original = System.out
            val captured = java.io.ByteArrayOutputStream()
            System.setOut(java.io.PrintStream(captured, true, Charsets.UTF_8))
            try {
                listEvolutionLawsHandler(null)
            } finally {
                System.setOut(original)
            }
            captured.toString(Charsets.UTF_8) shouldBe ""
        }
    })
