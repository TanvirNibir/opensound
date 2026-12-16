#!/usr/bin/env python3
"""Write one fixture file per MVP action from a private btsnoop capture of Sony Sound Connect.

Usage: tools/make_fixtures.py CAPTURE.btsnoop OUT_DIR

Only the Sony MDR channel is kept, only inside each action's time window, and any Bluetooth
address in a frame is zeroed with the checksum recomputed, so fixtures are public-safe and
still valid frames. The raw capture holds device names and addresses: never commit it.

Fixture line: "<out|in> <hex>", one RFCOMM payload exactly as on the wire (may hold several frames).
"""

import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import btsnoop_rfcomm as bt  # noqa: E402

# RFCOMM DLCI of the Sony service 956c7b26-d49a-4ba8-b03f-b17d393cb6e2 (SDP: server channel 18).
SONY_DLCI = 36
START, END, ESCAPE = 0x3E, 0x3C, 0x3D
MAC = re.compile(rb"[0-9A-F]{2}(?::[0-9A-F]{2}){5}", re.I)

# Action windows (capture-local time, HH:MM:SS.fff) for capture 2026-12-17, see docs/captures/README.md.
# A tuple of pairs means several windows (to skip frames that carry device names).
ACTIONS = {
    "connect": ("00:22:36.000", "00:22:36.780"),
    "read-state": ("00:22:41.180", "00:22:41.700"),
    "battery": ("00:22:45.970", "00:22:46.065"),
    "anc-on": ("00:22:53.000", "00:22:54.000"),
    "ambient-on": ("00:22:57.000", "00:22:58.000"),
    "ambient-level": ("00:22:59.500", "00:23:08.900"),
    "nc-off": ("00:23:09.500", "00:23:11.000"),
    "eq-presets": ("00:23:14.900", "00:23:20.500"),
    "eq-custom": ("00:23:20.900", "00:23:22.800"),
    "nc-button": ("00:23:32.500", "00:23:32.700"),
    "eq-preset-list": (("00:22:37.044", "00:22:37.047"), ("00:22:37.553", "00:22:37.557")),
}
# Printable strings allowed in fixtures; anything else (device or owner names, serials) fails the run.
ALLOWED_TEXT = {b"ULT WEAR", b"2.1.0", b"00:00:00:00:00:00"}


def unescape(body):
    out, it = bytearray(), iter(body)
    for b in it:
        out.append(next(it) | 0x10 if b == ESCAPE else b)
    return bytes(out)


def escape(body):
    out = bytearray()
    for b in body:
        out += bytes([ESCAPE, b & 0xEF]) if b in (START, END, ESCAPE) else bytes([b])
    return bytes(out)


def split_frames(chunk):
    """Return the bodies (between markers, still escaped) of complete frames in a chunk."""
    return re.findall(rb">(.*?)<", chunk, re.S)  # 0x3e = '>', 0x3c = '<'


def checksum_ok(body):
    raw = unescape(body)
    return len(raw) >= 7 and raw[-1] == sum(raw[:-1]) & 0xFF


def redact(chunk):
    def fix(m):
        raw = unescape(m.group(1))
        if not MAC.search(raw):
            return m.group(0)
        raw = MAC.sub(b"00:00:00:00:00:00", raw[:-1])
        return bytes([START]) + escape(raw + bytes([sum(raw) & 0xFF])) + bytes([END])

    return re.sub(rb">(.*?)<", fix, chunk, flags=re.S)


def main(capture, out_dir):
    data = Path(capture).read_bytes()
    rows = [
        (f"{bt.local_time(ts):%H:%M:%S.%f}"[:12], "in" if rx else "out", info)
        for ts, rx, _h, dlci, info in bt.rfcomm_frames(bt.l2cap_frames(bt.records(data)))
        if dlci == SONY_DLCI
    ]
    out = Path(out_dir)
    out.mkdir(parents=True, exist_ok=True)
    for name, windows in ACTIONS.items():
        if isinstance(windows[0], str):
            windows = (windows,)
        start, end = windows[0][0], windows[-1][1]
        lines = [f"{d} {redact(info).hex()}" for t, d, info in rows if any(s <= t <= e for s, e in windows)]
        assert lines, f"{name}: no frames in window"
        for line in lines:
            chunk = bytes.fromhex(line.split()[1])
            left = [m for m in MAC.findall(unescape(chunk)) if m != b"00:00:00:00:00:00"]
            assert not left, f"{name}: address left in {line}"
            assert all(checksum_ok(b) for b in split_frames(chunk)), f"{name}: bad checksum {line}"
            for body in split_frames(chunk):
                for text in re.findall(rb"[\x20-\x7e]{5,}", unescape(body)[6:-1]):
                    assert text in ALLOWED_TEXT, f"{name}: unexpected text {text!r} in {line}"
        header = f"# {name} — WH-ULT900N fw 2.1.0, Sony Sound Connect, capture 2026-12-17 {start}–{end}\n"
        (out / f"{name}.txt").write_text(header + "\n".join(lines) + "\n")
        print(f"{name}: {len(lines)} lines")


if __name__ == "__main__":
    assert escape(bytes([0x3C, 0x3D, 0x3E, 0x01])) == bytes([0x3D, 0x2C, 0x3D, 0x2D, 0x3D, 0x2E, 0x01])
    assert unescape(escape(bytes(range(256)))) == bytes(range(256))
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
