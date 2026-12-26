package dev.ktriz.analysis

import dev.ktriz.cause.Cause
import dev.ktriz.cause.CauseChain
import dev.ktriz.cause.causeAnalysis
import dev.ktriz.cause.causeIds
import dev.ktriz.cause.describeGroup
import dev.ktriz.core.Contradiction
import dev.ktriz.core.ContradictionStatement
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.label
import dev.ktriz.core.resolve
import dev.ktriz.core.text
import dev.ktriz.function.oneLine
import dev.ktriz.physical.PhysicalContradiction
import dev.ktriz.physical.SeparationPrinciple
import dev.ktriz.sufield.ChainSuField
import dev.ktriz.sufield.DoubleSuField
import dev.ktriz.sufield.ExtendedSuField
import dev.ktriz.sufield.FieldType
import dev.ktriz.sufield.StandardSolutionClass

/** Components and functions listed per function model; a model itself has no size limit. */
private const val MAX_LISTED_MODEL_ENTRIES = 1000

private const val MAX_CAUSE_LENGTH = 200

/** A cause chain as both report formats list it; every text is already made safe by [safe]. */
private class CauseChainSection(
    chain: CauseChain,
    s: ReportStrings,
    safe: (String) -> String,
) {
    val target: String = safe(chain.target)
    val targetCauses: String

    /** Id, text, and logic or end of the chain for every cause. */
    val causes: List<Triple<String, String, String>>

    /** The two groups of questions with their heading; an empty group is left out. */
    val questions: List<Pair<String, List<Pair<String, String>>>>

    init {
        val ids = causeIds(chain)
        targetCauses = describeGroup(chain.because, ids, s.causeLogic)
        causes =
            chain.causes.map { cause ->
                val detail =
                    when (cause) {
                        is Cause.Root -> s.chainEnd(cause.end)
                        is Cause.Intermediate -> describeGroup(cause.because, ids, s.causeLogic)
                    }
                Triple(ids.getValue(cause), safe(cause.text), detail)
            }
        val (alone, notAlone) = chain.causeAnalysis().questions.partition { it.breaksChainAlone }
        questions =
            listOf(s.breaksAlone to alone, s.notAlone to notAlone)
                .filter { it.second.isNotEmpty() }
                .map { (heading, group) ->
                    heading to group.map { ids.getValue(it.cause) to s.keyQuestion(it.kind, safe(it.cause.text)) }
                }
    }
}

/**
 * This analysis as a plain-text report, with the recommended principles of every technical
 * contradiction. Lines end with `\n`, there is no trailing line break, and empty sections are
 * left out. Texts you wrote are kept as they are (further lines are indented), so control
 * characters in them reach a terminal unchanged. Standard solutions are English in both
 * languages. Sections may end with questions about a next step, never with a selection or a
 * ranking.
 */
public fun TrizAnalysis.toText(language: TextLanguage = TextLanguage.EN): String =
    renderText(this, language) { it.resolve() }

/**
 * This analysis as a Markdown report, structured like [toText]. Texts you wrote are escaped, so
 * they cannot add headings, links or HTML. Known limit: GitHub Flavored Markdown still turns a
 * bare URL into a link.
 */
public fun TrizAnalysis.toMarkdown(language: TextLanguage = TextLanguage.EN): String =
    renderMarkdown(this, language) { it.resolve() }

private fun parameterLabel(
    parameter: EngineeringParameter,
    language: TextLanguage,
): String =
    when (language) {
        TextLanguage.EN -> parameter.labelEn
        TextLanguage.DE -> parameter.labelDe
    }

private fun separationLabel(
    principle: SeparationPrinciple,
    language: TextLanguage,
): String =
    when (language) {
        TextLanguage.EN -> principle.labelEn
        TextLanguage.DE -> principle.labelDe
    }

private fun fieldLabel(
    field: FieldType,
    language: TextLanguage,
): String =
    when (language) {
        TextLanguage.EN -> field.labelEn
        TextLanguage.DE -> field.labelDe
    }

private fun extendedSuFieldName(
    model: ExtendedSuField,
    s: ReportStrings,
): String =
    when (model) {
        is ChainSuField -> s.chainSuField
        is DoubleSuField -> s.doubleSuField
    }

