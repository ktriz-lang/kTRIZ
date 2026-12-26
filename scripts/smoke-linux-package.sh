#!/usr/bin/env bash
# Smoke test of the INSTALLED .deb or .rpm. Needs only coreutils and grep, so that it also runs in
# a minimal container. Usage: scripts/smoke-linux-package.sh <version>
set -euo pipefail

if [ $# -ne 1 ] || ! [[ "$1" =~ ^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]; then
  echo "usage: $0 <version X.Y.Z>" >&2
  exit 2
fi
version=$1

fail() {
  echo "package smoke test failed: $*" >&2
  exit 1
}

unset JAVA_HOME JAVA_TOOL_OPTIONS JDK_JAVA_OPTIONS _JAVA_OPTIONS KTRIZ_OPTS CLASSPATH
# Where /usr/sbin is a link to /usr/bin it would otherwise win the lookup.
export PATH=/usr/bin:/bin

work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"

echo "== installation"
[ "$(command -v ktriz)" = /usr/bin/ktriz ] || fail "ktriz is not /usr/bin/ktriz"
actual=$(ktriz --version)
[ "$actual" = "ktriz $version" ] || fail "expected 'ktriz $version', got '$actual'"
for path in /usr/bin/ktriz /usr/lib/ktriz /usr/lib/ktriz/runtime/bin/java; do
  owner=$(stat -c %U:%G "$path")
  [ "$owner" = root:root ] || fail "$path is owned by $owner"
done
for file in LICENSE NOTICE THIRD-PARTY-NOTICES runtime/legal/java.base/LICENSE; do
  [ -s "/usr/lib/ktriz/$file" ] || fail "/usr/lib/ktriz/$file is missing"
done
[ -d /usr/lib/ktriz/licenses ] || fail "/usr/lib/ktriz/licenses is missing"

echo "== run"
printf 'contradiction(improving = EngineeringParameter.WEIGHT_OF_MOVING_OBJECT, worsening = EngineeringParameter.STRENGTH)\n' >contradiction.ktriz.kts
ktriz run contradiction.ktriz.kts >contradiction.txt
grep -q '#28' contradiction.txt || fail "contradiction result lacks #28"

echo "== render"
printf '%s\n' '{"format":"ktriz-model","version":1,"kind":"function_model","components":["Engine","Coolant"],"edges":[{"from":"Coolant","to":"Engine","quality":"USEFUL","verb":"cools"}]}' >m.json
ktriz render m.json >render.svg
[ "$(head -c 5 render.svg)" = '<?xml' ] || fail "render produced no XML document"

echo "== MCP server"
: >mcp.out
# stdin stays open until the answer of the tool call is there (at most 90 s). check_script starts
# a child process, which needs runtime/lib/jspawnhelper.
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
} | ktriz mcp >mcp.out 2>mcp.err || fail "MCP server exited with an error: $(cat mcp.err)"
grep -q '"valid":true' <<<"$(grep '"id":2' mcp.out || true)" || fail "check_script did not report a valid script: $(cat mcp.out)"

echo "package smoke test passed: ktriz $version"
