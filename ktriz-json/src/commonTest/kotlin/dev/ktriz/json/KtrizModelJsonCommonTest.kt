package dev.ktriz.json

import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.contradiction
import dev.ktriz.function.functionModel
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.physical.physicalContradiction
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.incompleteSuField
import dev.ktriz.sufield.suField
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private const val HEAD = """{"format":"ktriz-model","version":1,"kind":"""
private const val CONTRADICTION = """$HEAD"contradiction","improving":"SPEED","worsening":"STRENGTH"}"""

private fun roundTrip(
    document: ModelDocument,
    json: String,
) {
    assertEquals(json, KtrizModelJson.encode(document).toString())
    assertEquals(json, KtrizModelJson.encode(KtrizModelJson.decode(json)).toString())
    assertEquals(json, KtrizModelJson.encode(KtrizModelJson.decode(json.encodeToByteArray())).toString())
}

private fun failure(
    path: String,
    message: String,
    decode: () -> Unit,
) {
    val e = assertFailsWith<ModelFormatException> { decode() }
    assertEquals(path to message, e.path to e.message)
}

private fun rejected(
    json: String,
    path: String,
    message: String,
) = failure(path, message) { KtrizModelJson.decode(json) }

/** The `ktriz-model` format reads and writes the same on every platform. */
class KtrizModelJsonCommonTest {
    @Test
    fun roundTripContradiction() {
        roundTrip(
            ModelDocument.OfContradiction(
                contradiction(improving = EngineeringParameter.SPEED, worsening = EngineeringParameter.STRENGTH),
            ),
            CONTRADICTION,
        )
    }

    @Test
    fun roundTripPhysicalContradiction() {
        roundTrip(
            ModelDocument.OfPhysicalContradiction(
                physicalContradiction(
                    element = "Wand",
                    property = "Dicke",
                    state = "dünn",
                    stateBecause = "Gewicht \"g\"",
                    oppositeState = "dick 😀",
                    separation = SeparationPrinciple.IN_SPACE,
                ),
            ),
            """$HEAD"physical_contradiction","element":"Wand","property":"Dicke","state":"dünn",""" +
                """"oppositeState":"dick 😀","stateBecause":"Gewicht \"g\"","separation":"IN_SPACE"}""",
        )
    }

    @Test
    fun roundTripFunctionModel() {
        roundTrip(
            ModelDocument.OfFunctionModel(
                functionModel { harmful(from = component("Säge"), to = component("Holz"), verb = "splittert\n") },
            ),
            """$HEAD"function_model","components":["Säge","Holz"],""" +
                """"edges":[{"from":"Säge","to":"Holz","quality":"HARMFUL","verb":"splittert\n"}]}""",
        )
    }

    @Test
    fun roundTripSuField() {
        roundTrip(
            ModelDocument.OfSuField(
                suField(s1 = "a", s2 = "b", field = FieldType.THERMAL, quality = ActionQuality.HARMFUL),
            ),
            """$HEAD"su_field","s1":"a","s2":"b","fieldType":"THERMAL","quality":"HARMFUL"}""",
        )
        roundTrip(
            ModelDocument.OfSuField(incompleteSuField(s1 = "a")),
            """$HEAD"su_field","s1":"a","quality":"INCOMPLETE"}""",
        )
    }

    @Test
    fun errorTable() {
        rejected("[]", "$", "the document must be a JSON object")
        rejected("{", "$", "the document is not valid JSON")
        rejected("""{"format":"x"}""", "format", "format: expected \"ktriz-model\"")
        rejected(
            """{"format":"ktriz-model","version":2}""",
            "version",
            "version: unsupported version, this kTRIZ reads version 1",
        )
        rejected("""$HEAD"nope"}""", "kind", "kind: unknown kind 'nope'")
        rejected("""$HEAD"contradiction","x":1}""", "x", "x: unknown field")
        rejected(
            """$HEAD"contradiction","improving":null}""",
            "improving",
            "improving: null is not allowed, omit the field",
        )
        rejected("""$HEAD"contradiction"}""", "improving", "improving: required field is missing")
        rejected("""$HEAD"contradiction","improving":1}""", "improving", "improving: must be a string")
        rejected("""$HEAD"contradiction","improving":"FOO"}""", "improving", "improving: unknown value 'FOO'")
        rejected("""$HEAD"su_field","s1":"\uD800","quality":"INCOMPLETE"}""", "s1", "s1: unpaired surrogate character")
        rejected(
            """$HEAD"function_model","components":["a","a"],"edges":[]}""",
            "components[1]",
            "components[1]: duplicate component 'a'",
        )
        rejected(
            """$HEAD"function_model","components":["a"],"edges":[{"from":"b"}]}""",
            "edges[0].from",
            "edges[0].from: 'b' is not a declared component",
        )
    }

