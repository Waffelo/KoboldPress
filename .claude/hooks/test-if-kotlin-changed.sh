#!/usr/bin/env bash
# Stop hook: run unit tests only if Kotlin/Gradle sources changed.
# Exit 2 (stderr fed back to the model) when tests fail.
input=$(cat)
if printf '%s' "$input" | grep -Eq '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then
  exit 0
fi
cd "${CLAUDE_PROJECT_DIR:-.}" 2>/dev/null || exit 0
changed=$(git status --porcelain 2>/dev/null | grep -E '\.(kt|kts|toml)$' || true)
[ -z "$changed" ] && exit 0
[ -x ./gradlew ] || exit 0
out=$(JAVA_HOME=/opt/openjdk-bin-17 ./gradlew test -q 2>&1)
status=$?
if [ $status -ne 0 ]; then
  echo "./gradlew test failed. Fix the failures before finishing. Last output:" >&2
  printf '%s\n' "$out" | tail -n 40 >&2
  exit 2
fi
exit 0
