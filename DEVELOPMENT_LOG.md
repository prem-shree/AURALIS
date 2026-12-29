# Development log

## 29 December 2026: version 1.1.0

Goal: make the app feel finished. Haptics, a popup when the case is opened, swiping between sections, and one layout for all screens.

### 1. What was there

- The broadcasts the app already read contain a lid bit, so an opened case can be known and does not have to be guessed. It only counts
  when the sender sits in the case; a bud outside repeats an old value.
- Gap: AirPods in a case are not connected, and the app only scanned while they were. Something had to listen while the app is not
  running, without a permanent service.
- Five screens each had their own spacing, some cards had titles and others did not, and dialogues did not match the rest.

### 2. Decisions

| Question | Decision | Instead of |
| --- | --- | --- |
| How to notice the case in the background | a system scan with a filter for the open-lid bits, delivered through a pending intent | a service that scans all the time |
| What to do when AirPods connect without a lid report | show the popup, but say how it was noticed | claiming that the case was opened |
| Popup window | transparent activity, allowed for registered companion apps | overlay, which needs a permission to draw over other apps |
| Where Android refuses the window | notification that opens the popup | nothing |
| Animated case | own renders, 18 frames of the lid and separate buds | a video, or Apple's pictures |
| Haptics | Android's predefined effects through the view | own vibration patterns, which would ignore the system setting |

### 3. Bugs found and fixed

| Found by | Problem |
| --- | --- |
| Screenshot | "Rounded to 10 % %" below battery levels, already in 1.0.0 |
| Review | Closing and opening the case within half a minute could have been swallowed |
| Review | Putting the buds back into the open case would have opened the popup |
| Review | A popup caused by the connection would have kept saying so after a bud reported the open lid |
| Review | When the AirPods' connection started the app, the reason for the start was forgotten before the audio was ready, and the popup would not have come |
| Review | AirPods Max have no lid, but the same bits in their broadcasts could have opened the popup |
| Test | The notification was sent before the battery levels had arrived |
| Test | The pager prepares the next section in advance, and its animation would have run unseen |
| Screenshot | On a phone held sideways the popup's button was cut off |
| Film of the popup | A bud rising from the open case had its head cut off along the edge of the lid |
| Emulator | Android delivers every match of the scan by itself. The receiver held each for a second and fell minutes behind, so a popup could have come long after the case was shut. Results are now dated by when the radio heard them |

### 4. Verification

**No real AirPods and no real phone were involved.** What was new this time: the emulator's radio can be fed. A virtual Bluetooth
controller, driven with standard HCI commands, broadcast the bytes AirPods 4 (ANC) are documented to send. They went through Android's
own Bluetooth stack, its scan filter and the system's rules for background starts, and nothing inside the app was replaced.

What the test systems needed: a finished setup written into the app's storage, because no AirPods can be paired there; the feature flag for
companion devices, which these slim system images lack; and longer system timeouts, because everything ran in software emulation, where
starting an app takes half a minute.

| Check | Android 15 | Android 17 |
| --- | --- | --- |
| Case opened, Auralis in the background, registered as companion app | popup over the launcher after 5 s | same, 6 s |
| Same, not registered | notification with the levels after 5 s | not tried |
| Same, the app's process killed before | Android starts it for the scan result; notification | not tried |
| Case opened, Auralis on screen | popup | not tried |
| Case left open for 40 s after the popup was closed | nothing further | not tried |
| Case shut while the popup is open | not tried | popup closes |
| Shut and opened again | notification again | popup again after 4 s |
| Closing the popup by cross, by dragging, by waiting | works | not tried |
| Release 1.1.0 over 1.0.0 | installs and starts | installs and starts |
| Update without opening the app | the scan is active again | not tried |
| Swiping, dragging and scrolling between sections | works | not tried |
| Haptics in Android's vibration log | one effect per touch; none with the app's switch off; "ignored for settings" with Android's touch feedback off | not tried |

Automated: 346 tests, 92 of them new, none failed. Another 19 only draw pictures on demand.

Not covered: verification of the case by key in the emulator (tested on a PC only), and everything in [TODO.md](TODO.md).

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
