# Step 0.5 — Capture ground truth

Status: **done, with open questions** (2026-12-17)

## What was done

- Owner captured Sony Sound Connect on a OnePlus phone (ColorOS) controlling the WH-ULT900N. The bug report and `*#800#` routes failed; the working route is in `docs/captures/README.md`.
- `tools/btsnoop_rfcomm.py`: btsnoop → RFCOMM frames (L2CAP reassembly, RFCOMM credit byte). `--self-test` checks it on a built frame.
- `tools/make_fixtures.py`: one public-safe fixture per MVP action in `docs/captures/ult900n/`. It asserts that every frame passes its checksum and that no Bluetooth address is left.
- `docs/protocol-ult900n.md`: service UUID, framing, every MVP command with evidence.

## Changes to PLAN.md

- **The raw log isn't committed** (PLAN.md says "put it in `docs/captures/`"). It holds the owner's name, the names and addresses of the iPhone, MacBook and OnePlus, the headset serial and Fast Pair keys. Only Sony-channel frames from the action windows are committed, with addresses zeroed.
- Python for the capture tools, not Kotlin: they're one-off analysis scripts that run outside the app build, standard library only.

## Done when

- [x] Every MVP action has at least one captured command and reply: connect, battery, ANC on, ambient on, ambient level, NC off, EQ presets, custom EQ, physical NC button.
- [x] Every byte value used later can be traced to `docs/protocol-ult900n.md`.
- [ ] Open questions answered. See below. Step 1 (codec) **doesn't depend on them**: framing, checksum, escaping and sequence/ACK are fully confirmed by all 656 frames. Step 2 (commands) works with raw preset ids and `v0…v5` values; only the EQ screen (Step 7) needs the names and slider mapping, which Step 3 settles.

## Open questions

Partly answered by the owner (2026-12-17): ids `14 15 16 17` = Bright, Excited, Mellow, Relaxed. The rest of the preset names and the Clear Bass/band mapping move to Step 3 (see `docs/protocol-ult900n.md`). Three re-capture attempts failed because of the OnePlus logger (header-only files unless `*#800#` is recording, and only about 30 s of headset traffic after connecting).
