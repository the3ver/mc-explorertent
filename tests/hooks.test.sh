#!/usr/bin/env bash
# Tests fuer die Claude-Hooks in .claude/settings.json (scripts/format-hook.sh, scripts/check.sh --hook).
# Vorlage: mc-3ver/tests/hooks.test.sh. Aufruf: bash tests/hooks.test.sh
set -uo pipefail
cd "$(dirname "$0")/.."
root=$PWD

fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1"; fails=$((fails + 1)); }

# Liegt in src/test, damit spotless sie erfasst; wird am Ende entfernt
probe=src/test/java/net/frank/HookProbe.java
tmp=$(mktemp -d)
# Die Stempel aus den Laeufen ohne Semgrep duerfen den naechsten echten Stop-Hook nicht ueberspringen lassen
trap 'rm -rf "$root/$probe" "$tmp" "$root"/.gradle/agent-check/{green,red}' EXIT
py=$(command -v python || command -v python3)
hook_json() { printf '{"session_id":"t","hook_event_name":"PostToolUse","tool_name":"Edit","tool_input":{"file_path":"%s"},"tool_response":{"filePath":"x.txt"}}' "$1"; }

# PATH-Kopie ohne die genannten Programme: betroffene Verzeichnisse durch Symlinks auf alles andere ersetzen
path_without() {
  local out='' dir shadow n=0 name hit
  while read -r dir; do
    hit=false
    for name in "$@"; do [ -e "$dir/$name" ] && hit=true; done
    if $hit; then
      n=$((n + 1))
      shadow="$tmp/path-$*-$n"
      mkdir -p "$shadow"
      find "$dir" -maxdepth 1 ! -type d -exec ln -sf -t "$shadow" {} +
      for name in "$@"; do rm -f "$shadow/$name"; done
      dir=$shadow
    fi
    out+="$dir:"
  done < <(tr ':' '\n' <<<"$PATH")
  printf '%s' "${out%:}"
}

# 1. Bearbeitete Java-Datei wird formatiert, auch aus anderem Arbeitsverzeichnis und nur mit python3 (Debian)
mkdir -p "$(dirname "$probe")"
printf 'package net.frank;\nclass HookProbe{int   x=1;}\n' >"$probe"
nopython=$(path_without python)
(cd / && hook_json "$root/$probe" | PATH="$nopython" bash "$root/scripts/format-hook.sh")
code=$?
if [ $code -eq 0 ] && grep -q '^    int x = 1;$' "$probe"; then pass "format-hook formatiert Java-Datei ohne python"; else
  fail "format-hook formatiert Java-Datei ohne python (exit $code)"; cat "$probe"; fi

# 2. Nicht formatierbare Java-Datei meldet Exit 2 an Claude
printf 'package net.frank;\nclass HookProbe{ int x = ; \n' >"$probe"
hook_json "$root/$probe" | bash scripts/format-hook.sh 2>/dev/null
code=$?
[ $code -eq 2 ] && pass "format-hook meldet Syntaxfehler mit Exit 2" || fail "format-hook meldet Syntaxfehler mit Exit 2 (exit $code)"
rm -f "$probe"

# 3. Andere Dateien und fehlende Dateien ignoriert der Hook
hook_json "$root/README.md" | bash scripts/format-hook.sh
[ $? -eq 0 ] && pass "format-hook ignoriert Nicht-Java-Dateien" || fail "format-hook ignoriert Nicht-Java-Dateien"
hook_json "$root/gibt/es/nicht.java" | bash scripts/format-hook.sh
[ $? -eq 0 ] && pass "format-hook ignoriert fehlende Dateien" || fail "format-hook ignoriert fehlende Dateien"

# 4. settings.json verdrahtet beide Hooks ueber $CLAUDE_PROJECT_DIR
settings=.claude/settings.json
grep -q '"command": "bash \\"\$CLAUDE_PROJECT_DIR/scripts/format-hook.sh\\""' "$settings" &&
  grep -q '"matcher": "Edit|Write|MultiEdit"' "$settings" &&
  pass "settings.json: PostToolUse -> format-hook.sh" || fail "settings.json: PostToolUse -> format-hook.sh"
grep -q '"command": "bash \\"\$CLAUDE_PROJECT_DIR/scripts/check.sh\\" --hook"' "$settings" &&
  pass "settings.json: Stop -> check.sh --hook" || fail "settings.json: Stop -> check.sh --hook"
grep -qx '@AGENTS.md' CLAUDE.md && pass "CLAUDE.md importiert AGENTS.md" || fail "CLAUDE.md importiert AGENTS.md"

# Windows (Git Bash) kennt oft nur python, Debian nur python3: Skripte rufen den Interpreter ueber $py auf
direct=$(grep -nE '(^|[^-[:alnum:]_/])python3? +-' scripts/*.sh tests/*.sh)
[ -z "$direct" ] && pass "Skripte und Tests rufen Python nur ueber \$py auf" ||
  { fail "Skripte und Tests rufen Python nur ueber \$py auf"; echo "$direct"; }

# 5. check.sh ohne uv: meldet, dass Semgrep uebersprungen wurde; der Stop-Hook per systemMessage (stdout = nur JSON)
nouv=$(path_without uv uvx)
out=$(PATH="$nouv" bash scripts/check.sh 2>&1)
code=$?
if [ $code -eq 0 ] && grep -q 'Semgrep lokal übersprungen' <<<"$out"; then pass "check.sh meldet fehlendes uv"; else
  fail "check.sh meldet fehlendes uv (exit $code)"; tail -5 <<<"$out"; fi
rm -f .gradle/agent-check/{green,red}
out=$(echo '{"stop_hook_active": false}' | PATH="$nouv" bash scripts/check.sh --hook 2>/dev/null)
code=$?
if [ $code -eq 0 ] && "$py" -c 'import json,sys; sys.exit("Semgrep" not in json.loads(sys.argv[1])["systemMessage"])' "$out" 2>/dev/null; then
  pass "check.sh --hook meldet fehlendes uv per systemMessage"
else
  fail "check.sh --hook meldet fehlendes uv per systemMessage (exit $code): $out"
fi

# 6. check.sh mit uv: startet Semgrep in der CI-Version, ein Fund macht den Lauf rot (uv als Attrappe, ohne Netz)
ci_version=$(sed -n 's/.*image: semgrep\/semgrep://p' .github/workflows/semgrep.yml)
mkdir -p "$tmp/fake"
printf '#!/bin/sh\necho "$@" >"%s"\necho "src/x.java:1:1:error: FUND"\nexit 1\n' "$tmp/uv-args" >"$tmp/fake/uv"
chmod +x "$tmp/fake/uv"
out=$(PATH="$tmp/fake:$nouv" bash scripts/check.sh 2>&1)
code=$?
if [ $code -eq 1 ] && grep -q 'FUND' <<<"$out" && grep -q "^tool run semgrep@$ci_version scan " "$tmp/uv-args"; then
  pass "check.sh startet Semgrep $ci_version und wird bei Funden rot"
else
  fail "check.sh startet Semgrep $ci_version und wird bei Funden rot (exit $code, args: $(cat "$tmp/uv-args" 2>/dev/null))"
fi

[ $fails -eq 0 ] && echo "ALLE HOOK-TESTS GRUEN" || echo "$fails Hook-Tests rot"
[ $fails -eq 0 ]
