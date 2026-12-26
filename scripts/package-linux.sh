#!/usr/bin/env bash
# Builds ktriz_X.Y.Z_<arch>.deb and ktriz-X.Y.Z-1.<arch>.rpm from a Linux runtime ZIP.
# Usage: scripts/package-linux.sh <ktriz-runtime-X.Y.Z-linux-{x86_64|aarch64}.zip> <outdir>
# Exit:  0 ok (prints both package paths), 1 archive or package violation, 2 usage or tool error.
# The archive is validated before anything is extracted, so the negative checks also run without
# the packaging tools. Nothing of the archive is executed.
set -euo pipefail
export LC_ALL=C
umask 022

usage_err() {
  echo "package-linux: $*" >&2
  exit 2
}
fail() {
  echo "package-linux: $*" >&2
  exit 1
}

TMP=

validate_input() {
  [ "$#" -eq 2 ] || usage_err "usage: package-linux.sh <ktriz-runtime-*-linux-*.zip> <outdir>"
  ZIP=$1
  OUT=$2
  [ -f "$ZIP" ] || usage_err "$ZIP is not a file"
  [ -d "$OUT" ] || usage_err "$OUT is not a directory"
  local re='^ktriz-runtime-((0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*))-linux-(x86_64|aarch64)\.zip$'
  [[ "${ZIP##*/}" =~ $re ]] || usage_err "not a Linux runtime ZIP name: ${ZIP##*/}"
  V=${BASH_REMATCH[1]}
  case ${BASH_REMATCH[5]} in
    x86_64)
      DEBARCH=amd64
      RPMARCH=x86_64
      EMACHINE=3e00
      ;;
    aarch64)
      DEBARCH=arm64
      RPMARCH=aarch64
      EMACHINE=b700
      ;;
  esac
  ROOT=ktriz-$V
  # A leading "-" must not be read as an option by unzip.
  case $ZIP in
    /*) ;;
    *) ZIP=./$ZIP ;;
  esac
}

validate_listing() {
  command -v unzip >/dev/null 2>&1 || usage_err "unzip not available"
  local list dupes long e rel
  list=$(unzip -Z1 "$ZIP") || fail "cannot read $ZIP"
  [ -n "$list" ] || fail "empty archive"
  if grep -q '[[:cntrl:]]' <<<"$list"; then fail "control characters in entry names"; fi
  dupes=$(sort <<<"$list" | uniq -d)
  [ -z "$dupes" ] || fail "duplicate entries: $dupes"
  long=$(unzip -Z "$ZIP") || fail "cannot read $ZIP"
  if grep -q '^l' <<<"$long"; then fail "symlink entries are not allowed"; fi

  local name='[A-Za-z0-9._+-]+'
  local files="^(bin/ktriz|bin/ktriz\\.bat|lib/$name\\.jar|LICENSE|NOTICE|THIRD-PARTY-NOTICES)\$"
  local trees="^(runtime|licenses)/($name/)*($name)?\$"
  local dirs='^(bin|lib)/$'
  while IFS= read -r e; do
    case $e in
      /* | *..* | *\\*) fail "unsafe entry name: $e" ;;
      */./* | */.) fail "unsafe entry name: $e" ;;
    esac
    case $e in
      "$ROOT"/*) ;;
      *) fail "entry outside $ROOT/: $e" ;;
    esac
    rel=${e#"$ROOT"/}
    [ -n "$rel" ] || continue
    if [[ "$rel" =~ $files ]] || [[ "$rel" =~ $trees ]] || [[ "$rel" =~ $dirs ]]; then continue; fi
    fail "unexpected entry: $e"
  done <<<"$list"

  local need
  for need in bin/ktriz "lib/ktriz-cli-$V.jar" runtime/bin/java runtime/lib/jspawnhelper runtime/release \
    runtime/legal/java.base/LICENSE LICENSE NOTICE THIRD-PARTY-NOTICES; do
    grep -qxF -- "$ROOT/$need" <<<"$list" || fail "missing $ROOT/$need"
  done
}

is_elf() {
  [ "$(od -An -tx1 -N4 "$1" | tr -d ' \n')" = 7f454c46 ]
}

stage_tree() {
  local t
  for t in dpkg-deb rpmbuild rpm objdump od unzip md5sum; do
    command -v "$t" >/dev/null 2>&1 || usage_err "$t not available"
  done
  TMP=$(mktemp -d /tmp/ktriz-pkg.XXXXXX)
  unzip -q "$ZIP" -d "$TMP/x" </dev/null || fail "cannot extract $ZIP"
  SRC=$TMP/x/$ROOT
  [ -z "$(find "$TMP/x" ! -type f ! -type d)" ] || fail "the archive contains special files or links"

  STAGE=$TMP/stage
  local lib=$STAGE/usr/lib/ktriz
  mkdir -p "$lib/bin" "$STAGE/usr/bin"
  cp "$SRC/bin/ktriz" "$lib/bin/ktriz"
  cp -R "$SRC/lib" "$SRC/runtime" "$lib/"
  if [ -d "$SRC/licenses" ]; then cp -R "$SRC/licenses" "$lib/"; fi
  cp "$SRC/LICENSE" "$SRC/NOTICE" "$SRC/THIRD-PARTY-NOTICES" "$lib/"

  find "$STAGE" -type d -exec chmod 0755 {} +
  find "$STAGE" -type f -exec chmod 0644 {} +
  chmod 0755 "$lib/bin/ktriz" "$lib"/runtime/bin/* "$lib/runtime/lib/jspawnhelper"
  if [ -f "$lib/runtime/lib/jexec" ]; then chmod 0755 "$lib/runtime/lib/jexec"; fi
  ln -s ../lib/ktriz/bin/ktriz "$STAGE/usr/bin/ktriz"
}

# Sets GLIBCMIN, the highest glibc symbol version any bundled ELF file needs.
elf_checks() {
  local java=$STAGE/usr/lib/ktriz/runtime/bin/java
  is_elf "$java" || fail "runtime/bin/java is not an ELF file"
  [ "$(od -An -tx1 -j18 -N2 "$java" | tr -d ' \n')" = "$EMACHINE" ] ||
    fail "runtime/bin/java is not built for $RPMARCH"

  local f syms
  : >"$TMP/glibc"
  while IFS= read -r f; do
    is_elf "$f" || continue
    syms=$(objdump -T "$f") || fail "objdump cannot read ${f#"$STAGE"/}"
    grep -oE 'GLIBC_[0-9]+(\.[0-9]+)+' <<<"$syms" >>"$TMP/glibc" || true
  done < <(find "$STAGE/usr/lib/ktriz" -type f)
  GLIBCMIN=$(sed 's/^GLIBC_//' "$TMP/glibc" | sort -u -V | tail -n 1)
  [[ "$GLIBCMIN" =~ ^[0-9]+(\.[0-9]+)+$ ]] || fail "cannot determine the required glibc version"
}

build_deb() {
  local root=$TMP/deb
  cp -a "$STAGE" "$root"
  local doc=$root/usr/share/doc/ktriz
  mkdir -p "$doc" "$root/DEBIAN"
  cat >"$doc/copyright" <<'COPY'
Format: https://www.debian.org/doc/packaging-manuals/copyright-format/1.0/
Upstream-Name: kTRIZ
Upstream-Contact: Irakli Betchvaia <irakli@betchvaia.de>
Source: https://github.com/ktriz-lang/kTRIZ
Comment: The third-party jars in /usr/lib/ktriz/lib are listed with their licences in
 /usr/lib/ktriz/THIRD-PARTY-NOTICES, the licence texts are in /usr/lib/ktriz/licenses/.
 The licence and notice texts of the Java runtime are in /usr/lib/ktriz/runtime/legal/.

Files: *
Copyright: 2026 Irakli Betchvaia
License: Apache-2.0

Files: usr/lib/ktriz/lib/*
Copyright: the respective authors, see /usr/lib/ktriz/THIRD-PARTY-NOTICES
License: Third-party

Files: usr/lib/ktriz/runtime/*
Copyright: Oracle and/or its affiliates and others, see /usr/lib/ktriz/runtime/legal/
License: GPL-2 with Classpath exception

License: Apache-2.0
 Licensed under the Apache License, Version 2.0. On Debian systems, the complete text of the
 Apache License version 2.0 can be found in /usr/share/common-licenses/Apache-2.0.

License: Third-party
 Apache-2.0, EPL-1.0, EPL-2.0 or MIT per jar, see /usr/lib/ktriz/THIRD-PARTY-NOTICES
 and /usr/lib/ktriz/licenses/. The kTRIZ jars are Apache-2.0.

License: GPL-2 with Classpath exception
 GNU General Public License, version 2, with the Classpath Exception. On Debian systems, the
 complete text of the GNU General Public License version 2 can be found in
 /usr/share/common-licenses/GPL-2. The exception is in /usr/lib/ktriz/runtime/legal/.
COPY
  chmod 0644 "$doc/copyright"

  local installed
  installed=$(cd "$root" && du -sk usr | cut -f1)
  cat >"$root/DEBIAN/control" <<CTL
Package: ktriz
Version: $V
Architecture: $DEBARCH
Maintainer: Irakli Betchvaia <irakli@betchvaia.de>
Installed-Size: $installed
Depends: libc6 (>= $GLIBCMIN)
Recommends: fontconfig, fonts-dejavu-core
Section: devel
Priority: optional
Homepage: https://ktriz.dev
Description: TRIZ as a type-safe Kotlin DSL, command line tool
 Runs *.ktriz.kts scripts, renders function and substance-field models and
 serves an MCP server.
 .
 The package contains its own Java runtime, so no JDK is needed. fontconfig
 and a font are only needed for rendering. There are no automatic updates.
CTL
  (cd "$root" && find usr -type f -print0 | sort -z | xargs -0 md5sum) >"$root/DEBIAN/md5sums"
  chmod 0755 "$root/DEBIAN"
  chmod 0644 "$root/DEBIAN/control" "$root/DEBIAN/md5sums"

  DEB=$TMP/ktriz_${V}_${DEBARCH}.deb
  # xz: older Debian releases cannot read zstd packages.
  dpkg-deb --root-owner-group -Zxz --build "$root" "$DEB" >/dev/null || usage_err "dpkg-deb failed"
}

build_rpm() {
  # rpm only generates Requires for executable files.
  find "$STAGE/usr/lib/ktriz/runtime" -type f -name '*.so' -exec chmod 0755 {} +

  # The bundled libraries are not provided (see below), so they must not be required either.
  local bundled
  bundled=$(find "$STAGE/usr/lib/ktriz" -type f -name '*.so' -exec basename {} .so \; |
    sort -u | sed 's/[+]/[+]/g' | paste -sd'|' -)
  [ -n "$bundled" ] || fail "no bundled shared libraries found"

  local spec=$TMP/ktriz.spec
  cat >"$spec" <<SPEC
%global debug_package %{nil}
%global _build_id_links none
%global __os_install_post %{nil}
%global __strip /bin/true
%global _binary_payload w6.xzdio
%global __provides_exclude_from ^/usr/lib/ktriz/.*\$
%global __requires_exclude ^(($bundled)[.]so|libX11[.]so[.]6|libXext[.]so[.]6|libXrender[.]so[.]1|libXtst[.]so[.]6|libXi[.]so[.]6|libasound[.]so[.]2)([(]|\$)

Name: ktriz
Version: $V
Release: 1
Summary: TRIZ as a type-safe Kotlin DSL, command line tool
License: Apache-2.0 AND GPL-2.0-only WITH Classpath-exception-2.0 AND EPL-1.0 AND EPL-2.0 AND MIT (see THIRD-PARTY-NOTICES)
URL: https://ktriz.dev
Recommends: fontconfig, dejavu-sans-fonts

%description
Runs *.ktriz.kts scripts, renders function and substance-field models and serves an MCP
server. The package contains its own Java runtime, so no JDK is needed. fontconfig and a
font are only needed for rendering. There are no automatic updates.

%install
cp -a $STAGE/. %{buildroot}/

%files
%defattr(-,root,root,-)
/usr/bin/ktriz
%dir /usr/lib/ktriz
/usr/lib/ktriz/bin
/usr/lib/ktriz/lib
/usr/lib/ktriz/runtime
%license /usr/lib/ktriz/LICENSE
%license /usr/lib/ktriz/NOTICE
%license /usr/lib/ktriz/THIRD-PARTY-NOTICES
SPEC
  if [ -d "$STAGE/usr/lib/ktriz/licenses" ]; then
    echo '%license /usr/lib/ktriz/licenses' >>"$spec"
  fi

  rpmbuild -bb --target "$RPMARCH" \
    --define "_topdir $TMP/rpm" --define "_rpmdir $TMP/rpm/RPMS" \
    "$spec" >"$TMP/rpmbuild.log" 2>&1 || {
    cat "$TMP/rpmbuild.log" >&2
    usage_err "rpmbuild failed"
  }
  RPM=$TMP/rpm/RPMS/$RPMARCH/ktriz-${V}-1.${RPMARCH}.rpm
  [ -f "$RPM" ] || fail "rpmbuild produced no ${RPM##*/}"
}

