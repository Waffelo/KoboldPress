# CLAUDE.md — KoboldPress

This one file holds everything for the project: **Part A** is how to work, **Part B** is the full specification (the source of truth for features, architecture and milestones), and **Part C** is the agent skills and workflow setup. Section references like "§6" point to Part B.

**Start here:** read the whole file. Then do Part C §C1 (skills setup) and milestone M0 (Part B §14). Work milestone by milestone and **stop at the end of each milestone** so I can test on my phone before you continue.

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

---

# Part B — Specification

An open-source Android app for designing and printing photos, collages and round stickers on the **Canon Zoemini 2 / Canon Ivy 2 (PV-223)** ZINK pocket printer over Bluetooth, without the official Canon Mini Print app.

- **Author:** Jakub Heger (Waffelo)
- **Application ID:** `net.waffelo.koboldpress`
- **Distribution:** F-Droid + signed APKs on GitHub/Forgejo releases
- **Test device:** Pixel 7a, GrapheneOS (Android 17), no Google Play Services
- **Later:** a Linux desktop version that reuses the protocol and document code

---

## 1. Goals and non-goals

### Goals
1. Print to the Zoemini 2 with no Canon app and no account.
2. Four modes: **Print** (one photo), **Collage**, **Round sticker** (like the Canon app), plus a **Label maker**.
3. A real editor: add and remove photos, move, resize, crop, rotate, change layer order, add text, adjust colors, undo and redo.
4. Import photos through Android's standard pickers, so any file or folder works, hidden ones included.
5. A Material 3 Expressive UI that follows the system's dynamic colors.
6. Fully FOSS and buildable from the command line, so it's accepted by F-Droid.

