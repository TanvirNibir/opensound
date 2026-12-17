# WH-ULT900N control protocol (as captured)

Everything here comes from one capture of Sony Sound Connect controlling a WH-ULT900N (firmware 2.1.0) on 2026-12-17. See [captures/README.md](captures/README.md). Each claim names its evidence. **Observed** means it was seen in the capture and lines up with an action the owner performed. **Open** means it hasn't been confirmed; don't build on it until it is.

## Transport

| Fact | Value | Evidence |
| --- | --- | --- |
| Link | Classic Bluetooth RFCOMM | capture |
| Service UUID | `956c7b26-d49a-4ba8-b03f-b17d393cb6e2` | SDP record in the capture, RFCOMM server channel 18 |
| RFCOMM server channel | 18 (DLCI 36) | SDP record; all Sony frames are on DLCI 36 |

Other channels in the capture belong to other services (hands-free on DLCI 9, two unrelated services on DLCIs 38 and 46) and are ignored.

## Framing

```
3e | type | seq | length (4 bytes, big-endian) | payload | checksum | 3c
```

| Field | Rule | Evidence |
| --- | --- | --- |
| Start / end | `0x3e` / `0x3c` | all 656 frames |
| Checksum | sum of `type` … last payload byte, mod 256 | holds for 656/656 frames |
| Escaping | inside a frame, `0x3c 0x3d 0x3e` are sent as `0x3d` followed by the byte with bit 4 cleared (`0x2c 0x2d 0x2e`) | 21 escaped bytes; checksums only hold with this rule |
| Types | `0x0c` data, `0x0e` data (second command set, not needed for MVP), `0x01` ACK | all frames |
| Sequence | data frames alternate `seq` 0/1 per direction; the ACK carries `1 − seq` of the frame it acknowledges and has an empty payload | e.g. first two frames of `connect.txt` |
| Several frames in one RFCOMM packet | happens (ACK + next command) | 4th frame line of `connect.txt` |

## Commands (type `0x0c`, first payload byte = command)

Payloads are shown without the frame wrapper.

| Command → reply | Example | Meaning (observed) | Fixture |
| --- | --- | --- | --- |
| `00 00` → `01 00 …` | `01 00 03 00 20 02 00 00` | Connect handshake. Reply fields open. | connect |
| `02 00` → `03 00 …` | `03 00 20 11 "00:00:00:00:00:00"` | Reply holds the headset's Bluetooth address as ASCII (redacted in fixture) | connect |
| `04 01` → `05 01 len "ULT WEAR"` | `05 01 08 554c54…` | Model name | connect |
| `04 02` → `05 02 len "2.1.0"` | `05 02 05 322e312e30` | Firmware version | connect |
| `04 03` → `05 03 11 01` | | Open (series / colour?) | connect |
| `22 00` → `23 00 5a 00` | | Battery: `0x5a` = 90 %. Trailing byte open (charging flag?) | battery |
| `66 17` → `67 17 a b c d lvl` | `67 17 01 01 01 01 14` | Read noise control state (same layout as `68`) | read-state |
| `68 17 a b c d lvl` | see below | Set noise control (phone → headset); headset ACKs. A `69` notification *may* follow but isn't guaranteed: only 5 of 44 final sets in ambient-level.txt got one. Don't wait for it. | anc-on, ambient-on, ambient-level, nc-off |
| `69 17 a b c d lvl` | | Noise control changed (headset → phone), also after the physical button | anc-on, nc-button |
| `50 03 01` → `51 03 06 15 0a 0c (id 00)×12` | `51 03 … 00 00 10 00 11 00 … a2 00` | EQ preset ids the headset supports: `00 10 11 12 13 14 15 16 17 a0 a1 a2` (count `0x0c`; `06 15 0a` open) | eq-preset-list |
| `56 03` → `57 03 …` | `57 03 13 02 06 01 07 09 07 05 02` | Read EQ. Fields open. | read-state |
| `5a 03` → `5b 03 …` | `… 01 90 01 03 e8 01 09 c4 01 18 9c 01 3e 80` | EQ band centre frequencies, 16-bit big-endian: 400, 1000, 2500, 6300, 16000 Hz (5 bands) | read-state |
| `58 03 id 02 00` | `58 03 14 02 00` | Select EQ preset `id` | eq-presets |
| `59 03 id 02 06 v0…v5` | `59 03 14 02 06 0a 10 0e 0c 0d 09` | EQ changed: preset `id` and 6 values, `0x0a` = 0 (all `0x0a` for preset `00`) | eq-presets |
| `58 03 00 02 06 v0…v5` | `… 0a 0a 0a 08 0a 0a` | Set custom EQ values; the `59` reply reports preset `a0` and echoes byte 3 | eq-custom |

### Noise control fields (`68`/`69`/`67`, after `17`)

| Action | Bytes `a b c d lvl` |
| --- | --- |
| ANC on | `01 01 00 01 14` |
| Ambient on | `01 01 01 01 14` |
| Ambient level while dragging | `00 01 01 01 lvl` (`a = 00`), final value sent with `a = 01` |
| NC off | `01 00 01 01 14` |
| Physical NC button (headset → phone) | `01 01 00 01 14` (ANC on) |

Observed: `a` = 0 while dragging / 1 final; `b` = 1 on / 0 off; `c` = 0 ANC / 1 ambient; `lvl` = ambient level 1–20 (`0x01`–`0x14`). `d` is always `01` (open).

### EQ preset ids

The headset lists 12 ids (`eq-preset-list`). The owner tapped `14 15 16 17 a0 a1 a2 00` in that order. The first four match the owner's preset names in tap order:

| id | Name | Evidence |
| --- | --- | --- |
| `14` | Bright | tap order + owner |
| `15` | Excited | tap order + owner |
| `16` | Mellow | tap order + owner |
| `17` | Relaxed | tap order + owner |
| `00` | open (all values `0x0a`, likely Off) | |
| `10 11 12 13 a0 a1 a2` | open | owner listed Vocal, Treble Boost, Custom, but 4 ids followed Relaxed |

**Open:** the remaining names, and which of `v0…v5` is Clear Bass versus the five bands. The owner moved Clear Bass and one band down and then up. The capture shows `v3` going `0a → 08 → 13`, and byte 3 of `58 03 00 …` going `02 → 01`.

## Open questions

1. Names for preset ids `00 10 11 12 13 a0 a1 a2`.
2. Map `v0…v5` to Clear Bass + 400…16000 Hz.

Questions 1–2 get settled in Step 3. Its debug screen sends only the `58 03 id 02 00` command already seen in the capture, with ids the headset itself lists, and the owner reads what Sony Sound Connect then shows. Re-capturing isn't reliable on this phone, which logs only about 30 s of headset traffic after connecting (seen 2026-12-17).
3. Meaning of the handshake reply `01 00 03 00 20 02 00 00` (protocol version?).
4. Noise control byte `d` (always `01`; wind-noise or voice-passthrough flag?).
5. Battery trailing byte.
6. Type `0x0e` commands (device list, settings). Not needed for MVP.
