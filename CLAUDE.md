# CLAUDE.md — KoboldPress

This file holds the working rules: **Part A** is how to work, **Part B** points to the full specification in `docs/spec.md` (the source of truth for features, architecture and milestones), and **Part C** is the agent skills and workflow setup. Section references like "§6" point to `docs/spec.md`.

**Start here:** read this file, then `handoff.md` if it exists, and the parts of `docs/spec.md` you need. Work milestone by milestone and **stop at the end of each milestone** so I can test on my phone before you continue.

---

# Part A — Working rules

## A1. Environment
- Host: Linux (Gentoo or Artix), **no Android Studio**. Use command-line tools only.
- If the SDK is missing, set it up yourself:
  - a JDK 17 or 21 (check `java -version` first)
  - Android command-line tools in `~/Android/Sdk/cmdline-tools/latest/` (download the "command line tools only" zip from developer.android.com)
  - `sdkmanager "platform-tools" "platforms;android-<latest>" "build-tools;<latest>"`, then accept the licenses
  - `export ANDROID_HOME=~/Android/Sdk`, add `platform-tools` to PATH, and write `local.properties` with `sdk.dir`
  - **Ask before running anything with sudo.**
- Test device: Pixel 7a, GrapheneOS, Android 17, connected with **wireless debugging** (`adb pair` / `adb connect`). No Google Play Services on the device.
- Printer emulator for testing without paper: m4mmon/canon_zoemini2 (see §4). It runs on the Linux PC.

## A2. Commands
- Build: `./gradlew assembleDebug`
- Install and run: `./gradlew installDebug && adb shell am start -n net.waffelo.koboldpress/.MainActivity`
- Unit tests: `./gradlew test` (the `protocol` and `document` modules must always stay green)
- Lint: `./gradlew lint`
- Logs: `adb logcat --pid=$(adb shell pidof net.waffelo.koboldpress)`

- One module's tests: `./gradlew :protocol:test --tests "net.waffelo.koboldpress.protocol.SomeTest"`.
- Run `lint` and `ktlintCheck` as separate Gradle calls; together they can race.
- `-PfastDebug` makes the debug build non-debuggable, for real image-processing speed on the phone (a debuggable app is ~40x slower per pixel). Image code must avoid per-pixel method calls.

## A2b. Architecture (big picture)
- Module graph: `protocol` and `document` (pure Kotlin, no deps) ← `render` (`api`s `document`; fonts, raster) ; `bluetooth` → `protocol` ; `app` → all four.
- `protocol`: Zoemini 2 framing and `PrinterClient` over a `PrinterTransport` interface. `bluetooth` provides the real transport (`RfcommTransport`), pairing (`PrinterAssociation`, companion device) and `SavedPrinterStore`.
- `app/printer/PrinterRepository` is the seam the UI uses; `BluetoothPrinterRepository` is real, `FakePrinterTransport` (in `app/src/debug`) replaces the transport in debug builds. DI is manual: `di/AppContainer`.
- `document` holds the editor model (commands, undo/redo), label sheets and the raster type; screens in `app/ui/*` each have a ViewModel (`EditorViewModel`, `CollageViewModel`, `PrinterViewModel`).
- Everything is drawn at 1280×1920 square pixels and converted to the printer raster only at the end (§6).
- Milestone work lives in git worktrees under `.worktrees/<branch>`; plans in `docs/plans/M<n>.md`, QA reports in `docs/qa/`, session state in `handoff.md`.

