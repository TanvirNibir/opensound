# Captures

Ground truth for the protocol: what Sony Sound Connect actually sends to and receives from the headset.

## ult900n/ (2026-12-17)

- Headset: WH-ULT900N, firmware 2.1.0. Phone: OnePlus (ColorOS), Sony Sound Connect.
- One fixture file per MVP action. Line format: `<out|in> <hex>`, where `out` is phone → headset. Each line is one RFCOMM payload exactly as sent, so it may hold several frames.
- Made with `tools/make_fixtures.py` from a private btsnoop log. The script keeps only the Sony channel (RFCOMM DLCI 36) inside each action's time window. It zeroes any Bluetooth address and recalculates the checksum, so every frame is still valid.
- The raw log is **not** in the repo: it holds device names, addresses and keys from other devices and services. The owner keeps it at `/Volumes/T9/Projects/opensound-private-captures/`.

## How to capture on a OnePlus/OPPO phone

The normal "Bluetooth HCI snoop log" + bug report route leaves the packet data out on ColorOS. What worked:

1. Developer options → **Enable Bluetooth HCI snoop log** → Enabled, then turn Bluetooth off and on.
2. Do the actions in Sony Sound Connect.
3. **Turn Bluetooth off.** The log is only written to disk at this point.
4. `adb bugreport` and take the newest `FS/data/misc/bluetooth/logs/bthci/CsLog_*/BT_HCI_*.cfa`. It's a standard btsnoop file.
5. `tools/btsnoop_rfcomm.py FILE` lists the RFCOMM frames, and `tools/make_fixtures.py` writes the fixtures (edit its `ACTIONS` time windows for a new capture).

On stock Android the log is `FS/data/misc/bluetooth/logs/btsnoop_hci.log` in the bug report.
