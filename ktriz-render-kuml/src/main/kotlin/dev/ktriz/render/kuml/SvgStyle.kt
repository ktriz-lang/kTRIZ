package dev.ktriz.render.kuml

/**
 * The shared visual palette and document scaffold for every renderer in this module.
 *
 * Extracted from `FunctionModelSvgRenderer.kt` when `SuFieldSvgRenderer.kt` was added, so the
 * colour palette and the `<svg>` document wrapper exist exactly once rather than being copied a
 * second time -- both renderers draw the same node/edge visual language (black stroke, white
 * fill, `#333333` edge strokes), just over a different scene shape.
 */
internal const val STROKE_WIDTH_PX = 2f
internal const val NODE_STROKE_COLOR = "#000000"
internal const val NODE_FILL_COLOR = "#ffffff"
internal const val EDGE_STROKE_COLOR = "#333333"

/** The two F-S legs of a Su-Field triangle: lighter and thinner than the judged action. */
internal const val LEG_STROKE_COLOR = "#767676"
internal const val LEG_STROKE_WIDTH_PX = 1.5f
internal const val PAPER_COLOR = "#ffffff"

/**
 * Edge-verb label halo: a stroke in the diagram's own paper colour drawn *under* the glyphs
 * (`paint-order="stroke"`), so a label stays readable where it must cross a line. The paper is
 * painted as a white rectangle by default ([SvgRenderOptions.background]); without it the canvas
 * is transparent and only suits light hosts, because all lines and texts are dark. No filter, no
 * `<style>` and no `style` attribute is used: obsidian-ktriz strips them and only presentation
 * attributes survive.
 */
internal const val LABEL_HALO_COLOR = NODE_FILL_COLOR
internal const val LABEL_HALO_WIDTH_PX = 3f
internal const val LABEL_TEXT_COLOR = NODE_STROKE_COLOR

/**
 * Wraps [body] (already-serialized SVG markup) in a complete, standalone SVG document string.
 * [title] and [desc] are plain text and escaped here, exactly once. The paper rectangle is drawn
 * outside any translate group of [body], so it always covers the whole canvas.
 */
internal fun svgDocument(
    width: Float,
    height: Float,
    title: String,
    desc: String,
    background: Boolean,
    body: String,
): String {
    val paper =
        if (background) {
            """<rect class="ktriz-paper" x="0" y="0" width="$width" height="$height" fill="$PAPER_COLOR"/>""" + "\n"
        } else {
            ""
        }
    return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 $width $height" """ +
        """width="$width" height="$height" role="img">""" + "\n" +
        "<title>${xmlEscapeText(title)}</title>\n" +
        "<desc>${xmlEscapeText(desc)}</desc>\n" +
        paper + body + "\n</svg>\n"
}
