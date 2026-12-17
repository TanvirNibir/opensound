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