/** The substances of an extended model as symbol and name. */
private fun substances(model: ExtendedSuField): List<Pair<String, String>> =
    listOfNotNull(
        "S1" to model.s1.name,
        "S2" to model.s2.name,
        (model as? ChainSuField)?.let { "S3" to it.s3.name },
    )

private fun actionLines(
    model: ExtendedSuField,
    language: TextLanguage,
): List<String> {
    val s = reportStrings(language)
    return model.actions.map {
        s.suFieldAction(it, fieldLabel(it.field, language), s.suFieldQuality(it.action.quality))
    }
}

// [escape] is applied to the catalogue texts, not to the "#id" written in front of them.
private fun principleLine(
    principle: InventivePrinciple,
    language: TextLanguage,
    escape: (String) -> String = { it },
): String = "#${principle.id} ${escape(principle.label(language))}: ${escape(principle.text(language).summary)}"

private fun originText(
    origin: IdeaOrigin,
    language: TextLanguage,
    escape: (String) -> String = { it },
): String {
    val strings = reportStrings(language)
    return when (origin) {
        is IdeaOrigin.FromInventivePrinciple ->
            "${strings.inventivePrinciple} ${principleLine(origin.principle, language, escape)}"
        is IdeaOrigin.FromSeparationPrinciple ->
            "${strings.separationPrinciple} #${origin.principle.id} " +
                escape(separationLabel(origin.principle, language))
        is IdeaOrigin.FromStandardSolution ->
            "${strings.standardSolution} ${origin.solution.code} ${escape(origin.solution.labelEn)}"
    }
}

/** The numbered entry an idea answers, or null if the analysis does not list it. */
private fun answerText(
    a: TrizAnalysis,
    statement: ContradictionStatement,
    s: ReportStrings,
): String? {
    val (name, index) =
        when (statement) {
            is Contradiction -> s.technicalContradictionReference to a.contradictions.indexOf(statement)
            is PhysicalContradiction -> s.physicalContradiction to a.physicalContradictions.indexOf(statement)
            else -> return null
        }
    return if (index < 0) null else "$name ${index + 1}"
}

/** The principles of one contradiction, or why there are none to show. */
private sealed interface Recommendation {
    data class Principles(
        val principles: List<InventivePrinciple>,
    ) : Recommendation

    data class Failed(
        val cause: String,
    ) : Recommendation
}

// An external matrix file can fail to load; the rest of the report stays.
private fun recommend(
    contradiction: Contradiction,
    lookup: (Contradiction) -> List<InventivePrinciple>,
): Recommendation =
    try {
        Recommendation.Principles(lookup(contradiction))
    } catch (e: Exception) {
        Recommendation.Failed(shortened(e.message ?: e::class.simpleName.orEmpty()))
    }

/** Questions about a next step, listed at the end of a section. */
private class NextStepHint(
    val heading: String,
    val questions: List<String>,
)

/** The numbers of the entries matching [predicate], as listed in the report, or null if none does. */
private fun <T> numbersOf(
    entries: List<T>,
    predicate: (T) -> Boolean,
): String? =
    entries
        .withIndex()
        .filter { predicate(it.value) }
        .joinToString { "${it.index + 1}" }
        .ifEmpty { null }

/** A failed lookup is not an empty cell. */
private fun emptyCellHint(
    recommendations: List<Recommendation>,
    s: ReportStrings,
): NextStepHint? =
    numbersOf(recommendations) { it is Recommendation.Principles && it.principles.isEmpty() }
        ?.let { NextStepHint(s.emptyCellHeading(it), s.emptyCellQuestions) }

/** All separation principles, the chosen ones marked. */
private fun separationHint(
    entries: List<PhysicalContradiction>,
    language: TextLanguage,
    s: ReportStrings,
): NextStepHint? {
    if (entries.isEmpty()) return null
    val questions =
        SeparationPrinciple.entries.map { principle ->
            val mark = numbersOf(entries) { it.separation == principle }?.let { " ${s.chosenFor(it)}" }.orEmpty()
            "${separationLabel(principle, language)}: ${s.separationQuestion(principle)}$mark"
        }
    return NextStepHint(s.separationHeading, questions)
}

