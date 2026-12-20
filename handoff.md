# KoboldPress — handoff (2026-12-20, M8b built, waiting for the phone test)

## State
- `m8-queue` (M8a, f6b2c61): gate passes, not merged, not tested on the phone. Worktree `.worktrees/m8-queue`.
- `m8b-printers` (M8b, branched from m8-queue, worktree `.worktrees/m8b-printers`): gate passes, sonnet review done
  (`docs/qa/M8b.md`), findings 1-4 fixed in 960a3d2. Cannot merge before M8a.
- M8b adds: printer list (default, nickname, forget), printer chips on the print sheet, "Print test pattern"
  (confirm dialog, uses a sheet), protocol log screen (opened from the printer screen).
- Phone not connected this session (`adb` is at `~/Android/Sdk/platform-tools/adb`). Test with the fake printer on.
- Never tested: test pattern on real paper (ask the owner first). The pattern's edge frame may be clipped.

## Known gaps
- Test pattern shows as "Print" in History (mode string is not translated).
- Protocol log has no printer tag; no new status fields were added.
- `rememberPrinterChoice` runs in a composition scope; the repo wraps the change in NonCancellable.
- Worktrees m1-*..m4-*, m7-stickers, m10-poster lost their git admin entries (my `git worktree prune`); branches are intact.
  `.worktrees/m8-queue.old` is a leftover copy; delete it.

## Next
- Phone test M8a then M8b, merge m8-queue then m8b-printers.
- M7 (round stickers), M10 (poster, plan in `docs/plans/M10.md`), M9 (polish, release).
