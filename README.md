# Auralis

A companion app for AirPods on Android, built for the AirPods 4 with ANC. No account, no internet permission, no root required.

| Case opened | Connected, one bud out | Home | Noise control |
| --- | --- | --- | --- |
| ![The case opens, the AirPods connect, and both buds are taken out](docs/images/popup-animation.webp) | ![Popup with one bud beside the case](docs/images/popup-connected.webp) | ![Home](docs/images/home-dark.webp) | ![Noise control](docs/images/noise-dark.webp) |

| Swiping to the next section | Controls | Head gesture practice | Light theme |
| --- | --- | --- | --- |
| ![Two sections side by side, the bar's highlight between them](docs/images/swiping.webp) | ![Controls](docs/images/controls-dark.webp) | ![Head gesture practice](docs/images/practice.webp) | ![Light theme](docs/images/home-light.webp) |

*Screens rendered with a simulated accessory.*

- Off, transparency, adaptive and cancellation, shown as set only once the AirPods confirm it
- Battery of both buds and the case, with the age of every reading
- A popup when the case is opened next to the phone, with battery, connection and a button to connect
- Ear detection, conversation awareness, head gestures for calls
- Own actions for every kind of press, per side
- Press and hold, call controls, press speed, microphone, tone volume, renaming
- Notification, quick settings tile, widget
- Sections side by side: tap the bar or swipe. Haptic feedback that can be switched off.
- Diagnostics with troubleshooting and a report that contains no names, addresses or serial numbers

## Status

Version 1.1.0. **Not yet tried with real AirPods.** Everything is covered by automated tests against a simulated accessory
modelled on published captures. The release starts on Android 15 and 17 in the emulator, where the popup was also triggered through a
virtual radio. [FEATURE_MATRIX.md](FEATURE_MATRIX.md) lists what that does and does not prove.

## Will it work on my phone?

| Android | What to expect |
| --- | --- |
| 17 | Everything |
| 16 | Depends on manufacturer and updates |
| 10 to 15 | Battery and ear detection. Listening modes and settings need root. |

Details: [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md)

## Install

Pair your AirPods in Bluetooth settings, copy [`releases/Auralis-release.apk`](releases) to the phone and open it.
[docs/BUILDING.md](docs/BUILDING.md) covers this and building from source.

## Documentation

[Architecture](docs/ARCHITECTURE.md) · [Protocol](docs/PROTOCOL.md) · [Compatibility](docs/COMPATIBILITY.md) ·
[Development log](DEVELOPMENT_LOG.md) · [To do](TODO.md)

## Licence and credits

GPL-3.0, see [LICENSE](LICENSE). Auralis is a fork of [LibrePods](https://github.com/librepods-org/librepods) and would not exist
without its research into the protocol; it also builds on findings of [CAPod](https://github.com/d4rken-org/capod). Neither project is
involved in or responsible for Auralis. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) and the
[original LibrePods readme](docs/upstream/LIBREPODS_README.md).

Not affiliated with, endorsed or sponsored by Apple Inc. AirPods is a trademark of Apple Inc.
