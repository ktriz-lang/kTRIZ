package dev.ktriz.render.kuml

import dev.ktriz.sufield.ChainSuField
import dev.ktriz.sufield.DoubleSuField
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.SuFieldAction
import dev.kuml.layout.Point
import kotlin.math.sqrt

/**
 * Renders this [ExtendedSuField] as a complete, standalone SVG document string.
 *
 * A [ChainSuField] is drawn as a row S1, S2, S3 with F1 above the left and F2 above the right
 * pair; both actions read right to left (S3 to S2 to S1). A [DoubleSuField] puts S1 left and S2
 * right with F1 above and F2 below; both actions read from S2 to S1, F1 as the upper one.
 *
 * As for [dev.ktriz.sufield.SuField.renderSvg] the geometry is fixed and no layout engine is
 * used; the line styles, the colour of a harmful action and the legend are the same. Each action
 * carries a `F1: <quality>` label at its line, also when the legend is switched off, so the
 * assignment of a line to its field does not depend on the legend or on colour.
 */
public fun ExtendedSuField.renderSvg(): String = renderSvg(SvgRenderOptions())

/** [renderSvg] with [options] for the legend and the paper background. */
public fun ExtendedSuField.renderSvg(options: SvgRenderOptions): String {
    val scene =
        when (this) {
            is ChainSuField -> buildScene()
            is DoubleSuField -> buildScene()
        }
    val bounds = BoundsBuilder()
    scene.addTo(bounds)

    val legend =
        if (options.legend) {
            Legend(
                actions.map { a ->
                    LegendRow(
                        a.action.strokeStyle(),
                        "F${a.index} (${a.field.labelEn}): ${a.sourceSymbol} acts on ${a.targetSymbol}: " +
                            a.action.name.lowercase(),
                    )
                },
            )
        } else {
            null
        }
    val content = bounds.content()
    val legendTop = content.maxY + LEGEND_GAP_PX
    legend?.addBounds(bounds, content.minX, legendTop)

    val canvas = bounds.canvas()
    val body =
        scene.translated(canvas.offsetX, canvas.offsetY).toSvgBody() +
            (legend?.toSvg(content.minX + canvas.offsetX, legendTop + canvas.offsetY) ?: "")
    return svgDocument(
        canvas.width,
        canvas.height,
        extendedSuFieldTitle(this),
        extendedSuFieldDesc(this),
        options.background,
        body,
    )
}

// Vertical positions of the labels that do not sit on a circle.
private const val MIDDLE_NAME_Y_PX = 43f
private const val CHAIN_ACTION_LABEL_Y_PX = -13f
private const val DOUBLE_UPPER_ACTION_LABEL_Y_PX = -23f
private const val DOUBLE_LOWER_ACTION_LABEL_Y_PX = 31f
private const val LOWER_FIELD_LABEL_Y_PX = 191f

/** Vertical distance of the two parallel actions of a double model from the S1-S2 axis. */
private const val DOUBLE_ACTION_OFFSET_PX = 12f

private const val DOUBLE_HALF_SPAN_PX = BASE_SPAN_PX / 2f

/** Collects the parts of a scene; the order of the calls is the document order within each kind. */
private class SceneParts {
    private val circles = mutableListOf<VertexCircle>()
    private val paths = mutableListOf<StyledPath>()
    private val arrows = mutableListOf<Pair<List<Point>, String>>()
    private val labels = mutableListOf<OutsideLabel>()

    fun vertex(
        center: Point,
        symbol: String,
    ) {
        circles += VertexCircle(center = center, symbol = symbol, subscript = null)
    }

    fun label(label: OutsideLabel) {
        labels += label
    }

    fun leg(
        field: Point,
        substance: Point,
    ) {
        paths += StyledPath(points = trimmedSegment(field, substance), cssClass = "su-field-leg")
    }

    /** The line of [action] along [line] (source first) with one arrowhead, and its label at [labelAt]. */
    fun action(
        action: SuFieldAction,
        line: List<Point>,
        labelAt: Point,
    ) {
        val stroke = strokeGeometry(line, action.action.strokeStyle())
        stroke.paths.forEach {
            paths +=
                StyledPath(
                    points = it,
                    cssClass = "su-field-action",
                    color = stroke.color,
                    width = STROKE_WIDTH_PX,
                    dashArray = stroke.dashArray,
                )
        }
        arrows += stroke.arrow to stroke.color
        val text = "F${action.index}: ${action.action.name.lowercase()}"
        labels +=
            OutsideLabel(
                x = labelAt.x,
                y = labelAt.y,
                anchor = "middle",
                display = DisplayText(text, truncated = false),
                fullText = text,
                fontSizePx = EDGE_LABEL_FONT_SIZE_PX,
                widthPx = measuredEdgeLabelWidthPx(text),
                color = if (stroke.color == HARMFUL_COLOR) HARMFUL_COLOR else LABEL_TEXT_COLOR,
                cssClass = "su-field-action-label",
            )
    }

