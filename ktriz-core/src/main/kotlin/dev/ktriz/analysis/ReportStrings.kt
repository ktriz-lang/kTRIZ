package dev.ktriz.analysis

import dev.ktriz.cause.BREAKS_ALONE_HEADING
import dev.ktriz.cause.CauseLogic
import dev.ktriz.cause.ChainEnd
import dev.ktriz.cause.KEY_QUESTIONS_HEADING
import dev.ktriz.cause.KeyQuestionKind
import dev.ktriz.cause.NOT_ALONE_HEADING
import dev.ktriz.cause.englishCauseLogic
import dev.ktriz.cause.englishChainEnd
import dev.ktriz.cause.englishKeyQuestion
import dev.ktriz.core.TextLanguage
import dev.ktriz.function.FunctionQuality
import dev.ktriz.sufield.SuFieldAction
import dev.ktriz.sufield.SuFieldQuality

/** The fixed words of a report in one language. */
internal data class ReportStrings(
    val analysis: String,
    val problem: String,
    val functionModel: String,
    val components: String,
    val functions: String,
    val moreEntries: (Int) -> String,
    val causeChain: String,
    val causeTarget: String,
    val causeLogic: (CauseLogic) -> String,
    val chainEnd: (ChainEnd) -> String,
    val keyQuestionsHeading: String,
    val breaksAlone: String,
    val notAlone: String,
    val keyQuestion: (KeyQuestionKind, String) -> String,
    val technicalContradictions: String,
    val technicalContradiction: String,
    val improving: String,
    val worsening: String,
    val recommendedPrinciples: String,
    val emptyCell: String,
    val lookupFailed: String,
    val physicalContradictions: String,
    val physicalContradiction: String,
    val element: String,
    val property: String,
    val state: String,
    val oppositeState: String,
    val because: String,
    val separation: String,
    val suFields: String,
    val suField: String,
    val field: String,
    val quality: String,
    val ideas: String,
    val source: String,
    val note: String,
    val answers: String,
    val technicalContradictionReference: String,
    val inventivePrinciple: String,
    val separationPrinciple: String,
    val standardSolution: String,
    val functionQuality: (FunctionQuality) -> String,
    val suFieldQuality: (SuFieldQuality) -> String,
    val extendedSuFields: String,
    val chainSuField: String,
    val doubleSuField: String,
    /** One action of an extended model, given the localised field label and judgement. */
    val suFieldAction: (SuFieldAction, String, String) -> String,
)

internal fun reportStrings(language: TextLanguage): ReportStrings =
    when (language) {
        TextLanguage.EN -> ENGLISH
        TextLanguage.DE -> GERMAN
    }

private val ENGLISH =
    ReportStrings(
        analysis = "TRIZ analysis",
        problem = "Problem",
        functionModel = "Function model",
        components = "Components",
        functions = "Functions",
        moreEntries = { "... ($it more entries)" },
        causeChain = "Cause chain",
        causeTarget = "Target",
        causeLogic = ::englishCauseLogic,
        chainEnd = ::englishChainEnd,
        keyQuestionsHeading = KEY_QUESTIONS_HEADING,
        breaksAlone = BREAKS_ALONE_HEADING,
        notAlone = NOT_ALONE_HEADING,
        keyQuestion = ::englishKeyQuestion,
        technicalContradictions = "Technical contradictions",
        technicalContradiction = "Contradiction",
        improving = "Improving",
        worsening = "Worsening",
        recommendedPrinciples = "Recommended principles",
        emptyCell = "No recommendation: the classical contradiction matrix leaves this cell empty.",
        lookupFailed = "Principles could not be determined",
        physicalContradictions = "Physical contradictions",
        physicalContradiction = "Physical contradiction",
        element = "Element",
        property = "Property",
        state = "State",
        oppositeState = "Opposite state",
        because = "because",
        separation = "Separation",
        suFields = "Su-Field models",
        suField = "Su-Field",
        field = "Field",
        quality = "Quality",
        ideas = "Solution ideas",
        source = "Source",
        note = "Note",
        answers = "Answers",
        technicalContradictionReference = "Technical contradiction",
        inventivePrinciple = "Inventive principle",
        separationPrinciple = "Separation principle",
        standardSolution = "Standard solution",
        functionQuality = {
            when (it) {
                FunctionQuality.USEFUL -> "useful"
                FunctionQuality.HARMFUL -> "harmful"
                FunctionQuality.INSUFFICIENT -> "insufficient"
                FunctionQuality.EXCESSIVE -> "excessive"
            }
        },
        suFieldQuality = {
            when (it) {
                SuFieldQuality.COMPLETE -> "complete"
                SuFieldQuality.INCOMPLETE -> "incomplete"
                SuFieldQuality.INSUFFICIENT -> "insufficient"
                SuFieldQuality.EXCESSIVE -> "excessive"
                SuFieldQuality.HARMFUL -> "harmful"
            }
        },
        extendedSuFields = "Extended Su-Field models",
        chainSuField = "Chain Su-Field model",
        doubleSuField = "Double Su-Field model",
        suFieldAction = { a, field, quality ->
            "${a.sourceSymbol} acts on ${a.targetSymbol} through F${a.index} ($field): $quality"
        },
    )

