package dev.ktriz.cli

import dev.ktriz.core.TextLanguage
import dev.ktriz.mcp.KTRIZ_MCP_VERSION
import dev.ktriz.mcp.echoSafe
import dev.ktriz.mcp.runMcpServerProcess
import io.github.oshai.kotlinlogging.KotlinLoggingConfiguration
import kotlinx.serialization.json.JsonObject
import java.io.PrintStream
import kotlin.system.exitProcess

// Deliberately plain println, not kotlin-logging, for USAGE_TEXT and every result this tool
// renders: this is the CLI's own stdout output -- the thing the user invoked the tool to see --
// not diagnostic logging. A kotlin-logging call would go through a logger backend (slf4j-simple
// here) that prefixes every line with a level/timestamp and writes to stderr, which would (a) make
// `--output json` unparsable for a machine consumer expecting exactly one JSON document on stdout
// and (b) misrepresent a command's own result as a log line. See ktriz-script's KtrizScriptHost
// for the one place that does log diagnostically (an unexpected host-level failure).
const val USAGE_TEXT: String =
    """kTRIZ CLI

Usage:
  ktriz run <script.ktriz.kts> [--output json]   Compile and run a *.ktriz.kts script
  ktriz check <script.ktriz.kts> [--output json] Compile only; nothing is executed
  ktriz render <model.json>                      Render a ktriz-model function model or
                                                 Su-Field as SVG on stdout
  ktriz list <kind> [--lang en|de] [--output json]
                                                 Show a catalogue; kind is one of parameters,
                                                 principles, fields, separations, laws, solutions
  ktriz resolve --improving <parameter> --worsening <parameter> [--lang en|de] [--output json]
                                                 Look up the contradiction matrix; a parameter is
                                                 a symbol, id or English/German name
  ktriz principle <principle> [--lang en|de] [--output json]
                                                 Explain an inventive principle, given as
                                                 symbol, id or English/German name
  ktriz mcp                                      Start the kTRIZ MCP server over stdio
  ktriz help                                     Show this message (also -h, --help)
  ktriz --version                                Show the version (also: ktriz version)

A *.ktriz.kts script is arbitrary Kotlin and runs with the full rights of the
invoking user. There is no sandbox. Only run scripts you trust, the same way
you would a build.gradle.kts.
"""

/** Output language of `list`, `resolve` and `principle`. */
enum class Lang(
    val code: String,
) {
    EN("en"),
    DE("de"),
}

internal fun Lang.toTextLanguage(): TextLanguage =
    when (this) {
        Lang.EN -> TextLanguage.EN
        Lang.DE -> TextLanguage.DE
    }

/** The catalogues `ktriz list` can show. */
enum class CatalogKind(
    val cliName: String,
) {
    PARAMETERS("parameters"),
    PRINCIPLES("principles"),
    FIELDS("fields"),
    SEPARATIONS("separations"),
    LAWS("laws"),
    SOLUTIONS("solutions"),
}

sealed interface CliCommand {
    data object StartMcpServer : CliCommand

    data class Run(
        val scriptPath: String,
        val jsonOutput: Boolean,
    ) : CliCommand

    data class Check(
        val scriptPath: String,
        val jsonOutput: Boolean,
    ) : CliCommand

    data class Render(
        val modelPath: String,
    ) : CliCommand

    data class ListCatalog(
        val kind: CatalogKind,
        val lang: Lang,
        val jsonOutput: Boolean,
    ) : CliCommand

    data class Resolve(
        val improving: String,
        val worsening: String,
        val lang: Lang,
        val jsonOutput: Boolean,
    ) : CliCommand

    data class Principle(
        val value: String,
        val lang: Lang,
        val jsonOutput: Boolean,
    ) : CliCommand

    /** The requested help screen. */
    data class ShowUsage(
        val exitCode: Int,
    ) : CliCommand

    data object ShowVersion : CliCommand

    /** A malformed invocation; [message] names the concrete cause. */
    data class UsageError(
        val message: String,
    ) : CliCommand
}

private const val OUTPUT = "--output"
private const val LANG = "--lang"
private const val IMPROVING = "--improving"
private const val WORSENING = "--worsening"

private val HELP_FLAGS = setOf("-h", "--help")
private val SUBCOMMANDS =
    setOf("mcp", "run", "check", "render", "list", "resolve", "principle", "help", "version", "--version")

