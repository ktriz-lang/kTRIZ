package dev.ktriz.tests

import dev.ktriz.function.MAX_MODEL_TEXT_LENGTH
import dev.ktriz.render.kuml.SvgRenderOptions
import dev.ktriz.render.kuml.renderSvg
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.ActionQuality.COMPLETE
import dev.ktriz.sufield.ActionQuality.EXCESSIVE
import dev.ktriz.sufield.ActionQuality.HARMFUL
import dev.ktriz.sufield.ActionQuality.INSUFFICIENT
import dev.ktriz.sufield.ChainSuField
import dev.ktriz.sufield.DoubleSuField
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.awt.Font
import java.awt.font.FontRenderContext
import java.awt.geom.Rectangle2D
import java.io.ByteArrayInputStream
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.ceil
import kotlin.math.hypot

private const val RED = "#B3261E"

private fun xml(svg: String): Document =
    DocumentBuilderFactory
        .newInstance()
        .newDocumentBuilder()
        .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))

private fun Document.all(tag: String): List<Element> =
    getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }

private fun Document.byClass(
    tag: String,
    cssClass: String,
) = all(tag).filter { it.getAttribute("class") == cssClass }

private fun Element.number(name: String): Double = getAttribute(name).toDouble()

private fun Element.ownText(): String =
    (0 until childNodes.length)
        .map { childNodes.item(it) }
        .filter { it.nodeType == Node.TEXT_NODE }
        .joinToString("") { it.nodeValue }

private fun chain(
    action1: ActionQuality = INSUFFICIENT,
    action2: ActionQuality = HARMFUL,
    s1: String = "Workpiece",
    s2: String = "Grinding wheel",
    s3: String = "Spindle",
): ChainSuField =
    chainSuField(
        s1 = s1,
        s2 = s2,
        s3 = s3,
        field1 = FieldType.MECHANICAL,
        quality1 = action1,
        field2 = FieldType.THERMAL,
        quality2 = action2,
    )

private fun double(
    action1: ActionQuality = INSUFFICIENT,
    action2: ActionQuality = HARMFUL,
    s1: String = "Workpiece",
    s2: String = "Grinding wheel",
): DoubleSuField =
    doubleSuField(
        s1 = s1,
        s2 = s2,
        field1 = FieldType.MECHANICAL,
        quality1 = action1,
        field2 = FieldType.THERMAL,
        quality2 = action2,
    )

/** Circle centres by symbol, relative to the centre of S1. */
private fun centres(doc: Document): Map<String, Pair<Double, Double>> {
    val symbols = doc.byClass("text", "su-field-symbol")
    val s1 = symbols.single { it.textContent == "S1" }

    // The coordinates are floats, so the differences are rounded to a hundredth.
    fun diff(
        e: Element,
        axis: String,
    ) = Math.round((e.number(axis) - s1.number(axis)) * 100) / 100.0
    return symbols.associate { it.textContent to (diff(it, "x") to diff(it, "y")) }
}

private fun arrowTips(doc: Document): List<Pair<Double, Double>> {
    val s1 = doc.byClass("text", "su-field-symbol").single { it.textContent == "S1" }
    return doc.byClass("polygon", "su-field-arrow").map { polygon ->
        val (x, y) = polygon.getAttribute("points").split(" ")[0].split(",")
        x.toDouble() - s1.number("x") to y.toDouble() - s1.number("y")
    }
}

private fun points(path: Element): List<Pair<Double, Double>> =
    Regex("-?\\d+(?:\\.\\d+)?(?:E-?\\d+)?")
        .findAll(path.getAttribute("d"))
        .map { it.value.toDouble() }
        .toList()
        .chunked(2)
        .map { it[0] to it[1] }

private val frc = FontRenderContext(null, true, true)

private fun box(text: Element): Rectangle2D {
    val size = text.number("font-size").toInt()
    val bounds = Font(Font.SANS_SERIF, Font.PLAIN, size).getStringBounds(text.ownText(), frc)
    val left =
        when (text.getAttribute("text-anchor")) {
            "middle" -> text.number("x") - bounds.width / 2
            "end" -> text.number("x") - bounds.width
            else -> text.number("x")
        }
    val middle = text.getAttribute("dominant-baseline") == "middle"
    val baseline = text.number("y") + if (middle) size * 0.3 else 0.0
    return Rectangle2D.Double(left, baseline + bounds.y, bounds.width, bounds.height)
}

