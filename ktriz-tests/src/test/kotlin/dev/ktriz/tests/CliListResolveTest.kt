package dev.ktriz.tests

import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val COUNTS =
    mapOf("parameters" to 39, "principles" to 40, "fields" to 6, "separations" to 4, "laws" to 8, "solutions" to 76)
private const val FALLBACK = "No German labels are available for this list; showing English."

private fun CliResult.json(): JsonObject = Json.parseToJsonElement(out).jsonObject

private fun JsonObject.text(key: String): String = this[key]!!.jsonPrimitive.content

private fun resolve(
    improving: String,
    worsening: String,
    vararg more: String,
) = cli("resolve", "--improving", improving, "--worsening", worsening, *more)

@Isolate
class CliListResolveTest :
    StringSpec({
        "every list has its entries in English, German and JSON" {
            COUNTS.forEach { (kind, count) ->
                listOf("en", "de").forEach { lang ->
                    val result = cli("list", kind, "--lang", lang)
                    result.exitCode shouldBe 0
                    result.out.lines().count { it.firstOrNull()?.isDigit() == true } shouldBe count
                    cli("list", kind, "--lang", lang, "--output", "json").json()["items"]!!.jsonArray.size shouldBe
                        count
                }
            }
        }

        "laws and solutions say that German labels are missing" {
            cli("list", "laws", "--lang", "de").out shouldStartWith FALLBACK
            cli("list", "solutions", "--lang", "de").out shouldStartWith FALLBACK
            cli("list", "solutions", "--lang", "de").out shouldContain "Klasse 1: Aufbau und Zerstörung"
            val law =
                cli("list", "laws", "--lang", "de", "--output", "json")
                    .json()["items"]!!
                    .jsonArray
                    .first()
                    .jsonObject
            law.text("labelLang") shouldBe "en"
            law.text("group") shouldBe "STATICS"
        }

        "resolve accepts symbols, ids and English or German names" {
            listOf(
                "WEIGHT_OF_MOVING_OBJECT" to "STRENGTH",
                "1" to "14",
                "Weight of moving object" to "strength",
                "Gewicht eines beweglichen Objekts" to "Festigkeit",
            ).forEach { (improving, worsening) ->
                val result = resolve(improving, worsening)
                result.exitCode shouldBe 0
                result.out shouldContain "#28  Mechanics substitution"
                result.out shouldContain "EngineeringParameter.WEIGHT_OF_MOVING_OBJECT"
            }
            resolve("1", "14", "--lang", "de").out shouldContain "#28  Ersetzen mechanischer Wirkprinzipien"
        }

        "the printed Kotlin line runs in the script host" {
            val line =
                resolve("1", "14", "--output", "json").json().text("kotlin")
            val outcome = KtrizScriptHost.evalSource(line)
            (outcome as KtrizScriptOutcome.Success).returnValue.toString() shouldContain "MECHANICS_SUBSTITUTION"
        }

        "an empty matrix cell is a successful answer" {
            val result = resolve("WEIGHT_OF_MOVING_OBJECT", "WEIGHT_OF_STATIONARY_OBJECT")
            result.exitCode shouldBe 0
            result.out shouldContain "leaves this cell empty"
            resolve("1", "2", "--output", "json").json()["empty"]!!.jsonPrimitive.boolean shouldBe true
        }

        "unknown and out-of-range parameters are all reported on stderr" {
            val result = resolve("STRENGHT", "40")
            result.exitCode shouldBe 1
            result.out shouldBe ""
            result.err shouldContain "unknown parameter 'STRENGHT' for --improving"
            result.err shouldContain "STRENGTH (id 14, Strength / Festigkeit)"
            result.err shouldContain "id 40 is out of range; valid ids are 1..39"
            result.err shouldContain "ktriz list parameters"
        }

        "errors as JSON are one document with a kind per problem" {
            val unknown = resolve("STRENGHT", "-1", "--output", "json")
            unknown.exitCode shouldBe 1
            unknown.json().text("errorKind") shouldBe "unknown_parameter"
            unknown.json()["errors"]!!.jsonArray.size shouldBe 2
            resolve("x".repeat(600), "1", "--output", "json").json().text("errorKind") shouldBe "malformed_input"
        }

        "a parameter cannot contradict itself" {
            val result = resolve("14", "STRENGTH", "--output", "json")
            result.exitCode shouldBe 1
            result.json().text("errorKind") shouldBe "self_contradiction"
            resolve("14", "14").err shouldContain "cannot contradict itself"
        }

        "version prints the build version" {
            cli("--version").out.trim() shouldBe "ktriz ${System.getProperty("ktriz.expected.version")}"
        }
    })
