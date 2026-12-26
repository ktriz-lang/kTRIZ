package dev.ktriz.tests

import dev.ktriz.analysis.toText
import dev.ktriz.analysis.trizAnalysis
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.contradiction
import dev.ktriz.core.text
import dev.ktriz.script.KtrizScriptHost
import dev.ktriz.script.KtrizScriptOutcome
import io.kotest.core.annotation.Isolate
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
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
            listOf(
                result to "Questions for an empty cell:",
                resolve("1", "2", "--lang", "de") to "Fragen zur leeren Zelle:",
            ).forEach { (output, heading) ->
                val lines = output.out.trim().lines()
                lines shouldContain heading
                lines.count { it.startsWith("  - ") } shouldBe 3
                lines.last() shouldStartWith "Kotlin: "
            }
            result.out shouldContain "  - Can the conflict be stated as a physical contradiction"
            resolve("1", "2", "--output", "json").json().keys.toList() shouldBe
                listOf("status", "improving", "worsening", "empty", "principles", "kotlin")
            resolve("1", "2", "--output", "json").json()["empty"]!!.jsonPrimitive.boolean shouldBe true
        }

        "a filled matrix cell gets no questions" {
            resolve("1", "14").out shouldNotContain "Questions"
            resolve("1", "14", "--lang", "de").out shouldNotContain "Fragen"
        }

        "resolve asks the same questions about an empty cell as the analysis report" {
            val report =
                trizAnalysis(title = "t", description = "d") {
                    add(
                        contradiction(
                            improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
                            worsening = EngineeringParameter.WEIGHT_OF_STATIONARY_OBJECT,
                        ),
                    )
                }
            TextLanguage.entries.forEach { language ->
                val questions =
                    resolve("1", "2", "--lang", language.name.lowercase())
                        .out
                        .lines()
                        .filter { it.startsWith("  - ") }
                questions.size shouldBe 3
                val reportLines = report.toText(language).lines().map { it.trim() }
                questions.forEach { reportLines shouldContain it.trim() }
            }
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

        "principle explains one principle in English and German" {
            val english = cli("principle", "28")
            english.exitCode shouldBe 0
            english.out shouldStartWith "#28  Mechanics substitution  (MECHANICS_SUBSTITUTION)"
            english.out shouldContain "What to do:\n  - "
            english.out shouldContain "Examples:\n  - "
            val german = cli("principle", "Segmentierung", "--lang", "de").out
            german shouldStartWith "#1  Segmentierung  (SEGMENTATION)"
            german shouldContain "Vorgehen:"
            german shouldContain "Beispiele:"
        }

        "principle as JSON carries the whole description" {
            val document = cli("principle", "SEGMENTATION", "--lang", "de", "--output", "json").json()
            document.text("status") shouldBe "success"
            document.text("lang") shouldBe "de"
            val principle = document["principle"]!!.jsonObject
            listOf("id", "symbol", "labelEn", "labelDe", "summary").forEach { principle.text(it) }
            principle.text("label") shouldBe "Segmentierung"
            principle["actions"]!!.jsonArray.size shouldBe 3
            principle["examples"]!!.jsonArray.size shouldBe 2
        }

        "an unknown principle is reported with suggestions and leaves stdout empty" {
            val typo = cli("principle", "Segmentaton")
            typo.exitCode shouldBe 1
            typo.out shouldBe ""
            typo.err shouldContain "unknown principle 'Segmentaton'"
            typo.err shouldContain "Did you mean:"
            typo.err shouldContain "SEGMENTATION (id 1, Segmentation / Segmentierung)"
            typo.err shouldContain "ktriz list principles"
            val range = cli("principle", "41")
            range.out shouldBe ""
            range.err shouldContain "id 41 is out of range; valid ids are 1..40"
            val json = cli("principle", "x".repeat(600), "--output", "json")
            json.exitCode shouldBe 1
            json.json().text("errorKind") shouldBe "malformed_input"
            cli("principle", "Segmentaton", "--output", "json").json().text("errorKind") shouldBe "unknown_principle"
        }

        "resolve shows the summary of each recommended principle in the chosen language" {
            val summary = InventivePrinciple.MECHANICS_SUBSTITUTION.text(TextLanguage.DE).summary
            resolve("1", "14", "--lang", "de").out shouldContain
                "  #28  Ersetzen mechanischer Wirkprinzipien\n      $summary"
            val principle =
                resolve("1", "14", "--lang", "de", "--output", "json")
                    .json()["principles"]!!
                    .jsonArray
                    .first()
                    .jsonObject
            principle.text("summary") shouldBe summary
        }

        "list principles keeps one line per entry and adds the summary to JSON" {
            val lines = cli("list", "principles", "--lang", "de").out.trim().lines()
            lines.size shouldBe 40
            lines.first() shouldBe "1  SEGMENTATION  Segmentierung"
            cli("list", "principles", "--lang", "de", "--output", "json")
                .json()["items"]!!
                .jsonArray
                .first()
                .jsonObject
                .text("summary") shouldBe InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary
        }

        "version prints the build version" {
            cli("--version").out.trim() shouldBe "ktriz ${System.getProperty("ktriz.expected.version")}"
        }
    })
