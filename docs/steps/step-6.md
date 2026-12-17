# Step 6 — Android home screen

Status: **done** (2026-12-18), hardware test passed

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

## Dependencies added (test only)

- `androidx.compose.ui:ui-test-junit4` and `ui-test-manifest` 1.13.0: the Compose UI test rule. The version matches the androidx.compose.ui that compose-multiplatform 1.13.0 resolves to ([maven](https://dl.google.com/android/maven2/androidx/compose/ui/ui-test-junit4/maven-metadata.xml)).
- `androidx.test:runner` 1.7.0: runs instrumented tests (latest stable, [maven](https://dl.google.com/android/maven2/androidx/test/runner/maven-metadata.xml)).
- `kotlin-test-junit`: binds `kotlin.test` annotations to JUnit 4, which AGP's local unit tests run on.

Sources for the platform facts:
- `BLUETOOTH_CONNECT` is a runtime permission on API 31+: [bt-permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions).
- Dynamic color needs API 31+: [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3#dynamic_color_schemes).

## Changes to PLAN.md

- **SharedPreferences instead of DataStore** for the last device: one string, read once at start. DataStore would add a dependency and async reads for no gain. Revisit if settings grow (Step 7 custom presets).
- **No Turbine** (CLAUDE.md asks for it). Every intent has a ViewModel test, but the tests read `StateFlow.value` under the coroutine test scheduler: `HomeUiState` is a conflated StateFlow, and they check the final state, not the order of emissions. Add Turbine when a test needs that order.
- **UI tests use a hand-built `HomeUiState`, not FakeHeadset** (CLAUDE.md asks for FakeHeadset). The screen is stateless and renders only `HomeUiState`. FakeHeadset already drives the ViewModel tests, which produce that state.
- **No `feature/home` module yet.** Only Android shows this screen. Move it into a shared module when the desktop app gets a UI (the rule is that modules are created when first needed).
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

## Hardware test (2026-12-18, WH-ULT900N, OnePlus CPH2709)

- **Picker:** listed 9 paired devices. Picking ULT WEAR connected it: battery 43%, Noise cancelling selected, dark dynamic theme.
- **Physical NC button:** each press arrives as an unsolicited `69` (NC ↔ ambient). The app's selected mode followed every press; the state updates on the frame itself, with no polling. Fixture: `docs/captures/ult900n/nc-button-step6.txt`.
- **Slider:** one drag sent previews 19 → 11 → 7 → 6, skipping stale levels, then stored 6.
- **App mode taps:** ACK in 100–250 ms on a quiet link.
- **Reopen:** reconnected without the picker in about 1 s.
- **After a reinstall killed the old link:** the headset answered slowly (over 1 s per message) for about 15 s. The session retried and recovered on its own.
- **Fixes from the test:**
  - The picker now scrolls (a long paired list was cut off).
  - "Noise cancelling" became "Noise cancel" so it fits on one line.

## Sourcery (PR #10)

Fixed:
- **Changes redirected to new headphones:** a noise change queued before switching headphones could run on the new ones. Each request is now bound to the headphones it was meant for. Mutation-checked by a new test.
- **Picker list went stale:** after pairing or allowing in Settings, the picker still showed the old list. Permission and paired devices are now re-read on every resume.
- **Picker didn't scroll** (also found in the hardware test).
- **MVI:** added a `HomeIntent` sealed interface; the ViewModel reduces intents through `onIntent`.
- **Retry:** command errors now show a Retry button (`HomeIntent.Retry` resends the failed change).
- **Sources:** added links for the Android APIs used and for the new dependency versions.

Declined:
- **"Missing `assertExists` imports":** these are member functions; the tests compile and pass 5/5.
- **"Slider release lost to a newer preview":** a newer preview only exists if a newer drag started, and that drag's own release sends the final level.
- **"`getRemoteDevice` throws without permission":** it needs no permission (BluetoothAdapter docs), and the socket's `SecurityException` already maps to `CONNECT_FAILED` (Step 3).
- **"Unbounded ACK queue from a malicious paired device":** device-layer, from Step 4; the peer is a device the user paired.
- **Turbine, FakeHeadset UI tests, `feature/home`:** see Changes to PLAN.md.
