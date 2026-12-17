# OpenSound: Sony headphones companion app plan

Dec 16, 2026 · @Tanvir

OpenSound is an open-source Kotlin Multiplatform companion app for Sony headphones, built first for the WH-ULT900N. It ships on Android and desktop in 12 weeks, with a reusable protocol library as the centerpiece.

## How to run this plan with Claude Code

Export this doc as Markdown, save it as `PLAN.md` in an empty repo, then start Claude Code there with this prompt:

```text
Read PLAN.md and CLAUDE.md fully. We do the Build steps in order, ONE step per session.

For the step I name, follow the Step loop in PLAN.md exactly:
1. PLAN: write docs/steps/step-N.md (files, tests, open questions, facts to verify).
   Stop and wait for my approval.
2. VERIFY FACTS: for every API, byte value, UUID, permission or library version,
   confirm it from official docs, our captures in docs/captures/, or the code itself.
   Never guess. If you cannot confirm something, stop and ask me.
3. IMPLEMENT on branch step-N, tests first.
4. CHECK: ./gradlew check (build, tests, ktlint, detekt, lint) must pass with zero
   warnings added. Paste the summary.
5. REVIEW: start a fresh subagent that reviews the diff against PLAN.md,
   CLAUDE.md and the step's "Done when". Fix every finding, re-run CHECK.
6. REPORT: list what to test on my real headphones and stop. Do not commit
   until I confirm the hardware test passed.

If a check fails 3 times in a row, stop and explain. Never skip a step, never
weaken or delete a test to make it pass, never copy Gadgetbridge code (AGPL).
```

Rules for the human (you): test each step on the WH-ULT900N before saying “next step”. Paste Bluetooth logs back into Claude Code when something fails.

## Mistake-proofing rules

No plan can promise zero mistakes; this one makes each mistake surface inside the step that made it, before it is committed.

**The step loop (every step, no exceptions)**

1. **Plan:** Claude Code writes `docs/steps/step-N.md`; you approve it before any code.
2. **Verify facts:** every external fact is confirmed from a source and cited in the step file.
3. **Implement:** tests first, on a branch.
4. **Check:** `./gradlew check` green, no new warnings.
5. **Review:** a fresh subagent reviews the diff against this plan; all findings fixed.
6. **Hardware test:** you run the “You test” item on the WH-ULT900N.
7. **Commit and tag:** squash merge, tag `step-N`. A bad step is rolled back with `git revert` to the last tag.

**Facts that must be verified, never assumed**

| Fact | Where to verify it | By step |
| --- | --- | --- |
| ULT900N protocol version, service UUID, packet bytes | Your own HCI snoop captures, then the reference docs | 0.5 |
| Every command and reply payload used in MVP | Captures of Sony Sound Connect doing that action | 0.5 |
| Android Bluetooth permissions per API level | developer.android.com | 3 |
| Foreground service type rules on your target SDK | developer.android.com | 8 |
| Glance widget update limits | developer.android.com | 9 |
| How a JVM app opens RFCOMM on macOS | Spike code that runs on your Mac | 10 |
| Whether Android exposes the ULT900N head tracker | Spike code on your phone | 14 |
| Library versions | Maven Central, at the start of each step | every step |

**Hard rules for Claude Code (also in `CLAUDE.md`)**

- No byte value, UUID or API signature in code without a source comment pointing to a capture file or a doc link.
- No step starts while the previous one has a failing check or an untested hardware item.
- No test is skipped, weakened or deleted to make CI pass.
- No new dependency without a line in the step file saying why.
- When unsure, stop and ask. A question costs minutes; a wrong guess costs days.

## Vision and goals

One sentence: control Sony headphones from any device, with no account, no tracking and automations Sony’s app does not have.

**Goals**

1. Ship a reliable app that does what Sony Sound Connect does for daily use: battery, ANC, ambient, EQ.
2. Ship what Sony does not: context automations, desktop control, home-screen widgets.
3. Publish the protocol layer as a standalone library other developers can use.
4. Show senior-level engineering: architecture, testing, CI, documentation, release process.

