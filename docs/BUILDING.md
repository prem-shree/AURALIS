# Building and installing

## Requirements

- JDK 21
- Android SDK with platform 37.1, NDK 30.0.14904198 and CMake 3.31.6. Android Studio installs them on first sync; on the
  command line: `sdkmanager "platforms;android-37.1" "ndk;30.0.14904198" "cmake;3.31.6"`
- `local.properties` with `sdk.dir=/path/to/sdk`, or the `ANDROID_HOME` variable

## Build

| Goal | Command |
| --- | --- |
| Debug APK | `./gradlew :app:assembleDebug` |
| Release APK | `./gradlew :app:assembleRelease` |
| Tests | `./gradlew :protocol:test :device:test :bluetooth:testDebugUnitTest :app:testDebugUnitTest` |
| Test on a connected phone or emulator, no AirPods needed | `./gradlew :bluetooth:connectedDebugAndroidTest` |
| Lint | `./gradlew :app:lintDebug :bluetooth:lintDebug :designsystem:lintDebug` |
| Pictures of all screens | `./gradlew :app:testDebugUnitTest -Pscreenshots --tests '*ScreenshotTest*'` |
| Optional root module | `./gradlew :bridge:assembleRelease` |

APKs appear in `app/build/outputs/apk/`. Add `--offline` once everything has been downloaded.

## Signing a release

Create a key once and keep it safe. Android only installs an update that is signed with the same key.

```bash
keytool -genkeypair -keystore auralis-release.jks -storetype PKCS12 -alias auralis -keyalg RSA -keysize 4096 -validity 10950
```

Then create `keystore.properties` in the project root. Git ignores both files.

```properties
storeFile=auralis-release.jks
storePassword=...
keyAlias=auralis
keyPassword=...
```

The variables `AURALIS_STORE_FILE`, `AURALIS_STORE_PASSWORD`, `AURALIS_KEY_ALIAS` and `AURALIS_KEY_PASSWORD` work too. Without
a key, Gradle builds `app-release-unsigned.apk`, which Android will not install.

## Install

1. Pair the AirPods in Android's Bluetooth settings.
2. Copy `releases/Auralis-release.apk` to the phone and open it. Allow the file manager to install apps when asked.
3. Close other AirPods apps such as LibrePods or CAPod. Only one can use the control channel.
4. Open Auralis and follow the setup.

Or over USB:

```bash
adb install releases/Auralis-release.apk
```

The debug version has its own application id (`app.auralis.companion.debug`) and can be installed next to the release. Do not run both
at the same time.
