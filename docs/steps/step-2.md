# Step 2 — Commands and FakeHeadset

Status: **done** (2026-12-17)

## What was built

`core/protocol` (commonMain):

- `Command`: `Init`, `GetModelName`, `GetFirmwareVersion`, `GetBattery`, `GetNoiseControl`, `SetNoiseControl(state, final)`, `GetEqPresets`, `GetEq`, `GetEqBands`, `SetEqPreset(id)`, `SetCustomEq(values)`. Each builds the exact payload seen in the capture. Every byte is a named constant pointing at `docs/protocol-ult900n.md`.
- `Event.parse(payload)`: `InitDone`, `ModelName`, `FirmwareVersion`, `Battery`, `NoiseControlChanged(state, final)` (reply and notification), `EqPresets`, `EqChanged` (reply and notification), `EqBands`. Ids we don't use yet come back as `Unknown`, and known ids with a bad length as `Malformed`. It never throws.
- `NoiseControl(enabled, ambient, ambientLevel)` mirrors the wire bytes. When noise control is off, the headset still keeps the last mode and level (nc-off capture), so they aren't merged into one enum here. The UI maps them later.

`commonTest`:

- `FakeHeadset`: ACKs every data frame (seq = 1 − received), replies using the captured layouts, sends `69` notifications on a final noise change, simulates the physical NC button, and goes silent when `responding = false` (for timeouts).

## Fields deliberately left raw (open in the protocol doc)

- EQ values stay as wire bytes (`0x0a` = 0), with no dB conversion and no Clear Bass/band names. Step 3's debug screen settles the mapping.
- The handshake reply fields, battery trailing byte, noise byte `d` (always sent as `01`, as captured) and EQ byte 3 (sent as `02`, as captured).

## Changes to PLAN.md

- **FakeHeadset doesn't simulate disconnects yet.** There's no transport to disconnect until Step 3/4, so disconnect simulation moves to `FakeTransport` in Step 4, which tests "disconnect mid-command".

## Tests

- `CommandEventTest`: every command's encode compared with its captured payload, every reply and notification parsed from its captured payload, plus malformed/unknown cases.
- `FakeHeadsetConversationTest`: a scripted session (init, model, firmware, battery, presets, bands, ANC, ambient drag + final, preset, custom EQ), checking exactly one ACK with the right seq per command. Also the physical-button notification and a silent headset.
- Sanity check: moving one byte offset (`NOISE_AMBIENT_AT`) makes 3 tests fail.

## Done when

- [x] Every command has an encode test and a parse test.
- [x] FakeHeadset passes a scripted conversation test.
- [x] `./gradlew build` green, no new warnings.

## You test

Nothing on hardware. Step 3 is the first step that talks to the headphones.
