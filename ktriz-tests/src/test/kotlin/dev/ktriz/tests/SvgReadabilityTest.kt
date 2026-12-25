package dev.ktriz.tests

import dev.ktriz.function.Component
import dev.ktriz.function.FunctionModel
import dev.ktriz.function.functionModel
import dev.ktriz.render.kuml.SvgRenderOptions
import dev.ktriz.render.kuml.renderSvg
import dev.ktriz.sufield.ActionQuality
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import dev.ktriz.sufield.chainSuField
import dev.ktriz.sufield.doubleSuField
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

private fun xml(svg: String): Document =
    DocumentBuilderFactory
        .newInstance()
        .newDocumentBuilder()
        .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))

private fun Document.all(tag: String): List<Element> =
    getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }

private fun Element.number(name: String): Double = getAttribute(name).toDouble()

private fun Element.childElements(): List<Element> =
    (0 until childNodes.length).map { childNodes.item(it) }.filterIsInstance<Element>()

private fun Element.ownText(): String =
    (0 until childNodes.length)
        .map { childNodes.item(it) }
        .filter { it.nodeType == Node.TEXT_NODE || it is Element && it.tagName == "tspan" }
        .joinToString("") { it.textContent }

private class Extent {
    var minX = Double.MAX_VALUE
    var minY = Double.MAX_VALUE
    var maxX = -Double.MAX_VALUE
    var maxY = -Double.MAX_VALUE

    fun add(
        x: Double,
        y: Double,
        pad: Double = 0.0,
    ) {
        minX = minOf(minX, x - pad)
        minY = minOf(minY, y - pad)
        maxX = maxOf(maxX, x + pad)
        maxY = maxOf(maxY, y + pad)
    }
}

private val frc = FontRenderContext(null, true, true)

/** The extent of everything drawn except the paper, in the canvas' own coordinates. */
private fun drawnExtent(doc: Document): Extent {
    val e = Extent()
    val g = doc.all("g").firstOrNull { it.hasAttribute("transform") }
    val offset =
        g
            ?.getAttribute("transform")
            ?.removePrefix("translate(")
            ?.removeSuffix(")")
            ?.split(",")
            ?.map { it.toDouble() }
    val tx = offset?.get(0) ?: 0.0
    val ty = offset?.get(1) ?: 0.0
    doc.all("rect").filter { it.getAttribute("class") != "ktriz-paper" }.forEach {
        e.add(it.number("x") + tx - 1, it.number("y") + ty - 1)
        e.add(it.number("x") + it.number("width") + tx + 1, it.number("y") + it.number("height") + ty + 1)
    }
    doc.all("circle").forEach { e.add(it.number("cx") + tx, it.number("cy") + ty, it.number("r") + 1) }
    doc.all("path").forEach { path ->
        val numbers = Regex("-?\\d+(?:\\.\\d+)?").findAll(path.getAttribute("d")).map { it.value.toDouble() }
        numbers.toList().chunked(2).forEach { (x, y) ->
            e.add(x + tx, y + ty, path.number("stroke-width") / 2)
        }
    }
    doc.all("polygon").forEach { polygon ->
        polygon.getAttribute("points").split(" ").forEach {
            val (x, y) = it.split(",")
            e.add(x.toDouble() + tx, y.toDouble() + ty)
        }
    }
    doc.all("text").forEach { text ->
        val size = text.number("font-size").toInt()
        val bounds = Font(Font.SANS_SERIF, Font.PLAIN, size).getStringBounds(text.ownText(), frc)
        val width = bounds.width * 1.10
        val x = text.number("x") + tx
        val left =
            when (text.getAttribute("text-anchor")) {
                "middle" -> x - width / 2
                "end" -> x - width
                else -> x
            }
        val middle = text.getAttribute("dominant-baseline") == "middle"
        val baseline = text.number("y") + ty + if (middle) size * 0.3 else 0.0
        val halo = if (text.hasAttribute("paint-order")) 1.5 else 0.0
        e.add(left - halo, baseline + bounds.y - halo)
        e.add(left + width + halo, baseline + bounds.y + bounds.height + halo)
    }
    return e
}

