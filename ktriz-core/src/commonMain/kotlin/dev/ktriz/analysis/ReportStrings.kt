package dev.ktriz.analysis

import dev.ktriz.KtrizInternalApi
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
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.StandardSolutionClass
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
    /** Heading of the questions for empty cells, given the numbers of the contradictions. */
    val emptyCellHeading: (String) -> String,
    val emptyCellQuestions: List<String>,
    val separationHeading: String,
    val separationQuestion: (SeparationPrinciple) -> String,
    /** Mark of a chosen separation principle, given the numbers of the contradictions. */
    val chosenFor: (String) -> String,
    val standardSolutionsHeading: String,
    val standardSolutionClass: (StandardSolutionClass) -> String,
)

/** The line a report prints for an empty matrix cell. Shared between kTRIZ modules. */
@KtrizInternalApi
public fun emptyCellNotice(language: TextLanguage): String = reportStrings(language).emptyCell

/** The follow-up questions a report asks for an empty matrix cell. */
@KtrizInternalApi
public fun emptyCellQuestions(language: TextLanguage): List<String> =
    reportStrings(language).emptyCellQuestions.toList()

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
        emptyCellHeading = { "Questions where a matrix cell is empty (no. $it):" },
        emptyCellQuestions =
            listOf(
                "Can the conflict be stated as a physical contradiction (one property, two opposite states)?",
                "Do neighbouring engineering parameters describe the conflict differently ('ktriz list parameters')?",
                "What if the other side were the one to improve? That is a different question and a different cell.",
            ),
        separationHeading = "Questions to check for all four separation principles (catalogue order, not ranked):",
        separationQuestion = {
            when (it) {
                SeparationPrinciple.IN_SPACE -> "Are the two states needed in different places?"
                SeparationPrinciple.IN_TIME -> "Are they needed at different times?"
                SeparationPrinciple.UPON_CONDITION ->
                    "Are they needed under different conditions or in different relations?"
                SeparationPrinciple.ON_SYSTEM_LEVEL -> "Can the whole have one state and its parts the other?"
            }
        },
        chosenFor = { "[chosen for no. $it]" },
        standardSolutionsHeading =
            "Which of the 76 standard solutions are worth reading for these Su-Field models? " +
                "None is selected here. The five classes ('ktriz list solutions' lists them all):",
        standardSolutionClass = { "Class ${it.id}: ${it.labelEn}" },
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
        emptyCellHeading = { "Fragen zu leeren Matrixzellen (Nr. $it):" },
        emptyCellQuestions =
            listOf(
                "Lässt sich der Konflikt als physikalischer Widerspruch fassen " +
                    "(eine Eigenschaft, zwei entgegengesetzte Zustände)?",
                "Beschreiben benachbarte Parameter den Konflikt anders ('ktriz list parameters --lang de')?",
                "Was wäre, wenn die andere Seite verbessert werden sollte? " +
                    "Das ist eine andere Frage und eine andere Zelle.",
            ),
        separationHeading = "Prüffragen zu allen vier Separationsprinzipien (Katalogreihenfolge, keine Rangfolge):",
        separationQuestion = {
            when (it) {
                SeparationPrinciple.IN_SPACE -> "Werden die beiden Zustände an verschiedenen Orten gebraucht?"
                SeparationPrinciple.IN_TIME -> "Werden sie zu verschiedenen Zeiten gebraucht?"
                SeparationPrinciple.UPON_CONDITION ->
                    "Werden sie unter verschiedenen Bedingungen oder in verschiedenen Beziehungen gebraucht?"
                SeparationPrinciple.ON_SYSTEM_LEVEL ->
                    "Kann das Ganze den einen Zustand haben und seine Teile den anderen?"
            }
        },
        chosenFor = { "[gewählt bei Nr. $it]" },
        standardSolutionsHeading =
            "Welche der 76 Standardlösungen lohnen für diese Stoff-Feld-Modelle einen Blick? " +
                "Hier wird keine ausgewählt. Die fünf Klassen ('ktriz list solutions --lang de' listet alle):",
        standardSolutionClass = { "Klasse ${it.id}: ${it.labelDe}" },
    )