/** Every outside text (names, fields, action labels, legend) lies inside the canvas and covers no other. */
private fun checkTexts(svg: String) {
    val doc = xml(svg)
    val width = doc.documentElement.number("width")
    val height = doc.documentElement.number("height")
    val texts = doc.all("text").filter { it.getAttribute("class") != "su-field-symbol" }
    texts.forEach { text ->
        val b = box(text)
        check(b.minX >= 0 && b.minY >= 0 && b.maxX <= width && b.maxY <= height) {
            "outside the canvas: ${text.ownText()} $b"
        }
    }
    texts.forEachIndexed { i, a ->
        texts.drop(i + 1).forEach { b ->
            check(!box(a).intersects(box(b))) { "overlap: ${a.ownText()} / ${b.ownText()}" }
        }
    }
    // No line runs through a text: sample every segment of every path.
    val lines = doc.all("path").map { points(it) }
    texts.forEach { text ->
        val b = box(text)
        lines.forEach { line ->
            line.zipWithNext().forEach { (p, q) ->
                val steps = ceil(hypot(q.first - p.first, q.second - p.second)).toInt().coerceAtLeast(1)
                for (step in 0..steps) {
                    val t = step.toDouble() / steps
                    val x = p.first + (q.first - p.first) * t
                    val y = p.second + (q.second - p.second) * t
                    check(!b.contains(x, y)) { "a line crosses ${text.ownText()} at $x,$y" }
                }
            }
        }
    }
}

private val longName = "W".repeat(MAX_MODEL_TEXT_LENGTH)