/** Every side keeps the 16px margin; a stroke or a text reaches it within 1px. */
private fun checkMargins(svg: String) {
    val doc = xml(svg)
    val e = drawnExtent(doc)
    e.minX shouldBe (16.0 plusOrMinus 1.0)
    e.minY shouldBe (16.0 plusOrMinus 1.0)
    (doc.documentElement.number("width") - e.maxX) shouldBe (16.0 plusOrMinus 1.0)
    (doc.documentElement.number("height") - e.maxY) shouldBe (16.0 plusOrMinus 1.0)
}

private val allQualities =
    functionModel {
        val a = component("A")
        useful(a, a, "u")
        insufficient(a, a, "i")
        excessive(a, a, "e")
        harmful(a, a, "h")
    }

private val bundle =
    functionModel {
        val a = component("Alpha")
        val b = component("Beta")
        repeat(12) { i ->
            when (i % 4) {
                0 -> harmful(a, b, "h$i")
                1 -> excessive(b, a, "e$i")
                2 -> useful(a, b, "u$i")
                else -> insufficient(b, a, "i$i")
            }
        }
    }

private fun suField(quality: SuFieldQuality) =
    SuField.of(s1 = Component("Workpiece"), s2 = Component("Wheel"), field = FieldType.MECHANICAL, quality = quality)

private fun chain(quality: ActionQuality) =
    chainSuField(
        s1 = "Workpiece",
        s2 = "Wheel",
        s3 = "Spindle",
        field1 = FieldType.MECHANICAL,
        quality1 = quality,
        field2 = FieldType.ELECTRIC,
        quality2 = quality,
    )

private fun double(quality: ActionQuality) =
    doubleSuField(
        s1 = "Workpiece",
        s2 = "Wheel",
        field1 = FieldType.MECHANICAL,
        quality1 = quality,
        field2 = FieldType.ELECTRIC,
        quality2 = quality,
    )

private val s1Only = SuField.of(s1 = Component("W"), s2 = null, field = null, quality = SuFieldQuality.INCOMPLETE)

private fun legendLabels(svg: String): List<String> =
    xml(svg).all("text").filter { it.getAttribute("class") == "ktriz-legend-label" }.map { it.textContent }

private fun legends(svg: String): List<Element> =
    xml(svg).all("g").filter {
        it.getAttribute("class") == "ktriz-legend"
    }

private fun title(svg: String): String =
    xml(svg)
        .documentElement
        .childElements()
        .first { it.tagName == "title" }
        .textContent

private fun desc(svg: String): String =
    xml(svg)
        .documentElement
        .childElements()
        .first { it.tagName == "desc" }
        .textContent