    @Test
    fun preflight() {
        rejected("""{"a":1,"a":2}""", "a", "a: duplicate key")
        rejected("""{"a":[{"b":1,"b":2}]}""", "a[0].b", "a[0].b: duplicate key")
        rejected("""{"\u0061":1}""", "\\u0061", "\\u0061: escape sequences are not allowed in keys")
        rejected("[".repeat(9) + "]".repeat(9), "$", "nested deeper than 8 levels")
        rejected("[".repeat(8) + "]".repeat(8), "$", "the document must be a JSON object")
        rejected("\uFEFF$CONTRADICTION", "$", "a byte order mark is not allowed")
        failure("$", "a byte order mark is not allowed") {
            KtrizModelJson.decode("\uFEFF$CONTRADICTION".encodeToByteArray())
        }
    }

    @Test
    fun fieldLimit() {
        fun fields(keys: List<String>) = keys.joinToString(",", "{", "}") { "\"$it\":1" }

        fun unknown(count: Int) = """$HEAD"contradiction",""" + fields((1..count).map { "x$it" }).removePrefix("{")

        // The header counts too: format, version and kind.
        rejected(unknown(61), "x1", "x1: unknown field")
        rejected(unknown(62), "x62", "x62: more than 64 fields in one object")

        // "Aa" and "BB" have the same hash code, and so has every concatenation of such blocks.
        val colliding =
            (0 until 20_000).map { n -> (0 until 15).joinToString("") { if (n shr it and 1 == 0) "Aa" else "BB" } }
        assertEquals(1, colliding.map { it.hashCode() }.toSet().size)
        val tooMany = "${colliding[64]}: more than 64 fields in one object"
        rejected(fields(colliding), colliding[64], tooMany)
        rejected(
            """{"edges":[${fields(colliding)}]}""",
            "edges[0].${colliding[64]}",
            "edges[0].$tooMany",
        )
    }

    @Test
    fun unquotedKeys() {
        rejected("""{format:"ktriz-model"}""", "$", "the document is not valid JSON")
        rejected("""{"a":1,b:2}""", "$", "the document is not valid JSON")
    }

    @Test
    fun invalidUtf8() {
        val invalid =
            listOf(
                intArrayOf(0xFF),
                intArrayOf(0xC0, 0x80),
                intArrayOf(0xED, 0xA0, 0x80),
                intArrayOf(0xE2, 0x82),
            )
        for (bytes in invalid) {
            failure("$", "the document is not valid UTF-8") {
                KtrizModelJson.decode(ByteArray(bytes.size) { bytes[it].toByte() })
            }
        }
    }

    @Test
    fun byteCount() {
        assertEquals(3, utf8Size("abc"))
        assertEquals(2, utf8Size("ü"))
        assertEquals(3, utf8Size("€"))
        assertEquals(4, utf8Size("😀"))
        assertEquals(1, utf8Size("\uD800"))
        assertEquals(1, utf8Size("\uDC00"))
        assertEquals(3, utf8Size("\uDC00ü"))
    }

    @Test
    fun sizeLimit() {
        val tooLarge = "the document is larger than ${KtrizModelJson.MAX_DOCUMENT_BYTES} bytes"
        val document = """$HEAD"su_field","s1":"ü","quality":"INCOMPLETE"}"""
        val padding = KtrizModelJson.MAX_DOCUMENT_BYTES - document.encodeToByteArray().size
        for (length in listOf(padding - 1, padding)) {
            val text = document + " ".repeat(length)
            KtrizModelJson.decode(text)
            KtrizModelJson.decode(text.encodeToByteArray())
        }
        val over = document + " ".repeat(padding + 1)
        failure("$", tooLarge) { KtrizModelJson.decode(over) }
        failure("$", tooLarge) { KtrizModelJson.decode(over.encodeToByteArray()) }
    }
}
