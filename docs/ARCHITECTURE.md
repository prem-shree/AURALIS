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
| `:device` | no | `AacpSession` runs one conversation, `AccessoryLink` keeps one open. `BatteryBook`, `FeatureResolver`, and the automations. Everything runs on virtual time in tests. |
| `:bluetooth` | yes | `L2capTransport`, `ProximityScanner`, `PresenceMonitor`, `AudioConnector`, `CompanionLink`, `Compatibility`. |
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

## Path of a tap

`GlyphSelector` → `Actions.request` → `AccessoryEngine` → `AccessoryLink` → `AacpSession` writes the frame and sets `Pending` →
the AirPods answer after about a second → `Setting.decode` → `Confirmed` → `AccessoryState` → the frame becomes solid and
the phone gives a short haptic tick.