check_deb() {
  local contents bad script
  contents=$(dpkg-deb -c "$DEB") || fail "cannot read ${DEB##*/}"
  bad=$(awk '$2 != "root/root"' <<<"$contents")
  [ -z "$bad" ] || fail "deb entries not owned by root: $bad"
  dpkg-deb -e "$DEB" "$TMP/control" || fail "cannot read the control files of ${DEB##*/}"
  for script in preinst postinst prerm postrm config; do
    [ ! -e "$TMP/control/$script" ] || fail "deb has a maintainer script: $script"
  done
}

check_rpm() {
  local requires scripts files
  requires=$(rpm -qp --requires "$RPM") || fail "cannot read ${RPM##*/}"
  grep -q '^libc[.]so[.]6' <<<"$requires" || fail "rpm does not require libc.so.6: $requires"
  if grep -qE '^(libX|libasound|libjvm)' <<<"$requires"; then fail "rpm has unwanted requires: $requires"; fi
  scripts=$(rpm -qp --scripts "$RPM") || fail "cannot read ${RPM##*/}"
  [ -z "$scripts" ] || fail "rpm has scriptlets: $scripts"
  files=$(rpm -qpl "$RPM") || fail "cannot read ${RPM##*/}"
  if grep -qF .build-id <<<"$files"; then fail "rpm contains .build-id links"; fi
}

validate_input "$@"
validate_listing
trap '[ -z "$TMP" ] || rm -rf -- "$TMP"' EXIT
stage_tree
elf_checks
build_deb
check_deb
build_rpm
check_rpm
mv -f "$DEB" "$RPM" "$OUT/"
echo "$OUT/${DEB##*/}"
echo "$OUT/${RPM##*/}"
