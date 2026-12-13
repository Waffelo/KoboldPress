# Agent skills audit — KoboldPress

Scanned 2026-12-13 with **NVIDIA SkillSpector v2.13.9**, static analysis only (`--no-llm`).
Repos scanned: `obra/superpowers` @ 522986d · `chrisbanes/skills` @ 7136a74 · `android/skills` @ 3b5552a.
Score 0–100 (higher = riskier). I reviewed every HIGH finding by hand. The "Verdict" column is my reading of the finding, not the scanner's.

## Recommended set

### Workflow: orchestration, QA, cooperation (obra/superpowers)
| Skill | Score | Scanner | Verdict |
|---|---|---|---|
| writing-plans | 0 | SAFE | ✅ |
| test-driven-development | 0 | SAFE | ✅ |
| dispatching-parallel-agents | 0 | SAFE | ✅ |
| finishing-a-development-branch | 0 | SAFE | ✅ |
| receiving-code-review | 0 | SAFE | ✅ |
| requesting-code-review | 7 | SAFE | ✅ |
| verification-before-completion | 7 | SAFE | ✅ |
| using-git-worktrees | 11 | SAFE | ✅ |
| executing-plans | 17 | CAUTION | ✅ False positive: the flagged `git clean -fdx` text is a *warning not to run it* |
| subagent-driven-development | 49 | CAUTION | ✅ Same `git clean` warning + helper scripts the scanner couldn't fully parse. Checked by hand: local git/file operations only, no network |
| using-superpowers | 38 | CAUTION | ✅ False positive: it mentions `~/.codex/config.toml` as advice to the human |
| systematic-debugging | 77 | DO_NOT_INSTALL | ⚠️ False positive: a macOS keychain debugging example and doc phrases. No executable code. Fine to use |
| brainstorming | 52 | DO_NOT_INSTALL | ⚠️ Ships a local "visual brainstorming" web server (Node). It binds to 127.0.0.1 with a token and loads one logo image from primeradiant.com. Not malicious, but it runs code. Optional |
| writing-skills | 100 | DO_NOT_INSTALL | ⏭️ Not needed (it's for authoring skills). The findings are example attack text in its testing docs |

### Kotlin / Compose knowledge (chrisbanes/skills)
| Skill | Score | Scanner | Verdict |
|---|---|---|---|
| compose-component-design | 0 | SAFE | ✅ |
| compose-animations | 0 | SAFE | ✅ |
| compose-performance | 0 | SAFE | ✅ |
| compose-ui-testing-patterns | 0 | SAFE | ✅ |
| kotlin-concurrency-and-flow | 0 | SAFE | ✅ |
| kotlin-api-design | 0 | SAFE | ✅ |
| simplify-changes | 0 | SAFE | ✅ |
| compose-state-and-effects | 20 | SAFE | ✅ False positive ("reset state") |
| kotlin-control-flow | 21 | CAUTION | ✅ False positive ("do not decline" is about a Kotlin feature) |
| gradle-run | 37 | CAUTION | Optional. Python wrapper for Gradle that runs subprocesses (that's its job) |

Skip chrisbanes' `orchestrate`, `delegation`, `lead-task`, `to-plan` and `implement-with-subagents`. They're a second, competing workflow system. Use **one** workflow (superpowers), or the agent gets conflicting instructions.

### Android platform (android/skills, Google official)
| Skill | Score | Scanner | Verdict |
|---|---|---|---|
| edge-to-edge | 0 | SAFE | ✅ |
| jetpack-compose-performance | 0 | SAFE | ✅ |
| android-intent-security | 4 | SAFE | ✅ Relevant for the share-to-app intent |
| testing-setup | 8 | SAFE | ✅ |
| android-permissions-security | 14 | SAFE | ✅ Relevant for Bluetooth permissions |
| android-cli | 96 | DO_NOT_INSTALL | ⏭️ Tells the agent to `curl … | bash` an installer (from dl.google.com). Legitimate source, but skip it. Set up the SDK as in CLAUDE.md |

## Limits of this audit
- Static checks only. Run the LLM stage on your own machine, e.g. `SKILLSPECTOR_PROVIDER=claude_cli skillspector scan <dir>`.
- Valid only for the commits above. Rescan after updating, or pin to these commits.
