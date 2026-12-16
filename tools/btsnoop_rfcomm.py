#!/usr/bin/env python3
"""Extract RFCOMM payloads from an Android btsnoop (HCI H4) log.

Usage:
  tools/btsnoop_rfcomm.py LOG            # one line per RFCOMM data frame
  tools/btsnoop_rfcomm.py --self-test

Output columns: local time, direction (out = phone -> headset), ACL handle, DLCI, payload hex.

Formats (sources):
  btsnoop file header/records: https://fte.com/webhelpii/hsu/Content/Technical_Information/BT_Snoop_File_Format.htm
  H4 packet types, ACL header, L2CAP basic frame and signaling: Bluetooth Core Spec v5.4, Vol 4 Part A; Vol 3 Part A
  RFCOMM frame (TS 07.10 subset, credit byte): Bluetooth RFCOMM spec v1.2 sections 5.1, 6.5
"""

import struct
import sys
from datetime import datetime, timedelta

BTSNOOP_MAGIC = b"btsnoop\0"
BTSNOOP_EPOCH = datetime(1970, 1, 1)  # timestamps are microseconds since 0 AD; offset below
BTSNOOP_EPOCH_OFFSET_US = 0x00DCDDB30F2F8000  # microseconds from 0 AD to 1970-01-01 (Wireshark btsnoop reader)
H4_ACL = 0x02
L2CAP_SIGNALING_CID = 0x0001
L2CAP_CONN_REQ, L2CAP_CONN_RSP = 0x02, 0x03
PSM_RFCOMM = 0x0003
RFCOMM_UIH = 0xEF
RFCOMM_PF = 0x10


def records(data):
    """Yield (timestamp_us, received, packet) from a btsnoop file."""
    if data[:8] != BTSNOOP_MAGIC:
        raise ValueError("not a btsnoop file")
    pos = 16
    while pos + 24 <= len(data):
        _orig, incl, flags, _drops, ts = struct.unpack(">IIIIq", data[pos : pos + 24])
        pos += 24
        yield ts, bool(flags & 1), data[pos : pos + incl]
        pos += incl


def l2cap_frames(recs):
    """Reassemble ACL fragments into L2CAP frames: yield (ts, received, handle, cid, payload)."""
    pending = {}
    for ts, rx, pkt in recs:
        if len(pkt) < 5 or pkt[0] != H4_ACL:
            continue
        hdr, length = struct.unpack("<HH", pkt[1:5])
        handle, pb = hdr & 0x0FFF, (hdr >> 12) & 0x3
        body = pkt[5 : 5 + length]
        key = (handle, rx)
        if pb == 0x1:  # continuation fragment
            if key not in pending:
                continue
            pending[key][1].extend(body)
        else:
            pending[key] = (ts, bytearray(body))
        ts0, buf = pending[key]
        if len(buf) >= 4:
            l2len, cid = struct.unpack("<HH", buf[:4])
            if len(buf) >= 4 + l2len:
                del pending[key]
                yield ts0, rx, handle, cid, bytes(buf[4 : 4 + l2len])


def rfcomm_frames(frames):
    """Yield (ts, received, handle, dlci, info) for RFCOMM UIH data frames (DLCI != 0)."""
    rfcomm_cids = {}  # handle -> set of CIDs (both ends) belonging to PSM 3
    req_scid = {}  # (handle, signal id) -> source CID of a PSM 3 connection request
    for ts, rx, handle, cid, p in frames:
        if cid == L2CAP_SIGNALING_CID:
            i = 0
            while i + 4 <= len(p):
                code, ident, ln = p[i], p[i + 1], struct.unpack("<H", p[i + 2 : i + 4])[0]
                cmd = p[i + 4 : i + 4 + ln]
                if code == L2CAP_CONN_REQ and len(cmd) >= 4:
                    psm, scid = struct.unpack("<HH", cmd[:4])
                    if psm == PSM_RFCOMM:
                        req_scid[(handle, ident)] = scid
                        rfcomm_cids.setdefault(handle, set()).add(scid)
                elif code == L2CAP_CONN_RSP and len(cmd) >= 4 and (handle, ident) in req_scid:
                    dcid, _scid = struct.unpack("<HH", cmd[:4])
                    rfcomm_cids.setdefault(handle, set()).add(dcid)
                i += 4 + ln
            continue
        if cid not in rfcomm_cids.get(handle, ()) or len(p) < 4:
            continue
        dlci, ctrl = p[0] >> 2, p[1]
        if dlci == 0 or ctrl & ~RFCOMM_PF != RFCOMM_UIH:
            continue
        if p[2] & 1:
            ln, off = p[2] >> 1, 3
        else:
            ln, off = (p[2] >> 1) | (p[3] << 7), 4
        if ctrl & RFCOMM_PF:
            off += 1  # credit byte (credit-based flow control)
        info = p[off : off + ln]
        if info:
            yield ts, rx, handle, dlci, info


def local_time(ts_us):
    return BTSNOOP_EPOCH + timedelta(microseconds=ts_us - BTSNOOP_EPOCH_OFFSET_US)


def self_test():
    # One outgoing L2CAP conn request (PSM 3, scid 0x0040), response (dcid 0x0041),
    # then an RFCOMM UIH frame on DLCI 2 with credit byte, payload split over two ACL fragments.
    def rec(rx, pkt, ts=BTSNOOP_EPOCH_OFFSET_US):
        return struct.pack(">IIIIq", len(pkt), len(pkt), int(rx), 0, ts) + pkt

    def acl(pb, body, handle=0x0003):
        return bytes([H4_ACL]) + struct.pack("<HH", handle | (pb << 12), len(body)) + body

    def l2(cid, p):
        return struct.pack("<HH", len(p), cid) + p

    req = l2(1, bytes([L2CAP_CONN_REQ, 7]) + struct.pack("<HHH", 4, PSM_RFCOMM, 0x0040))
    rsp = l2(1, bytes([L2CAP_CONN_RSP, 7]) + struct.pack("<HHHHH", 8, 0x0041, 0x0040, 0, 0))
    payload = bytes.fromhex("3e0c00000000020c3c")
    rf = bytes([(2 << 2) | 0x3, RFCOMM_UIH | RFCOMM_PF, (len(payload) << 1) | 1, 0x05]) + payload + b"\x00"
    frame = l2(0x0041, rf)
    log = BTSNOOP_MAGIC + struct.pack(">II", 1, 1002)
    log += rec(0, acl(2, req)) + rec(1, acl(2, rsp))
    log += rec(0, acl(2, frame[:6])) + rec(0, acl(1, frame[6:]))
    out = list(rfcomm_frames(l2cap_frames(records(log))))
    assert len(out) == 1, out
    _ts, rx, handle, dlci, info = out[0]
    assert (rx, handle, dlci, info) == (False, 3, 2, payload), out[0]
    assert local_time(BTSNOOP_EPOCH_OFFSET_US) == BTSNOOP_EPOCH
    print("self-test OK")


def main(argv):
    if argv[1:] == ["--self-test"]:
        self_test()
        return
    if len(argv) != 2:
        sys.exit(__doc__)
    with open(argv[1], "rb") as f:
        data = f.read()
    for ts, rx, handle, dlci, info in rfcomm_frames(l2cap_frames(records(data))):
        print(f"{local_time(ts):%H:%M:%S.%f} {'in ' if rx else 'out'} h={handle:#05x} dlci={dlci:<2} {info.hex()}")


if __name__ == "__main__":
    main(sys.argv)
