# KoboldPress — handoff (2026-12-20, all milestones merged into main)

## State
- M0-M8, M10 (poster), M7 (round stickers) and the M9 polish that needs no paper are in `main`. Gate passes
  (`test lint ktlintCheck detekt checkNoProprietaryDeps verifyNoAndroidImports`).
- The Pixel runs a `-PfastDebug` build of main with the real printer (no fake printer file).
- README has the mascot and four screenshots; store screenshots and metadata are in `fastlane/metadata/android/`.

## Still open (needs the owner or paper)
- Real sticker circle centres: measure with the calibration sheet, then fill `docs/calibration.md` and the constants.
  Until then the circles are placeholders; a real sticker print can waste a sheet.
- ZINK colour tuning (warmth 0.08 and others) and several copies: judge on paper.
- Test pattern on real paper (ask before printing). Its edge frame may be clipped by the printer.
- Release: signing key, version (now 0.1.0, versionCode 1), changelog files, TalkBack pass.
- cs/sk/de/ru strings and fastlane texts are not checked by a native speaker.
- `companion_device_setup` is `required="true"`: confirm.
- Test pattern shows as "Print" in History; the protocol log has no printer tag.
- Editor work is lost when leaving the screen; the collage is lost if Android kills the app.

## Notes
- Run `lint` and `ktlintCheck` as separate Gradle calls; together they can race.
- Image code must stay free of per-pixel method calls (a debuggable app is ~40x slower).
- `adb` is at `~/Android/Sdk/platform-tools/adb`. A `-PfastDebug` build is not debuggable, so the fake printer
  file cannot be created on it; use a normal `installDebug` for fake-printer testing.
- Old worktree folders under `.worktrees/` (m1-*..m4-*, m7, m8, m8b, m10, m9) can be deleted; all branches are merged.
