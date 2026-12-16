# CLAUDE.md

Rules for working in this repo. Source of truth for scope and steps: `PLAN.md`.

## Step loop

One build step at a time (see `PLAN.md` → Build steps). For each step:

1. Write `docs/steps/step-N.md`: files, tests, open questions, facts to verify. The owner has waived the approval stop; proceed.
2. Verify every API, byte value, UUID, permission and library version from official docs, `docs/captures/` or the code. Cite it in the step file. Never guess; if a fact can't be confirmed, stop and ask.
3. Implement on branch `step-N`, tests first.
4. `./gradlew check` (build, tests, ktlint, detekt, Android Lint) must pass with no new warnings.
5. Review the diff against `PLAN.md`, this file and the step's "Done when". Fix every finding, re-run check.
6. List what the owner must test on the real WH-ULT900N. Don't merge until that hardware test passes.

If a check fails 3 times in a row, stop and explain. Never copy Gadgetbridge code (AGPL).

## Architecture

**Dependency rule:** `feature` → `domain` → `device` → `protocol` + `transport`. Nothing points upward. `protocol` has zero dependencies except kotlinx.

**UI pattern:** MVI. Each screen has one `UiState` data class, one `Intent` sealed interface, one ViewModel that reduces intents to state. The UI only renders state.

**Concurrency:** one `DeviceSession` per headset owns a single coroutine that reads the socket. Commands go through a `Channel` so only one is in flight at a time; replies are matched by sequence number with a timeout.

Modules are created in the step that first puts code in them, not up front.

## Hard rules

- No byte value, UUID or API signature in code without a source comment pointing to a capture file or a doc link.
- No step starts while the previous one has a failing check or an untested hardware item.
- No test is skipped, weakened or deleted to make CI pass.
- No new dependency without a line in the step file saying why.
- When unsure, stop and ask. A question costs minutes; a wrong guess costs days.

## Engineering standards

### Code

- No business logic in UI or platform code. Platform code only adapts.
- Public APIs in `core/*` have KDoc. No `!!` outside tests.
- Errors are typed (`sealed interface DeviceError`), never swallowed. User-facing errors have a message and a retry action.
- Every Bluetooth read/write is logged at debug level with hex bytes.

### Tests

- Codec: round-trip property test (encode then decode = original) and fixtures from real captures.
- DeviceSession: tests with FakeTransport for ACK, timeout, retry, disconnect mid-command.
- ViewModels: Turbine tests for every intent.
- UI: one Compose test per screen against FakeHeadset.

### Git and CI

- Trunk-based: short branches, squash merge, Conventional Commits.
- CI on every PR: build all targets, unit tests, ktlint, detekt, Android Lint. Red CI = no merge.
- Release workflow on tag `v*`: signed APK, desktop DMG, changelog from commits.

### Docs

- `README.md`: demo GIF, feature table, supported devices, install, architecture diagram.
- `docs/adr/`: one Architecture Decision Record per big choice (why KMP, why MVI, why no iOS).
- `docs/protocol.md`: every command we implement, with byte examples.
- `CONTRIBUTING.md` and a “device report” issue template.

## Local setup

- JDK 21. Android SDK path goes in `local.properties` (`sdk.dir=...`, git-ignored).
- `./gradlew check` runs everything CI runs. `./gradlew ktlintFormat` fixes formatting.
- `./gradlew :app:desktop:run` starts the desktop app; `./gradlew :app:android:installDebug` installs on a device/emulator.
