package dev.ktriz.sufield

/**
 * The 5-class structure of Altshuller's 76 Standard Solutions for Su-Field analysis.
 *
 * [id] is the canonical 1..5 class index; [labelEn]/[labelDe] are carried for rendering,
 * [description] is a short prose gloss of what the class addresses, and [solutionCount] is
 * how many of the 76 individual standard solutions the classical literature assigns to that
 * class (13/23/6/17/17, summing to 76) -- following the same id+label pattern as [FieldType]
 * and [dev.ktriz.core.EngineeringParameter] (Typed Domain Grounding: existence of a class is
 * a compiler-enforced guarantee, not a runtime check).
 *
 * `enum` and not a `sealed` hierarchy, for the same reason as [FieldType]/
 * [dev.ktriz.core.EngineeringParameter]: a closed set, fully known at compile time, with no
 * instance-specific structure beyond id + labels + description + count.
 *
 * ## Classification only -- the 76 solutions live in [StandardSolution]
 *
 * This enum carries only the classification. The 76 individual standard solutions are bundled
 * in [StandardSolution] (source: `docs/standard-solutions-provenance.adoc`, Part B); the
 * sub-classes (e.g. "1.1") are not modelled as a type of their own. The 5-class structure is
 * stable and independently corroborated by all sources checked, including wiki.matriz.org
 * (MATRIZ). Scope decision: kTRIZ-ADR-0001.
 *
 * ## Relationship to [SuFieldQuality] -- deliberately not modeled in the type system
 *
 * There is a loose, informal correspondence between some of these classes and some
 * [SuFieldQuality] values -- roughly, [SYNTHESIS_AND_DESTRUCTION] concerns triangles judged
 * [SuFieldQuality.INCOMPLETE] or [SuFieldQuality.HARMFUL], and [DEVELOPMENT] concerns ones
 * judged [SuFieldQuality.INSUFFICIENT]. Excessive or graded action
 * ([SuFieldQuality.EXCESSIVE]) is treated by standard solutions 1.1.6 (dosing small amounts
 * via an excess), 1.1.7 (applying the larger field to a linked element) and 1.1.8 (a pattern
 * of strong and weak effects at different locations, protected or enhanced by a substance S3),
 * all in [SYNTHESIS_AND_DESTRUCTION]. But this
 * correspondence is **not** a documented 1:1 mapping in the TRIZ literature:
 * [SuFieldQuality.COMPLETE] has no clear counterpart among the 5 classes, and
 * [MEASUREMENT_AND_DETECTION] is orthogonal to quality altogether -- it is about whether a
 * Su-Field serves *measurement*, independent of how complete or effective it is. kTRIZ
 * therefore does **not** provide a
 * `suggestStandardSolutionClass(quality: SuFieldQuality)` function or any other
 * type-system-enforced bridge between the two enums: doing so would present uncertain domain
 * knowledge as false precision, which is exactly the failure mode Typed Domain Grounding
 * exists to prevent. A caller who wants to reason about this relationship does so explicitly,
 * in their own code, aware that it is a heuristic, not a rule.
 */
public enum class StandardSolutionClass(
    public val id: Int,
    public val labelEn: String,
    public val labelDe: String,
    public val description: String,
    public val solutionCount: Int,
) {
    SYNTHESIS_AND_DESTRUCTION(
        id = 1,
        labelEn = "Building and destruction of Su-Fields",
        labelDe = "Aufbau und Zerstörung von Stoff-Feld-Modellen",
        description =
            "Addresses an incomplete or harmful Su-Field triangle -- how to build " +
                "one where none exists, or how to eliminate a harmful effect.",
        solutionCount = 13,
    ),
    DEVELOPMENT(
        id = 2,
        labelEn = "Development of Su-Fields",
        labelDe = "Entwicklung von Stoff-Feld-Modellen",
        description =
            "Addresses a structurally complete but insufficiently effective " +
                "Su-Field triangle -- how to strengthen, chain, or better control the effect.",
        solutionCount = 23,
    ),
    TRANSITION_TO_SUPERSYSTEM_OR_MICROLEVEL(
        id = 3,
        labelEn = "Transition to the supersystem and to the micro-level",
        labelDe = "Übergang zum Supersystem und zur Mikroebene",
        description =
            "Addresses solving a problem by moving it out of the current system " +
                "boundary -- up to the supersystem, or down to the micro-level.",
        solutionCount = 6,
    ),
    MEASUREMENT_AND_DETECTION(
        id = 4,
        labelEn = "Standard solutions for measuring and detecting",
        labelDe = "Standardlösungen für Messen und Erkennen",
        description =
            "Addresses building or improving a Su-Field whose purpose is " +
                "measurement or detection, independent of that Su-Field's own completeness " +
                "or strength.",
        solutionCount = 17,
    ),
    APPLICATION_STRATEGIES(
        id = 5,
        labelEn = "Application strategies for standard solutions",
        labelDe = "Anwendungsstrategien der Standardlösungen",
        description =
            "Addresses how to introduce substances and fields (often indirectly or in " +
                "minimal amounts), how to use phase transitions and physical effects, and " +
                "how to obtain substance particles by decomposing or joining them.",
        solutionCount = 17,
    ),
    ;

    public companion object {
        private val byId = entries.associateBy(StandardSolutionClass::id)

        /** @throws IllegalStateException if [id] is outside 1..5. */
        public fun ofId(id: Int): StandardSolutionClass =
            byId[id] ?: error("No standard solution class with id=$id (valid: 1..5)")
    }
}