// Pure Array<String> -> CliCommand mapping, deliberately free of I/O and exitProcess side effects,
// so it's directly testable from ktriz-tests without forking a subprocess.
fun resolveCommand(args: Array<String>): CliCommand {
    if (args.isEmpty()) return CliCommand.ShowUsage(exitCode = 0)
    val command = args[0]
    val rest = args.drop(1)
    if (command in HELP_FLAGS && rest.isEmpty()) return CliCommand.ShowUsage(exitCode = 0)
    if (command in SUBCOMMANDS && rest.any { it in HELP_FLAGS }) return CliCommand.ShowUsage(exitCode = 0)
    return when (command) {
        "help" -> noArguments(rest, CliCommand.ShowUsage(exitCode = 0))
        "version", "--version" -> noArguments(rest, CliCommand.ShowVersion)
        "mcp" -> noArguments(rest, CliCommand.StartMcpServer)
        "run" -> resolveRunCommand(rest)
        "check" -> resolveCheckCommand(rest)
        "render" -> resolveRenderCommand(rest)
        "list" -> resolveListCommand(rest)
        "resolve" -> resolveResolveCommand(rest)
        "principle" -> resolvePrincipleCommand(rest)
        else ->
            CliCommand.UsageError(
                if (command.startsWith("-")) unknownOption(command) else "unknown command '${echoSafe(command)}'",
            )
    }
}

private fun unknownOption(option: String) = "unknown option '${echoSafe(option)}'"

private fun unexpectedArgument(argument: String) =
    "unexpected argument '${echoSafe(argument)}' (quote multi-word names)"

private fun noArguments(
    rest: List<String>,
    command: CliCommand,
): CliCommand {
    val extra = rest.firstOrNull() ?: return command
    return CliCommand.UsageError(if (extra.startsWith("-")) unknownOption(extra) else unexpectedArgument(extra))
}

private class Arguments(
    val options: Map<String, String>,
    val positionals: List<String>,
    val error: String?,
)

// Small hand-rolled flag loop -- deliberately no argument-parsing library at this scope. A value
// may start with "-" (so that "-1" reaches the parameter check), but not with "--".
private fun parseArguments(
    rest: List<String>,
    allowed: Set<String>,
): Arguments {
    val options = LinkedHashMap<String, String>()
    val positionals = mutableListOf<String>()

    fun failure(message: String) = Arguments(options, positionals, message)
    var i = 0
    while (i < rest.size) {
        val arg = rest[i]
        if (arg in allowed) {
            if (arg in options) return failure("option '$arg' given more than once")
            val value = rest.getOrNull(i + 1)
            if (value == null || value.startsWith("--")) return failure("missing value for $arg")
            options[arg] = value
            i += 2
        } else {
            if (arg.startsWith("-")) return failure(unknownOption(arg))
            positionals += arg
            i += 1
        }
    }
    val output = options[OUTPUT]
    if (output != null &&
        output != "json"
    ) {
        return failure("unsupported $OUTPUT value '${echoSafe(output)}' (only: json)")
    }
    val lang = options[LANG]
    if (lang != null && Lang.entries.none { it.code == lang }) {
        return failure("unsupported $LANG value '${echoSafe(lang)}' (en or de)")
    }
    return Arguments(options, positionals, null)
}

private fun Arguments.lang(): Lang = Lang.entries.firstOrNull { it.code == options[LANG] } ?: Lang.EN

private fun resolveRunCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, setOf(OUTPUT))
    parsed.error?.let { return CliCommand.UsageError(it) }
    val path = parsed.positionals.firstOrNull() ?: return CliCommand.UsageError("missing script path for 'run'")
    parsed.positionals.getOrNull(1)?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    return CliCommand.Run(scriptPath = path, jsonOutput = OUTPUT in parsed.options)
}

private fun resolveCheckCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, setOf(OUTPUT))
    parsed.error?.let { return CliCommand.UsageError(it) }
    val path = parsed.positionals.firstOrNull() ?: return CliCommand.UsageError("missing script path for 'check'")
    parsed.positionals.getOrNull(1)?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    return CliCommand.Check(scriptPath = path, jsonOutput = OUTPUT in parsed.options)
}