class SvgReadabilityTest :
    StringSpec({
        "every side keeps a 16px margin: wavy self-loop, loop stack, bundle, wide legend, Su-Field" {
            val wavyLoop =
                functionModel {
                    val t = component("Turbine")
                    harmful(t, t, "cracks")
                }
            listOf<FunctionModel>(wavyLoop, allQualities, bundle).forEach { checkMargins(it.renderSvg()) }
            SuFieldQuality.entries.filter { it != SuFieldQuality.INCOMPLETE }.forEach {
                checkMargins(suField(it).renderSvg())
            }
            checkMargins(s1Only.renderSvg())
            ActionQuality.entries.forEach { quality ->
                checkMargins(chain(quality).renderSvg())
                checkMargins(double(quality).renderSvg())
            }
            checkMargins(functionModel { component("X") }.renderSvg())
        }

        "the legend lists exactly the drawn qualities in a fixed order" {
            legendLabels(allQualities.renderSvg()) shouldBe listOf("useful", "insufficient", "excessive", "harmful")
            val two =
                functionModel {
                    val a = component("A")
                    val b = component("B")
                    harmful(a, b, "x")
                    useful(b, a, "y")
                }
            legendLabels(two.renderSvg()) shouldBe listOf("useful", "harmful")
            legendLabels(suField(SuFieldQuality.EXCESSIVE).renderSvg()) shouldBe listOf("S2 acts on S1: excessive")
        }

        "there is no legend without a drawn action" {
            legends(functionModel {}.renderSvg()).shouldBeEmpty()
            legends(functionModel { component("A") }.renderSvg()).shouldBeEmpty()
            legends(s1Only.renderSvg()).shouldBeEmpty()
        }

        "legend and background can be switched off" {
            val plain = allQualities.renderSvg(SvgRenderOptions(legend = false, background = false))
            legends(plain).shouldBeEmpty()
            xml(plain).all("rect").filter { it.getAttribute("class") == "ktriz-paper" }.shouldBeEmpty()
            val sf = suField(SuFieldQuality.HARMFUL).renderSvg(SvgRenderOptions(legend = false, background = false))
            legends(sf).shouldBeEmpty()
            xml(sf).all("rect").shouldBeEmpty()
            checkMargins(plain)
        }

        "the paper covers the whole canvas and renderSvg() equals the default options" {
            listOf(allQualities.renderSvg(), suField(SuFieldQuality.COMPLETE).renderSvg()).forEach { svg ->
                val doc = xml(svg)
                val paper = doc.all("rect").single { it.getAttribute("class") == "ktriz-paper" }
                paper.number("x") shouldBe 0.0
                paper.number("y") shouldBe 0.0
                paper.number("width") shouldBe doc.documentElement.number("width")
                paper.number("height") shouldBe doc.documentElement.number("height")
                paper.parentNode shouldBe doc.documentElement
            }
            allQualities.renderSvg() shouldBe allQualities.renderSvg(SvgRenderOptions())
            s1Only.renderSvg() shouldBe s1Only.renderSvg(SvgRenderOptions())
        }

        "the root is an image whose first children are title and desc, also for empty and hostile models" {
            val evil = "<script>&\"'\u0001\uD800x"
            val hostile =
                functionModel {
                    val a = component(evil)
                    val b = component("B & C")
                    useful(a, b, "<verb>&amp;")
                    component("Lone <one>")
                }
            val hostileField = SuField.of(s1 = Component(evil), s2 = null, field = null, quality = s1Only.quality)
            listOf(functionModel {}.renderSvg(), hostile.renderSvg(), hostileField.renderSvg()).forEach { svg ->
                val root = xml(svg).documentElement
                root.getAttribute("role") shouldBe "img"
                root.childElements().take(2).map { it.tagName } shouldHaveSize 2
                root.childElements()[0].tagName shouldBe "title"
                root.childElements()[1].tagName shouldBe "desc"
                svg shouldNotContain "<script"
            }
            // Escaped exactly once: the parsed text is the original, apart from the XML-illegal characters.
            desc(hostile.renderSvg()) shouldBe
                "<script>&\"'x <verb>&amp; B & C (useful). Components without functions: Lone <one>."
        }

        "title and desc describe the model, with singular and plural" {
            val one =
                functionModel {
                    val a = component("Coolant")
                    val b = component("Engine")
                    useful(a, b, "cools")
                }
            title(one.renderSvg()) shouldBe "TRIZ function model: 2 components, 1 function"
            desc(one.renderSvg()) shouldBe "Coolant cools Engine (useful)."
            val lonely = functionModel { component("Sensor") }
            title(lonely.renderSvg()) shouldBe "TRIZ function model: 1 component, 0 functions"
            desc(lonely.renderSvg()) shouldBe "No functions. Components without functions: Sensor."
            title(functionModel {}.renderSvg()) shouldBe "TRIZ function model: empty"
            desc(functionModel {}.renderSvg()) shouldBe "No components."

            val sf = suField(SuFieldQuality.INSUFFICIENT).renderSvg()
            title(sf) shouldBe "Su-Field model: insufficient"
            desc(sf) shouldBe "S1: Workpiece. S2: Wheel. Field: Mechanical. S2 acts on S1: insufficient."
            title(s1Only.renderSvg()) shouldBe "Su-Field model: incomplete"
            desc(s1Only.renderSvg()) shouldBe "S1: W. S2: none. Field: none. Incomplete model: no action."
        }

        "no style, id or reference attributes and no url() are emitted" {
            listOf(allQualities.renderSvg(), bundle.renderSvg(), suField(SuFieldQuality.HARMFUL).renderSvg())
                .forEach { svg ->
                    svg shouldNotContain "url("
                    svg shouldNotContain "<style"
                    xml(svg).all("*").forEach { element ->
                        listOf("style", "id", "href", "xlink:href").forEach { element.hasAttribute(it) shouldBe false }
                    }
                    svg shouldNotContain "NaN"
                    svg shouldNotContain "Infinity"
                }
        }
    })
