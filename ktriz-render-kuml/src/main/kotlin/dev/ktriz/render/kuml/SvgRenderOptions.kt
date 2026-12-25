package dev.ktriz.render.kuml

/**
 * Options for `renderSvg` on [dev.ktriz.function.FunctionModel] and [dev.ktriz.sufield.SuField].
 *
 * @property legend draw a legend below the diagram that names the line styles actually used.
 * @property background paint a white paper rectangle behind the diagram. Pass `false` only for
 *   light hosts: all lines and texts are dark and unreadable on a dark background without it.
 */
public class SvgRenderOptions
    @JvmOverloads
    constructor(
        public val legend: Boolean = true,
        public val background: Boolean = true,
    )
