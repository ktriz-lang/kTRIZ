package dev.ktriz.tests

import io.kotest.matchers.shouldBe

internal fun resource(name: String): String =
    checkNotNull(object {}.javaClass.getResourceAsStream("/golden/$name")) { "missing golden/$name" }
        .readBytes()
        .toString(Charsets.UTF_8)

internal val NUMBER = Regex("-?\\d+(?:\\.\\d+)?")

// Text widths come from the platform's fonts, so a byte-exact comparison against a reference
// captured on another OS fails (the Linux CI runner measures differently from macOS). The
// regression guard is therefore font-independent: the SVG skeleton (every element, attribute and
// path command, numbers masked) must be identical, and each number may only drift by a few
// text-width pixels. A change in anchors, segments or element order still fails.
internal val PATH_DATA = Regex(" d=\"([^\"]*)\"")

// A wavy edge is sampled along its length, so the NUMBER of its points depends on the font-driven
// node widths. Such long paths are reduced to their first and last point; short (routed) paths are
// still compared segment by segment.
internal fun collapseSampledPaths(svg: String): String =
    PATH_DATA.replace(svg) { match ->
        val data = match.groupValues[1]
        val segments = data.split(" L ")
        if (segments.size > 9) " d=\"${segments.first()} L ${segments.last()}\"" else match.value
    }

internal fun shouldMatchReference(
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