    fun scene(): SuFieldScene = SuFieldScene(circles = circles, paths = paths, arrows = arrows, labels = labels)
}

private fun fieldNameBelow(
    apex: Point,
    field: FieldType,
): OutsideLabel = topLabel(apex, field.labelEn).copy(y = LOWER_FIELD_LABEL_Y_PX)

/** The name of the middle substance of a chain, centred below its circle. */
private fun nameBelow(
    center: Point,
    name: String,
): OutsideLabel {
    val display = displayTextFor(name, MAX_LABEL_WIDTH_PX, ::measuredTextWidthPx)
    return OutsideLabel(
        x = center.x,
        y = MIDDLE_NAME_Y_PX,
        anchor = "middle",
        display = display,
        fullText = name,
        fontSizePx = NODE_FONT_SIZE_PX,
        widthPx = measuredTextWidthPx(display.text),
    )
}

private fun ChainSuField.buildScene(): SuFieldScene {
    val p1 = Point(x = -BASE_SPAN_PX, y = 0f)
    val p2 = Point(x = 0f, y = 0f)
    val p3 = Point(x = BASE_SPAN_PX, y = 0f)
    val f1 = Point(x = -BASE_SPAN_PX / 2f, y = -APEX_RISE_PX)
    val f2 = Point(x = BASE_SPAN_PX / 2f, y = -APEX_RISE_PX)
    val (first, second) = actions
    return SceneParts()
        .apply {
            vertex(p1, "S1")
            vertex(p2, "S2")
            vertex(p3, "S3")
            vertex(f1, "F1")
            vertex(f2, "F2")
            leg(f1, p1)
            leg(f1, p2)
            leg(f2, p2)
            leg(f2, p3)
            label(sideLabel(p1, s1.name, anchor = "end"))
            label(nameBelow(p2, s2.name))
            label(sideLabel(p3, s3.name, anchor = "start"))
            label(topLabel(f1, field1.labelEn))
            label(topLabel(f2, field2.labelEn))
            action(first, trimmedSegment(p2, p1), Point(x = f1.x, y = CHAIN_ACTION_LABEL_Y_PX))
            action(second, trimmedSegment(p3, p2), Point(x = f2.x, y = CHAIN_ACTION_LABEL_Y_PX))
        }.scene()
}

private fun DoubleSuField.buildScene(): SuFieldScene {
    val p1 = Point(x = -DOUBLE_HALF_SPAN_PX, y = 0f)
    val p2 = Point(x = DOUBLE_HALF_SPAN_PX, y = 0f)
    val f1 = Point(x = 0f, y = -APEX_RISE_PX)
    val f2 = Point(x = 0f, y = APEX_RISE_PX)
    // Where a horizontal line at this offset leaves the circle.
    val inset = sqrt(VERTEX_RADIUS_PX * VERTEX_RADIUS_PX - DOUBLE_ACTION_OFFSET_PX * DOUBLE_ACTION_OFFSET_PX)

    fun line(y: Float) = listOf(Point(x = p2.x - inset, y = y), Point(x = p1.x + inset, y = y))
    val (first, second) = actions
    return SceneParts()
        .apply {
            vertex(p1, "S1")
            vertex(p2, "S2")
            vertex(f1, "F1")
            vertex(f2, "F2")
            leg(f1, p1)
            leg(f1, p2)
            leg(f2, p1)
            leg(f2, p2)
            label(sideLabel(p1, s1.name, anchor = "end"))
            label(sideLabel(p2, s2.name, anchor = "start"))
            label(topLabel(f1, field1.labelEn))
            label(fieldNameBelow(f2, field2))
            action(first, line(-DOUBLE_ACTION_OFFSET_PX), Point(x = 0f, y = DOUBLE_UPPER_ACTION_LABEL_Y_PX))
            action(second, line(DOUBLE_ACTION_OFFSET_PX), Point(x = 0f, y = DOUBLE_LOWER_ACTION_LABEL_Y_PX))
        }.scene()
}
