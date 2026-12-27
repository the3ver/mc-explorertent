#!/usr/bin/env bash
# Tests fuer scripts/bump-version.sh und scripts/changelog-section.sh, jeweils in einer Wegwerfkopie.
# Aufruf: bash tests/release.test.sh
set -uo pipefail
cd "$(dirname "$0")/.."
root=$PWD

fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1"; fails=$((fails + 1)); }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# Frische Kopie der Dateien, die die Skripte anfassen; README nennt wie nach Releases ohne --docs eine aeltere Version
copy() {
  rm -rf "$tmp/repo"
  mkdir -p "$tmp/repo"
  cp -r scripts gradle.properties cliff.toml README.md CHANGELOG.md CHANGELOG_EN.md "$tmp/repo/"
  sed -i 's/^version=.*/version=1.0.1/' "$tmp/repo/gradle.properties"
  sed -i -E 's/explorertent-[0-9]+\.[0-9]+\.[0-9]+\.jar/explorertent-1.0.0.jar/g' "$tmp/repo/README.md"
  git -C "$tmp/repo" init -q
}
# Ohne uv: git-cliff ist nur Beiwerk und soll hier nichts herunterladen
bump() { (cd "$tmp/repo" && PATH=/usr/bin:/bin bash scripts/bump-version.sh "$@" >"$tmp/out" 2>&1); }

copy
bump 1.0.2 --docs
code=$?
if [ $code -eq 0 ] && grep -q 'explorertent-1\.0\.2\.jar' "$tmp/repo/README.md" &&
  ! grep -q 'explorertent-1\.0\.0\.jar' "$tmp/repo/README.md"; then
  pass "bump-version --docs zieht eine veraltete README-Version nach"
else
  fail "bump-version --docs zieht eine veraltete README-Version nach (exit $code)"
  grep -n 'explorertent-.*jar' "$tmp/repo/README.md"
fi

copy
sed -i -E 's/explorertent-1\.0\.0\.jar/explorertent-<version>.jar/g' "$tmp/repo/README.md"
bump 1.0.2 --docs
code=$?
[ $code -eq 1 ] && pass "bump-version --docs bricht ab, wenn die README keine Jar-Version nennt" ||
  fail "bump-version --docs bricht ab, wenn die README keine Jar-Version nennt (exit $code)"

# Version schon in einem frueheren PR gesetzt: beim Release fehlt nur noch die README
copy
cp "$tmp/repo/gradle.properties" "$tmp/props"
cat "$tmp/repo/CHANGELOG.md" "$tmp/repo/CHANGELOG_EN.md" >"$tmp/logs"
bump 1.0.1 --docs
code=$?
if [ $code -eq 0 ] && grep -q 'explorertent-1\.0\.1\.jar' "$tmp/repo/README.md" &&
  ! grep -q 'explorertent-1\.0\.0\.jar' "$tmp/repo/README.md" &&
  cmp -s "$tmp/props" "$tmp/repo/gradle.properties" &&
  cat "$tmp/repo/CHANGELOG.md" "$tmp/repo/CHANGELOG_EN.md" | cmp -s "$tmp/logs" - &&
  ! grep -q 'Alte Version' "$tmp/out"; then
  pass "bump-version --docs zieht bei schon gesetzter Version nur die README nach"
else
  fail "bump-version --docs zieht bei schon gesetzter Version nur die README nach (exit $code)"
  cat "$tmp/out"
fi

copy
bump 1.0.1
code=$?
[ $code -eq 1 ] && pass "bump-version ohne --docs bricht bei gleicher Version ab" ||
  fail "bump-version ohne --docs bricht bei gleicher Version ab (exit $code)"

printf '# Changelog\n\n## [1.0.2] - 2026-01-02\n\n- neu\n\n## [1.0.1] - 2026-01-01\n\n## [1.0.0] - 2025-12-31\n\n- alt\n' >"$tmp/log.md"
section() { bash "$root/scripts/changelog-section.sh" "$1" "$tmp/log.md" 2>/dev/null; }

out=$(section 1.0.2)
code=$?
if [ $code -eq 0 ] && grep -qx -- '- neu' <<<"$out" && ! grep -q -e alt -e '^## ' <<<"$out"; then
  pass "changelog-section liefert nur den Abschnitt der Version"
else
  fail "changelog-section liefert nur den Abschnitt der Version (exit $code)"
fi
section 9.9.9 >/dev/null
[ $? -eq 1 ] && pass "changelog-section bricht bei fehlendem Abschnitt ab" || fail "changelog-section bricht bei fehlendem Abschnitt ab"
section 1.0.1 >/dev/null
[ $? -eq 1 ] && pass "changelog-section bricht bei leerem Abschnitt ab" || fail "changelog-section bricht bei leerem Abschnitt ab"

[ $fails -eq 0 ] && echo "ALLE RELEASE-TESTS GRUEN" || echo "$fails Release-Tests rot"
[ $fails -eq 0 ]
