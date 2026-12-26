#!/usr/bin/env bash
# Verifies the Maven Central publication setup without credentials: publishes to a throwaway
# local Maven repository, checks the POMs and artifacts, and builds tiny consumer projects against
# the published artifacts only (this is what catches `implementation` vs `api` scope mistakes):
# Gradle on the JVM, a Maven-like view (POMs only) and Kotlin/JS on Node.
set -euo pipefail
cd "$(dirname "$0")/.."

REPO="$(mktemp -d)"
CONSUMER="$(mktemp -d)"
MAVEN_CONSUMER="$(mktemp -d)"
JS_CONSUMER="$(mktemp -d)"
trap 'rm -rf "$REPO" "$CONSUMER" "$MAVEN_CONSUMER" "$JS_CONSUMER"' EXIT
VERSION="$(./gradlew -q properties --no-configuration-cache | sed -n 's/^version: //p' | head -1)"

./gradlew clean publishToMavenLocal --no-configuration-cache -Dmaven.repo.local="$REPO" -q

# ktriz-core and ktriz-json are multiplatform: a root publication plus one per target.
for m in ktriz-core ktriz-core-jvm ktriz-core-js ktriz-json ktriz-json-jvm ktriz-json-js \
  ktriz-render-kuml ktriz-script ktriz-mcp; do
  pom="$REPO/dev/ktriz/$m/$VERSION/$m-$VERSION.pom"
  [ -f "$pom" ] || { echo "missing POM: $pom"; exit 1; }
done

# The bundled texts and the licence files must be inside the platform artifacts.
core_jar="$REPO/dev/ktriz/ktriz-core-jvm/$VERSION/ktriz-core-jvm-$VERSION.jar"
core_klib="$REPO/dev/ktriz/ktriz-core-js/$VERSION/ktriz-core-js-$VERSION.klib"
json_klib="$REPO/dev/ktriz/ktriz-json-js/$VERSION/ktriz-json-js-$VERSION.klib"
python3 - "$core_jar" "$core_klib" "$json_klib" <<'P'
import sys, zipfile
jar, *klibs = sys.argv[1:]
names = set(zipfile.ZipFile(jar).namelist())
wanted = ["dev/ktriz/core/" + n for n in (
    "contradiction-matrix-1971.csv", "inventive-principles-de.txt", "inventive-principles-en.txt")]
missing = [n for n in wanted + ["META-INF/LICENSE", "META-INF/NOTICE"] if n not in names]
if missing:
    sys.exit("%s lacks %s" % (jar, missing))
for klib in klibs:
    files = {n.rsplit("/", 1)[-1] for n in zipfile.ZipFile(klib).namelist()}
    missing = [n for n in ("LICENSE", "NOTICE") if n not in files]
    if missing:
        sys.exit("%s lacks %s" % (klib, missing))
P

mcp_pom="$REPO/dev/ktriz/ktriz-mcp/$VERSION/ktriz-mcp-$VERSION.pom"
if grep -q "slf4j-simple" "$mcp_pom"; then
  echo "ktriz-mcp POM must not carry a SLF4J backend"; exit 1
fi
# api dependencies must be compile scope in the POM.
python3 - "$mcp_pom" <<'P'
import sys, re
x = open(sys.argv[1]).read()
for art in ("ktriz-core-jvm", "ktriz-script", "kotlin-sdk-server-jvm", "kotlinx-serialization-json-jvm"):
    m = re.search(r"<artifactId>%s</artifactId>.*?<scope>(\w+)</scope>" % re.escape(art), x, re.S)
    if not m or m.group(1) != "compile":
        sys.exit("ktriz-mcp POM: %s is not compile scope (%s)" % (art, m and m.group(1)))
P
# A root POM has no JAR: every JVM POM has to name the -jvm artifacts.
for m in ktriz-mcp ktriz-script ktriz-render-kuml ktriz-json-jvm; do
  if grep -Eq "<artifactId>ktriz-(core|json)</artifactId>" "$REPO/dev/ktriz/$m/$VERSION/$m-$VERSION.pom"; then
    echo "$m POM names a multiplatform root artifact instead of its -jvm variant"; exit 1
  fi
done