**Success metrics**

| Metric | Target by week 12 |
| --- | --- |
| Connect success rate (own testing) | 95% or higher over 50 connects |
| Time from app open to ANC change | Under 2 s |
| Protocol module test coverage | 80% or higher |
| Crash-free sessions | 99% or higher |
| GitHub stars | 50 or more |
| Models confirmed by users | 3 or more |

## Scope

The MVP covers the five controls people use daily; everything else waits until the MVP is stable on real hardware.

**MVP (v1.0)**

- Scan, pair and connect to a supported headset; auto-reconnect.
- Battery level, live.
- Noise control: ANC, ambient (with level), off.
- EQ: presets plus a 5-band custom curve with bass slider.
- Device info: model, firmware version.
- Android home-screen widget: battery and ANC toggle.
- Desktop app (macOS first) with the same controls.

**v2**

- Automations: rules like “Wi-Fi = HOAS → ambient off, ANC on” or “calendar event → ambient”.
- Per-app EQ profiles.
- Head-tracking visualizer: live 3D head from the IMU.
- Listening stats: daily wear time, battery history chart.
- Wear OS tile.
- Localization: English and Finnish.

**Non-goals**

- iOS app (blocked by platform limits, see Risks).
- Firmware updates or firmware modification.
- Cloud accounts, sync or analytics.
- Supporting every Sony model at launch.

## Architecture

Clean architecture in Gradle modules: the protocol knows nothing about Bluetooth, Bluetooth knows nothing about UI, and every layer is testable without hardware.

```text
opensound/
├── core/protocol/        # commonMain only. Packet framing, commands, parsers. Pure Kotlin, no I/O.
├── core/transport/       # Transport interface + expect/actual
│   ├── androidMain       #   RFCOMM via BluetoothSocket
│   ├── jvmMain           #   desktop: native bridge (macOS IOBluetooth / Linux BlueZ)
│   └── commonTest        #   FakeTransport + FakeHeadset simulator
├── core/device/          # DeviceSession: connect, command queue, state as StateFlow
├── core/domain/          # Use cases: SetNoiseMode, SetEq, ObserveBattery, RunAutomation
├── core/data/            # Settings + automation rules (DataStore / SQLDelight)
├── feature/home/         # Compose Multiplatform screens + ViewModels (MVI)
├── feature/eq/
├── feature/automations/  # v2
├── app/android/          # Android entry, foreground service, Glance widget
├── app/desktop/          # Compose Desktop entry, tray icon
├── build-logic/          # Convention plugins (shared Gradle config)
└── docs/                 # ADRs, protocol notes, supported devices
```

**Dependency rule:** `feature` → `domain` → `device` → `protocol` + `transport`. Nothing points upward. `protocol` has zero dependencies except kotlinx.

**UI pattern:** MVI. Each screen has one `UiState` data class, one `Intent` sealed interface, one ViewModel that reduces intents to state. The UI only renders state.

**Concurrency:** one `DeviceSession` per headset owns a single coroutine that reads the socket. Commands go through a `Channel` so only one is in flight at a time; replies are matched by sequence number with a timeout.

## Bluetooth and protocol layer

Sony headphones expose a control channel over classic Bluetooth RFCOMM (the “MDR” protocol); the app opens that channel, sends framed command packets and parses replies and notifications.

**References to read before writing code (docs only, no copying):**

