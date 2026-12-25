plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktlint)
}

// JDK 21, not 25: kTRIZ is distributed to end users as a CLI (see CLAUDE.md, "JDK-Versions-Policy").
kotlin {
    jvmToolchain(21)
}

dependencies {
    // `api`: the model types and JsonObject appear in this module's public signatures. No
    // serialization compiler plugin -- the format is read and written by hand, to keep the import strict.
    api(project(":ktriz-core"))
    api(libs.kotlinx.serialization.json)
}
