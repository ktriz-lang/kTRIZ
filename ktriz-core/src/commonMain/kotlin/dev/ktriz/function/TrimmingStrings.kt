package dev.ktriz.function

import dev.ktriz.analysis.reportStrings
import dev.ktriz.core.TextLanguage

/** The words of the trimming report in one language. Names and verbs go through [oneLine]. */
internal class TrimmingStrings(
    val heading: (candidates: Int, kept: Int) -> String,
    val intro: String,
    val keptLabel: String,
    val nothingKept: String,
    val moreKept: (Int) -> String,
    val moreCandidates: (Int) -> String,
    val moreFunctions: (Int) -> String,
    val moreCarriers: (Int) -> String,
    val flawed: (total: Int) -> String,
    val quality: (FunctionQuality) -> String,
    val noUsefulFunction: String,
    val needsCarrier: String,
    val fallsAway: String,
    val noHint: String,
    val reason: (CarrierBasis, FunctionEdge) -> String,
    val question: (TrimmingQuestion, FunctionEdge, objectKept: Boolean) -> String,
)

internal fun trimmingStrings(language: TextLanguage): TrimmingStrings =
    when (language) {
        TextLanguage.EN -> ENGLISH
        TextLanguage.DE -> GERMAN
    }

private fun englishMore(more: Int): String = "... ($more more)"

private fun plural(count: Int): String = if (count == 1) "" else "s"

private val ENGLISH =
    TrimmingStrings(
        heading = { candidates, kept -> "Trimming analysis: $candidates candidate${plural(candidates)}, $kept kept" },
        intro = "Questions to answer, not decisions. Each candidate is examined on its own.",
        keptLabel = "Kept: ",
        nothingKept = "Nothing is marked as kept, so the target product may be listed too.",
        moreKept = ::englishMore,
        moreCandidates = ::englishMore,
        moreFunctions = ::englishMore,
        moreCarriers = ::englishMore,
        flawed = { "$it flawed function${plural(it)}" },
        quality = { it.name.lowercase() },
        noUsefulFunction =
            "No useful function on another component is recorded. " +
                "Check whether this is the target product or the model is incomplete.",
        needsCarrier = "Needs a new carrier:",
        fallsAway = "Falls away with it:",
        noHint = "no hint in the model; other components, also from outside the model, may do",
        reason = { basis, function ->
            val verb = oneLine(function.verb)
            val target = oneLine(function.to.name)
            when (basis) {
                CarrierBasis.PERFORMS_SAME_FUNCTION -> "already performs \"$verb\" on $target"
                CarrierBasis.ACTS_ON_OBJECT -> "already acts on $target"
                CarrierBasis.PERFORMS_SAME_VERB_ELSEWHERE -> "performs \"$verb\" on something else"
            }
        },
        question = { question, _, _ -> question.text },
    )

private fun germanMore(
    more: Int,
    one: String,
    many: String,
): String = if (more == 1) "... (1 $one)" else "... ($more $many)"

private fun germanCount(
    count: Int,
    one: String,
    many: String,
): String = if (count == 1) "1 $one" else "$count $many"

private fun germanMoreComponents(more: Int): String = germanMore(more, "weitere Komponente", "weitere Komponenten")

private val GERMAN =
    TrimmingStrings(
        heading = { candidates, kept ->
            "Trimming-Analyse: " + germanCount(candidates, "Kandidat", "Kandidaten") + ", " +
                germanCount(kept, "Komponente", "Komponenten") + " behalten"
        },
        intro = "Fragen zum Beantworten, keine Entscheidungen. Jeder Kandidat wird für sich geprüft.",
        keptLabel = "Behalten: ",
        nothingKept = "Nichts ist als behalten markiert, daher kann auch das Zielprodukt aufgeführt sein.",
        moreKept = ::germanMoreComponents,
        moreCandidates = { germanMore(it, "weiterer Kandidat", "weitere Kandidaten") },
        moreFunctions = { germanMore(it, "weitere Funktion", "weitere Funktionen") },
        moreCarriers = ::germanMoreComponents,
        flawed = { germanCount(it, "mangelhafte Funktion", "mangelhafte Funktionen") },
        quality = { reportStrings(TextLanguage.DE).functionQuality(it) },
        noUsefulFunction =
            "Keine nützliche Funktion an einer anderen Komponente ist erfasst. " +
                "Prüfen Sie, ob dies das Zielprodukt ist oder ob das Modell unvollständig ist.",
        needsCarrier = "Braucht einen neuen Funktionsträger:",
        fallsAway = "Entfällt mit der Komponente:",
        noHint =
            "kein Hinweis im Modell; andere Komponenten, auch von außerhalb des Modells, " +
                "können infrage kommen",
        reason = { basis, function ->
            val verb = oneLine(function.verb)
            val target = oneLine(function.to.name)
            when (basis) {
                CarrierBasis.PERFORMS_SAME_FUNCTION -> "bereits dieselbe Funktion „$verb“ an „$target“"
                CarrierBasis.ACTS_ON_OBJECT -> "bereits eine Funktion an „$target“"
                CarrierBasis.PERFORMS_SAME_VERB_ELSEWHERE -> "Funktion „$verb“ an einem anderen Objekt"
            }
        },
        question = { question, function, objectKept ->
            val verb = oneLine(function.verb)
            val target = oneLine(function.to.name)
            when (question.rule) {
                TrimmingRule.OBJECT_NOT_NEEDED ->
                    if (objectKept) {
                        "Die Komponente „$target“ wird behalten. " +
                            "Wird die Funktion „$verb“ an ihr trotzdem nicht mehr gebraucht?"
                    } else {
                        "Wird die Funktion „$verb“ an „$target“ nicht mehr gebraucht, " +
                            "zum Beispiel weil die Komponente „$target“ ebenfalls entfällt?"
                    }
                TrimmingRule.OBJECT_PERFORMS_ITSELF ->
                    "Kann die Komponente „$target“ die Funktion „$verb“ an sich selbst übernehmen?"
                TrimmingRule.OTHER_COMPONENT_PERFORMS ->
                    "Kann eine andere verbleibende Komponente die Funktion „$verb“ an „$target“ übernehmen?"
            }
        },
    )
