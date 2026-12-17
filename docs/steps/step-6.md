# Step 6 — Android home screen

Status: **built** (2026-12-18), hardware test pending

## What was built

`app/android`:

- **`DevicePicker`** asks for the nearby-devices permission (API 31+), then lists paired devices. Shows an empty state when nothing is paired. The pick is remembered.
- **`HomeScreen`** has:
  - model header and battery
  - connection status: connecting, retrying after a lost link, or unsupported model
  - a noise segmented button (Noise cancelling / Ambient / Off)
  - an ambient-level slider (Ambient mode only)
  - the last command error
  - "Change headphones"
- **`HomeViewModel`**:
  - one `StateFlow<HomeUiState>` over `Headset.state`, plus `pick` / `forget` / `setNoiseMode` / `previewAmbientLevel`
  - reconnects to the saved headset on start
  - noise changes go through a conflated channel, so a fast slider drag sends the newest level, not every step behind slow ACKs
- **Theme:** Material 3, dynamic color on API 31+, follows system dark mode.
- **TalkBack:** every control has a text label. The slider has a description ("Ambient sound level") and a state ("7 of 20").
- **Removed:** the Step 3 debug screen. Its noise and battery checks are covered here; EQ comes in Step 7.

## Changes to PLAN.md

- **SharedPreferences instead of DataStore** for the last device: one string, read once at start. DataStore would add a dependency and async reads for no gain. Revisit if settings grow (Step 7 custom presets).
- **No Turbine.** The ViewModel tests read `StateFlow.value` under the coroutine test scheduler, which covers what the tests need.
- **MVI kept light:** one immutable UI state and plain action functions, no intent/reducer classes.
- **Compose UI tests are instrumented** (`connectedDebugAndroidTest`). They aren't in CI, which has no emulator. Ran on a local API 37 emulator: 5/5.

## Tests

- `HomeViewModelTest` (7, JVM, in CI):
  - pick and remember
  - reconnect to the saved device
  - physical NC button updates the state
  - noise mode reaches the headset
  - slider drag drops stale levels (mutation-checked: an unconflated channel fails it)
  - no ACK shows an error
  - forget disconnects
- `HomeScreenTest` (5, instrumented):
  - permission prompt
  - paired list
  - header, battery and selected mode
  - slider TalkBack labels
  - lost-link and command-error text

## Hardware test (you)

1. Install, open, allow nearby devices, pick the WH-ULT900N.
2. Press the physical NC button a few times. The selected mode in the app should follow within 1 s.
3. Drag the ambient slider; the level should change while dragging and stay after release.
4. Kill and reopen the app. It should reconnect without the picker.