class ExtendedSuFieldSvgRendererTest :
    StringSpec({
        "a chain places S1, S2, S3 in a row with F1 and F2 above the pairs" {
            val doc = xml(chain().renderSvg())
            centres(doc) shouldBe
                mapOf(
                    "S1" to (0.0 to 0.0),
                    "S2" to (220.0 to 0.0),
                    "S3" to (440.0 to 0.0),
                    "F1" to (110.0 to -150.0),
                    "F2" to (330.0 to -150.0),
                )
            doc.byClass("circle", "su-field-vertex") shouldHaveSize 5
            doc.byClass("path", "su-field-leg") shouldHaveSize 4
        }

        "both chain actions point right to left into their target" {
            val tips = arrowTips(xml(chain().renderSvg()))
            tips shouldHaveSize 2
            tips[0].first shouldBe (21.0 plusOrMinus 0.01)
            tips[1].first shouldBe (241.0 plusOrMinus 0.01)
            tips.forEach { it.second shouldBe (0.0 plusOrMinus 0.01) }
        }

        "a double model places F1 above and F2 below, both actions from S2 to S1, F1 on top" {
            val doc = xml(double().renderSvg())
            centres(doc) shouldBe
                mapOf(
                    "S1" to (0.0 to 0.0),
                    "S2" to (220.0 to 0.0),
                    "F1" to (110.0 to -150.0),
                    "F2" to (110.0 to 150.0),
                )
            doc.byClass("circle", "su-field-vertex") shouldHaveSize 4
            doc.byClass("path", "su-field-leg") shouldHaveSize 4
            val tips = arrowTips(doc)
            tips shouldHaveSize 2
            tips[0].first shouldBe (17.23 plusOrMinus 0.01)
            tips[0].second shouldBe (-12.0 plusOrMinus 0.01)
            tips[1].first shouldBe (17.23 plusOrMinus 0.01)
            tips[1].second shouldBe (12.0 plusOrMinus 0.01)
        }

        "each action carries a label with its field number, also without legend and background" {
            listOf<ExtendedSuField>(chain(), double()).forEach { model ->
                val svg = model.renderSvg(SvgRenderOptions(legend = false, background = false))
                val doc = xml(svg)
                val labels = doc.byClass("text", "su-field-action-label")
                labels.map { it.textContent } shouldBe listOf("F1: insufficient", "F2: harmful")
                labels.map { it.getAttribute("fill") } shouldBe listOf("#000000", RED)
                doc.byClass("g", "ktriz-legend").shouldBeEmpty()
                doc.all("rect").shouldBeEmpty()
            }
        }

        "two harmful actions are wavy and red in line, head, label and legend" {
            listOf<ExtendedSuField>(chain(HARMFUL, HARMFUL), double(HARMFUL, HARMFUL)).forEach { model ->
                val doc = xml(model.renderSvg())
                val actions = doc.byClass("path", "su-field-action")
                actions shouldHaveSize 2
                actions.forEach {
                    it.getAttribute("stroke") shouldBe RED
                    (points(it).size > 5) shouldBe true
                }
                doc.byClass("polygon", "su-field-arrow").map { it.getAttribute("fill") } shouldBe listOf(RED, RED)
                doc.byClass("text", "su-field-action-label").map { it.getAttribute("fill") } shouldBe listOf(RED, RED)
                doc.byClass("path", "ktriz-legend-line").map { it.getAttribute("stroke") } shouldBe listOf(RED, RED)
            }
        }

        "two excessive actions are doubled lines with one head each" {
            listOf<ExtendedSuField>(chain(EXCESSIVE, EXCESSIVE), double(EXCESSIVE, EXCESSIVE)).forEach { model ->
                val doc = xml(model.renderSvg())
                doc.byClass("path", "su-field-action") shouldHaveSize 4
                doc.byClass("polygon", "su-field-arrow") shouldHaveSize 2
            }
        }

        "insufficient dashes the action, complete is a plain line" {
            val doc = xml(chain(INSUFFICIENT, COMPLETE).renderSvg())
            val (first, second) = doc.byClass("path", "su-field-action")
            first.hasAttribute("stroke-dasharray") shouldBe true
            second.hasAttribute("stroke-dasharray") shouldBe false
        }

        "legend, title and desc name F1 first" {
            fun legend(svg: String) = xml(svg).byClass("text", "ktriz-legend-label").map { it.textContent }

            fun head(
                svg: String,
                tag: String,
            ) = xml(svg).all(tag).first { it.parentNode == it.ownerDocument.documentElement }.textContent

            val c = chain().renderSvg()
            legend(c) shouldBe
                listOf("F1 (Mechanical): S2 acts on S1: insufficient", "F2 (Thermal): S3 acts on S2: harmful")
            head(c, "title") shouldBe "Chain Su-Field model: F1 insufficient, F2 harmful"
            head(c, "desc") shouldBe
                "S1: Workpiece. S2: Grinding wheel. S3: Spindle. F1: Mechanical. F2: Thermal. " +
                "S2 acts on S1 through F1: insufficient. S3 acts on S2 through F2: harmful."

            val d = double().renderSvg()
            legend(d) shouldBe
                listOf("F1 (Mechanical): S2 acts on S1: insufficient", "F2 (Thermal): S2 acts on S1: harmful")
            head(d, "title") shouldBe "Double Su-Field model: F1 insufficient, F2 harmful"
            head(d, "desc") shouldBe
                "S1: Workpiece. S2: Grinding wheel. F1: Mechanical. F2: Thermal. " +
                "S2 acts on S1 through F1: insufficient. S2 acts on S1 through F2: harmful."
        }

        "XML-hostile names are escaped once and stay well formed, surrogate pairs survive" {
            val evil = "<script>&\"'\u0000\b\uD800x"
            val emoji = "Grinder\uD83D\uDD27"
            listOf<ExtendedSuField>(
                chain(s1 = evil, s2 = emoji, s3 = "a & b"),
                double(s1 = evil, s2 = emoji),
            ).forEach { model ->
                val svg = model.renderSvg()
                val doc = xml(svg)
                svg shouldNotContain "<script"
                svg shouldContain emoji
                svg shouldNotContain "&amp;lt;"
                svg shouldNotContain "style"
                doc.byClass("text", "su-field-label").any { it.textContent == "<script>&\"'x" } shouldBe true
            }
        }

        "rendering is deterministic" {
            chain().renderSvg() shouldBe chain().renderSvg()
            double().renderSvg() shouldBe double().renderSvg()
        }

        "texts stay on the canvas, off each other and off the lines, for short and maximal names" {
            ActionQuality.entries.forEach { a1 ->
                ActionQuality.entries.forEach { a2 ->
                    listOf<ExtendedSuField>(
                        chain(a1, a2),
                        double(a1, a2),
                        chain(a1, a2, s1 = longName, s2 = longName, s3 = longName),
                        double(a1, a2, s1 = longName, s2 = longName),
                    ).forEach { checkTexts(it.renderSvg()) }
                }
            }
        }

        "maximal names are cut with a title and keep the chain below 1300 px" {
            val doc = xml(chain(s1 = longName, s2 = longName, s3 = longName).renderSvg())
            doc.all("title").count { it.textContent == longName } shouldBe 3
            (doc.documentElement.number("width") < 1300.0) shouldBe true
        }

        "chain and double models keep their reference structure (font-independent)" {
            shouldMatchReference(chain().renderSvg(), resource("chain-su-field.svg"))
            shouldMatchReference(double().renderSvg(), resource("double-su-field.svg"))
        }

        // Samples for visual inspection, written to build/sample-output/su-field/.
        afterSpec {
            val dir = File("build/sample-output/su-field").apply { mkdirs() }
            val samples =
                buildMap {
                    ActionQuality.entries.forEach { q ->
                        put("chain-${q.name.lowercase()}", chain(q, q).renderSvg())
                        put("double-${q.name.lowercase()}", double(q, q).renderSvg())
                    }
                    put("chain-mixed", chain().renderSvg())
                    put("double-mixed", double().renderSvg())
                    put("chain-mixed-no-legend", chain().renderSvg(SvgRenderOptions(legend = false)))
                    put("double-mixed-no-legend", double().renderSvg(SvgRenderOptions(legend = false)))
                    put("chain-long-names", chain(s1 = longName, s2 = longName, s3 = longName).renderSvg())
                    put("double-long-names", double(s1 = longName, s2 = longName).renderSvg())
                }
            samples.forEach { (name, svg) -> File(dir, "$name.svg").writeText(svg) }
        }
    })
