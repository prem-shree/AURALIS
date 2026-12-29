# Protocol notes

Written for Auralis from the research of others: [LibrePods](https://github.com/librepods-org/librepods) (its documents are
kept in [opcodes.md](opcodes.md), [control_commands.md](control_commands.md), [device-info.md](device-info.md) and
`AAP Definitions.md`) and [CAPod](https://github.com/d4rken-org/capod). Only behaviour that shaped the code is listed.

## Control channel

- Classic L2CAP, channel `0x1001`, service `74ec2172-0bad-4d01-8f77-997b2be0722a`. One frame per read.
- Message: `04 00 04 00`, opcode (LE16), payload.
- Opening: connect frame, source features, notification subscription, key request, 80 ms apart. Never send the connect frame
  on an open session, it drops the link.
- Settings cannot be read. The AirPods push most of them on connect and on change. The mode cycle (`0x1A`), "allow off"
  (`0x34`) and gesture claims (`0x39`) are never reported.
- A mode change is echoed after 0.8 to 1.1 s. A refusal echoes the old mode after 25 to 270 ms. AirPods Pro 3 sometimes
  answer with a third mode although they switched.
- Without a bud in an ear many commands are ignored.

| Control | Id | Value |
| --- | --- | --- |
| Listening mode | `0x0D` | 1 off, 2 cancellation, 3 transparency, 4 adaptive |
| Mode cycle | `0x1A` | bits: 1 off, 2 cancellation, 4 transparency, 8 adaptive |
| Adaptive balance | `0x2E` | 0 to 100, see below |
| Call controls | `0x24` | `20 03` once mutes, `20 02` once hangs up; the `21` form is ignored |
| Hold duration | `0x18` | 0 default, 1 shorter, 2 shortest |
| Booleans | | 1 on, 2 off |

**To be checked on hardware:** the direction of the adaptive balance. LibrePods' captures of Apple's packets say 0 lets the
most sound in; CAPod documents the opposite.

## Conversation awareness

Status 1, 2 start; 5 resumes; 3, 4, 7, 11 wind down; 6, 8, 9 end. Nothing is sent while the wearer keeps talking, and the end
is occasionally lost. Auralis therefore restores the volume 4 s after a wind-down and after 120 s at the latest.

## Head motion

Sensor bus (`0x17`), 25 Hz. The service id is learned from a directory the AirPods publish; 16 is the common value. A gesture
is four alternating swings of at least 0.85 rad/s, each 80 to 600 ms apart, 1.35 times stronger than the other axis.

## Broadcasts

Manufacturer `0x004C`, type `0x07`. Sub-type `01` is the buds' status: model, levels rounded to 10 %, wearing, lid, and an
encrypted block with exact levels. Sub-type `06` comes from the case and is fully encrypted. The keys arrive over the control
channel once per session.

### Lid

| Byte | Bits | Meaning |
| --- | --- | --- |
| 5, status | `0x20` | the left bud is primary |
| | `0x40` | the sending bud is in the case |
| | `0x10`, `0x04` | one bud, both buds in the case |
| 8, lid | `0x08` | 0 open, 1 shut |

The buds report the lid, not the case, so an empty case is silent. A bud outside keeps repeating the last value it saw; the bit
only counts together with `0x40` or `0x04`. The low three bits of byte 8 are said to count openings, but not reliably, and are
ignored. After the lid is shut the broadcasts end within seconds. Auralis therefore ends an opening on "shut" or after 30
seconds of silence.