cat > "$CONSUMER/settings.gradle.kts" <<S
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement {
    repositories { maven(url = uri("$REPO")); mavenCentral() }
}
rootProject.name = "consumer"
S
KOTLIN_VERSION="$(sed -n 's/^kotlin *= *"\(.*\)"/\1/p' gradle/libs.versions.toml | head -1)"
cat > "$CONSUMER/build.gradle.kts" <<B
plugins { kotlin("jvm") version "$KOTLIN_VERSION" }
kotlin { jvmToolchain(21) }
dependencies {
    implementation("dev.ktriz:ktriz-mcp:$VERSION")
    implementation("dev.ktriz:ktriz-script:$VERSION")
    implementation("dev.ktriz:ktriz-core:$VERSION")
    implementation("dev.ktriz:ktriz-json:$VERSION")
}
B
mkdir -p "$CONSUMER/src/main/kotlin"
cat > "$CONSUMER/src/main/kotlin/Consumer.kt" <<'K'
import dev.ktriz.core.ContradictionMatrix
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.mcp.buildServer
import io.modelcontextprotocol.kotlin.sdk.server.Server

fun main() {
    val server: Server = buildServer()
    println(server)
    println(ContradictionMatrix.populatedCellCount)
    println(KtrizModelJson.FORMAT)
}
K
cp gradlew "$CONSUMER/"; cp -r gradle "$CONSUMER/"
(cd "$CONSUMER" && ./gradlew compileKotlin --no-daemon -q)

# What a Maven user sees: the POMs without Gradle module metadata, hence the -jvm coordinates.
cat > "$MAVEN_CONSUMER/settings.gradle.kts" <<S
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement {
    repositories {
        maven(url = uri("$REPO")) {
            metadataSources { mavenPom(); artifact(); ignoreGradleMetadataRedirection() }
        }
        mavenCentral()
    }
}
rootProject.name = "maven-consumer"
S
cat > "$MAVEN_CONSUMER/build.gradle.kts" <<B
plugins { kotlin("jvm") version "$KOTLIN_VERSION" }
kotlin { jvmToolchain(21) }
dependencies {
    implementation("dev.ktriz:ktriz-core-jvm:$VERSION")
    implementation("dev.ktriz:ktriz-json-jvm:$VERSION")
    implementation("dev.ktriz:ktriz-mcp:$VERSION")
}
B
mkdir -p "$MAVEN_CONSUMER/src/main/kotlin"
cp "$CONSUMER/src/main/kotlin/Consumer.kt" "$MAVEN_CONSUMER/src/main/kotlin/"
cp gradlew "$MAVEN_CONSUMER/"; cp -r gradle "$MAVEN_CONSUMER/"
(cd "$MAVEN_CONSUMER" && ./gradlew compileKotlin --no-daemon -q)

# Kotlin/JS on Node. The repositories are declared in the project: the Kotlin plugin adds its Node
# download repository there, which would hide repositories declared in the settings.
cat > "$JS_CONSUMER/settings.gradle.kts" <<S
pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
rootProject.name = "js-consumer"
S
cat > "$JS_CONSUMER/build.gradle.kts" <<B
plugins { kotlin("multiplatform") version "$KOTLIN_VERSION" }
repositories { maven(url = uri("$REPO")); mavenCentral() }
kotlin {
    js {
        nodejs()
        binaries.executable()
    }
    sourceSets {
        jsMain.dependencies {
            implementation("dev.ktriz:ktriz-core:$VERSION")
            implementation("dev.ktriz:ktriz-json:$VERSION")
        }
    }
}
B
mkdir -p "$JS_CONSUMER/src/jsMain/kotlin"
cat > "$JS_CONSUMER/src/jsMain/kotlin/Consumer.kt" <<'K'
import dev.ktriz.core.EngineeringParameter
import dev.ktriz.core.InventivePrinciple
import dev.ktriz.core.TextLanguage
import dev.ktriz.core.contradiction
import dev.ktriz.core.resolve
import dev.ktriz.core.text
import dev.ktriz.json.KtrizModelJson
import dev.ktriz.json.ModelDocument

fun main() {
    val problem =
        contradiction(
            improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT,
            worsening = EngineeringParameter.STRENGTH,
        )
    println("cell=" + problem.resolve().joinToString(" ") { it.id.toString() })
    println("text=" + InventivePrinciple.SEGMENTATION.text(TextLanguage.DE).summary)
    println("json=" + KtrizModelJson.encode(ModelDocument.OfContradiction(problem)))
}
K
cp gradlew "$JS_CONSUMER/"; cp -r gradle "$JS_CONSUMER/"
js_output="$(cd "$JS_CONSUMER" && ./gradlew jsNodeProductionRun --no-daemon -q)"
for expected in \
  "cell=28 27 18 40" \
  "text=Das Objekt in unabhängige Teile gliedern, die sich einzeln handhaben lassen." \
  'json={"format":"ktriz-model","version":1,"kind":"contradiction","improving":"WEIGHT_OF_MOVING_OBJECT","worsening":"STRENGTH"}'; do
  grep -qxF -- "$expected" <<<"$js_output" || { echo "Kotlin/JS consumer: missing output '$expected'"; echo "$js_output"; exit 1; }
done
echo "Publication verification OK"
