#!/usr/bin/env bash
# Setzt die Mod-Version. Einzige Quelle ist gradle.properties; fabric.mod.json liest sie beim Build.
# Aufruf: scripts/bump-version.sh <neue-version> [--docs]
#   --docs setzt jede Jar-Version in README.md auf die neue (erst beim Release), auch eine aeltere als die bisherige.
#   Ist die Version schon gesetzt, zieht --docs nur die README nach.
# Die CHANGELOG-Eintraege schreibt weiterhin ein Mensch oder Agent; das Skript legt die Ueberschriften an und zeigt einen git-cliff-Entwurf.
set -euo pipefail
cd "$(dirname "$0")/.."

new=${1:-}
[[ $new =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo "Aufruf: $0 X.Y.Z [--docs]" >&2; exit 1; }
old=$(sed -n 's/^version=//p' gradle.properties)
docs=false
[ "${2:-}" = "--docs" ] && docs=true
if [ "$old" = "$new" ] && ! $docs; then
  echo "Version ist bereits $new" >&2
  exit 1
fi

if [ "$old" != "$new" ]; then
  sed -i "s/^version=.*/version=$new/" gradle.properties

  today=$(date +%F)
  for log in CHANGELOG.md CHANGELOG_EN.md; do
    grep -q "^## \[$new\]" "$log" && continue
    # Neue Ueberschrift vor den ersten Versionseintrag setzen
    sed -i "0,/^## \[/s//## [$new] - $today\n\n## [/" "$log"
  done
fi

if $docs; then
  jar_re='explorertent-[0-9]+\.[0-9]+\.[0-9]+\.jar'
  sed -i -E "s/$jar_re/explorertent-$new.jar/g" README.md
  if [ "$(grep -oE "$jar_re" README.md | sort -u)" != "explorertent-$new.jar" ]; then
    echo "README.md nennt nach --docs nicht explorertent-$new.jar" >&2
    exit 1
  fi
fi

if [ "$old" = "$new" ]; then
  echo "README.md nennt explorertent-$new.jar, Version war schon gesetzt"
  exit 0
fi

echo "Version $old -> $new"
if command -v uv >/dev/null; then
  echo
  echo "Rohentwurf aus den Commits seit v$old (cliff.toml), als Vorlage für die Changelog-Texte:"
  uv tool run git-cliff --unreleased 2>/dev/null || echo "git-cliff nicht verfügbar"
fi
rest=$(git grep -nF "$old" -- . ':!CHANGELOG*.md' ':!settings.gradle' || true)
[ -z "$rest" ] || { echo "Alte Version steht noch in:"; echo "$rest"; }
