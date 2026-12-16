# Step 1 — Packet codec

Status: **done** (2026-12-17)

## What was built

`core/protocol` (commonMain, no dependencies):

- `Packet(type, seq, payload)`: raw header bytes, so frame types we don't know yet still round-trip. `PacketType.ACK / DATA / DATA_2`.
- `PacketCodec.encode(Packet): ByteArray`: markers, 4-byte big-endian length, checksum, escaping.
- `PacketCodec.decode(ByteArray): List<DecodeResult>`: stateful streaming decoder (one per direction). Handles frames split across reads (including a split escape sequence) and several frames per read. Drops bytes outside frames.
- Invalid frames come back as `DecodeResult.Corrupt(DecodeError, raw)` (`BAD_CHECKSUM`, `BAD_LENGTH`, `BAD_ESCAPE`, `TRUNCATED`), never silently dropped. A frame cut off by a new start marker, or longer than 4096 bytes without an end marker (largest captured frame: 247), comes back as `TRUNCATED`, so a lost end marker can't grow memory without limit.
- `Packet` rejects `type`/`seq` outside 0–255 (`require`).

Every byte value cites `docs/protocol-ult900n.md#framing`, which was verified on all 656 captured frames.

## Tests

- `PacketCodecTest` (commonTest, runs on JVM and Android host):
  - encode/decode of a captured frame
  - a frame fed one byte at a time
  - two frames in one read
  - bad checksum (the decoder keeps going after it)
  - length mismatch
  - escaped marker bytes
  - an escape sequence split across reads
  - garbage outside frames
  - a frame cut off by a new start marker
  - an oversized frame with no end marker
  - out-of-range header values
  - 1,000 random packets (seeded) cut at a random point
- `CaptureFixturesTest` (jvmTest): every frame in `docs/captures/ult900n/*.txt` decodes and re-encodes to the same bytes per direction. The fixture folder is passed in as a system property and declared as a test input.
- Sanity check: breaking the escape rule makes 4 tests fail, including the fixture test.

## Review

A fresh reviewer found three issues, all fixed with tests: unbounded buffer without an end marker, a cut-off frame dropped without an error, and out-of-range `type`/`seq` silently truncated.

## Changes to PLAN.md

- **No Kotest.** The round-trip "property test" is a seeded `kotlin.random` loop over 1,000 packets. A new dependency isn't worth it for a dozen lines, and a fixed seed makes failures reproducible.

## Config changes

- `config/detekt/detekt.yml`: `ReturnCount` max 5 (validation as early returns), the only override.
- `.editorconfig`: `max_line_length = 120`, so ktlint and detekt agree.
- `core/protocol`: `withHostTest {}` (AGP warned that commonTest wasn't running as Android host tests).

## Done when

- [x] Every packet in `docs/captures/` decodes and re-encodes to the exact same bytes.
- [x] Round-trip test passes on 1,000 random payloads.
- [x] Tests cover split packets, two packets in one read, bad checksum, escaped bytes.
- [x] `./gradlew build` green, no new warnings.

## You test

Nothing on hardware. The codec isn't connected to Bluetooth until Step 3.
