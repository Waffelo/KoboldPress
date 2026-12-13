# Skills setup (CLAUDE.md §C1, done once)

All skills below were scanned with NVIDIA SkillSpector v2.13.9 (static checks) at the pinned commits, and every high-severity finding was reviewed by hand. Details: `docs/skills-audit.md`. **Use these exact commits.** If you update a skill, rescan it first: `skillspector scan <skill-dir> --no-llm`.

**1. Workflow skills — obra/superpowers** (planning, subagents, TDD, code review, verification). Ask me to run this in Claude Code, since it's a slash command:

```
/plugin install superpowers@claude-plugins-official
```

Use these superpowers skills: `writing-plans`, `executing-plans`, `subagent-driven-development`, `dispatching-parallel-agents`, `test-driven-development`, `systematic-debugging`, `verification-before-completion`, `requesting-code-review`, `receiving-code-review`, `using-git-worktrees`, `finishing-a-development-branch`. Don't use `brainstorming` (the spec is already decided) or `writing-skills`.

**2. Kotlin / Compose knowledge — chrisbanes/skills @ `7136a74`**
**3. Android platform — android/skills @ `3b5552a`** (Google official)

Install both into the project's `.claude/skills/`:

```bash
tmp=$(mktemp -d)
git clone https://github.com/chrisbanes/skills.git "$tmp/cb" && git -C "$tmp/cb" checkout 7136a74
git clone https://github.com/android/skills.git "$tmp/an" && git -C "$tmp/an" checkout 3b5552a
mkdir -p .claude/skills
for s in compose-component-design compose-animations compose-performance compose-ui-testing-patterns \
         compose-state-and-effects kotlin-concurrency-and-flow kotlin-api-design kotlin-control-flow simplify-changes; do
  cp -r "$tmp/cb/skills/$s" .claude/skills/
done
for s in system/edge-to-edge jetpack-compose/jetpack-compose-performance testing/testing-setup \
         security/android-intent-security security/android-permissions-security; do
  cp -r "$tmp/an/$s" .claude/skills/
done
rm -rf "$tmp"
```

**Do not install:** chrisbanes' `orchestrate`, `delegation`, `lead-task`, `to-plan`, `implement-with-subagents` (a second workflow system that conflicts with superpowers); android's `android-cli` (pipes an installer to bash); anything not listed here.
