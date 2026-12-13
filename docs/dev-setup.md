# Developer setup

Linux, command line only (no Android Studio).

## JDK

The Kotlin toolchain needs **JDK 17**. Newer default JDKs (for example 25) are too new. Point `JAVA_HOME` at any JDK 17:

```
export JAVA_HOME=/opt/openjdk-bin-17   # path on the dev box; use your own
java -version
```

## Android SDK

Install the command-line tools into `~/Android/Sdk/cmdline-tools/latest/`, then:

```
export ANDROID_HOME=~/Android/Sdk
export PATH=$PATH:$ANDROID_HOME/platform-tools
sdkmanager "platform-tools" "platforms;android-37.2" "build-tools;37.0.0"
sdkmanager --licenses
```

Create `local.properties` in the project root (it is git-ignored):

```
sdk.dir=/home/<you>/Android/Sdk
```

The Gradle wrapper (9.9.4) downloads Gradle itself. minSdk is 31, targetSdk 37, application id `net.waffelo.koboldpress`.

## Wireless debugging

1. On the phone: Developer options, Wireless debugging, on.
2. Tap "Pair device with pairing code", then run `adb pair <ip>:<pair-port>` and enter the code.
3. Run `adb connect <ip>:<port>` using the port shown on the main Wireless debugging screen.
4. Check with `adb devices`.

## Build and run

```
./gradlew assembleDebug
./gradlew installDebug && adb shell am start -n net.waffelo.koboldpress/.MainActivity
./gradlew test
./gradlew lint
```

Static checks (task names may change):

```
./gradlew detekt ktlintCheck checkNoProprietaryDeps verifyNoAndroidImports
```

Logs:

```
adb logcat --pid=$(adb shell pidof net.waffelo.koboldpress)
```

## Rules to remember

- Never print to the real printer without the owner's say-so (each print uses a paid ZINK sheet).
- `protocol/` and `document/` stay pure Kotlin, with no `android.*` imports.
