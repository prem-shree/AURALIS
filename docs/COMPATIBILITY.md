# Compatibility

Researched in December 2026 from public reports. **Auralis itself has not been tried on any phone or with any AirPods
yet.** The tables describe where the *technique* works.

## Which phones

Listening modes and settings travel over a classic Bluetooth L2CAP channel. Most Android versions refuse to open it,
because the AirPods do not offer the retransmission mode the stack insists on. Google fixed this in March 2026
([issue 371713238](https://issuetracker.google.com/issues/371713238)).

| Android | Control channel without root | Battery, wearing, lid (broadcasts) |
| --- | --- | --- |
| 17 | works on every brand reported so far | works |
| 16 | depends on manufacturer and update | works |
| 10 to 15 | no working report | works |

Reports collected in [CAPod issue 538](https://github.com/d4rken-org/capod/issues/538):

- **Works on 17:** Pixel 10 Pro XL, Pixel 10a, GrapheneOS, Galaxy S23+ to S26 Ultra and Z Flip 6 (One UI 9), Razr Ultra 2025,
  Nothing Phone 4a Pro, vivo X Fold6, iQOO 15.
- **Works on 16:** Pixel 10 Pro XL (April 2026 or later), OnePlus 12 (OxygenOS 16.0.5), OnePlus 15 (16.0.10), Poco X7 Pro
  (HyperOS 3.1, after disabling `com.xiaomi.bluetooth`).
- **Does not work on 16:** Pixel 10a, GrapheneOS, Galaxy S24+/S24 Ultra/S25 Ultra (One UI 8.5), Fairphone 6, RedMagic Astra 2,
  Poco F7 Pro, Redmi Note 15 Pro 5G.

There is no API to ask in advance. Auralis tries, stops after five failures if it never worked on the phone, explains what
happened and remembers the Android build on which it did work. Only one app can hold the channel, so LibrePods, CAPod or a
manufacturer's own AirPods support can block it.

## Connection popup

| | Android 12 and later | Android 10 and 11 |
| --- | --- | --- |
| Case opened, Auralis on screen | yes | yes |
| Case opened, Auralis in the background or not running | yes | no: scan results in the background would require access to the location at all times |
| AirPods connect without a lid report | yes | yes |

- **Popup or notification:** Android lets an app open a window over others only for good reason. Being registered as companion app
  is one. Without it, Auralis shows a notification that opens the popup. Some manufacturers block background windows even
  then; the notification follows in that case too.
- **Whose case:** once the control channel has worked, the AirPods' key proves which case it is. On phones where the channel never opens,
  Auralis goes by model and distance, and the popup says "A case of this model opened nearby".
- **Delay:** the background scan is the power-saving kind and listens about a tenth of the time. Expect one to five seconds.
- **Not noticed:** an empty case (it is the buds that report the lid), closing and reopening within 30 seconds while Auralis is in the
  background, and anything between a Bluetooth restart and the next start of the app.

### Rooted phones

`:bridge` is a separate module for Xposed frameworks (libxposed API 101, ARM64). It makes one function of the Bluetooth
process accept the channel and changes nothing else. It has never run on a phone. Known limit: some Qualcomm stacks need
more than this ([LibrePods PR 872](https://github.com/librepods-org/librepods/pull/872)); that approach writes into the
stack's memory at a guessed position and was left out on purpose.

## AirPods 4 (ANC)

Model numbers A3055, A3056, A3057; broadcast id 0x201B. Sources: Apple's
[specifications](https://support.apple.com/en-us/121204) and the AirPods User Guide.

Has: noise cancellation, transparency, adaptive audio, off, conversation awareness, personalized volume, cancellation with
one bud, press speed, press and hold duration, call controls, microphone choice, ear detection, tone volume, head gestures,
sleep detection (newer firmware).

Does not have: volume swipe, loud sound reduction, hearing test, hearing aid, adjustable transparency, charge limit, heart
rate.

[FEATURE_MATRIX.md](../FEATURE_MATRIX.md) classifies all of them.
