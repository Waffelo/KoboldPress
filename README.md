<p align="center">
  <img src="docs/images/KoboldPress-Mascot.png" alt="KoboldPress" width="420">
</p>

# KoboldPress

An open-source Android app for designing and printing photos, collages, round stickers and labels on the **Canon Zoemini 2 / Canon Ivy 2 (PV-223)** ZINK pocket printer over Bluetooth. No Canon app and no account needed.

## Status

**Pre-release (0.1.0).** Printing works on a Canon Zoemini 2 over Bluetooth, and the features below are built. Not everything has been tested on paper yet: ZINK colour tuning and the sticker circle positions still need real prints, and there is no signed release yet.

## Features

- **Print**: one photo on a full 2x3" sheet (fill or fit), with an editor for moving, resizing, cropping and layering photos and text.
- **Collage**: templates or a blank canvas.
- **Poster**: one large image over up to 10 sheets that you glue together.
- **Round sticker**: two 33.5 mm circles for Canon's pre-cut sticker paper, with curved text and a per-printer calibration offset.
- **Label maker**: several labels per sheet with auto-fit text, QR codes and Code 128 barcodes.
- **Batch print**: many photos at once, with copies.
- **Queue and history**: sheets print in the background with a progress notification; reprint or export anything from the history.
- **Several printers**: nicknames, a default printer, a paper counter and a test pattern.
- **Protocol log**: every frame exchanged with the printer, with text export.
- Import via the system photo and file pickers, and share to the app.
- Material 3 Expressive UI with dynamic colors; English, Czech, Slovak, German and Russian.

## Screenshots

<p align="center">
  <img src="docs/images/screenshots/home.png" alt="Home" width="22%">
  <img src="docs/images/screenshots/collage.png" alt="Collage" width="22%">
  <img src="docs/images/screenshots/label.png" alt="Label maker" width="22%">
  <img src="docs/images/screenshots/sticker.png" alt="Round sticker" width="22%">
</p>

## Privacy

- No `INTERNET` permission, no accounts, no analytics, no tracking.
- No Google Play Services, Firebase, ML Kit or other proprietary dependencies.

## Building

You need a JDK 17 (set `JAVA_HOME` to it), the Android SDK and a `local.properties` file with `sdk.dir`.

```
./gradlew assembleDebug
./gradlew test
./gradlew lint
```

Full setup, including wireless adb, is in [docs/dev-setup.md](docs/dev-setup.md).

## Credits

- **[m4mmon/canon_zoemini2](https://github.com/m4mmon/canon_zoemini2)** (MIT). KoboldPress's printer support is built on m4mmon's reverse-engineered [Zoemini 2 / Ivy 2 protocol description](https://github.com/m4mmon/canon_zoemini2/blob/main/protocol.md), tested on a real Zoemini 2. The Kotlin protocol code is a port of their Python implementation, and their emulator is what we use to test printing without wasting paper. Thank you!
- [dtgreene/ivy2](https://github.com/dtgreene/ivy2): the original reverse engineering of the protocol.

See [NOTICE](NOTICE).

## Disclaimer

KoboldPress is not affiliated with, endorsed by, or sponsored by Canon.

Canon, Zoemini and Ivy are trademarks of Canon Inc. ZINK is a trademark of ZINK Holdings LLC. All other names belong to their respective owners.

## License

MIT. See [LICENSE](LICENSE).

Author: Jakub Heger (Waffelo)
