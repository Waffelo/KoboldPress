<p align="center">
  <img src="docs/images/KoboldPress-Mascot.png" alt="KoboldPress" width="420">
</p>

# KoboldPress

An open-source Android app for designing and printing photos, collages, round stickers and labels on the **Canon Zoemini 2 / Canon Ivy 2 (PV-223)** ZINK pocket printer over Bluetooth. No Canon app and no account needed.

## Status

**Early development. Nothing prints yet.** The project is at milestone M0 (project setup): the Gradle build, module layout and an empty themed app exist, and no features are implemented.

## Planned features

- **Print**: one photo on a full 2x3" sheet (fill or fit).
- **Collage**: templates or a blank canvas, with an editor for moving, resizing, cropping and layering photos and text.
- **Round sticker**: two 33 mm circles for Canon's pre-cut sticker paper, with curved text.
- **Label maker**: several labels per sheet with auto-fit text, icons, QR codes and Code 128 barcodes.
- Import via the system photo and file pickers, share to the app and paste.
- Print queue, print history and a paper counter.
- Material 3 Expressive UI with dynamic colors; English, Czech, Slovak, German and Russian.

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