private val GERMAN =
    ReportStrings(
        analysis = "TRIZ-Analyse",
        problem = "Problem",
        functionModel = "Funktionsmodell",
        components = "Komponenten",
        functions = "Funktionen",
        moreEntries = { "... ($it weitere Einträge)" },
        causeChain = "Ursachenkette",
        causeTarget = "Ziel-Nachteil",
        causeLogic = {
            when (it) {
                CauseLogic.SINGLE -> "einzige Ursache"
                CauseLogic.AND -> "alle zusammen (UND)"
                CauseLogic.OR -> "jede für sich genügt (ODER)"
            }
        },
        chainEnd = {
            "Ende der Kette: " +
                when (it) {
                    ChainEnd.NATURAL_PHENOMENON -> "Naturphänomen"
                    ChainEnd.BEYOND_PROJECT_CONTROL -> "außerhalb der Kontrolle des Projekts"
                    ChainEnd.OPEN -> "nicht weiter untersucht"
                }
        },
        keyQuestionsHeading = "Welche davon ist ein Schlüsselnachteil?",
        breaksAlone = "Im Modell unterbricht es die Kette, wenn allein eine dieser Ursachen entfällt:",
        notAlone = "Diese unterbrechen sie nicht allein, weil eine andere Ursache bleibt (ODER):",
        keyQuestion = { kind, cause ->
            when (kind) {
                KeyQuestionKind.ELIMINATE_DIRECTLY ->
                    "Lässt sich „$cause“ direkt beseitigen, auch wenn die Ursachen davon bestehen bleiben?"
                KeyQuestionKind.PREVENT_EFFECT_OF_PHENOMENON ->
                    "„$cause“ ist ein Naturphänomen. Lässt sich stattdessen die Wirkung verhindern?"
                KeyQuestionKind.CHECK_PROJECT_LIMIT ->
                    "Liegt „$cause“ wirklich außerhalb der Kontrolle des Projekts? " +
                        "Falls ja, welche der Wirkungen davon lassen sich beseitigen?"
                KeyQuestionKind.ASK_WHY_AGAIN ->
                    "Warum tritt „$cause“ auf? Die Kette wurde hier nicht weiter untersucht."
            }
        },
        technicalContradictions = "Technische Widersprüche",
        technicalContradiction = "Widerspruch",
        improving = "Verbessert",
        worsening = "Verschlechtert",
        recommendedPrinciples = "Empfohlene Prinzipien",
        emptyCell = "Keine Empfehlung: Die klassische Widerspruchsmatrix lässt diese Zelle leer.",
        lookupFailed = "Prinzipien konnten nicht ermittelt werden",
        physicalContradictions = "Physikalische Widersprüche",
        physicalContradiction = "Physikalischer Widerspruch",
        element = "Element",
        property = "Eigenschaft",
        state = "Zustand",
        oppositeState = "Gegenzustand",
        because = "weil",
        separation = "Separation",
        suFields = "Stoff-Feld-Modelle",
        suField = "Stoff-Feld-Modell",
        field = "Feld",
        quality = "Qualität",
        ideas = "Lösungsideen",
        source = "Herkunft",
        note = "Notiz",
        answers = "Antwort auf",
        technicalContradictionReference = "Technischer Widerspruch",
        inventivePrinciple = "Erfinderisches Prinzip",
        separationPrinciple = "Separationsprinzip",
        standardSolution = "Standardlösung",
        functionQuality = {
            when (it) {
                FunctionQuality.USEFUL -> "nützlich"
                FunctionQuality.HARMFUL -> "schädlich"
                FunctionQuality.INSUFFICIENT -> "unzureichend"
                FunctionQuality.EXCESSIVE -> "übermäßig"
            }
        },
        suFieldQuality = {
            when (it) {
                SuFieldQuality.COMPLETE -> "vollständig"
                SuFieldQuality.INCOMPLETE -> "unvollständig"
                SuFieldQuality.INSUFFICIENT -> "unzureichend"
                SuFieldQuality.EXCESSIVE -> "übermäßig"
                SuFieldQuality.HARMFUL -> "schädlich"
            }
        },
        extendedSuFields = "Erweiterte Stoff-Feld-Modelle",
        chainSuField = "Verkettetes Stoff-Feld-Modell",
        doubleSuField = "Doppeltes Stoff-Feld-Modell",
        suFieldAction = { a, field, quality ->
            "${a.sourceSymbol} wirkt über F${a.index} ($field) auf ${a.targetSymbol}: $quality"
        },
    )
