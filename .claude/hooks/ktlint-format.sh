#!/usr/bin/env bash
# PostToolUse hook (Edit|Write): run `ktlint --format` on edited Kotlin files.
# Never fails the tool call; silent on success or when ktlint is missing.
input=$(cat)
if command -v jq >/dev/null 2>&1; then
  file=$(printf '%s' "$input" | jq -r '.tool_input.file_path // empty' 2>/dev/null)
else
  file=$(printf '%s' "$input" | python3 -c 'import sys,json
try: print(json.load(sys.stdin).get("tool_input",{}).get("file_path",""))
except Exception: pass' 2>/dev/null)
fi
case "$file" in
  *.kt|*.kts) ;;
  *) exit 0 ;;
esac
[ -f "$file" ] || exit 0
if command -v ktlint >/dev/null 2>&1; then
  KT=ktlint
elif [ -x "$HOME/.local/bin/ktlint" ]; then
  KT="$HOME/.local/bin/ktlint"
else
  exit 0
fi
"$KT" --format "$file" >/dev/null 2>&1 || true
exit 0
