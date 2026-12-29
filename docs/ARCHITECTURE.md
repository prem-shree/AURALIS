# Architecture

```mermaid
flowchart TD
    app[":app<br/>screens, engine, service, tile, widget"] --> ds[":designsystem<br/>theme, icons, components"]
    app --> bt[":bluetooth<br/>L2CAP socket, LE scan, presence"]
    bt --> dev[":device<br/>session, reconnection, battery, automations"]
    dev --> proto[":protocol<br/>bytes in, typed messages out"]
    bridge[":bridge<br/>optional, rooted phones only"]
```

| Module | Android? | Responsibility |
| --- | --- | --- |
| `:protocol` | no | Encodes and decodes frames. No state, no I/O. |
| `:device` | no | `AacpSession` runs one conversation, `AccessoryLink` keeps one open. `BatteryBook`, `FeatureResolver`, `CaseWatcher`, and the automations. Everything runs on virtual time in tests. |
| `:bluetooth` | yes | `L2capTransport`, `ProximityScanner`, `CaseScan`, `PresenceMonitor`, `AudioConnector`, `CompanionLink`, `Compatibility`. |
| `:designsystem` | yes | Tokens, fonts, icons, and components that know nothing about AirPods, except for the renders. |
| `:app` | yes | `AccessoryEngine` joins the above into one `StateFlow<AccessoryState>`. Screens are stateless functions of it. |
| `:bridge` | yes | Separate APK. See [COMPATIBILITY.md](COMPATIBILITY.md). |

## Decisions

**A write is not a result.** `AacpSession` treats a setting as changed only when the accessory reports the new value.
`SettingState` has a case for every other outcome, and the interface shows each of them:

| State | Meaning | Shown as |
| --- | --- | --- |
| `Confirmed` | reported by the accessory in this session | plain value |
| `Pending` | sent, answer outstanding (up to 2 s, one retry) | running dashed frame, "Waiting for your AirPods to confirm" |
| `Waiting` | held back until a bud is worn, because the buds ignore it before | "Will be sent when you put a bud in" |
| `Unconfirmed` | no usable answer, or a setting that is never reported | said in words |
| `Refused` | the accessory kept its value twice | falls back to the real value |
| `Remembered` | from an earlier connection | "As last set from this phone" |

**One owner for mutable state.** A session is an actor: frames, requests and timers go through one queue. The engine runs
on a dispatcher that executes one thing at a time.

**The engine outlives the screens.** It starts with the process. The foreground service only tells Android that the
process is needed while the AirPods are connected.

**No dependency injection framework.** `AppGraph` is about 20 constructor calls. Tests replace the radio by passing another
`Surroundings`.

**No internet permission.** Reports leave the app only through the share, copy and save actions.

**`targetSdk` 36, `compileSdk` 37.1.** Apps that target 37 may not change the volume from a service that was started in the
background, which Conversation Awareness needs.

**Hidden API, kept narrow.** Android has no public call for a classic L2CAP channel. `unlock.cpp` exempts three Bluetooth
classes, for this process only.

**An opened case is a report, a connection is not.** `CaseWatcher` turns lid bits into one `LID_OPENED` per opening. When the
AirPods connect without such a report, the cause is `CONNECTED`, and the popup says "Noticed by its connection".

**Vibration has one door.** Everything goes through `Haptics` in `:designsystem`. The setting closes that door, including the
feedback of library components. It uses Android's own effects, so the system setting for touch feedback applies and no
vibration permission is needed.

**The pager owns the current section.** The bar draws its highlight at `Navigator.position` and the pages are the pager's, so
tapping and swiping cannot disagree. Pages ask for almost twice the usual distance before a drag counts, while sliders and
lists on them keep the normal one and therefore win. A page out of sight has a paused lifecycle, and its animation stops.

## Path of an opened case

A bud in the case broadcasts "lid open" → while the AirPods are away, Android listens with a filter for exactly these bits
(`CaseScan`) and starts the app through `CaseScanReceiver` → `BroadcastMatcher` decides whether they are the user's →
`CaseWatcher` decides whether this is a new opening → `PopupPresenter` decides whether to interrupt:

| Situation | Result |
| --- | --- |
| Popup switched off, phone locked or screen off | nothing yet; asked again while the case stays open |
| Popup already open, or during a call | dropped |
| Auralis on screen, or registered as companion app | popup |
| Otherwise | notification that opens the popup |

The popup is an activity, not an overlay, so it needs no permission to draw over other apps. If Android refuses to open it,
the notification follows 2.5 seconds later.

## Path of a tap

`GlyphSelector` → `Actions.request` → `AccessoryEngine` → `AccessoryLink` → `AacpSession` writes the frame and sets `Pending` →
the AirPods answer after about a second → `Setting.decode` → `Confirmed` → `AccessoryState` → the frame becomes solid and
the phone gives a short haptic tick.
