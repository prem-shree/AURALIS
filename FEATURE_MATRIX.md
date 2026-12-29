# Feature matrix

For AirPods 4 (ANC). Last updated 29 December 2026.

**Tested** means automated tests against a simulated accessory. **Hardware** means real AirPods on a real phone.
No feature has been validated on hardware yet. The popup for an opened case was also tried in an emulator whose virtual radio broadcast the
documented bytes; see the [development log](DEVELOPMENT_LOG.md).

## 1. Implemented

| Feature | How | Tested | Hardware |
| --- | --- | --- | --- |
| Finding and connecting | paired devices, Android 17's companion API, media profile before that | yes | not yet |
| Control channel, reconnection | classic L2CAP, growing pauses, stops where it never worked | yes | not yet |
| Battery left, right, case, charging | control channel, then exact broadcast, then rounded broadcast; age is shown | yes | not yet |
| Off, transparency, adaptive, cancellation | sent, then confirmed by the AirPods' own report | yes | not yet |
| Adaptive balance | same; direction to be checked | yes | not yet |
| Cancellation with one AirPod | same | yes | not yet |
| Conversation awareness | the AirPods detect speech, the phone lowers the volume or pauses | yes | not yet |
| Ear detection with pause and resume | control channel, or broadcasts without it | yes | not yet |
| Press and hold, modes to step through | stored in the AirPods; the modes are never confirmed by them | yes | not yet |
| Own actions per press and side | claimed by the phone, released during calls | yes | not yet |
| Call controls, press speed, hold duration | stored in the AirPods | yes | not yet |
| Head gestures for calls, sensitivity, practice view | motion stream at 25 Hz, only while a call rings | yes, synthetic motion | not yet |
| Microphone side, tone volume | stored in the AirPods | yes | not yet |
| Rename | AirPods, and Android's list once registered as companion app | yes | not yet |
| Model, firmware, serial numbers | pushed on connect | yes | not yet |
| Popup when the case is opened | a bud reports the open lid; a system scan notices it while the app is not running | yes, also by virtual radio | not yet |
| Popup when the AirPods connect | inferred from the connection and labelled as such | yes | not yet |
| Haptic feedback, one switch for all of it | Android's own effects | yes | not yet |
| Notification, quick settings tile, widget, low battery warning | | partly | not yet |

## 2. Experimental

| Feature | Why |
| --- | --- |
| Personalized volume | The AirPods store the switch. How much they do without an Apple device is not established. |
| Pause when falling asleep | Appears when the firmware reports it. |
| Equalizer | Appears when the firmware reports it. |

## 3. Needs root

| Feature | Why |
| --- | --- |
| Head-tracked spatial audio | Android's spatializer only takes head tracking from system components. |

## 4. Needs Xposed

| Feature | Why |
| --- | --- |
| Control channel on Android without the fix | `:bridge`, optional. Its parser is tested on a PC; the module has never run on a phone. |
| Case sounds, automatic device switching | The AirPods only answer phones that identify as Apple devices. Not implemented. |

## 5. Needs more research

| Feature | Why |
| --- | --- |
| Studio-quality recording | The audio format is not documented. |

## 6. Not available

| Feature | Why |
| --- | --- |
| Find My | Needs Apple's servers and an Apple account. |
| Firmware updates | Only delivered by Apple devices. |
| Volume swipe, loud sound reduction, hearing test and aid, transparency tuning, charge limit, heart rate | Not part of this model. |

"Two-way audio" needs nothing from Auralis: Android handles the microphone and calls.
