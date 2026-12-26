package dev.ktriz.core

/** On js there is no file override: [Origin.EXTERNAL_FILE] never occurs. */
public actual object ContradictionMatrixSource {
    public actual enum class Origin {
        BUNDLED_CLASSICAL,
        EXTERNAL_FILE,
    }

    internal actual class Resolved(
        actual val data: ContradictionMatrixData,
        actual val origin: Origin,
    )

    internal actual fun resolve(): Resolved = Resolved(data = bundled(), origin = Origin.BUNDLED_CLASSICAL)

    public actual fun bundled(): ContradictionMatrixData =
        ContradictionMatrixData(
            cells = MatrixCsv.parse(bundledText(MatrixCsv.BUNDLED_NAME).lineSequence()),
            provenance = MatrixCsv.BUNDLED_PROVENANCE,
        )
}
