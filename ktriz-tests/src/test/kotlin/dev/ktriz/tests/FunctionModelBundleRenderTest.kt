package dev.ktriz.tests

import dev.ktriz.function.FunctionModel
import dev.ktriz.function.functionModel
import dev.ktriz.render.kuml.SvgRenderOptions
import dev.ktriz.render.kuml.renderSvg
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuFieldQuality
import dev.ktriz.sufield.suField
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThanOrEqualTo
import io.kotest.matchers.shouldBe
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.awt.Font
import java.awt.font.FontRenderContext
import java.io.ByteArrayInputStream
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private fun parse(svg: String): Document =
    DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(
        ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)),
    )

private fun Document.tags(tag: String): List<Element> =
    getElementsByTagName(tag).let { list -> (0 until list.length).map { list.item(it) as Element } }

private fun Document.translate(): Pair<Double, Double> {
    val g = tags("g").firstOrNull { it.hasAttribute("transform") } ?: return 0.0 to 0.0
    val m = Regex("translate\\((-?[0-9.]+),(-?[0-9.]+)\\)").find(g.getAttribute("transform")) ?: return 0.0 to 0.0
    return m.groupValues[1].toDouble() to m.groupValues[2].toDouble()
}

private fun Document.byClass(
    tag: String,
    cssClass: String,
): List<Element> = tags(tag).filter { it.getAttribute("class") == cssClass }

private data class P(
    val x: Double,
    val y: Double,
)

private fun pathPoints(d: String): List<P> {
    val nums = Regex("-?\\d+\\.?\\d*(?:E-?\\d+)?").findAll(d).map { it.value.toDouble() }.toList()
    return nums.chunked(2).map { P(it[0], it[1]) }
}

private fun cross(
    o: P,
    a: P,
    b: P,
): Double = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

/** True only for a proper crossing (interiors intersect); touching endpoints do not count. */
private fun properlyCross(
    a: P,
    b: P,
    c: P,
    d: P,
): Boolean {
    val eps = 1e-6
    val d1 = cross(a, b, c)
    val d2 = cross(a, b, d)
    val d3 = cross(c, d, a)
    val d4 = cross(c, d, b)
    return ((d1 > eps && d2 < -eps) || (d1 < -eps && d2 > eps)) &&
        ((d3 > eps && d4 < -eps) || (d3 < -eps && d4 > eps))
}

private fun mixedBundle(
    n: Int,
    solidOnly: Boolean,
): FunctionModel =
    functionModel {
        val a = component("Alpha")
        val b = component("Beta")
        repeat(n) { i ->
            val forward = i % 3 != 2
            val from = if (forward) a else b
            val to = if (forward) b else a
            val verb = "act$i"
            if (solidOnly) {
                if (i % 2 == 0) useful(from, to, verb) else insufficient(from, to, verb)
            } else {
                when (i % 4) {
                    0 -> useful(from, to, verb)
                    1 -> insufficient(from, to, verb)
                    2 -> excessive(from, to, verb)
                    else -> harmful(from, to, verb)
                }
            }
        }
    }

private fun singleEdgeModel(): FunctionModel =
    functionModel {
        val a = component("Engine")
        val b = component("Coolant")
        val c = component("Cylinder block")
        val d = component("Piston")
        useful(from = b, to = a, verb = "cools")
        harmful(from = a, to = c, verb = "overheats")
        insufficient(from = d, to = c, verb = "seals")
        excessive(from = a, to = d, verb = "pushes")
        harmful(from = c, to = c, verb = "wears")
    }

private fun resource(name: String): String =
    FunctionModelBundleRenderTest::class.java
        .getResourceAsStream(
            "/golden/$name",
        )!!
        .readBytes()
        .toString(Charsets.UTF_8)

private val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

// Text widths come from the platform's fonts, so a byte-exact comparison against a reference
// captured on another OS fails (the Linux CI runner measures differently from macOS). The
// regression guard is therefore font-independent: the SVG skeleton (every element, attribute and
// path command, numbers masked) must be identical, and each number may only drift by a few
// text-width pixels. A change in anchors, segments or element order still fails.
private val PATH_DATA = Regex(" d=\"([^\"]*)\"")

// A wavy edge is sampled along its length, so the NUMBER of its points depends on the font-driven
// node widths. Such long paths are reduced to their first and last point; short (routed) paths are
// still compared segment by segment.
private fun collapseSampledPaths(svg: String): String =
    PATH_DATA.replace(svg) { match ->
        val data = match.groupValues[1]
        val segments = data.split(" L ")
        if (segments.size > 9) " d=\"${segments.first()} L ${segments.last()}\"" else match.value
    }

private fun shouldMatchReference(
    actual: String,
    reference: String,
    tolerancePx: Double = 40.0,
) {
    val actualShape = collapseSampledPaths(actual)
    val referenceShape = collapseSampledPaths(reference)
    actualShape.replace(NUMBER, "#") shouldBe referenceShape.replace(NUMBER, "#")
    val a = NUMBER.findAll(actualShape).map { it.value.toDouble() }.toList()
    val r = NUMBER.findAll(referenceShape).map { it.value.toDouble() }.toList()
    a.size shouldBe r.size
    a.zip(r).forEachIndexed { i, (x, y) ->
        if (kotlin.math.abs(x - y) > tolerancePx) {
            error("number #$i differs by more than $tolerancePx px: actual $x vs reference $y")
        }
    }
}

