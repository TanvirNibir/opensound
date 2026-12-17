# Step 5 — Domain

Status: **done** (2026-12-17), no hardware test in this step

## What was built

`core/domain` (new module, commonMain only):

- **`NoiseMode`** (`Off`, `Anc`, `Ambient(level)`):
  - `DeviceState.noiseMode` reads it from the wire `NoiseControl`.
  - `toNoiseControl` writes it back. Off and ANC keep the last ambient mode and level, like Sony's `nc-off` capture (`01 00 01 01 14`).
- **`DeviceProfile`** (model, hasAnc, ambientLevels, eqValueCount, eqValueRange, hasHeadTracking):
  - `ULT900N` uses values only from the protocol doc and captures.
  - `forModel` returns null for unsupported models.
  - `DeviceState.profile` gives the profile of the connected model.
- **`Headset`** wraps `DeviceSession`:
  - `state`, `setNoiseMode`, `previewAmbientLevel` (non-final drag value, as captured), `setEqPreset` and `setCustomEq`.
  - Each returns `DeviceError?`.
  - Values outside the profile, or preset ids the headset didn't list, are programming errors (`require`), because the UI offers only what the profile allows.
- **`DeviceError.UnsupportedModel`** is added, so an unknown model isn't reported as "not connected".

## Changes to PLAN.md

- **One `Headset` class instead of four use-case classes.** ObserveDevice and GetDeviceInfo would only forward `session.state`, so they're `state` plus the `noiseMode`/`profile` extensions. The real logic, mapping modes to wire bytes and validating against the profile, lives in `Headset`.
- **DataStore moves to the step that first reads it.** Last device goes to Step 6 (device picker); saved EQ presets go to Step 7. Storing values nothing reads yet would be guesswork.
- **No Koin yet.** The object graph is three objects, wired by hand in the app. Add DI when manual wiring starts to hurt.

## Review

A fresh reviewer confirmed the noise-mode mapping and profile values against the captures, and found four issues, all fixed:

1. **Crash right after connecting.** A preset tap before the preset list arrived hit `require` and crashed the app. It now returns the new `DeviceError.NotReady`.
2. **Invented bytes.** With noise state not yet known, a fallback sent bytes that were never captured. It now returns `NotReady` instead.
3. **Stale values after reconnect.** The previous link's model, noise and presets survived a reconnect. `DeviceSession` now starts each link with a fresh `DeviceState`.
4. **Weak preview test.** The test couldn't catch a wrong preview flag. It now asserts the exact sent payload `68 17 00 01 01 01 05`.

### Sourcery (PR #9)

Fixed:

- **Queued noise changes built from stale state.** Noise changes are now serialized in `Headset`, so each one is built from the state its predecessor's ACK left.
- **`NotConnected` during startup.** While connected but the model is still unknown, calls now return `NotReady`.
- **EQ list could change after the check.** The custom EQ values are snapshotted before validation.
- **Ambient test didn't check the level.** It now asserts the level the fake headset received.
- **PLAN.md still promised the deferred work.** Step 5 in PLAN.md is updated.
- **Profile fields had no KDoc.** Added.

Declined:

- **"Drop a queued command when its caller is cancelled."** A control tap is fire-and-forget. A command that's already queued still reaches the headset, and `DeviceState` shows the result.
- **"App bypasses `Headset`."** The debug screen is temporary. Step 6's home screen uses `Headset`.
- **"Out-of-range ambient level from the headset."** All captures report 1–20, and Step 6's slider clamps to the profile range.
- **"Use cases and Koin missing."** This is a deliberate deviation, listed above.
- **"`UnsupportedModel` in the device-layer error type."** One error type is simpler for callers. The device layer just never returns it.

## Tests

`HeadsetTest` (7, FakeHeadset + FakeTransport + DeviceSession):

- noise mode round trip, with Off/ANC keeping the ambient level
- mode read on connect and after the physical button
- profile lookup
- out-of-profile values rejected
- EQ preset and custom reach the headset and update state
- unknown model → `UnsupportedModel`
- before connect → `NotConnected`

## Done when

- [x] Use case tests pass.
- [x] No platform import in `core/domain`: the module has only `commonMain`, so the compiler forbids `android.*`/`java.*` imports.
