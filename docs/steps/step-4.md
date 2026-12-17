# Step 4 — DeviceSession

Status: **done** (2026-12-17)

## What was built

- `core/device` (new module), `DeviceSession`:
  - One reader coroutine ACKs and parses every data frame, and forwards ACK seqs to a channel.
  - Commands go through a `Channel`, so only one is in flight at a time.
  - Each command waits 1 s for an ACK with seq `1 − sent seq`, then resends the same frame, up to 2 retries.
  - `send()` returns `true` on ACK, and `false` when not connected, when the link drops, or when no ACK comes after the retries.
  - On connect it runs Sony's query sequence: init, model, firmware, battery, noise, preset list, EQ.
  - It reconnects with backoff (1, 2, 4 … 30 s) until `close()`.
  - `StateFlow<DeviceState>` holds connection, `lastError`, model, firmware, battery, noise, preset list, current preset and EQ values.
- `core/testing` (new module, test doubles only):
  - `FakeHeadset`, moved here from protocol's tests so other modules can use it.
  - `FakeTransport`: wired to `FakeHeadset`, with lost sends, injected bytes, `drop()`, and reads that block like a socket and ignore cancellation.
- The debug screen now runs on `DeviceSession` (`DebugLink` deleted). It shows `DeviceState` and has ANC / Ambient / Off / Toggle ×20 / Battery / preset buttons.

## Decisions

- **A noise change is confirmed by its ACK.** The state is updated as soon as the headset ACKs a `68`, because a `69` doesn't reliably follow (Step 2 finding).
- **No ACK after all retries means the link is dead.** The session drops it and reconnects, so a frozen link can't hang callers.
- **Commands sent while disconnected fail immediately.** They aren't replayed after a reconnect, since a stale "ANC on" minutes later would surprise the user.

## New dependency

- `kotlinx-coroutines-test` (tests only), for virtual time in the timeout and backoff tests.

## Changes to PLAN.md

- **`core/testing` module added:** it shares `FakeHeadset` and `FakeTransport` between module tests, and Step 6's UI tests will use it too.
- **`DeviceState.lastError` added:** the UI can say why it isn't connected. It also satisfies detekt's swallowed-exception rule.
- **detekt:** `MagicNumber` and `TooManyFunctions` exclude `core/testing` and `androidHostTest`, as they already exclude test folders.

## Review

A fresh reviewer found one real defect and a test gap; both are fixed:

1. **Hang when the link goes quiet, or on `close()`.** The socket was only closed after the reader coroutine ended, but a blocking Bluetooth read only ends when the socket closes. After a command failed all retries, the session stayed CONNECTED forever. Now the transport is closed before waiting for the reader, and `close()` also closes the current socket directly. `FakeTransport` reads now ignore cancellation like a real socket, so the test catches this.
2. **No test checked ACK seq matching, stale-ACK draining or same-seq retries.** `staleAckDoesNotConfirmNextFrameAndRetryKeepsSeq` was added. Each of the four mutations now fails a test: no early close, accept any ACK, no drain, new seq on retry.

### Sourcery (PR #8)

Fixed:

- `send()` now returns `DeviceError?`: `null` on ACK, otherwise `NotConnected`, `NoAck` or `LinkLost`. This follows the CLAUDE.md typed-errors rule.
- The backoff resets only after the handshake succeeds. Before, it reset as soon as the socket opened, so a link that opened and then failed retried every 1 s forever. Test: `backoffGrowsWhileHandshakeKeepsFailing`.
- A frame with seq outside 0/1 is dropped. Before, building its ACK threw and ended the reconnect loop.
- `SecurityException` (permission revoked) maps to `CONNECT_FAILED`.
- `openTransport()` now runs inside the retry `try`.
- `rfcommTransport.close()` during socket creation now closes the socket created after it.
- A `send()` that races `close()` fails instead of waiting forever.
- The noise state updates before `send()` returns.
- A battery level above 100 parses as `Malformed`.

Declined:

- **"Correlate ACKs beyond the seq bit."** The protocol has only a 1-bit seq, so nothing more exists to match on. The drain plus the match on the expected seq is as far as the protocol allows.
- **"Timeout the socket write."** A blocking RFCOMM write can't be cancelled. It ends when the link-supervision timeout drops the socket, or when `close()` is called.
- **"`start()` from several threads."** It's documented to be called from one thread, the UI thread.
- **"A 69 between the ACK and the state update."** It would need the physical button pressed within the same millisecond. The next `67`/`69` corrects it.
- **"Command orchestration in the debug UI" and "no Compose test for it."** It's the temporary debug screen. Step 6's real screens get a ViewModel and a Compose test against FakeHeadset.

## Tests

`DeviceSessionTest` (10 tests, virtual time):

- connect reads state
- ACKed command updates state
- lost frame retried after 1 s
- no ACK after 2 retries → false → reconnect
- stale and wrong ACKs ignored, retry keeps seq
- `close()` shuts the link and stops reconnecting
- backoff keeps growing while the handshake fails
- notification while waiting
- disconnect mid-command
- 20 fast toggles

## Done when

- [x] FakeTransport tests pass for ACK, timeout, retry, notification while waiting, disconnect mid-command.
- [x] **You test:** toggle ANC 20 times fast with no hang.

## Hardware result (2026-12-17, WH-ULT900N fw 2.1.0)

- Toggle ×20 run 5 times: **0 failed** every time, 2.7–7.5 s per run. Manual fast ANC/Ambient/Off taps all succeeded, and the session stayed CONNECTED with `lastError = null`.
- From logcat, 118 data frames were sent and **none was resent**, so no retries were needed. ACK latency was 53 ms minimum, 91 ms median, 215 ms p90 and 279 ms maximum. The slow runs come from the headset's own ACK time, well under the 1 s timeout.
- After the Sourcery fixes, rerun by tapping the phone over adb: Toggle ×20 three times, **0 failed** (2.3–3.5 s each). Then Disconnect, Connect again, and Battery succeeded in 183 ms.
- 17 unrequested `69` notifications arrived. The headset sometimes confirms a noise change, but not every time, which matches the Step 2 finding.