private fun resolveRenderCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, emptySet())
    parsed.error?.let { return CliCommand.UsageError(it) }
    val path = parsed.positionals.firstOrNull() ?: return CliCommand.UsageError("missing model path for 'render'")
    parsed.positionals.getOrNull(1)?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    return CliCommand.Render(path)
}

private fun resolveListCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, setOf(LANG, OUTPUT))
    parsed.error?.let { return CliCommand.UsageError(it) }
    val valid = CatalogKind.entries.joinToString(", ") { it.cliName }
    val name =
        parsed.positionals.firstOrNull()
            ?: return CliCommand.UsageError("missing list kind; valid kinds: $valid")
    parsed.positionals.getOrNull(1)?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    val kind =
        CatalogKind.entries.firstOrNull { it.cliName == name }
            ?: return CliCommand.UsageError("unknown list kind '${echoSafe(name)}'; valid kinds: $valid")
    return CliCommand.ListCatalog(kind, parsed.lang(), OUTPUT in parsed.options)
}

private fun resolveResolveCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, setOf(IMPROVING, WORSENING, LANG, OUTPUT))
    parsed.error?.let { return CliCommand.UsageError(it) }
    parsed.positionals.firstOrNull()?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    val improving = parsed.options[IMPROVING] ?: return CliCommand.UsageError("missing $IMPROVING")
    val worsening = parsed.options[WORSENING] ?: return CliCommand.UsageError("missing $WORSENING")
    return CliCommand.Resolve(improving, worsening, parsed.lang(), OUTPUT in parsed.options)
}

private fun resolvePrincipleCommand(rest: List<String>): CliCommand {
    val parsed = parseArguments(rest, setOf(LANG, OUTPUT))
    parsed.error?.let { return CliCommand.UsageError(it) }
    val value =
        parsed.positionals.firstOrNull()
            ?: return CliCommand.UsageError("missing principle id or name")
    parsed.positionals.getOrNull(1)?.let { return CliCommand.UsageError(unexpectedArgument(it)) }
    return CliCommand.Principle(value, parsed.lang(), OUTPUT in parsed.options)
}

// JSON documents are written as UTF-8 bytes: println would use the locale's charset and could
// turn umlauts into "?".
internal fun encodeJson(document: JsonObject): ByteArray = (document.toString() + "\n").toByteArray(Charsets.UTF_8)

internal fun writeJson(
    document: JsonObject,
    out: PrintStream = System.out,
) {
    val bytes = encodeJson(document)
    out.write(bytes, 0, bytes.size)
    out.flush()
}

/**
 * Runs one invocation and returns its exit code. Never calls [exitProcess] itself, so a
 * successful `run` leaves threads a script started alive, as before.
 */
fun runCli(args: Array<String>): Int =
    when (val command = resolveCommand(args)) {
        CliCommand.StartMcpServer -> runMcpServerProcess()
        is CliCommand.Run -> runScript(command)
        is CliCommand.Check -> runCheck(command)
        is CliCommand.Render -> runRender(command)
        is CliCommand.ListCatalog -> runList(command)
        is CliCommand.Resolve -> runResolve(command)
        is CliCommand.Principle -> runPrinciple(command)
        is CliCommand.ShowUsage -> {
            println(USAGE_TEXT)
            command.exitCode
        }
        CliCommand.ShowVersion -> {
            println("ktriz $KTRIZ_MCP_VERSION")
            0
        }
        is CliCommand.UsageError -> {
            // Diagnostic, not the requested result: stderr, so that stdout stays clean for a
            // consumer that asked for a JSON document.
            System.err.println("error: ${command.message}")
            System.err.println()
            System.err.println(USAGE_TEXT)
            1
        }
    }

fun main(args: Array<String>) {
    // kotlin-logging prints a one-time "kotlin-logging: initializing..." banner to stdout the first
    // time any logger is touched. That would corrupt both `--output json` and the JSON-RPC stream of
    // `ktriz mcp`, so it must be switched off before anything can log.
    KotlinLoggingConfiguration.logStartupMessage = false
    // `ktriz mcp` and `ktriz run` both render SVG (AWT font metrics): never start a GUI toolkit.
    System.setProperty("java.awt.headless", "true")
    val exitCode = runCli(args)
    if (exitCode != 0) exitProcess(exitCode)
}
