package dev.ktriz.render.kuml

import dev.ktriz.function.FunctionModel
import dev.ktriz.sufield.ChainSuField
import dev.ktriz.sufield.DoubleSuField
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.SuField
import dev.ktriz.sufield.SuFieldQuality
import dev.kuml.layout.Point

/*
 * The accessible name and description of a diagram, and its legend. All texts are returned
 * unescaped; svgDocument() and the legend serializer escape them exactly once.
 */

private fun count(
    n: Int,
    noun: String,
): String = if (n == 1) "1 $noun" else "$n ${noun}s"

internal fun functionModelTitle(model: FunctionModel): String {
    val components = model.allNodeNames().size
    if (components == 0) return "TRIZ function model: empty"
    return "TRIZ function model: ${count(components, "component")}, ${count(model.edges.size, "function")}"
}

internal fun functionModelDesc(model: FunctionModel): String {
    val names = model.allNodeNames()
    if (names.isEmpty()) return "No components."
    val connected = HashSet<String>()
    val sentences = ArrayList<String>(model.edges.size + 2)
    if (model.edges.isEmpty()) sentences += "No functions."
    model.edges.forEach { edge ->
        connected += edge.from.name
        connected += edge.to.name
        sentences +=
            "${titleTextFor(edge.from.name)} ${titleTextFor(edge.verb)} ${titleTextFor(edge.to.name)} " +
            "(${edge.quality.name.lowercase()})."
    }
    val unconnected = names.filter { it !in connected }
    if (unconnected.isNotEmpty()) {
        sentences += "Components without functions: ${unconnected.joinToString(", ") { titleTextFor(it) }}."
    }
    return sentences.joinToString(" ")
}

internal fun suFieldTitle(sf: SuField): String = "Su-Field model: ${sf.quality.name.lowercase()}"

internal fun suFieldDesc(sf: SuField): String {
    val s2 = sf.s2?.let { titleTextFor(it.name) } ?: "none"
    val field = sf.field?.let { titleTextFor(it.labelEn) } ?: "none"
    val action =
        if (sf.quality == SuFieldQuality.INCOMPLETE) {
            "Incomplete model: no action."
        } else {
            "S2 acts on S1: ${sf.quality.name.lowercase()}."
        }
    return "S1: ${titleTextFor(sf.s1.name)}. S2: $s2. Field: $field. $action"
}

internal fun extendedSuFieldTitle(m: ExtendedSuField): String {
    val kind =
        when (m) {
            is ChainSuField -> "Chain"
            is DoubleSuField -> "Double"
        }
    val judged = m.actions.joinToString(", ") { "F${it.index} ${it.action.name.lowercase()}" }
    return "$kind Su-Field model: $judged"
}

internal fun extendedSuFieldDesc(m: ExtendedSuField): String {
    val substances =
        buildList {
            add("S1: ${titleTextFor(m.s1.name)}.")
            add("S2: ${titleTextFor(m.s2.name)}.")
            if (m is ChainSuField) add("S3: ${titleTextFor(m.s3.name)}.")
        }
    val fields = m.actions.map { "F${it.index}: ${it.field.labelEn}." }
    val actions =
        m.actions.map {
            "${it.sourceSymbol} acts on ${it.targetSymbol} through F${it.index}: ${it.action.name.lowercase()}."
        }
    return (substances + fields + actions).joinToString(" ")
}

/** One legend line: a sample drawn in [style] followed by [label]. */
internal data class LegendRow(
    val style: EdgeStrokeStyle,
    val label: String,
)

internal const val LEGEND_GAP_PX = 16f
private const val LEGEND_ROW_HEIGHT_PX = 20f
private const val LEGEND_SAMPLE_PX = 48f
private const val LEGEND_TEXT_GAP_PX = 8f

// A fixed baseline offset instead of dominant-baseline, so the position does not depend on the font.
private const val LEGEND_BASELINE_PX = 4f

/** A vertical list of line samples, placed with its top left corner at (x, top). */
internal class Legend(
    val rows: List<LegendRow>,
)

private class PlacedRow(
    val label: String,
    val stroke: StrokeGeometry,
    val textX: Float,
    val baselineY: Float,
)

private fun Legend.place(
    x: Float,
    top: Float,
): List<PlacedRow> {
    // The line's outer edge, not its axis, lines up with the left edge of the diagram.
    val lineX = x + STROKE_WIDTH_PX / 2f
    return rows.mapIndexed { i, row ->
        val y = top + LEGEND_ROW_HEIGHT_PX / 2f + i * LEGEND_ROW_HEIGHT_PX
        PlacedRow(
            label = row.label,
            stroke = strokeGeometry(listOf(Point(lineX, y), Point(lineX + LEGEND_SAMPLE_PX, y)), row.style),
            textX = lineX + LEGEND_SAMPLE_PX + LEGEND_TEXT_GAP_PX,
            baselineY = y + LEGEND_BASELINE_PX,
        )
    }
}

internal fun Legend.addBounds(
    b: BoundsBuilder,
    x: Float,
    top: Float,
) {
    place(x, top).forEach { row ->
        row.stroke.paths.forEach { path -> path.forEach { b.include(it.x, it.y, STROKE_WIDTH_PX / 2f) } }
        row.stroke.arrow.forEach { b.include(it.x, it.y) }
        b.includeBox(textBoundsAt(row.label, "start", row.textX, row.baselineY, EDGE_LABEL_FONT_SIZE_PX))
    }
}

internal fun Legend.toSvg(
    x: Float,
    top: Float,
): String =
    buildString {
        append("""<g class="ktriz-legend">""")
        place(x, top).forEach { row ->
            val dashAttr = row.stroke.dashArray?.let { """ stroke-dasharray="$it"""" } ?: ""
            row.stroke.paths.forEach { path ->
                append(
                    """<path class="ktriz-legend-line" d="${path.toSvgPathData()}" fill="none" """ +
                        """stroke="${row.stroke.color}" stroke-width="$STROKE_WIDTH_PX" """ +
                        """stroke-linejoin="round"$dashAttr/>""",
                )
            }
            append(
                """<polygon class="ktriz-legend-arrow" points="${row.stroke.arrow.toSvgPolygonPoints()}" """ +
                    """fill="${row.stroke.color}"/>""",
            )
            append(
                """<text class="ktriz-legend-label" x="${row.textX}" y="${row.baselineY}" """ +
                    """font-family="$NODE_FONT_FAMILY" font-size="$EDGE_LABEL_FONT_SIZE_PX" """ +
                    """fill="$LABEL_TEXT_COLOR">${xmlEscapeText(row.label)}</text>""",
            )
        }
        append("</g>")
    }
