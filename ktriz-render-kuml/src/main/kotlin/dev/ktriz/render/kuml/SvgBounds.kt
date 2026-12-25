package dev.ktriz.render.kuml

/** Canvas size plus the translation applied to every emitted coordinate. */
internal data class CanvasBounds(
    val width: Float,
    val height: Float,
    val offsetX: Float,
    val offsetY: Float,
)

/**
 * Collects the extent of everything that is actually drawn and derives the canvas from it, with
 * [CANVAS_MARGIN_PX] on all four sides.
 */
internal class BoundsBuilder {
    private var minX = Float.POSITIVE_INFINITY
    private var minY = Float.POSITIVE_INFINITY
    private var maxX = Float.NEGATIVE_INFINITY
    private var maxY = Float.NEGATIVE_INFINITY

    fun include(
        x: Float,
        y: Float,
        pad: Float = 0f,
    ) {
        minX = minOf(minX, x - pad)
        minY = minOf(minY, y - pad)
        maxX = maxOf(maxX, x + pad)
        maxY = maxOf(maxY, y + pad)
    }

    fun includeBox(box: LabelBox) {
        include(box.minX, box.minY)
        include(box.maxX, box.maxY)
    }

    /** The box around everything included so far; a zero box if nothing was included. */
    fun content(): LabelBox = if (minX > maxX) LabelBox(0f, 0f, 0f, 0f) else LabelBox(minX, minY, maxX, maxY)

    fun canvas(): CanvasBounds {
        val box = content()
        return CanvasBounds(
            width = box.maxX - box.minX + 2 * CANVAS_MARGIN_PX,
            height = box.maxY - box.minY + 2 * CANVAS_MARGIN_PX,
            offsetX = CANVAS_MARGIN_PX - box.minX,
            offsetY = CANVAS_MARGIN_PX - box.minY,
        )
    }
}
