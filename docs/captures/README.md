# Captures

Ground truth for the protocol: what Sony Sound Connect actually sends to and receives from the headset.

## ult900n/ (2026-12-17)

- Headset: WH-ULT900N, firmware 2.1.0. Phone: OnePlus (ColorOS), Sony Sound Connect.
- One fixture file per MVP action. Line format: `<out|in> <hex>`, where `out` is phone → headset. Each line is one RFCOMM payload exactly as sent, so it may hold several frames.
- Made with `tools/make_fixtures.py` from a private btsnoop log. The script keeps only the Sony channel (RFCOMM DLCI 36) inside each action's time window. It zeroes any Bluetooth address and recalculates the checksum, so every frame is still valid.
- The raw log is **not** in the repo: it holds device names, addresses and keys from other devices and services. The owner keeps it at `/Volumes/T9/Projects/opensound-private-captures/`.

## How to capture on a OnePlus/OPPO phone

The normal "Bluetooth HCI snoop log" + bug report route leaves the packet data out on ColorOS. What worked:

1. Developer options → **Enable Bluetooth HCI snoop log** → Enabled, **and** dial `*#800#` → start a **Bluetooth** recording. With the Developer option alone, the files hold only the 16-byte header.
2. Connect the headset, then do the actions **within about 30 s**. The OnePlus logger stops recording the headset's traffic after that while staying connected (seen 2026-12-17; the cause is unknown).
3. Restart Bluetooth fully. Plain off/on leaves the low-energy part running. What worked: `adb shell settings put global ble_scan_always_enabled 0`, `adb shell cmd bluetooth_manager disable`, wait for `OFF`, `enable`, then restore the setting. The phone's own log cache deletes finished files soon after, so take the bug report right away.
4. `adb bugreport` and take the newest `FS/data/misc/bluetooth/logs/bthci/CsLog_*/BT_HCI_*.cfa`. It's a standard btsnoop file.
5. `tools/btsnoop_rfcomm.py FILE` lists the RFCOMM frames, and `tools/make_fixtures.py` writes the fixtures (edit its `ACTIONS` time windows for a new capture).

On stock Android the log is `FS/data/misc/bluetooth/logs/btsnoop_hci.log` in the bug report.
