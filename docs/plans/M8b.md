# M8b Printers

Branch `m8b-printers`, branched from `m8-queue` (cannot merge before M8a). Tasks 8-10 of `docs/plans/M8.md`.

## Tasks
8. Several printers: nickname, default, forget per printer (done); switch on the print sheet.
9. Status screen additions and "Print test pattern" (warns that it uses a sheet; ask the owner before any real print).
10. Protocol log screen with text export; image data logged as a size only.

Each task: tests first where logic exists, strings in en, cs, sk, de, ru, gate (CLAUDE.md C3).

## Decisions
- The store already held several printers; M8b adds `rename`, `PrinterRepository.printers/setDefault/rename/forget(address)`.
- The printer screen lists saved printers in one card; the old single "Forget" button is gone.
