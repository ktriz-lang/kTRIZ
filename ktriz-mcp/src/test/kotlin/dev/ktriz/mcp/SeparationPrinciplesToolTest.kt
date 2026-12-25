package dev.ktriz.mcp

import dev.ktriz.mcp.tools.listSeparationPrinciplesHandler
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SeparationPrinciplesToolTest :
    StringSpec({
        "list_separation_principles reports that no inventive-principle mapping is bundled" {
            val structured = listSeparationPrinciplesHandler(null).structuredContent!!
            structured["inventivePrincipleMapping"]!!.jsonPrimitive.content shouldBe "none"
            structured["separationPrinciples"]!!.jsonArray.forEach {
                it.jsonObject.containsKey("inventivePrinciples") shouldBe false
            }
        }
    })