- [mdr-protocol](https://github.com/AndreasOlofsson/mdr-protocol): protocol documentation.
- [SonyHeadphonesClient](https://github.com/Plutoberth/SonyHeadphonesClient): C++ client, archived; read for packet layout and service UUID.
- [Gadgetbridge Sony device page](https://gadgetbridge.org/gadgets/headphones/sony): which features exist per model. Its source is AGPL: read for understanding only.
- [GitHub topic: sony-headphones](https://github.com/topics/sony-headphones): newer protocol work (v2 devices).

**Packet layer (core/protocol)**

- A packet has a start marker, a data type, a sequence number, a payload length, the payload, a checksum and an end marker; marker bytes inside data are escaped. Take exact byte values from the references and pin them in tests.
- `PacketCodec`: `encode(Packet): ByteArray`, `decode(ByteArray): List<Packet>` with a streaming buffer for partial reads.
- Every outgoing command expects an ACK with the matching sequence number. No ACK within 1 s → retry twice, then fail the command.
- Notifications (battery change, mode change from the physical button) arrive unrequested and update state.

**Command layer**

- `sealed interface Command` (GetBattery, SetNoiseMode, SetEq, GetDeviceInfo, …) and `sealed interface Event` for parsed replies.
- Model differences live in a `DeviceProfile` (capabilities: hasAnc, eqBands, hasHeadTracking). The UI shows only what the profile says the device supports.
- Newer models use a second protocol version: put versions behind a `ProtocolVersion` strategy so v1 and v2 share the rest of the stack.

**Capturing ground truth**

Where docs disagree or the ULT900N differs: enable Android’s Bluetooth HCI snoop log, use Sony Sound Connect, pull the log, open it in Wireshark, and turn each captured packet into a unit test fixture.

## Tech stack

Use the latest stable version of each; pin them in `gradle/libs.versions.toml`.

| Area | Choice |
| --- | --- |
| Language | Kotlin (Multiplatform) |
| UI | Compose Multiplatform (Android + Desktop) |
| Async | kotlinx.coroutines, Flow / StateFlow |
| DI | Koin |
| Persistence | DataStore (settings), SQLDelight (automations, stats) |
| Serialization | kotlinx.serialization |
| Logging | Kermit |
| Android widget | Jetpack Glance |
| Android background | Foreground service (connectedDevice type) |
| Tests | kotlin.test, Turbine (Flow), Kotest property tests for the codec |
| UI tests | Compose UI tests against FakeHeadset |
| Lint / format | ktlint, detekt, Android Lint |
| CI | GitHub Actions |
| Docs site | Dokka + GitHub Pages |

## Engineering standards

Every step must meet these before it is committed. Claude Code should copy this section into `CLAUDE.md` in step 0.

**Code**

- No business logic in UI or platform code. Platform code only adapts.
- Public APIs in `core/*` have KDoc. No `!!` outside tests.
- Errors are typed (`sealed interface DeviceError`), never swallowed. User-facing errors have a message and a retry action.
- Every Bluetooth read/write is logged at debug level with hex bytes.

**Tests**

- Codec: round-trip property test (encode then decode = original) and fixtures from real captures.
- DeviceSession: tests with FakeTransport for ACK, timeout, retry, disconnect mid-command.
- ViewModels: Turbine tests for every intent.
- UI: one Compose test per screen against FakeHeadset.

**Git and CI**

- Trunk-based: short branches, squash merge, Conventional Commits.
- CI on every PR: build all targets, unit tests, ktlint, detekt, Android Lint. Red CI = no merge.
- Release workflow on tag `v*`: signed APK, desktop DMG, changelog from commits.

**Docs**

- `README.md`: demo GIF, feature table, supported devices, install, architecture diagram.
- `docs/adr/`: one Architecture Decision Record per big choice (why KMP, why MVI, why no iOS).
- `docs/protocol.md`: every command we implement, with byte examples.
- `CONTRIBUTING.md` and a “device report” issue template.

## Build steps

Steps 0–12 deliver v1.0 in about 12 weeks; steps 13–15 are v2. One step per Claude Code session; each ends with green checks, a commit and a hardware test by you.

### Step 0 — Project skeleton (week 1)

- Create the KMP project with every module from Architecture, `build-logic` convention plugins and `libs.versions.toml`.
- Add `CLAUDE.md` (Engineering standards + dependency rule), `README.md` stub, `docs/adr/0001-kmp.md`, MIT license.
- Add GitHub Actions: build, test, ktlint, detekt.
- **Done when:** `./gradlew build` passes; CI is green on the first push; Android app and desktop app both launch a “Hello OpenSound” screen.

### Step 0.5 — Capture ground truth (week 1)

- You: enable Bluetooth HCI snoop log on your Android phone (Developer options), then in Sony Sound Connect do each MVP action once, slowly: connect, read battery, ANC on, ambient on, ambient level change, NC off, each EQ preset, one custom EQ change, press the physical NC button. Note the time of each action. Pull the log (bug report) and put it in `docs/captures/`.
- Claude Code: write a small parser script that extracts the RFCOMM payloads from the log, labels them with your action list, and writes one fixture file per action plus `docs/protocol-ult900n.md` (service UUID, protocol version, every packet in hex with its meaning).
- **Done when:** every MVP action has at least one captured command and reply; every byte value later used in code can be traced to this document. If something can’t be identified, it is listed as an open question and Steps 1–2 do not start until it is answered.

### Step 1 — Packet codec (week 1)

- `core/protocol`: `Packet`, `PacketCodec` with escaping, checksum, streaming decode of partial and multiple packets.
- **Done when:** every packet in \`docs/captures/\` decodes and re-encodes to the exact same bytes; round-trip property test passes on 1,000 random payloads; tests cover split packets, two packets in one read, bad checksum, escaped bytes.

### Step 2 — Commands and FakeHeadset (week 2)

- Commands and parsers: device info, battery, noise mode (ANC / ambient level / off), EQ preset and custom bands.
- `FakeHeadset` in `commonTest`: answers commands like a real ULT900N, sends notifications, can simulate timeouts and disconnects.
- **Done when:** every command has an encode test and a parse test; FakeHeadset passes a scripted conversation test.

### Step 3 — Android transport and debug screen (week 3)

- `androidMain` RFCOMM transport; runtime permissions for Bluetooth connect and scan.
- Hidden debug screen: bonded devices list, connect button, live hex log, “get battery” button.
- **Done when:** unit tests pass with a mocked socket. **You test:** connect to the ULT900N and read real battery. Save the hex log to `docs/captures/` as a fixture.

### Step 4 — DeviceSession (week 3)

- One reader coroutine, command `Channel`, ACK matching by sequence number, 1 s timeout, 2 retries, reconnect with backoff, `StateFlow<DeviceState>`.
- **Done when:** FakeTransport tests pass for ACK, timeout, retry, notification while waiting, disconnect mid-command. **You test:** toggle ANC 20 times fast with no hang.

### Step 5 — Domain, data, DI (week 4)

- `Headset` facade (noise mode, ambient preview, EQ preset/custom) over `DeviceSession`, `NoiseMode` mapping, `DeviceProfile` capabilities. Done as one facade instead of four use-case classes; DataStore moved to Steps 6/7 and Koin deferred until manual wiring hurts (docs/steps/step-5.md).
- **Done when:** use case tests pass; no platform import in `core/domain`.

### Step 6 — Android home screen (weeks 4–5)

- MVI home: device header, battery, noise control segmented button, ambient slider. Device picker on first run. Material 3, dynamic color, dark mode.
- Empty, connecting, error and disconnected states; TalkBack labels.
- Built with SharedPreferences for the last device, no Turbine, light MVI; UI tests instrumented, not in CI (docs/steps/step-6.md).
- **Done when:** ViewModel Turbine tests and Compose UI tests against FakeHeadset pass. **You test:** pressing the physical NC button updates the app within 1 s.

### Step 7 — EQ screen (week 6)

- Preset picker, 5-band sliders plus bass slider, save custom presets, debounce writes (150 ms).
- **Done when:** tests pass. **You test:** hear the difference; settings survive headphone restart.

### Step 8 — Background connection (week 7)

- Foreground service with connectedDevice type; auto-connect when the headset connects to the phone; notification with battery.
- **Done when:** service starts and stops with the headset connection. **You test:** app killed, headset reconnects, notification shows battery.

### Step 9 — Home-screen widget (week 7)

- Glance widget: battery, current mode, tap to cycle ANC → ambient → off.
- **Done when:** widget updates from `DeviceState`. **You test:** works with the app closed.

### Step 10 — Desktop app (weeks 8–9)

- Spike first: pick how the JVM opens RFCOMM on macOS (small native IOBluetooth bridge via JNA/JNI vs. a maintained library). Record the choice in `docs/adr/0003-desktop-bluetooth.md`.
- Then `jvmMain` transport, tray icon with battery and mode, same home and EQ screens.
- **Done when:** desktop app passes the same FakeHeadset UI tests. **You test:** control the ULT900N from your Mac.

### Step 11 — Hardening (week 10)

- Typed errors with retry everywhere; “Export logs” and “Report my device” (prefilled GitHub issue with model and firmware); handle Bluetooth off, permission denied, unsupported model.
- **Done when:** a test exists for each error state. **You test:** turn Bluetooth off and on mid-use; nothing crashes.

### Step 12 — Release v1.0 (weeks 11–12)

- README with demo GIF, feature table, supported devices, architecture diagram; Dokka site; protocol docs; ADRs complete.
- Release workflow: signed APK and DMG on tag; F-Droid metadata.
- **Done when:** tag `v1.0.0` produces downloadable builds. **You test:** install from the release on a clean device.

### Step 13 — Automations (v2)

- Rule engine: trigger (Wi-Fi SSID, time, calendar event, app in foreground) → action (noise mode, EQ preset). Rules in SQLDelight; editor screen.
- **Done when:** rule evaluation is unit-tested with fake triggers.

### Step 14 — Head-tracking visualizer (v2)

- Spike: read the ULT900N head tracker on Android (check whether Android’s head-tracker sensor API exposes it). Then a live 3D head driven by the orientation quaternion.
- **Done when:** a recorded sensor stream replays in tests. **You test:** the head on screen follows yours.

### Step 15 — Stats and Finnish (v2)

- Daily wear time and battery history with charts; English + Finnish strings.
- **Done when:** stats computed in tests; no hard-coded UI strings.

## Risks and mitigations

| Risk | Impact | Mitigation |
| --- | --- | --- |
| ULT900N uses a protocol version the docs don’t cover | Blocks step 3 | Capture with HCI snoop log + Wireshark in week 1, before writing transport code |
| Wrong command bricks or confuses the headset | Lost device | Only send commands seen in real captures; no fuzzing on your only pair |
| Desktop Bluetooth on JVM is hard on macOS | Step 10 slips | Time-boxed spike (3 days); fallback: ship Android-only v1.0, desktop in v1.1 |
| iOS cannot open the RFCOMM channel to non-certified accessories | No iOS app | Declared non-goal; documented in an ADR |
| Android background limits kill the connection | Widget and automations stop working | Foreground service with connectedDevice type; test on your own phone daily |
| Copying Gadgetbridge code | License becomes AGPL | Docs-only rule in `CLAUDE.md`; write code from our own captures |
| Trademark | Store takedown | Name the app OpenSound, describe it as “for Sony headphones”, no Sony logos |
| Scope creep from cool v2 ideas | v1.0 never ships | No v2 work until `v1.0.0` is tagged |

## Launch and portfolio

The repo is the portfolio: a recruiter should understand the project in 30 seconds and an engineer should respect it in 5 minutes.

- [ ] README top: one-line pitch, demo GIF, Android + desktop screenshots, download links.
- [ ] Architecture diagram and the dependency rule in the README.
- [ ] Pin the repo on GitHub; add it to your CV and LinkedIn with 3 bullets: KMP, reverse-engineered Bluetooth protocol, CI/tests.
- [ ] Write one blog post: “How I reverse-engineered my Sony headphones” (captures, Wireshark, codec tests).
- [ ] Post to r/sony, r/androiddev and the Kotlin Slack; ask for device reports.
- [ ] Prepare a 2-minute interview story: the hardest bug (likely ACK timing or reconnect) and how tests caught it.
- [ ] Track stars, issues and confirmed models against the success metrics.