class FunctionModelBundleRenderTest :
    StringSpec({
        // Regression guard: models without any multi-edge pair must keep exactly the structure they
        // had before this change (the reference was generated from the unmodified renderer). The
        // only deliberate change since: edge-verb label <text> elements gained the five halo
        // attributes (fill, stroke, stroke-width, stroke-linejoin, paint-order) -- the reference
        // was updated for exactly that. Later the references were regenerated for the readability
        // wave (margin, paper, title and desc, arrowheads, colours, legend).
        "a model with only single edges and a self-loop keeps the pre-bundle reference structure (font-independent)" {
            val fm = singleEdgeModel()
            shouldMatchReference(fm.renderSvg(), resource("function-model-single-edges.svg"))
        }

        // The Su-Field renderer shares NodeSizing with the function-model renderer; the new
        // parameters must not leak into it.
        "a Su-Field model keeps the pre-bundle reference structure (font-independent)" {
            val sf =
                suField {
                    val w = component("Workpiece")
                    val t = component("Grinding wheel")
                    s1(w)
                    s2(t)
                    field(FieldType.MECHANICAL)
                    quality(SuFieldQuality.INSUFFICIENT)
                }
            shouldMatchReference(sf.renderSvg(), resource("su-field.svg"))
        }

        // Bundled nodes grow, single-edge nodes do not (Rams: no growth without need).
        "nodes carrying a 24-edge bundle are widened to the 320 px cap, single-edge nodes keep their size" {
            val bundle = parse(mixedBundle(24, solidOnly = true).renderSvg())
            bundle.byClass("rect", "ktriz-node").forEach { it.getAttribute("width").toDouble() shouldBe 320.0 }

            val single =
                parse(
                    functionModel {
                        val a = component("Alpha")
                        val b = component("Beta")
                        useful(a, b, "acts")
                    }.renderSvg(),
                )
            single.byClass("rect", "ktriz-node").forEach { it.getAttribute("width").toDouble() shouldBe 96.0 }
        }

        // The old failure mode: lines of a bundle crossing each other. Only solid and dashed
        // edges are used so each <path> is exactly the edge's base polyline (doubled strokes
        // add a second path, wavy strokes add wiggles that cross by design).
        "no two edges of a bundle cross, for 6, 12 and 24 edges with mixed directions" {
            for (n in listOf(6, 12, 24)) {
                val doc = parse(mixedBundle(n, solidOnly = true).renderSvg())
                val paths = doc.byClass("path", "ktriz-edge").map { pathPoints(it.getAttribute("d")) }
                paths shouldHaveSize n
                var crossings = 0
                for (i in paths.indices) {
                    for (j in i + 1 until paths.size) {
                        for (s in 0 until paths[i].size - 1) {
                            for (t in 0 until paths[j].size - 1) {
                                if (properlyCross(
                                        paths[i][s],
                                        paths[i][s + 1],
                                        paths[j][t],
                                        paths[j][t + 1],
                                    )
                                ) {
                                    crossings++
                                }
                            }
                        }
                    }
                }
                crossings shouldBe 0
            }
        }

        // Edges that run the same way sit together: at the Alpha end, all edges leaving Alpha
        // start on one side of all edges arriving at Alpha.
        "forward and backward edges of a bundle occupy separate runs on the node side" {
            val doc = parse(mixedBundle(12, solidOnly = true).renderSvg())
            val paths = doc.byClass("path", "ktriz-edge").map { pathPoints(it.getAttribute("d")) }
            // Edge i is Alpha->Beta unless i % 3 == 2 (Beta->Alpha); paths are in edge order.
            val fwd = paths.indices.filter { it % 3 != 2 }.map { paths[it].first().x }
            val bwd = paths.indices.filter { it % 3 == 2 }.map { paths[it].last().x }
            val separated = fwd.max() < bwd.min() || fwd.min() > bwd.max()
            separated shouldBe true
        }

        // Every anchor is distinct: no two edge ends of a bundle at the same node coincide.
        "all edge endpoints of a 24-edge bundle are distinct" {
            val doc = parse(mixedBundle(24, solidOnly = true).renderSvg())
            val paths = doc.byClass("path", "ktriz-edge").map { pathPoints(it.getAttribute("d")) }
            val ends = paths.flatMap { listOf(it.first(), it.last()) }
            ends.map { "%.2f,%.2f".format(it.x, it.y) }.toSet() shouldHaveSize ends.size
        }

        // Nothing may be clipped: every path point, arrowhead corner and label box stays inside
        // the SVG viewport (after the translate wrapper), for dense bundles in all stroke styles
        // and for a normal multi-node model with a self-loop next to a bundle.
        "paths, arrowheads and labels stay inside the viewport for dense bundles and a mixed model" {
            val font = Font(Font.SANS_SERIF, Font.PLAIN, 12)
            val frc = FontRenderContext(null, true, true)
            val models =
                listOf(6, 12, 24).map { mixedBundle(it, solidOnly = false) } +
                    functionModel {
                        val a = component("Engine")
                        val b = component("Coolant")
                        val c = component("Cylinder block")
                        val d = component("Piston")
                        val e = component("Crankshaft")
                        useful(b, a, "cools")
                        insufficient(b, a, "circulates")
                        excessive(b, a, "pressurizes")
                        harmful(a, c, "overheats")
                        useful(d, e, "turns")
                        useful(e, d, "lifts")
                        useful(a, d, "drives")
                        harmful(c, c, "wears")
                        harmful(c, c, "cracks")
                    }
            models.forEach { fm ->
                val doc = parse(fm.renderSvg())
                val root = doc.documentElement
                val w = root.getAttribute("width").toDouble()
                val h = root.getAttribute("height").toDouble()
                val (tx, ty) = doc.translate()

                fun inside(
                    x: Double,
                    y: Double,
                ) {
                    (x + tx) shouldBeGreaterThanOrEqualTo 0.0
                    (y + ty) shouldBeGreaterThanOrEqualTo 0.0
                    (x + tx) shouldBeLessThanOrEqualTo w
                    (y + ty) shouldBeLessThanOrEqualTo h
                }
                doc.byClass("path", "ktriz-edge").forEach { el ->
                    pathPoints(el.getAttribute("d")).forEach { inside(it.x, it.y) }
                }
                doc.byClass("polygon", "ktriz-arrow").forEach { el ->
                    el.getAttribute("points").split(" ").forEach { pair ->
                        val (x, y) = pair.split(",")
                        inside(x.toDouble(), y.toDouble())
                    }
                }
                doc.byClass("text", "ktriz-verb").forEach { el ->
                    val text = el.textContent
                    val b = font.getStringBounds(text, frc)
                    val cx = el.getAttribute("x").toDouble()
                    val by = el.getAttribute("y").toDouble()
                    inside(cx - b.width / 2, by + b.y)
                    inside(cx + b.width / 2, by + b.y + b.height)
                }
            }
        }

        // Edge-verb labels carry a paper-coloured halo (all five presentation attributes, so it
        // survives obsidian-ktriz's style stripping); node names and Su-Field output do not.
        "every edge label has the halo attributes, node names and Su-Field output have none" {
            val doc = parse(mixedBundle(6, solidOnly = false).renderSvg())
            val labels = doc.byClass("text", "ktriz-verb")
            // mixedBundle() makes every fourth edge, starting with the fourth, harmful.
            val harmfulVerbs = setOf("act3")
            labels shouldHaveSize 6
            labels.forEach {
                it.getAttribute("fill") shouldBe if (it.textContent in harmfulVerbs) "#B3261E" else "#000000"
                it.getAttribute("stroke") shouldBe "#ffffff"
                it.getAttribute("stroke-width") shouldBe "3.0"
                it.getAttribute("stroke-linejoin") shouldBe "round"
                it.getAttribute("paint-order") shouldBe "stroke"
            }
            doc.tags("text").filter { it.getAttribute("font-size") == "14.0" }.forEach {
                it.hasAttribute("paint-order") shouldBe false
            }
            val sf =
                suField {
                    val w = component("Workpiece")
                    val t = component("Grinding wheel")
                    s1(w)
                    s2(t)
                    field(FieldType.MECHANICAL)
                    quality(SuFieldQuality.INSUFFICIENT)
                }
            sf.renderSvg().contains("paint-order") shouldBe false
        }

        // Fixtures for visual inspection and the source of the reference file
        // golden/function-model-single-edges.svg, written to build/sample-output/function-model/.
        afterSpec {
            val dir = File("build/sample-output/function-model").apply { mkdirs() }
            val selfLoops =
                functionModel {
                    val t = component("Turbine")
                    harmful(t, t, "cracks")
                }
            val stackedLoops =
                functionModel {
                    val t = component("Turbine")
                    harmful(t, t, "cracks")
                    harmful(t, t, "erodes")
                    useful(t, t, "spins")
                    insufficient(t, t, "cools")
                    excessive(t, t, "heats")
                }
            val samples =
                mapOf(
                    "single-edges" to singleEdgeModel().renderSvg(),
                    "single-edges-no-background" to singleEdgeModel().renderSvg(SvgRenderOptions(background = false)),
                    "self-loop-harmful" to selfLoops.renderSvg(),
                    "self-loops-stacked" to stackedLoops.renderSvg(),
                    "bundle-6" to mixedBundle(6, solidOnly = false).renderSvg(),
                    "bundle-12" to mixedBundle(12, solidOnly = false).renderSvg(),
                    "bundle-24" to mixedBundle(24, solidOnly = false).renderSvg(),
                    "empty" to functionModel {}.renderSvg(),
                )
            samples.forEach { (name, svg) -> File(dir, "$name.svg").writeText(svg) }
        }
    })