### Non-goals (do not build)
- Decorative frames, clip-art sticker packs, emoji stamps, AR effects or "fun" filters
- Accounts, cloud, analytics, ads or any network access (the app needs **no INTERNET permission**)
- Editable draft and project saving (see §11 if it's added later). Print history (§10.3) keeps only the rendered sheets
- Support for other printers (the code should keep that possible, but don't build it)

---

## 2. Tech stack

| Area | Choice |
|---|---|
| Language | Kotlin |
| UI | Jetpack Compose, `androidx.compose.material3:material3` **1.5.0+** (Material 3 Expressive is stable in 1.5.0) |
| Theme | `MaterialExpressiveTheme`, dynamic color on Android 12+, with a custom fallback palette |
| Build | Gradle Kotlin DSL + version catalog (`gradle/libs.versions.toml`), Gradle wrapper |
| minSdk / targetSdk | 31 / latest stable |
| Persistence | DataStore for settings and saved printers; Room or JSON files for the print queue |
| Image decoding | `android.graphics.ImageDecoder` (handles EXIF rotation, HEIF, AVIF) |
| JPEG encoding | Baseline JPEG only. `Bitmap.compress(JPEG)` produces baseline JPEG; check the SOF0 marker in a test |
| DI | Manual or Koin. No Hilt needed for this size |
| Tests | JUnit 5 for the pure-Kotlin modules; a few Compose UI tests |
| SVG | AndroidSVG (Apache-2.0) |
| PDF | `android.graphics.pdf.PdfRenderer` (built into Android) |
| QR / barcodes | ZXing `core` (Apache-2.0, pure Java) |
| Icons for labels | Material Symbols (Apache-2.0), bundled subset |

**Forbidden dependencies:** Google Play Services, Firebase, ML Kit, Crashlytics, and any proprietary or closed library. F-Droid rejects them, and GrapheneOS doesn't have Play Services by default.

---

## 3. Module layout

```
koboldpress/
├── protocol/     Pure Kotlin/JVM. Frames, commands, print state machine. NO Android imports.
├── document/     Pure Kotlin/JVM. Document model, layouts, templates, undo stack, serialization.
├── render/       Android. Draws a Document to a Bitmap and runs the print pipeline.
├── bluetooth/    Android. RFCOMM transport, printer discovery, the print-queue foreground service.
├── app/          Android. Compose UI, navigation, theme, strings.
└── docs/         protocol notes, calibration notes, screenshots
```

`protocol` and `document` must stay free of Android APIs, so the future Linux app (Compose Desktop or a JVM CLI) can reuse them unchanged. The transport is an interface:

```kotlin
interface PrinterTransport {
    suspend fun connect()
    suspend fun write(bytes: ByteArray)
    fun incoming(): Flow<ByteArray>
    suspend fun close()
}
```

---

## 4. Printer protocol

**Source of truth:** `protocol.md` and the source code of **m4mmon/canon_zoemini2** (MIT licensed, Python, tested on a real Zoemini 2). Read it before writing protocol code. Port the logic to Kotlin and credit it in the README and NOTICE. The original reverse engineering came from **dtgreene/ivy2**. Do **not** copy code from `MichaelSchuldes/zoemini-ivy2-print`, which has no license.

Summary of m4mmon's protocol.md (that file wins if anything here differs):

- **Bluetooth Classic RFCOMM (SPP) on channel 1.** It is not BLE. The printer publishes four RFCOMM services, and only the first carries the protocol.
- **Frames are 34 bytes:** 8-byte header + 26-byte payload, unused bytes `0x00`. Commands start with `43 0F`, responses with `43 F0`. Header: start code (2) · device type (2, `00 01`, or `FF FF` for START_SESSION) · device code (1, `20`, or `FF` for START_SESSION) · command (2) · access/error byte (1). Resync the incoming stream on `43 F0`.
- **Commands:** `0x0000` START_SESSION (battery, MTU) · `0x0101` STATUS · `0x0102` GET_INFO (BT address, serial, model) · `0x0103` SETTING (get/set, e.g. auto-off) · `0x0301` PRINT_READY (announces JPEG size) · `0x0302` PRINT_RECEIVE_DATA_ACK (unsolicited, after the last image byte) · `0xFFFF` REBOOT. **Never send `0x0201`–`0x0203`** (firmware update).
- **STATUS payload:** p[0–1] power word (bits 0–6 battery %, bit 7 charging) · p[2] error code · p[3] queue status (`00` READY, `01` PREPARATION, `04` PRINTING, `10` PAPER_JAM, `F0`/`F1` errors) · p[4–5] flags · **p[6] print progress in steps: 25, 50, 75, 100 %.**
- **Print sequence:** START_SESSION → STATUS (check READY, no error, flags clear; wait while the calibration bit is set) → PRINT_READY(size) → raw JPEG bytes in MTU-sized chunks, back to back, no pacing (about 100 KB/s) → PRINT_RECEIVE_DATA_ACK → **poll STATUS every 2–5 s until READY**. There is no end-of-print message. A print takes about 50 s after the transfer.
- **Error codes** `0x1X` block a print before it starts (busy, too hot/cold, battery too low, cover open, paper empty, wrong smart sheet). `0x2X` happen during a print. A paper jam is queue status `0x10`.
- The printer accepts **one connection at a time**. If the Canon app is connected, ours fails.
- The link drops about 20 s after a print. That's normal, so reconnect for the next job. If it drops after progress reached 100 %, treat the print as finished.
- **A print can't be cancelled once the JPEG transfer starts.** The UI must say this.

### Android connection
- Connect with `device.createInsecureRfcommSocketToServiceRecord(SPP_UUID)`. Fall back to the reflection `createInsecureRfcommSocket(1)` if needed, which is how the official app connects.
- Permissions: `BLUETOOTH_CONNECT` (plus `BLUETOOTH_SCAN` with `neverForLocation` only if scanning is used). No location permission.
- Pairing: prefer **CompanionDeviceManager** association, filtered by device name, so no scan permission is needed and the app gets a stable association. Offer "Open Bluetooth settings" as a fallback.

### Testing without wasting paper
ZINK paper costs money. Use **m4mmon's emulator** on the Linux PC. It makes the PC appear as a Zoemini 2 and saves every received JPEG. Pair the phone with the PC and "print" to it. Also use it once with the **official Canon app** to capture reference output, especially the exact image height (see §6) and the circle positions for pre-cut sticker paper (§8.3).

---

## 5. Document model (`document` module)

Everything is measured in **millimetres on a 50.8 × 76.2 mm (2×3") portrait page**. Don't use pixels, so the layout doesn't depend on the render size.

```
Document
 ├─ mode: Print | Collage | RoundSticker | Label
 ├─ paper: Full2x3 | PreCutCircles2   (from mode)
 ├─ background: Color
 ├─ regions: List<Region>           // Full2x3 → 1 rect region; PreCutCircles2 → 2 circle regions
 │    └─ layers: List<Layer>        // bottom → top
 └─ printOptions: copies, autoCorrect (Boolean), fitMode
Layer = ImageLayer | TextLayer | VectorLayer (SVG) | CodeLayer (QR / Code 128: content, type, quiet zone)
 common: id, transform (center x/y mm, width/height mm, rotation°, flipH, flipV), opacity, locked
 ImageLayer: sourceRef, cropRect (normalized 0..1 of source), adjustments (brightness, contrast, saturation)
            , slotId? (when placed in a template slot)
 TextLayer: text, fontRef, sizePt, color, outline (width, color), shadow (dx, dy, blur, color),
            align, curve: None | Arc(radiusMm, startAngle, inside/outside)
Template: id, name, slots: List<Slot(rect mm, cornerRadius)>, gutterMm
```

- **The Document is immutable.** Edits are commands that produce a new Document, and undo/redo is a stack of past documents (limit about 100).
- Serialize with kotlinx.serialization to JSON. Nothing is saved yet (§11), but it makes tests and a future drafts feature easy.

---

## 6. Render and print pipeline (`render` module)

1. **Compose** the Document onto a **1280 × 1920** canvas with square pixels (1 mm ≈ 25.2 px). Clip each region. Draw image layers (crop → adjustments → transform) and text layers (Canvas text, `drawTextOnPath` for curved text). Outline = stroke pass under the fill pass.
2. **ZINK auto-correction**, on by default with a toggle on the print screen: a slight shadow lift / gamma, a bit of extra saturation and contrast, and light unsharp masking. Keep the strengths in one tunable `ZinkProfile` object. Use the m4mmon tool's tone/sharpen options as a starting point.
3. **Resample** the 2:3 image to the **634 × 1596** content area, ignoring proportions (pixels are non-square: vertical resolution is 1.675 × horizontal), and paste it on a **white 640 × 1608** canvas at (3, 6).
4. **Rotate 180°.**
5. **Fill the edges** for top/bottom bleed (protocol.md §5.2): remember content rows 6 and 1601, shift the image 4 rows down, fill rows 0–9 with the first row and rows 1604–1607 with the last row. The 3 white columns on each side stay white.
6. **Encode:** baseline JPEG (SOF0), JFIF, RGB, no ICC, no EXIF, **quality 90, 4:4:4 chroma (no subsampling)**. Android's `Bitmap.compress` always uses 4:2:0, so add a small pure-Kotlin baseline JPEG encoder with 4:4:4 support (unit-test it: SOF0 marker, sampling factors, decodes back to the same size). Put it in a pure-Kotlin module so the desktop app can reuse it.

Keep these numbers as named constants in one place and unit-test the full pipeline against the output of m4mmon's Python tool for the same input image.

Everything is drawn on the square 1280 × 1920 canvas and resampled at the end, so circles print as circles and not as ellipses. Never draw directly at 640 × 1608.

**Export (PNG/JPEG):** the composed 1280 × 1920 image after step 1 (or step 2 if auto-correct is on), saved with `ACTION_CREATE_DOCUMENT` or shared with `ACTION_SEND`. For round stickers, export each circle on a transparent background as an extra option.

---

## 7. Importing photos

All four ways must work:

| Method | Implementation |
|---|---|
| System photo picker | `PickVisualMedia` / `PickMultipleVisualMedia`. Needs no permission |
| System file picker | `ACTION_OPEN_DOCUMENT` with `image/*`, multiple selection. Opens Android's Files app, so any folder, SD card or provider (Nextcloud etc.) works |
| Share to app | Intent filters for `ACTION_SEND` and `ACTION_SEND_MULTIPLE` with `image/*`. Ask which mode to open, or add the photo to the open document |
| Paste | Clipboard image URIs (Compose `contentReceiver` / paste menu in the editor) |

- Copy every imported image into app cache right away (the source URI may stop working), downscaled so its long side is at most about 4096 px.
- Hidden files: the system Files picker can open any file that the provider exposes. Check on the Pixel that dot-folders are reachable, and note the result in `docs/`.
- Supported: JPEG, PNG, WebP, HEIF/HEIC, AVIF, and static GIF (first frame).
- **SVG:** imported as a vector layer (`VectorLayer` in the document model) and rasterized at print resolution, so logos stay sharp at any size. Unsupported SVG features fall back to a raster import with a warning.
- **PDF:** pick a page (thumbnail grid for multi-page files), then import it as a high-resolution image layer (render with `PdfRenderer` at about 600 DPI for the placed size).

---

## 8. Modes

### 8.1 Print (one photo)
- One photo fills the whole sheet. **Fill** (crop to fill, default) or **Fit** (letterbox with background color).
- Pinch to zoom and pan inside the frame, rotate 90° buttons, and auto-rotate landscape photos to fit the portrait sheet.
- Uses the same editor, so text and extra photos can be added. Adding a second photo offers to switch to Collage.

### 8.2 Collage
- Start from a **template** or a **blank canvas**.
- Templates: 2 stacked, 2 side by side, 3 (one large + two small), 3 stacked, 4 grid, 6 grid, plus 2 or 3 strip variants. Adjustable gutter and corner radius.
- **Template + freeform:** photos sit in slots (pan/zoom inside a slot, drag one photo onto another to swap). A "Detach" action turns a slot photo into a free layer that can be moved, resized and overlapped.
- The user can add and remove photos at any time. Empty slots show a "+" that opens the picker.

### 8.3 Round sticker (Canon pre-cut paper)
- For Canon's pre-cut circle sticker paper: **two Ø 33 mm circles** on one 2×3" sheet.
- Each circle is its own region with its own layers (photo + text). Show the cut line in the editor and allow a small bleed past it.
- **Curved text** along the circle edge (top or bottom arc, inside or outside).
- **Calibration:** X/Y offset in 0.1 mm steps, saved per printer. Include a "Print calibration sheet" action (thin circle outlines plus crosshairs) so the user can measure the offset. It costs one sheet, so warn first.
- Get the circle center positions from an emulator capture of the Canon app's pre-cut layout, and write them to `docs/calibration.md`.

### 8.4 Label maker
For labeling things: parts drawers, cables, boxes, jars, the Wi-Fi password.

- **Labels per sheet:** 1, 2, 3, 4, 6 or 8 per 2×3" sheet (horizontal strips), with thin cut guides between them. Each label can have different content, or "fill sheet with copies".
- **Content per label:** 1–3 lines of text that auto-fit to the label (with a minimum size warning), an optional icon (bundled Material Symbols subset, searchable), and an optional **QR code** or **Code 128 barcode**.
- **QR presets:** plain text, URL, Wi-Fi (`WIFI:T:WPA;S:<ssid>;P:<password>;;`), Matrix room or user link, contact.
- **Print quality rules for labels:**
  - ZINK auto-correct is **off by default** for labels: the shadow lift turns black text grey. Use a separate "label" profile (high contrast, no tone lift, light sharpening).
  - Warn if a QR module is smaller than about 0.4 mm on paper. Always keep a quiet zone of at least 4 modules.
  - Render QR codes and text on the square-pixel canvas (§6), so codes stay square and scannable after resampling.
- Uses the same editor (§9), so labels can be fine-tuned freely after they're generated.

---

## 9. Editor

Used by all four modes. One full-screen canvas showing the actual 2×3 sheet, plus a Material 3 Expressive **floating toolbar**.

- **Select** a layer by tapping it. It shows handles: corners resize (keep aspect ratio by default, toggle to free), a rotation handle, and move by dragging.
- **Gestures:** drag to move; pinch to scale; two-finger twist to rotate. Long-press opens a context menu (duplicate, delete, bring forward/back, lock).
- **Crop:** a separate crop mode for the selected photo, with free / 1:1 / 2:3 / 3:2 / 4:3 aspect ratios.
- **Transform:** rotate ±90°, flip horizontal/vertical, a fine rotation slider.
- **Layers sheet:** reorder by drag, hide, lock, delete.
- **Adjust:** brightness, contrast and saturation sliders for the selected photo, with live preview.
- **Text:** add text, then edit content, font, size, color, outline, shadow, alignment and curve (curve is round-sticker only, or a general arc option).
- **Background:** solid color.
- **Snap guides:** center lines of the page or region, page margins, edges and centers of other layers, and 0/90/180/270° rotation. Light haptic tick when snapping. Hold with two fingers to temporarily turn snapping off.
- **Undo/redo** buttons that are always visible.
- A safe-area overlay showing a thin edge zone that may get trimmed (borderless ZINK printing isn't exact).

### Fonts
- Bundle a few **OFL-licensed** fonts that cover **Latin with Czech/Slovak/German diacritics and Cyrillic**. For example: Noto Sans, Noto Serif, Comfortaa, Rubik, Caveat, Press Start 2P (check the coverage of each), plus a monospace font.
- **Import TTF/OTF** through the file picker. Copy them into app storage and list them under "My fonts" with a delete option.
- Ship `fonts/LICENSES/` with each OFL license file.

---

## 10. Printing, the queue and printers

### Print screen (bottom sheet from the editor)
- Preview of the final result, the chosen printer and its battery/paper status, **copies** (1–10), **auto-correct** toggle
- A split button: **Print** / **Add to queue**
- Progress: connecting → sending (Expressive wavy progress indicator with %) → printing → done
- Clear errors: printer off or out of range, busy (Canon app connected), no paper, paper jam, battery low, cover open (whichever the protocol reports)

### Print queue
- A foreground service with `foregroundServiceType="connectedDevice"` and a progress notification, so printing continues when the app is in the background.
- Jobs are stored as already-rendered JPEGs plus metadata, so the queue survives the app being closed. Process them one at a time and wait until STATUS reports READY (or the link drops after 100 %) before the next one. Copies are separate jobs.
- Pause/resume the queue, remove jobs that haven't started, retry failed ones. The job currently transferring can't be cancelled (show this).
- If paper runs out: pause the queue and notify "Load paper, then resume".

### 10.1 Print animation
While a sheet prints, the print screen shows **your actual picture slowly coming out of a stylized Zoemini**, driven by real progress from the printer. This is the app's signature moment, so it should feel smooth and polished.

**What the printer tells us, and how the animation uses it:**

| Phase | Real signal | Animation |
|---|---|---|
| Connecting | session handshake | Printer illustration wakes up: LED pulses, small idle wobble |
| Sending | **exact**: bytes written / JPEG size (write in 4 KB chunks to get progress) | A thin data beam flows into the printer; wavy progress fills; picture thumbnail shrinks into the slot |
| Printing | STATUS p[6] = **25 / 50 / 75 / 100 %**, polled every 2 s | The sheet slides out of the slot, revealing the picture line by line, with a "developing" look (washed-out and slightly cyan at the reveal edge, settling to full color) |
| Done | queue status back to READY | Sheet pops free with a spring, slight tilt and shadow, haptic tick, "Peel and stick!" |

**Smoothing between the 25 % steps (it must look continuous but stay honest):**
- Estimate the printing time `T` (default 50 s). After each successful print, store how long each 25 % step actually took on that printer and use a moving average from then on.
- Animate continuously toward the next checkpoint at the estimated rate, but **never pass a checkpoint the printer hasn't reported**. Slow down as you approach it (ease toward checkpoint minus a small gap).
- When a step arrives early, catch up with a spring rather than jumping. When READY arrives, run to 100 % and play the finish.
- Show a time-remaining estimate under the picture ("about 30 s"), based on `T`.
- Before the first real print, log the timestamps of every STATUS change to `docs/` so the step timing and the direction the sheet comes out can be matched to the real printer.

**Errors:** the animation freezes where it is. On paper jam, the sheet stops half out and shakes once. Other errors show a short message with a fix ("Close the cover", "Load paper"). Bluetooth drops after 100 % count as done (§4).

**Implementation notes:**
- Compose `Canvas`: draw the rendered preview bitmap clipped to the revealed fraction, plus a simple vector printer body (in the app's theme colors). Use Material 3 Expressive motion springs.
- A wavy progress indicator under the picture shows the same progress value.
- **Live notification:** while the app is in the background, show the same progress in the foreground-service notification. On Android 16+, use `Notification.ProgressStyle` with two segments (sending, printing) and points at 25/50/75 %.
- **Accessibility:** if the system "Remove animations" setting is on, show only the progress indicator and text. TalkBack announces each phase and step.
- Queue with several copies: show the waiting sheets as a small stack behind the printer, and count down as each one finishes.
- Test the animation without a printer using the fake transport (§14), which plays back recorded STATUS timings.

### 10.2 Batch print
- Pick (or share into the app) several photos, then choose **Batch print**: each photo becomes its own sheet in the queue.
- One settings screen for the whole batch: Fill/Fit, auto-correct, copies per photo. Preview grid where each sheet can be tapped to adjust its crop, or removed.
- Shows the number of sheets needed against the paper counter (§10.4) before starting.

### 10.3 Print history
- Every printed sheet is kept as its rendered JPEG plus a thumbnail, date, mode and printer (app storage, not the gallery).
- **Reprint** with one tap, export, or delete. Clear all, and an optional limit (e.g. keep the last 200 or the last 6 months) in settings.
- History stores only the final sheet, not the editable layers. Editable drafts stay a future feature (§11).

### 10.4 Paper counter
- Per printer: sheets left. The user enters a pack ("Loaded 10 / 20 / 50 sheets", or a custom number), and each successful print counts down. The printer reports when paper is empty, so reset the count at that point.
- Optional price per pack, so the app shows cost per print and total spent.
- Separate counts per paper type (normal 2×3 and pre-cut circle stickers), because they're loaded separately.
- Warn before a print or batch that needs more sheets than are left.

### 10.5 Protocol log (developer settings)
- Hidden behind "Developer options" in settings (tap the version number 7 times, or a simple toggle).
- Shows every frame sent and received with timestamp, direction, hex bytes and decoded meaning (command, status, battery, progress, error).
- Export the log as text to attach to bug reports. Never include the image data itself, only its size.
- Also records STATUS timings, which feed the print animation's estimates (§10.1).

### Printers
- Several saved printers: nickname, MAC address, model/firmware, last seen battery, sticker calibration offsets.
- **Status screen:** battery %, paper state, firmware, auto-off time (editable if the protocol supports it), plus "Print test pattern" (warns that it uses a sheet).
- A default printer. The print sheet can switch printers.

---

## 11. Settings and future work

**Settings:** default printer, default auto-correct, keep aspect ratio by default, snapping on/off, haptics, language (per-app language, §12), theme (system / light / dark), an "About" screen with licenses and credits.

**Possible later features (not in v1):** draft autosave and a project gallery, a camera check that scans printed QR labels, reusable custom templates, exporting the raw print raster, Linux desktop app, other ZINK/Canon printers.

---

## 12. UI, theme and languages

- `MaterialExpressiveTheme`. Dynamic color on Android 12+, otherwise a custom fallback palette generated from one seed color (pick a warm "kobold" orange or amber). Light and dark.
- Use Expressive components where they fit: floating toolbar (editor), button groups (mode and alignment toggles), split button (Print / Add to queue), wavy progress indicators (printing), shape-morphing toggle buttons, expressive motion.
- **Home screen:** four large cards for Print, Collage, Round sticker and Label maker, a row with Batch print and History, a printer status chip at the top (battery + connection), and a queue badge if jobs are waiting.
- Edge-to-edge, predictive back, large tap targets, TalkBack labels on every icon button.
- **Languages:** English (default), Czech, Slovak, German, Russian. All strings in `strings.xml`. Use `plurals` (Czech, Slovak and Russian have several plural forms). Set up per-app language with `localeConfig`. No hard-coded text in Kotlin.

---

## 13. F-Droid and releases

- Fully FOSS dependencies, no network permission, no tracking.
- Fastlane metadata in `fastlane/metadata/android/<locale>/` (title, short and full description, screenshots, changelogs).
- Aim for reproducible builds: pinned dependency versions, no build timestamps.
- Release builds are signed with the developer's own key (never commit the keystore). A CI workflow (GitHub Actions or Forgejo Actions) builds the APK and runs the tests.
- **License:** to decide (MIT or Apache-2.0). Include a `NOTICE` that credits m4mmon/canon_zoemini2 and dtgreene/ivy2, and the font licenses.
- README: features, screenshots, setup, pairing tips, "not affiliated with Canon", and trademark notice.

---

## 14. Milestones

Each milestone ends with a working, installable build.

| # | Milestone | Done when |
|---|---|---|
| M0 | Project setup | `./gradlew assembleDebug` builds; empty Expressive-themed app runs on the Pixel over wireless adb; modules created; CI builds |
| M1 | Protocol + status | `protocol` module with unit tests (golden frames captured from the Python tool); app pairs, connects and shows battery, paper and firmware. **No paper used** |
| M2 | First print | Pick one photo → Fill/Fit → print. Compare the output with m4mmon's tool and the emulator first, then print one real sheet and log the STATUS timings. Add a debug-only fake printer transport that plays back recorded timings |
| M3 | Editor core | Document model, layers, move/resize/rotate/crop, undo/redo, snap guides, adjust sliders |
| M4 | Import | Photo picker, file picker, share target, paste, SVG and PDF import |
| M5 | Collage | Templates, slots, swap, detach to freeform, add/remove photos |
| M6 | Text | Bundled and imported fonts, outline, shadow, color, alignment |
| M7 | Round stickers | Two-circle layout, curved text, calibration sheet and offsets |
| M7b | Label maker | Label layouts, auto-fit text, icons, QR/barcodes, label print profile |
| M8 | Queue + printers | Foreground service queue, copies, batch print, several printers, status screen, errors, print animation (§10.1) with live notification, paper counter, print history, protocol log |
| M9 | Polish + release | ZINK auto-correct tuning, export PNG/JPEG, 5 languages, accessibility, F-Droid metadata, v1.0 release |

---

## 15. Open questions

- License: MIT or Apache-2.0?
- The Canon pre-cut circle positions: get them from an emulator capture.
- The real printing time per sheet on your printer (feeds the animation in §10.1).
- Can the auto-off time be set over the protocol? (Check protocol.md.)
- Fallback seed color and an app icon (a small kobold holding a sticker?).

---

# Part C — Agent skills and workflow

## C1. Skills setup (do this once, before M0)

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

## C2. How to run each milestone

1. **Plan:** use `writing-plans` to turn the milestone from §14 into a plan in `docs/plans/M<n>.md`: small tasks, exact files, acceptance checks. Show me the plan before you start.
2. **Branch:** one git worktree and branch per milestone (`using-git-worktrees`), e.g. `m2-first-print`.
3. **Build:** `subagent-driven-development`: one fresh subagent per task, each followed by a review. Run independent tasks in parallel only if they touch different files.
4. **Test first** (`test-driven-development`) for everything in `protocol/` and `document/`, the JPEG encoder and the render pipeline. UI is tested with Compose UI tests and screenshots.
5. **Debug** with `systematic-debugging`: reproduce, find the cause, then fix. No guess-and-retry loops.
6. **QA gate** before the milestone is done (§C3).
7. **Finish:** `verification-before-completion`, then `finishing-a-development-branch`. Merge only after I've tested on the phone.

## C3. QA gate (every milestone)

Create a subagent `.claude/agents/qa-reviewer.md` in M0. It's a read-only reviewer that doesn't write features. At the end of each milestone it:

- runs `./gradlew test lint` and reports failures
- checks the milestone's "Done when" column in §14, point by point, against the code
- checks the hard rules in A3 (no `android.*` in pure modules, no network permission, all strings translated, no proprietary deps, firmware commands never sent)
- reviews the diff with `requesting-code-review`
- installs the debug build on the phone and, if an adb MCP server is set up, takes screenshots of the new screens in light and dark theme
- writes a short report to `docs/qa/M<n>.md`: passed, failed, risks

Fix everything it reports as failed before telling me the milestone is done.

## C4. Testing tools

- **Fake printer transport** (debug builds only, from M2): implements `PrinterTransport` in memory, answers commands like a real Zoemini 2, and plays back recorded STATUS timings. Use it for UI work, the print animation and the queue. Selectable in developer settings.
- **Linux emulator** (m4mmon): the phone pairs with the PC as if it were a printer. Saves every received JPEG, so the real output can be checked byte for byte without paper.
- **Golden tests:** the render pipeline's output for fixed input images must match reference JPEGs produced by m4mmon's Python tool (allow a small per-pixel difference).
- **Screenshot tests:** Roborazzi (runs on the JVM, no phone needed) for the main screens and the editor in light and dark theme.
- **Hooks** (set up in M0, in `.claude/settings.json`): run `ktlint --format` on edited Kotlin files after each edit, and `./gradlew test` before finishing a task.
- **Static checks in CI:** detekt + ktlint + Android Lint with warnings as errors. CI on GitHub Actions and Forgejo Actions: build, test, lint, upload the debug APK.

## C5. When unsure
Ask me rather than guess for anything about the printer's real behavior, paper, money, or a choice that's hard to undo. For ordinary code decisions, decide, note the decision in the milestone plan, and keep going.
