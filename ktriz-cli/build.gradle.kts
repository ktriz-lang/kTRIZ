plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
    application
}

kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("dev.ktriz.KtrizInternalApi") }
}

application {
    mainClass.set("dev.ktriz.cli.MainKt")
    // Analog kUML/kSTEP: das installDist-/distTar-Executable heisst `ktriz`, nicht der
    // Gradle-Modulname `ktriz-cli` (Gradle's application-Plugin leitet applicationName sonst
    // aus dem Projektnamen ab). USAGE_TEXT und README.adoc (Abschnitt <<scripting>>)
    // dokumentieren durchgaengig `ktriz run ...` / `ktriz help` -- ohne dieses applicationName
    // heisst das gebaute Binary `ktriz-cli`, und ein Nutzer, der die vom Programm selbst
    // ausgegebene Usage-Zeile abtippt, bekaeme "command not found".
    applicationName = "ktriz"
    // Analog kUML/kSTEP: der spätere `ktriz`-Aufruf ist ein kurzlebiger One-Shot-Prozess,
    // dessen Kosten von Startup/Kompilierung dominiert werden -- Peak-Throughput ist irrelevant.
    applicationDefaultJvmArgs = listOf("-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true")
}

// The third-party jars in the distribution are listed in src/dist/THIRD-PARTY-NOTICES (licence
// texts in src/dist/licenses/; src/dist is part of the distribution). This check fails when that
// list and the runtime classpath differ, so a dependency change cannot leave it stale.
abstract class CheckThirdPartyNotices : DefaultTask() {
    @get:Input
    abstract val jarNames: SetProperty<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val notices: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val licenses: DirectoryProperty

    @TaskAction
    fun check() {
        val text = notices.get().asFile.readText()
        val listed =
            text
                .lines()
                .map { it.split(" | ") }
                .filter { it.size == 4 && it[0].endsWith(".jar") }
                .map { it[0] }
        val actual = jarNames.get()
        val missing = (actual - listed.toSet()).sorted()
        val stale = (listed.toSet() - actual).sorted()
        val duplicated = listed.groupBy { it }.filterValues { it.size > 1 }.keys
        val absentTexts =
            Regex("licenses/([A-Za-z0-9._-]+\\.txt)")
                .findAll(text)
                .map { it.groupValues[1] }
                .filterNot {
                    licenses
                        .file(it)
                        .get()
                        .asFile.isFile
                }.toSortedSet()
        if (missing.isNotEmpty() || stale.isNotEmpty() || duplicated.isNotEmpty() || absentTexts.isNotEmpty()) {
            throw GradleException(
                "THIRD-PARTY-NOTICES is out of date. Not listed: $missing; listed but not shipped: $stale; " +
                    "listed twice: $duplicated; missing licence texts: $absentTexts",
            )
        }
    }
}

val checkThirdPartyNotices =
    tasks.register<CheckThirdPartyNotices>("checkThirdPartyNotices") {
        val external =
            configurations.runtimeClasspath.flatMap { classpath ->
                classpath.incoming
                    .artifactView { componentFilter { it is ModuleComponentIdentifier } }
                    .artifacts.resolvedArtifacts
            }
        jarNames.set(external.map { artifacts -> artifacts.map { it.file.name }.toSet() })
        notices.set(layout.projectDirectory.file("src/dist/THIRD-PARTY-NOTICES"))
        licenses.set(layout.projectDirectory.dir("src/dist/licenses"))
    }

tasks.named("check") { dependsOn(checkThirdPartyNotices) }
tasks.named("distZip") { dependsOn(checkThirdPartyNotices) }
tasks.named("distTar") { dependsOn(checkThirdPartyNotices) }

// LICENSE and NOTICE travel with the distribution ZIP/TAR that is attached to GitHub releases.
distributions {
    main {
        contents {
            from(rootProject.file("LICENSE"))
            from(rootProject.file("NOTICE"))
        }
    }
}

dependencies {
    // `ktriz mcp`: startet den bestehenden ktriz-mcp-Server ueber stdio. ktriz-mcp deklariert
    // dies als `implementation`, nicht `api` -- auf ktriz-cli's eigenem Compile-Classpath daher
    // nicht transitiv sichtbar. Main.kt ruft runBlocking { runStdioServer() } direkt auf, braucht
    // also kotlinx-coroutines-core auch hier explizit (analog kSTEPs kstep-cli).
    implementation(project(":ktriz-mcp"))
    implementation(libs.kotlinx.coroutines.core)

    // `ktriz run` (M1 Welle 6): KtrizScriptHost/KtrizScriptOutcome. Zieht
    // kotlin-compiler-embeddable transitiv auf diesen runtimeClasspath (und damit in
    // installDists lib/) -- erwartet, kein Regress; siehe ktriz-scripts KDoc.
    implementation(project(":ktriz-script"))
    // `ktriz run` (model field) and `ktriz render <model.json>`.
    implementation(project(":ktriz-json"))
    implementation(project(":ktriz-render-kuml"))
    // Rendert das strukturierte Ergebnis-/Fehlerdokument von `--output json`.
    implementation(libs.kotlinx.serialization.json)

    // Projektweite Kotlin-Konvention (CLAUDE.md): Logging ausschliesslich ueber
    // kotlin-logging, kein println-basiertes Ad-hoc-Logging. slf4j-simple als
    // Runtime-Backend, sonst bleibt kotlin-logging ein stiller NOP-Logger. Ausnahme siehe
    // Kommentar in Main.kt: die eigentliche CLI-Ergebnisausgabe (USAGE_TEXT, Skript-Text-
    // /JSON-Resultat) bleibt bewusst plain println, nicht kotlin-logging.
    implementation(libs.kotlin.logging.jvm)
    runtimeOnly(libs.slf4j.simple)
}