/** All classes of standard solutions, whatever the models look like. */
private fun standardSolutionHint(s: ReportStrings): NextStepHint =
    NextStepHint(s.standardSolutionsHeading, StandardSolutionClass.entries.map(s.standardSolutionClass))

private fun shortened(text: String): String {
    if (text.length <= MAX_CAUSE_LENGTH) return text
    val end = if (text[MAX_CAUSE_LENGTH - 1].isHighSurrogate()) MAX_CAUSE_LENGTH - 1 else MAX_CAUSE_LENGTH
    return text.substring(0, end) + "..."
}

/** The first [MAX_LISTED_MODEL_ENTRIES] entries and the number of those left out. */
private fun <T> capped(entries: List<T>): Pair<List<T>, Int> {
    val shown = entries.asSequence().take(MAX_LISTED_MODEL_ENTRIES).toList()
    return shown to (entries.size - shown.size).coerceAtLeast(0)
}

internal fun renderText(
    a: TrizAnalysis,
    language: TextLanguage,
    lookup: (Contradiction) -> List<InventivePrinciple>,
): String {
    val s = reportStrings(language)
    val out = StringBuilder()

    // A value of several lines is indented to where it starts.
    fun line(
        prefix: String,
        value: String = "",
    ) {
        val continuation = "\n" + " ".repeat(prefix.takeWhile { it == ' ' }.length + 2)
        val normalized = value.replace("\r\n", "\n").replace('\r', '\n')
        out.append(prefix).append(normalized.replace("\n", continuation)).append('\n')
    }

    fun section(title: String) {
        out.append('\n').append(title).append('\n')
    }

    // "  1. " for the first line of a numbered entry, blanks of the same width for the others.
    fun <T> numbered(
        entries: List<T>,
        body: (first: String, rest: String, entry: T) -> Unit,
    ) {
        entries.forEachIndexed { index, entry ->
            val first = "  ${index + 1}. "
            body(first, " ".repeat(first.length), entry)
        }
    }

    fun hint(h: NextStepHint) {
        line("  ", h.heading)
        h.questions.forEach { line("    - ", it) }
    }

    line("${s.analysis}: ", a.problem.title)
    section(s.problem)
    line("  ", a.problem.description)

    val model = a.functionModel
    if (model != null && (model.components.isNotEmpty() || model.edges.isNotEmpty())) {
        section(s.functionModel)
        val (components, moreComponents) = capped(model.components)
        if (components.isNotEmpty()) {
            line("  ${s.components}:")
            components.forEach { line("    - ", it.name) }
            if (moreComponents > 0) line("    ", s.moreEntries(moreComponents))
        }
        val (edges, moreEdges) = capped(model.edges)
        if (edges.isNotEmpty()) {
            line("  ${s.functions}:")
            edges.forEach {
                line("    - ", "${it.from.name} --${it.verb}--> ${it.to.name} [${s.functionQuality(it.quality)}]")
            }
            if (moreEdges > 0) line("    ", s.moreEntries(moreEdges))
        }
    }

    a.causeChain?.let { chain ->
        val cause = CauseChainSection(chain, s, ::oneLine)
        section(s.causeChain)
        line("  ${s.causeTarget}: ", cause.target)
        line("    ${cause.targetCauses}")
        cause.causes.forEach { (id, text, detail) ->
            line("  $id. ", text)
            line("    $detail")
        }
        line("  ${s.keyQuestionsHeading}")
        cause.questions.forEach { (heading, questions) ->
            line("  $heading")
            questions.forEach { (id, question) -> line("    $id. ", question) }
        }
    }

    if (a.contradictions.isNotEmpty()) {
        section(s.technicalContradictions)
        val recommendations = a.contradictions.map { recommend(it, lookup) }
        numbered(a.contradictions.zip(recommendations)) { first, rest, (c, recommendation) ->
            val improving = "#${c.improving.id} ${parameterLabel(c.improving, language)}"
            line("$first${s.improving}: ", improving)
            line("$rest${s.worsening}: ", "#${c.worsening.id} ${parameterLabel(c.worsening, language)}")
            when (recommendation) {
                is Recommendation.Failed -> line("$rest${s.lookupFailed}: ", recommendation.cause)
                is Recommendation.Principles ->
                    if (recommendation.principles.isEmpty()) {
                        line(rest, s.emptyCell)
                    } else {
                        line("$rest${s.recommendedPrinciples}:")
                        recommendation.principles.forEach { line("$rest  ", principleLine(it, language)) }
                    }
            }
        }
        emptyCellHint(recommendations, s)?.let(::hint)
    }

    if (a.physicalContradictions.isNotEmpty()) {
        section(s.physicalContradictions)

        fun withReason(
            state: String,
            reason: String?,
        ) = if (reason == null) state else "$state (${s.because}: $reason)"
        numbered(a.physicalContradictions) { first, rest, p ->
            line("$first${s.element}: ", p.element.name)
            line("$rest${s.property}: ", p.property)
            line("$rest${s.state}: ", withReason(p.state, p.stateBecause))
            line("$rest${s.oppositeState}: ", withReason(p.oppositeState, p.oppositeStateBecause))
            line("$rest${s.separation}: ", p.separation?.let { separationLabel(it, language) } ?: "-")
        }
        separationHint(a.physicalContradictions, language, s)?.let(::hint)
    }

    if (a.suFields.isNotEmpty()) {
        section(s.suFields)
        numbered(a.suFields) { first, rest, f ->
            line("${first}S1: ", f.s1.name)
            line("${rest}S2: ", f.s2?.name ?: "-")
            line("$rest${s.field}: ", f.field?.let { fieldLabel(it, language) } ?: "-")
            line("$rest${s.quality}: ", s.suFieldQuality(f.quality))
        }
        // Once per report: after the extended models if there are any.
        if (a.extendedSuFields.isEmpty()) hint(standardSolutionHint(s))
    }

    if (a.extendedSuFields.isNotEmpty()) {
        section(s.extendedSuFields)
        numbered(a.extendedSuFields) { first, rest, m ->
            line(first, extendedSuFieldName(m, s))
            substances(m).forEach { (symbol, name) -> line("$rest$symbol: ", name) }
            actionLines(m, language).forEach { line(rest, it) }
        }
        hint(standardSolutionHint(s))
    }

    if (a.ideas.isNotEmpty()) {
        section(s.ideas)
        numbered(a.ideas) { first, rest, idea ->
            line(first, idea.title)
            idea.answers?.let { answerText(a, it, s) }?.let { line("$rest${s.answers}: ", it) }
            idea.origin?.let { line("$rest${s.source}: ", originText(it, language)) }
            idea.note?.let { line("$rest${s.note}: ", it) }
        }
    }

    return out.toString().trimEnd()
}

