#!/usr/bin/env bash
# Smoke test of a runtime ZIP: unpacks it into a path with spaces and runs the launcher without
# any Java from the environment. Usage: scripts/smoke-runtime-zip.sh <ktriz-runtime-*.zip>
set -euo pipefail

if [ $# -ne 1 ] || [ ! -f "$1" ]; then
  echo "usage: $0 <ktriz-runtime-*.zip>" >&2
  exit 2
fi
zip=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
repo=$(cd "$(dirname "$0")/.." && pwd)

windows=false
case $(uname -s) in
  MINGW* | MSYS* | CYGWIN*) windows=true ;;
esac

work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

fail() {
  echo "smoke test failed: $*" >&2
  exit 1
}

mkdir "$work/dir with space" "$work/trap"
# git-bash on Windows runners has no unzip; the tar.exe of Windows reads ZIP files.
if $windows; then
  /c/Windows/System32/tar.exe -xf "$(cygpath -w "$zip")" -C "$(cygpath -w "$work/dir with space")"
else
  unzip -q "$zip" -d "$work/dir with space"
fi
home=$(echo "$work/dir with space"/ktriz-*)
[ -d "$home" ] || fail "expected exactly one ktriz-* directory in the ZIP"
version=${home##*/ktriz-}

unset JAVA_HOME JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS KTRIZ_OPTS CLASSPATH
# A `java` that must never be used: runners may have one in /usr/bin.
printf '#!/bin/sh\necho "the PATH java was used" >&2\nexit 97\n' >"$work/trap/java"
printf '@echo the PATH java was used 1>&2\r\n@exit /b 97\r\n' >"$work/trap/java.cmd"
chmod +x "$work/trap/java"
PATH="$work/trap:/usr/bin:/bin"
if $windows; then PATH="$PATH:/c/Windows/System32"; fi
export PATH

# Runs the launcher of the platform. Arguments are relative names without spaces, so that cmd
# sees exactly one pair of quotes (the one around the batch file).
k() {
  if $windows; then
    cmd //c "$(cygpath -w "$home/bin/ktriz.bat")" "$@"
  else
    "$home/bin/ktriz" "$@"
  fi
}

cd "$work"

expect_version() {
  local actual
  actual=$("$@" | tr -d '\r')
  [ "$actual" = "ktriz $version" ] || fail "expected 'ktriz $version', got '$actual' from: $*"
}

# The release workflow sets the vendor: only that JDK may be shipped.
if [ -n "${KTRIZ_EXPECT_VENDOR:-}" ]; then
  # jlink writes no vendor into runtime/release; the notices name the vendor of the linking JDK.
  grep -qF "from the JDK of $KTRIZ_EXPECT_VENDOR," "$home/THIRD-PARTY-NOTICES" || fail "bundled runtime is not from $KTRIZ_EXPECT_VENDOR"
fi

echo "== version and help"
expect_version k --version
k help >help.txt
grep -q 'Usage:' help.txt || fail "help prints no usage"
JAVA_HOME=/nonexistent expect_version k --version
# The shell launcher also has to work under git-bash.
if $windows; then expect_version "$home/bin/ktriz" --version; fi

echo "== bundled runtime"
printf 'println(System.getProperty("java.home"))\n' >probe.ktriz.kts
k run probe.ktriz.kts >probe.txt
grep -q 'dir with space.*runtime' probe.txt || fail "scripts do not run on the bundled runtime: $(cat probe.txt)"

echo "== run and check"
printf 'contradiction(improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT, worsening = EngineeringParameter.STRENGTH)\n' >contradiction.ktriz.kts
k run contradiction.ktriz.kts >contradiction.txt
grep -q '#28' contradiction.txt || fail "contradiction result lacks #28"
k check contradiction.ktriz.kts >check.txt || fail "check failed"

echo "== render"
printf '%s\n' '{"format":"ktriz-model","version":1,"kind":"function_model","components":["Engine","Coolant"],"edges":[{"from":"Coolant","to":"Engine","quality":"USEFUL","verb":"cools"}]}' >m.json
k render m.json >render.svg
[ "$(head -c 5 render.svg)" = '<?xml' ] || fail "render produced no XML document"
cp "$repo/ktriz-tests/src/test/resources/su-field-svg.ktriz.kts" su-field.ktriz.kts
k run su-field.ktriz.kts >su-field.txt
grep -q '<svg' su-field.txt || fail "script rendering produced no SVG"

if ! $windows; then
  echo "== symlinks"
  mkdir "link dir"
  ln -s "$home/bin/ktriz" "link dir/absolute"
  ln -s "../dir with space/ktriz-$version/bin/ktriz" "link dir/relative"
  ln -s relative "link dir/chain"
  expect_version "$work/link dir/absolute" --version
  expect_version "$work/link dir/chain" --version
fi

echo "== MCP server"
: >mcp.out
# stdin stays open until the answer of the tool call is there (at most 90 s). The writer only
# reads mcp.out while the server writes it.
# shellcheck disable=SC2094
{
  printf '%s\n' \
    '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"smoke","version":"1"}}}' \
    '{"jsonrpc":"2.0","method":"notifications/initialized"}' \
    '{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"check_script","arguments":{"source":"val x = 1"}}}'
  i=0
  while [ "$i" -lt 90 ] && ! grep -q '"id":2' mcp.out; do
    sleep 1
    i=$((i + 1))
  done
} | k mcp >mcp.out 2>mcp.err || fail "MCP server exited with an error: $(cat mcp.err)"
grep -qF "\"version\":\"$version\"" <<<"$(grep '"serverInfo"' mcp.out || true)" || fail "no serverInfo with version $version: $(cat mcp.out)"
grep -q '"valid":true' <<<"$(grep '"id":2' mcp.out || true)" || fail "check_script did not report a valid script: $(cat mcp.out)"

echo "== licences"
[ -s "$home/runtime/legal/java.base/LICENSE" ] || fail "runtime/legal/java.base/LICENSE is missing"
grep -q 'runtime/legal' "$home/THIRD-PARTY-NOTICES" || fail "notices do not mention runtime/legal"

echo "smoke test passed: ${zip##*/}"
