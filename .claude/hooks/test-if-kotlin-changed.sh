#!/usr/bin/env bash
# Stop hook: run unit tests only if Kotlin/Gradle sources changed.
# Exit 2 (stderr fed back to the model) when tests fail.
input=$(cat)
if command -v python3 >/dev/null 2>&1; then
  active=$(printf '%s' "$input" | python3 -I -c 'import sys,json
try: print("true" if json.load(sys.stdin).get("stop_hook_active") is True else "false")
except Exception: print("false")' 2>/dev/null)
  [ "$active" = "true" ] && exit 0
elif printf '%s' "$input" | grep -Eq '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then
  exit 0
fi
cd "${CLAUDE_PROJECT_DIR:-.}" 2>/dev/null || exit 0
changed=$(git status --porcelain --untracked-files=all 2>/dev/null | grep -E '\.(kt|kts|toml)$' || true)
[ -z "$changed" ] && exit 0
[ -x ./gradlew ] || exit 0
java_home="${KOBOLD_JAVA_HOME:-/opt/openjdk-bin-17}"
if [ ! -d "$java_home" ]; then
  echo "test hook: JDK not found at $java_home (set KOBOLD_JAVA_HOME); skipping tests." >&2
  exit 0
fi
out=$(JAVA_HOME="$java_home" ./gradlew test -q 2>&1)
status=$?
if [ $status -ne 0 ]; then
  echo "./gradlew test failed. Fix the failures before finishing. Last output:" >&2
  printf '%s\n' "$out" | tail -n 40 >&2
  exit 2
fi
exit 0
