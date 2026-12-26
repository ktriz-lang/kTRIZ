import org.jetbrains.kotlin.gradle.targets.js.nodejs.NodeJsExec
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.ktlint)
}

// The JavaScript facade for a browser playground, see docs/web-bundle.adoc. Not published.
kotlin {
    jvmToolchain(21)
    compilerOptions { optIn.add("dev.ktriz.KtrizInternalApi") }
    js {
        outputModuleName.set("ktriz-web")
        useEsModules()
        // No browser(): see ktriz-core.
        nodejs { testTask { useMocha { timeout = "60s" } } }
        binaries.library()
        generateTypeScriptDefinitions()
    }
    sourceSets {
        jsMain.dependencies {
            implementation(project(":ktriz-json")) // brings ktriz-core and kotlinx-serialization-json
            implementation(devNpm("terser", libs.versions.terser.get()))
        }
        jsTest.dependencies { implementation(kotlin("test")) }
    }
}

/** Writes `ktriz-web.json`: version and source commit of the bundle. */
abstract class WriteWebBundleInfo : DefaultTask() {
    @get:Input
    abstract val ktrizVersion: Property<String>

    @get:Internal
    abstract val repository: DirectoryProperty

    @get:OutputFile
    abstract val output: RegularFileProperty

    init {
        // The commit and the state of the working tree are not inputs Gradle can see.
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun write() {
        val commit = git("rev-parse", "HEAD")?.takeIf { it.matches(Regex("[0-9a-f]{40}")) }
        val status = git("status", "--porcelain")
        val dirty = if (commit == null || status == null) null else status.isNotEmpty()
        output.get().asFile.writeText(
            "{\"name\":\"ktriz-web\",\"ktrizVersion\":\"${ktrizVersion.get()}\"," +
                "\"commit\":\"${commit ?: "unknown"}\",\"dirty\":$dirty}\n",
        )
    }

    /** The output of a git command, or `null` without git or a repository. */
    private fun git(vararg args: String): String? =
        try {
            val log = temporaryDir.resolve("git.out")
            val process =
                ProcessBuilder(listOf("git") + args)
                    .directory(repository.get().asFile)
                    .redirectOutput(log)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            if (process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0) {
                log.readText().trim()
            } else {
                process.destroyForcibly()
                null
            }
        } catch (_: java.io.IOException) {
            null
        }
}

/** Fails if a library that ends up in the bundle is not named in the notices file. */
abstract class VerifyThirdPartyNotices : DefaultTask() {
    @get:Input
    abstract val modules: ListProperty<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val notices: RegularFileProperty

    @TaskAction
    fun verify() {
        val text = notices.get().asFile.readText()
        check(modules.get().isNotEmpty()) { "no external modules resolved, the check would be empty" }
        val missing = modules.get().filterNot { "$it:" in text }
        check(missing.isEmpty()) { "${notices.get().asFile.name} does not name: $missing" }
    }
}

/** Copies the files of the bundle into another directory. Deletes nothing. */
abstract class CopyWebBundle : DefaultTask() {
    @get:Internal
    abstract val bundle: DirectoryProperty

    @get:Internal
    abstract val fileNames: ListProperty<String>

    @get:Internal
    abstract val targetPath: Property<String>

    @get:Internal
    abstract val baseDirectory: DirectoryProperty

    @TaskAction
    fun copy() {
        val path = targetPath.orNull
        if (path.isNullOrBlank()) {
            throw GradleException("copyWebBundle needs a target: -PktrizWebTargetDir=<directory>")
        }
        val target = baseDirectory.get().asFile.resolve(path)
        Files.createDirectories(target.toPath())
        fileNames.get().forEach { name ->
            Files.copy(
                bundle
                    .get()
                    .asFile
                    .resolve(name)
                    .toPath(),
                target.resolve(name).toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
        logger.lifecycle("Copied ${fileNames.get().size} files to $target")
    }
}

val libraryDirectory = layout.buildDirectory.dir("dist/js/productionLibrary")
val minifiedBundle = layout.buildDirectory.file("intermediates/web/ktriz-web.mjs")
val bundleDirectory = layout.buildDirectory.dir("web")
val mainCompilation = kotlin.js().compilations.getByName("main")

val minifyWebBundle =
    NodeJsExec.register(mainCompilation, "minifyWebBundle") {
        dependsOn("jsNodeProductionLibraryDistribution")
        inputFileProperty.set(rootProject.layout.buildDirectory.file("js/node_modules/terser/bin/terser"))
        val source = libraryDirectory.get().file("ktriz-web.mjs")
        inputs.file(source)
        inputs.property("terser", libs.versions.terser.get())
        outputs.file(minifiedBundle)
        args(
            source.asFile.absolutePath,
            "--module",
            "--compress",
            "--mangle",
            "--output",
            minifiedBundle.get().asFile.absolutePath,
        )
    }

val writeWebBundleInfo =
    tasks.register<WriteWebBundleInfo>("writeWebBundleInfo") {
        ktrizVersion.set(project.version.toString())
        repository.set(rootProject.layout.projectDirectory)
        output.set(layout.buildDirectory.file("intermediates/webInfo/ktriz-web.json"))
    }

val webBundle =
    tasks.register<Sync>("webBundle") {
        group = "build"
        description = "Assembles the JavaScript bundle for the web playground in build/web."
        dependsOn(minifyWebBundle, "jsNodeProductionLibraryDistribution")
        from(minifiedBundle)
        from(libraryDirectory) { include("ktriz-web.d.mts") }
        from(writeWebBundleInfo)
        from(rootProject.files("LICENSE", "NOTICE"))
        from("THIRD-PARTY-NOTICES.txt")
        into(bundleDirectory)
    }

val webBundleTest =
    NodeJsExec.register(mainCompilation, "webBundleTest") {
        group = "verification"
        description = "Loads the assembled bundle with Node.js and checks it."
        dependsOn(webBundle)
        inputFileProperty.set(layout.projectDirectory.file("src/bundleTest/bundle.test.mjs"))
        args(bundleDirectory.get().asFile.absolutePath)
    }

val verifyThirdPartyNotices =
    tasks.register<VerifyThirdPartyNotices>("verifyThirdPartyNotices") {
        group = "verification"
        description = "Checks that THIRD-PARTY-NOTICES.txt names every library in the bundle."
        notices.set(layout.projectDirectory.file("THIRD-PARTY-NOTICES.txt"))
        modules.set(
            configurations.named("jsRuntimeClasspath").flatMap { classpath ->
                classpath.incoming.artifacts.resolvedArtifacts.map { artifacts ->
                    artifacts
                        .mapNotNull { it.id.componentIdentifier as? ModuleComponentIdentifier }
                        .map { "${it.group}:${it.module}" }
                        .distinct()
                        .sorted()
                }
            },
        )
    }

tasks.register<CopyWebBundle>("copyWebBundle") {
    group = "distribution"
    description = "Copies the web bundle to -PktrizWebTargetDir=<directory>."
    dependsOn(webBundle)
    bundle.set(bundleDirectory)
    fileNames.set(
        listOf("ktriz-web.mjs", "ktriz-web.d.mts", "ktriz-web.json", "LICENSE", "NOTICE", "THIRD-PARTY-NOTICES.txt"),
    )
    targetPath.set(providers.gradleProperty("ktrizWebTargetDir"))
    baseDirectory.set(rootProject.layout.projectDirectory)
}

tasks.named("check") { dependsOn(webBundleTest, verifyThirdPartyNotices) }
