# Step 3 — Android transport and debug screen

Status: **done** (2026-12-17)

## What was built

- `core/transport` (new module):
  - `Transport` interface in commonMain (`connect`, `incoming: Flow<ByteArray>`, `send`, `close`), with typed `TransportException(TransportError.CONNECT_FAILED | NOT_CONNECTED | DISCONNECTED)`.
  - androidMain: `SocketTransport` over a `StreamSocket` (fakeable). It logs every read and write as hex. `rfcommTransport(device)` opens RFCOMM to service `956c7b26-d49a-4ba8-b03f-b17d393cb6e2` (capture SDP) and logs to logcat tag `OpenSound`.
- `app/android`:
  - `DebugScreen`: requests nearby-devices permission, lists paired devices, connects, offers Init / Battery / Model / Firmware / EQ presets / Get EQ buttons plus one button per preset id the headset reports, and shows a live log.
  - `DebugLink`: ACKs incoming data frames and alternates seq (`shortcut:` comment, replaced by DeviceSession in Step 4).

## Verified facts

| Fact | Source |
| --- | --- |
| API 31+: `BLUETOOTH_CONNECT` only, a runtime permission, for already-paired devices; no `BLUETOOTH_SCAN`/location without scanning | developer.android.com/develop/connectivity/bluetooth/bt-permissions |
| API ≤ 30: `BLUETOOTH` with `maxSdkVersion="30"` (`BLUETOOTH_ADMIN` only for discovery) | same page |
| `getBondedDevices()` requires `BLUETOOTH_CONNECT` on API 31+ | BluetoothAdapter reference |
| `BluetoothSocket.connect()` requires it; `createRfcommSocketToServiceRecord` has no permission annotation | Android SDK 37 sources (`@RequiresBluetoothConnectPermission`) |
| kotlinx-coroutines 1.11.0 | Maven Central `<release>` |

## New dependency

- `kotlinx-coroutines-core` (`api` of core/transport): `Flow` for incoming bytes, plus `Dispatchers.IO` for blocking socket calls. The plan's tech stack already lists it.

## Changes to PLAN.md

- **No scan permission and no discovery:** connecting to paired devices is enough, and it avoids `BLUETOOTH_SCAN` and location.
- **`Transport` is an interface, not expect/actual:** each platform supplies an implementation, and tests supply fakes. Desktop gets its own in Step 10.
- **The debug screen is the whole app** until the real home screen in Step 6.
- **No Kermit yet:** Android `Log` covers hex logging in Android code.

## Tests

`SocketTransportTest` (Android host, fake socket):

- connect failure
- send before connect
- send writes the bytes and logs hex
- incoming delivers all data, then `DISCONNECTED`
- close

It caught a real bug: with `flowOn`, a read error dropped the last chunk read before the link went down. Reads now run on IO and emit in the collector's context, in order.

## Review

A fresh reviewer found three issues, all fixed:

1. **Crash with Bluetooth off.** Creating the socket threw a plain `IOException` on the main thread. The socket is now created inside `connect()`, so the error comes back as `CONNECT_FAILED`.
2. **Frames could go out of order.** Concurrent sends, such as a command and an ACK, could interleave on the socket. Writes now go through a `Mutex` in `SocketTransport.send`.
3. **A failed send used up a seq.** `DebugLink` now flips seq only after a successful send.

## Done when

- [x] Unit tests pass with a mocked socket.
- [x] **You test:** connected to the WH-ULT900N and read the real battery. The hex log is saved as `docs/captures/ult900n/opensound-debug-session.txt`, and `CaptureFixturesTest` round-trips it.

## Hardware result (2026-12-17)

- RFCOMM connected to the service UUID right after Sony Sound Connect was force-stopped.
- Every command got its ACK and the captured reply layout:
  - battery `23 00 54 00` (84 %)
  - model `ULT WEAR`
  - firmware `2.1.0`
  - preset list `00 10 … a2`
  - Get EQ on `a1`
- Each preset set got a `59` reply with that preset's values. `00` returned all `0a` (flat).
- The headset accepted a new command before ACKing the previous one, so it tolerated our unqueued sends. Step 4 still waits for each ACK.
