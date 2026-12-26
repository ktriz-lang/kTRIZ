import org.apache.tools.ant.filters.ReplaceTokens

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

// Runtime ZIP (`ktriz-runtime-<version>-<os>-<arch>.zip`): the distribution ZIP's lib/ and licence
// files plus a jlink runtime and launchers that only use that runtime. Deliberately not part of
// `check`/`assemble`, and nothing of it lives under src/dist (that would change the distZip).
val runtimeJdk = javaToolchains.launcherFor { languageVersion.set(JavaLanguageVersion.of(21)) }

val runtimeModules =
    listOf(
        "java.se", // scripts may use the whole Java SE API; covers java.desktop (AWT metrics) and more
        "jdk.compiler", // needed by the embedded Kotlin compiler (jdeps)
        "jdk.unsupported", // sun.misc.Unsafe
        "jdk.zipfs", // classpath jars
        "jdk.crypto.ec",
        "jdk.charsets",
        "jdk.jfr",
    )

/** Reads the `release` file of a JDK; it describes the JDK that is linked, not the Gradle daemon. */
object RuntimeJdkInfo {
    fun read(home: java.io.File): Map<String, String> =
        home
            .resolve("release")
            .readLines()
            .filter { "=" in it }
            .associate { it.substringBefore('=') to it.substringAfter('=').trim().removeSurrounding("\"") }

    fun platform(release: Map<String, String>): String {
        val os = release["OS_NAME"]
        val arch = release["OS_ARCH"]
        val x64 = arch == "x86_64" || arch == "amd64"
        return when {
            os == "Linux" && x64 -> "linux-x86_64"
            os == "Linux" && arch == "aarch64" -> "linux-aarch64"
            os == "Darwin" && arch == "aarch64" -> "darwin-arm64"
            os == "Darwin" && x64 -> "darwin-x86_64"
            os == "Windows" && x64 -> "windows-x86_64"
            else -> throw GradleException("No runtime ZIP for OS_NAME=$os OS_ARCH=$arch")
        }
    }
}

abstract class JlinkRuntime : DefaultTask() {
    @get:Nested
    abstract val launcher: Property<JavaLauncher>

    @get:Input
    abstract val modules: ListProperty<String>

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val execOps: ExecOperations

    @get:Inject
    abstract val fsOps: FileSystemOperations

    @TaskAction
    fun link() {
        val home =
            launcher
                .get()
                .metadata.installationPath.asFile
        val target = output.get().asFile
        fsOps.delete { delete(target) }
        val windows = System.getProperty("os.name").startsWith("Windows")
        execOps.exec {
            executable = home.resolve(if (windows) "bin/jlink.exe" else "bin/jlink").absolutePath
            args(
                "--strip-debug",
                "--no-header-files",
                "--no-man-pages",
                "--compress=zip-6",
                "--add-modules",
                modules.get().joinToString(","),
                "--output",
                target.absolutePath,
            )
        }
    }
}

/** The notices of the distribution ZIP plus the section about the bundled runtime. */
abstract class RuntimeNotices : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val baseNotices: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val appendix: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val jdkRelease: RegularFileProperty

    @get:Input
    abstract val modules: ListProperty<String>

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun write() {
        val release = RuntimeJdkInfo.read(jdkRelease.get().asFile.parentFile)
        val section =
            appendix
                .get()
                .asFile
                .readText()
                .replace("@VENDOR@", release.getValue("IMPLEMENTOR"))
                .replace("@JAVA_VERSION@", release.getValue("JAVA_VERSION"))
                .replace("@MODULES@", modules.get().joinToString(", "))
        output
            .get()
            .asFile
            .writeText(
                baseNotices
                    .get()
                    .asFile
                    .readText()
                    .trimEnd() + "\n\n" + section,
            )
    }
}

val jlinkRuntime =
    tasks.register<JlinkRuntime>("jlinkRuntime") {
        launcher.set(runtimeJdk)
        modules.set(runtimeModules)
        output.set(layout.buildDirectory.dir("jlink-runtime"))
    }

val runtimeNotices =
    tasks.register<RuntimeNotices>("runtimeNotices") {
        baseNotices.set(layout.projectDirectory.file("src/dist/THIRD-PARTY-NOTICES"))
        appendix.set(layout.projectDirectory.file("src/runtime-dist/RUNTIME-NOTICES.txt"))
        jdkRelease.set(runtimeJdk.map { it.metadata.installationPath.file("release") })
        modules.set(runtimeModules)
        output.set(layout.buildDirectory.file("runtime-notices/THIRD-PARTY-NOTICES"))
    }

tasks.register<Zip>("runtimeZip") {
    group = "distribution"
    description = "Builds the command-line distribution with a bundled Java runtime for this platform."
    val v = project.version.toString()
    val tokens =
        mapOf(
            "MAIN_CLASS" to application.mainClass.get(),
            "JVM_OPTS" to application.applicationDefaultJvmArgs.joinToString(" "),
        )
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))
    archiveFileName.set(
        runtimeJdk.map {
            val release = RuntimeJdkInfo.read(it.metadata.installationPath.asFile)
            "ktriz-runtime-$v-${RuntimeJdkInfo.platform(release)}.zip"
        },
    )
    duplicatesStrategy = DuplicatesStrategy.FAIL
    // lib/, LICENSE, NOTICE and licenses/ come out of the distZip, so they cannot differ from it.
    from(zipTree(tasks.distZip.flatMap { it.archiveFile })) {
        exclude("*/bin/**", "*/THIRD-PARTY-NOTICES")
    }
    into("ktriz-$v") {
        from(runtimeNotices.flatMap { it.output })
        into("bin") {
            from(layout.projectDirectory.dir("src/runtime-dist/bin")) {
                filteringCharset = "UTF-8"
                filter<ReplaceTokens>("tokens" to tokens)
            }
        }
        into("runtime") {
            from(jlinkRuntime.flatMap { it.output })
        }
    }
    // Gradle normalises archive entries to 0644, so the executables need their bits back.
    // Without lib/jspawnhelper the bundled runtime cannot start child processes (check_script).
    eachFile {
        val executableEntry =
            path.endsWith("/bin/ktriz") ||
                path.contains("/runtime/bin/") ||
                path.endsWith("/runtime/lib/jspawnhelper")
        if (executableEntry) permissions { unix("rwxr-xr-x") }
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
