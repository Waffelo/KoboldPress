# QA M8b (several printers, test pattern, protocol log)

Diff: `git diff m8-queue...m8b-printers` (5 commits, 26 files). Gate not rerun (stated as passing). No device used.

## Failed (block or fix before merge)

1. `BluetoothPrinterRepository.forget(address)` (printer/BluetoothPrinterRepository.kt, ~line 372) always calls `disconnect().join()` and has no `queue.running` guard. Forgetting any printer, even a non-default one, closes the live link and cuts a sheet that is printing. `setDefault` has the guard, `forget` does not. Needed: skip the disconnect unless the forgotten printer is the connected one (`session.address == key`), and refuse or defer while `queue.running` for that printer.
2. `setDefault` while printing returns silently (BluetoothPrinterRepository.kt ~line 360). Data is safe, but `PrinterViewModel.setDefault` has already cancelled `sessionJob`, and the chip on the print sheet and the "Make default" button do nothing with no feedback. Needed: return a result or disable the controls while `queue.running`, and do not cancel `sessionJob` when the repo refuses.
3. TOCTOU in `setDefault`: `queue.running.value` is checked outside the mutex, then `disconnect().join()` runs. A print started between the check and the disconnect is cut. Narrow window, but it is a sheet of paper. Needed: check inside `mutex.withLock`, or make `disconnect` refuse while a job runs.
4. Test pattern (PrinterViewModel.printTestPattern): `repo.startPrint(...)` returns a Boolean that is ignored. It is false when a job is already running, so the confirm dialog is accepted and nothing happens, with no message. Also the job mode is the literal `"Test pattern"`. HistoryScreen maps unknown modes to the "Print" label, so test pages show as normal prints, and the string is not in strings.xml. Needed: surface the refused case and map a test mode in HistoryScreen.

## Passed

- A3 no real print: the only new print path is `printTestPattern`, behind an AlertDialog warning that it uses one sheet and an explicit confirm button. Test uses a fake repo. No path prints without a user action.
- No `import android` in protocol/ or document/ (grep empty). TestPattern.kt is pure Kotlin, with TestPatternTest.
- No firmware commands: `0x0201`..`0x0203` appear only in KDoc and the `FIRMWARE_UPDATE_COMMANDS` guard in protocol. No sends.
- INTERNET only appears as `tools:node="remove"`.
- Strings: the 13 new keys are in values and cs, sk, de, ru. The only keys missing from the locales are the `translatable="false"` ones (`app_name`, `editor_ratio_*`).
- Default fallback on forget works: `PrinterBook.remove` promotes the first remaining printer, and when the default is forgotten `ForgetDialog` goes through `forget(address)`. `rename` trims and clears blanks, with a test.
- ProtocolLog: atomic `update`, capped at 500, holds only frame descriptions and not image bytes. It has a test.
- Tests added: PrinterBookTest.rename, ProtocolLogTest, PrinterViewModelTest (forget, test pattern, default and nickname), TestPatternTest.
- Commits follow conventional style.

## Risks

- Not verified on a device or a real printer. Switching default with two paired printers, reconnect after `setDefault`, and the test page on paper need a phone test. I did not print.
- The protocol log mixes frames from all printers with no printer tag. It is lost on process death and never trimmed by time.
- `rememberPrinterChoice` calls `setDefault` from a composition-scoped coroutine, so leaving the screen can cancel it mid-way (after `disconnect`, before the store write).
- `PrinterViewModel` now has `@Suppress("TooManyFunctions")`. Minor.
- Test pattern content (the edge frame can be clipped by the printer's physical margin) is judged only by eye on paper.
