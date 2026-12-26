package dev.ktriz.sufield

/**
 * Six field types for Su-Field analysis: five of the six in MATRIZ's MATChEM list
 * (Mechanical, Thermal, Chemical, Electric, Magnetic) plus Gravitational (kTRIZ's choice).
 *
 * [id] is the canonical 1..6 index; [labelEn]/[labelDe]/[abbreviation] are carried for
 * rendering, exactly following the [dev.ktriz.core.EngineeringParameter] pattern: existence of
 * a field type is a compiler-enforced guarantee (Typed Domain Grounding), not a runtime check
 * -- an LLM that invents a field type simply fails to compile.
 *
 * [abbreviation] is the classical subscript used in the printed Su-Field notation: the full
 * symbol is `"F" + abbreviation` (`FMec`, `FTh`, `FCh`, `FEl`, `FM`, `FGr`), per the legend
 * table (fig. 1.1.1.a) of *Systematic Innovation*, "4 Su-Field Analysis and Standard
 * Solutions" (`innovazionesistematica.it/wp-content/uploads/2020/10/EN_04.pdf`, citing *A
 * Thread in the Labyrinth*, Petrozavodsk: Karelia, 1988, ISBN 5-7545-0020-3). That source is
 * internally inconsistent on casing elsewhere (`Fmec` in one of its own worked-example
 * figures vs. `FMec` in its own legend table) -- the legend table is treated as normative here,
 * hence `FMec` rather than `Fmec`.
 *
 * `enum` and not a `sealed` hierarchy, for the same reason as
 * [dev.ktriz.core.EngineeringParameter]: a closed set, fully known at compile time, with no
 * instance-specific structure beyond id + labels.
 *
 * MATChEM (MATRIZ glossary, `wiki.matriz.org/docs/triz/glossary-6146/`, "six types of fields
 * used in TRIZ") lists mechanical, acoustic, thermal, chemical, electrical and magnetic.
 * **Acoustic is part of MATChEM but is currently not modelled by this enum** (so e.g.
 * ultrasound cannot be expressed as its own field type). Gravitational is not part of MATChEM;
 * including it instead of Acoustic is kTRIZ's choice, following the legend table cited above.
 * A later extension is left open; none is promised. It would have to take exhaustive `when`
 * blocks over `FieldType.entries` into account.
 */
public enum class FieldType(
    public val id: Int,
    public val labelEn: String,
    public val labelDe: String,
    public val abbreviation: String,
) {
    MECHANICAL(
        id = 1,
        labelEn = "Mechanical",
        labelDe = "Mechanisch",
        abbreviation = "Mec",
    ),
    THERMAL(
        id = 2,
        labelEn = "Thermal",
        labelDe = "Thermisch",
        abbreviation = "Th",
    ),
    CHEMICAL(
        id = 3,
        labelEn = "Chemical",
        labelDe = "Chemisch",
        abbreviation = "Ch",
    ),
    ELECTRIC(
        id = 4,
        labelEn = "Electric",
        labelDe = "Elektrisch",
        abbreviation = "El",
    ),
    MAGNETIC(
        id = 5,
        labelEn = "Magnetic",
        labelDe = "Magnetisch",
        abbreviation = "M",
    ),
    GRAVITATIONAL(
        id = 6,
        labelEn = "Gravitational",
        labelDe = "Gravitativ",
        abbreviation = "Gr",
    ),
    ;

    public companion object {
        private val byId = entries.associateBy(FieldType::id)

        /**
         * Reverse lookup for future matrix/lookup tables that speak in raw indices. The
         * public DSL surface uses the symbols only, never the raw numbers.
         *
         * @throws IllegalStateException if [id] is outside 1..6.
         */
        public fun ofId(id: Int): FieldType = byId[id] ?: error("No field type with id=$id (valid: 1..6)")
    }
}
