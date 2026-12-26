package dev.ktriz.core

/**
 * Where the matrix behind [ContradictionMatrix] comes from. The JVM target adds a file-based
 * override (`ktriz.matrix.file`, `fromFile`); every other platform serves the bundled classical
 * matrix only.
 */
public expect object ContradictionMatrixSource {
    /** Where the currently loaded [ContradictionMatrixData] came from. */
    public enum class Origin {
        /** The classical matrix bundled with kTRIZ. */
        BUNDLED_CLASSICAL,

        /** A file named by the operator (JVM only). */
        EXTERNAL_FILE,
    }

    internal class Resolved {
        val data: ContradictionMatrixData
        val origin: Origin
    }

    internal fun resolve(): Resolved

    /** Always the bundled classical matrix. */
    public fun bundled(): ContradictionMatrixData
}