internal fun renderMarkdown(
    a: TrizAnalysis,
    language: TextLanguage,
    lookup: (Contradiction) -> List<InventivePrinciple>,
): String {
    val s = reportStrings(language)
    // Blocks are separated by one empty line.
    val blocks = mutableListOf<String>()

    fun list(items: List<String>) {
        blocks += items.joinToString("\n") { "- $it" }
    }

    fun hint(h: NextStepHint) {
        blocks += "**${h.heading}**"
        list(h.questions)
    }

    fun field(
        name: String,
        value: String,
    ) = "$name: ${escapeInline(value)}"

    blocks += "# ${s.analysis}: ${escapeInline(a.problem.title)}"
    blocks += "## ${s.problem}"
    blocks += escapeBlock(a.problem.description).trim('\n')

    val model = a.functionModel
    if (model != null && (model.components.isNotEmpty() || model.edges.isNotEmpty())) {
        blocks += "## ${s.functionModel}"
        val (components, moreComponents) = capped(model.components)
        if (components.isNotEmpty()) {
            blocks += "**${s.components}**"
            list(components.map { escapeInline(it.name) })
            if (moreComponents > 0) blocks += s.moreEntries(moreComponents)
        }
        val (edges, moreEdges) = capped(model.edges)
        if (edges.isNotEmpty()) {
            blocks += "**${s.functions}**"
            list(
                edges.map {
                    "${escapeInline(it.from.name)} → ${escapeInline(it.verb)} → ${escapeInline(it.to.name)} " +
                        "(${s.functionQuality(it.quality)})"
                },
            )
            if (moreEdges > 0) blocks += s.moreEntries(moreEdges)
        }
    }

    a.causeChain?.let { chain ->
        val cause = CauseChainSection(chain, s, ::escapeInline)
        blocks += "## ${s.causeChain}"
        list(
            listOf("${s.causeTarget}: ${cause.target} — ${cause.targetCauses}") +
                cause.causes.map { (id, text, detail) -> "$id: $text — $detail" },
        )
        blocks += "**${s.keyQuestionsHeading}**"
        cause.questions.forEach { (heading, questions) ->
            blocks += heading
            list(questions.map { (id, question) -> "$id: $question" })
        }
    }

    if (a.contradictions.isNotEmpty()) {
        blocks += "## ${s.technicalContradictions}"
        val recommendations = a.contradictions.map { recommend(it, lookup) }
        a.contradictions.forEachIndexed { index, c ->
            blocks += "### ${s.technicalContradiction} ${index + 1}"
            val items =
                mutableListOf(
                    "${s.improving}: #${c.improving.id} ${escapeInline(parameterLabel(c.improving, language))}",
                    "${s.worsening}: #${c.worsening.id} ${escapeInline(parameterLabel(c.worsening, language))}",
                )
            var principles = emptyList<InventivePrinciple>()
            when (val recommendation = recommendations[index]) {
                is Recommendation.Failed -> items += field(s.lookupFailed, recommendation.cause)
                is Recommendation.Principles -> {
                    principles = recommendation.principles
                    items += if (principles.isEmpty()) s.emptyCell else "${s.recommendedPrinciples}:"
                }
            }
            val nested = principles.joinToString("") { "\n  - " + principleLine(it, language, ::escapeInline) }
            list(items.dropLast(1) + (items.last() + nested))
        }
        emptyCellHint(recommendations, s)?.let(::hint)
    }

    if (a.physicalContradictions.isNotEmpty()) {
        blocks += "## ${s.physicalContradictions}"
        a.physicalContradictions.forEachIndexed { index, p ->
            fun withReason(
                state: String,
                reason: String?,
            ) = if (reason == null) state else "$state (${s.because}: $reason)"
            blocks += "### ${s.physicalContradiction} ${index + 1}"
            list(
                listOf(
                    field(s.element, p.element.name),
                    field(s.property, p.property),
                    field(s.state, withReason(p.state, p.stateBecause)),
                    field(s.oppositeState, withReason(p.oppositeState, p.oppositeStateBecause)),
                    field(s.separation, p.separation?.let { separationLabel(it, language) } ?: "-"),
                ),
            )
        }
        separationHint(a.physicalContradictions, language, s)?.let(::hint)
    }

    if (a.suFields.isNotEmpty()) {
        blocks += "## ${s.suFields}"
        a.suFields.forEachIndexed { index, f ->
            blocks += "### ${s.suField} ${index + 1}"
            list(
                listOf(
                    field("S1", f.s1.name),
                    field("S2", f.s2?.name ?: "-"),
                    field(s.field, f.field?.let { fieldLabel(it, language) } ?: "-"),
                    field(s.quality, s.suFieldQuality(f.quality)),
                ),
            )
        }
        if (a.extendedSuFields.isEmpty()) hint(standardSolutionHint(s))
    }

    if (a.extendedSuFields.isNotEmpty()) {
        blocks += "## ${s.extendedSuFields}"
        a.extendedSuFields.forEachIndexed { index, m ->
            blocks += "### ${extendedSuFieldName(m, s)} ${index + 1}"
            list(substances(m).map { (symbol, name) -> field(symbol, name) } + actionLines(m, language))
        }
        hint(standardSolutionHint(s))
    }

    if (a.ideas.isNotEmpty()) {
        blocks += "## ${s.ideas}"
        a.ideas.forEach { idea ->
            blocks += "### ${escapeInline(idea.title)}"
            val items =
                listOfNotNull(
                    idea.answers?.let { answerText(a, it, s) }?.let { "${s.answers}: $it" },
                    idea.origin?.let { "${s.source}: ${originText(it, language, ::escapeInline)}" },
                )
            if (items.isNotEmpty()) list(items)
            idea.note?.let {
                blocks += "${s.note}:"
                blocks += escapeBlock(it).trim('\n')
            }
        }
    }

    return blocks.joinToString("\n\n").trimEnd()
}
