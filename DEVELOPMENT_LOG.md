# Development log

## 29 December 2026: version 1.0.0

### 1. Research

- Studied LibrePods (main and `android/rewrite`) and CAPod, their open issues, and Apple's documentation for AirPods 4 (ANC).
- Central finding: whether a phone can open the control channel depends on Android, not on the app. Android 17 can, 16 sometimes,
  older versions cannot without root. This decided the design: battery and ear detection also work through broadcasts, and a phone
  that cannot open the channel is told so instead of being shown dead controls.
- Contradiction found: LibrePods and CAPod disagree on the direction of the adaptive balance. LibrePods' captures were followed.

### 2. Foundation

- New Gradle project with six modules next to the untouched LibrePods sources.
- Compose 1.13 needs `compileSdk` 37.1; `targetSdk` stays at 36 so that Conversation Awareness may change the volume.
- Design: cool ink, one amber accent, dot patterns instead of colour coding, own icons, own renders made with Blender.

### 3. Bluetooth

- Protocol module tested against captured frames, including truncated and random input.
- Session engine with verified settings, L2CAP transport, broadcasts, presence, audio connect.
- The hidden socket methods were checked against the real framework classes of Android 10, 12, 13, 14, 15, 16 (by test) and 17 (by
  inspection).

### 4 and 5. Features and interface

- All six sections, setup, notification, tile, widget, diagnostics.

### 6. Advanced

- `:bridge` for rooted phones. Left out on purpose: spoofing Apple's vendor id, which no Auralis feature needs, and writing into the
  Bluetooth stack's memory for some Qualcomm phones, which risks its stability.

### 7. Hardening: bugs found and fixed

| Found by | Problem |
| --- | --- |
| Test | Keys alone counted as "connected" although the subscription had been lost |
| Test | A report arriving while a change was waiting hid that change |
| Test | The log showed internal names instead of setting names |
| Lint | Crash on Android 10 when listing paired devices |
| Review | The wake-up receiver was closed to the Bluetooth process and would never have been called |
| Review | Setup got stuck on Android 10 and 11 with location switched off |
| Review | "Disconnect" would have left calls connected before Android 17 |
| Screenshot | Clipped labels, dots shining through dimmed buds |

Found in the tests themselves: AndroidX keeps the first `Application` in a static view model factory, so later UI tests talked to an
earlier test's app. The activity now creates its view model explicitly.

### 8. Verification

On the emulators (software emulation, no Bluetooth accessory):

| Check | Android 15 | Android 17 |
| --- | --- | --- |
| Release APK installs and starts | yes | yes |
| Update over the previous build | yes | not tried |
| Setup with Android's permission dialogue | yes | first screen only |
| Home and diagnostics with stored data (debug build) | yes | not tried |
| Hidden socket methods: blocked without, reachable with the unlock helper, both socket types created | yes | yes |
| "Connect" reaches Android's media service from an ordinary app | yes, declined because the test address is no audio device | not tried |

The parser of `:bridge` was run on a PC with AddressSanitizer against an ARM64 library and 6,000 damaged copies of it.

### Not done

- Nothing has been tried with real AirPods or on a real phone. See [TODO.md](TODO.md) for the first steps.
