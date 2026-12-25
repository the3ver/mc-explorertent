#!/usr/bin/env bash
# Gibt den Changelog-Abschnitt einer Version ohne Ueberschrift aus (Release-Text fuer Modrinth und CurseForge).
# Aufruf: scripts/changelog-section.sh X.Y.Z [datei]   (Exit 1, wenn der Abschnitt fehlt oder leer ist)
set -euo pipefail
version=${1:?Aufruf: $0 X.Y.Z [datei]}
file=${2:-$(dirname "$0")/../CHANGELOG_EN.md}

section=$(awk -v head="## [$version]" 'index($0, head) == 1 { found = 1; next } /^## \[/ { found = 0 } found' "$file")
grep -q '[^[:space:]]' <<<"$section" || { echo "Kein Changelog-Abschnitt für $version in $file" >&2; exit 1; }
sed '/./,$!d' <<<"$section"
