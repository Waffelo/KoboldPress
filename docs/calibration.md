# Sticker calibration

Canon's pre-cut circle sticker paper: two circles of **Ø 33.5 mm** on one 2×3" (50.8 × 76.2 mm) sheet.

## Circle centres: NOT MEASURED YET
`StickerSheet` (`document/.../sticker/Sticker.kt`) uses **placeholder centres**: horizontally centred, at 25 % and 75 % of the sheet height. Replace them with measured values before printing on real sticker paper.

To measure: lay a pre-cut sheet on a ruler, and write down each circle's centre as millimetres from the sheet's top-left corner (or capture the Canon app's layout with the emulator, spec §4).

| Circle | X mm | Y mm |
|---|---|---|
| 1 | (placeholder 25.4) | (placeholder 19.05) |
| 2 | (placeholder 25.4) | (placeholder 57.15) |

## Offset
Each printer has an X/Y offset in 0.1 mm steps (±5 mm), shown on the sticker screen. "Print calibration sheet" prints thin circle outlines and crosshairs at the nominal centres, with no offset applied. It uses one sticker sheet, so the app asks first.