## A3. Hard rules
- **Never send a print job to the real printer without asking me first.** Each print uses a paid ZINK sheet. Connecting, status queries, the fake transport and the Linux emulator are fine any time.
- Protocol reference: m4mmon/canon_zoemini2 (`protocol.md` + source, MIT). Port it and credit it. **Don't copy code from MichaelSchuldes/zoemini-ivy2-print** (no license).
- **Never send firmware-update commands (`0x0201`–`0x0203`)** to the printer.
- `protocol/` and `document/` modules: pure Kotlin, **no `android.*` imports**. They will be reused by a Linux desktop app.
- No Google Play Services, Firebase, ML Kit or other proprietary dependencies (F-Droid). No INTERNET permission.
- All user-facing text in `strings.xml`, translated to en, cs, sk, de, ru. Use `plurals` for counts.
- material3 1.5.0+ and `MaterialExpressiveTheme`. Prefer Expressive components (floating toolbar, button groups, split button, wavy progress).
- Pin dependency versions in `gradle/libs.versions.toml`.
- Draw everything at 1280×1920 square pixels and convert to the printer raster only at the end (§6).
- Write tests for protocol framing, the print state machine, the JPEG encoder, document commands and undo/redo.
- Commit after each working step with a clear message (conventional commits). Don't push unless I ask.
- If this file and the code disagree, or something in the spec turns out to be wrong on the real printer, tell me and propose an edit to this file rather than silently diverging.

## A4. Token budget
- **No subagents for building.** Do the work yourself in the main session. The only subagent is the one review at the end of a milestone (§C2), with `model: sonnet`.
- **Context:** at the end of each milestone (or when context gets long), write `handoff.md` and ask me to `/clear`; resume from `handoff.md`.
- **Quiet output:** run Gradle with `-q` (or `--console=plain`) and pipe through `tail -n 40`; only show full logs when something fails.
- Terse chat (caveman/ponytail plugins) applies to chat only. Code, KDoc, commit messages, docs and `strings.xml` stay in normal, clear prose.

---

# Part B — Specification

The full spec (§1–§15: goals, stack, modules, protocol, document model, render pipeline, import, modes, editor, printing, settings, UI, F-Droid, milestones, open questions) is in **`docs/spec.md`**. Read the sections relevant to the current task; don't load the whole file into every agent.

---

# Part C — Agent skills and workflow

## C1. Skills setup
Done (see `docs/skills-setup.md` for the pinned commits and the do-not-install list). If you update or add a skill, rescan it first: `skillspector scan <skill-dir> --no-llm`.

## C2. How to run each milestone

1. **Plan:** a short checklist in `docs/plans/M<n>.md`: tasks, files, acceptance checks. Show me the plan before you start.
2. **Branch:** one git worktree and branch per milestone, e.g. `m2-first-print`.
3. **Build:** yourself, task by task, without subagents or the subagent workflow skills.
4. **Test first** for everything in `protocol/` and `document/`, the JPEG encoder and the render pipeline. UI is tested with Compose UI tests and screenshots.
5. **Debug:** reproduce, find the cause, then fix. No guess-and-retry loops.
6. **Gate** before the milestone is done (§C3).
7. **Finish:** merge only after I've tested on the phone.

## C3. Gate (every milestone)

- `./gradlew test lint detekt ktlintCheck checkNoProprietaryDeps verifyNoAndroidImports` passes.
- Check the milestone's "Done when" column in §14 and the hard rules in A3.
- One review of the whole branch diff by a `sonnet` subagent. Fix what matters.
- Install the debug build on the phone. I test it.

## C4. Testing tools

- **Fake printer transport** (debug builds only, from M2): implements `PrinterTransport` in memory, answers commands like a real Zoemini 2, and plays back recorded STATUS timings. Use it for UI work, the print animation and the queue. Selectable in developer settings.
- **Linux emulator** (m4mmon): the phone pairs with the PC as if it were a printer. Saves every received JPEG, so the real output can be checked byte for byte without paper.
- **Golden tests:** the render pipeline's output for fixed input images must match reference JPEGs produced by m4mmon's Python tool (allow a small per-pixel difference).
- **Screenshot tests:** Roborazzi (runs on the JVM, no phone needed) for the main screens and the editor in light and dark theme.
- **Hooks** (set up in M0, in `.claude/settings.json`): run `ktlint --format` on edited Kotlin files after each edit, and `./gradlew test` before finishing a task.
- **Static checks in CI:** detekt + ktlint + Android Lint with warnings as errors. CI on GitHub Actions and Forgejo Actions: build, test, lint, upload the debug APK.

## C5. When unsure
Ask me rather than guess for anything about the printer's real behavior, paper, money, or a choice that's hard to undo. For ordinary code decisions, decide, note the decision in the milestone plan, and keep going.
