package dev.ktriz.core

import java.io.Reader

/**
 * An immutable, parsed contradiction matrix: `(improving, worsening) -> ordered principles`.
 *
 * This is the pluggable matrix-source seam kTRIZ-ADR-0003 asks for. [ContradictionMatrix]
 * uses [parse] internally to load the classical, bundled 39x39 matrix from a classpath
 * resource -- but [parse] itself is a public, pure function of any [Reader], so a user
 * holding a licence to a later matrix (2003/2010/2022, Darrell Mann/CREAX/Systematic
 * Innovation) can parse *their own* file locally into the same shape. kTRIZ never ships,
 * downloads, or bundles such data itself.
 *
 * Row = improving parameter, column = worsening parameter -- the same convention as the
 * original Altshuller table and as [ContradictionMatrix]. See `docs/matrix-provenance.adoc`
 * for the sourcing, reconciliation method, and known anomalies of the bundled classical
 * matrix.
 */
public actual class ContradictionMatrixData private constructor(
    private val cells: Map<Pair<Int, Int>, List<InventivePrinciple>>,
    /** Human-readable origin of this data, surfaced for attribution/audit. */
    public actual val provenance: String,
) {
    /**
     * Deterministic, pure lookup. An empty list means "this matrix holds no cell for this
     * pair" -- a legitimate result, never an error.
     */
    public actual fun lookup(contradiction: Contradiction): List<InventivePrinciple> =
        cells[contradiction.improving.id to contradiction.worsening.id].orEmpty()

    /** Number of populated cells. */
    public actual val populatedCellCount: Int get() = cells.size

    public companion object {
        /**
         * Parses the kTRIZ matrix CSV shape:
         * ```
         * improving,worsening,principles,sources
         * 1,3,15 8 29 34,ANT+FFS+SOR+XLS
         * ```
         * - Blank lines and lines starting with `#` are comments and are skipped.
         * - The literal header line `improving,worsening,principles...` is skipped if present; it is
         *   only allowed as the first line that is neither blank nor a comment.
         * - One leading byte-order mark (U+FEFF) on the first line is ignored.
         * - Ids consist of the ASCII digits `0`..`9` only (no sign, no other digits); leading zeros
         *   are allowed.
         * - `principles` is a **space**-separated list of principle ids (1..40), highest rank
         *   first, with no id repeated. A comma-separated principle list (`15,8,29,34`) is
         *   rejected, not silently reinterpreted as extra columns -- see the column-count check
         *   below.
         * - Exactly four comma-separated columns are required per data line: `improving`,
         *   `worsening`, `principles`, `sources`. The fourth column is a free-form provenance
         *   note; it is never purely numeric in the shipped matrix, so a purely numeric
         *   `sources` value is rejected -- it is far more likely to be a stray principle id
         *   from a comma-separated principles list that happened to land on exactly four
         *   columns (e.g. `1,3,15,8` meaning principles `15,8`) than a genuine provenance note.
         *
         * Every violation below throws [IllegalStateException] with a `line <n>:` prefixed,
         * self-explanatory message -- these are meant to double as generate-compile-repair
         * signals for anyone hand-authoring or generating a matrix file.
         *
         * @throws IllegalStateException on any malformed line, a duplicate principle id within
         *  one cell's principle list, or a duplicate `(improving, worsening)` key across the
         *  whole file.
         */
        public fun parse(
            source: Reader,
            provenance: String,
        ): ContradictionMatrixData {
            val cells = source.buffered().useLines { MatrixCsv.parse(it) }
            return ContradictionMatrixData(cells = cells, provenance = provenance)
        }
    }
}
