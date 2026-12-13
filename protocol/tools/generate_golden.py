"""Generate the golden protocol fixtures for the KoboldPress `protocol` module.

The fixtures are produced by the reference Python implementation of the Canon
Zoemini 2 / Ivy 2 protocol, m4mmon/canon_zoemini2 (MIT licence), so the Kotlin
port is checked byte for byte (commands) and value for value (decoders)
against it.

Usage (run in isolated mode, the reference repo is untrusted downloaded code;
only its pure `zoemini.protocol` module is imported, nothing else is run):

    python3 -I protocol/tools/generate_golden.py \
        <path/to/canon_zoemini2/src> \
        protocol/src/test/resources/golden

Writes:
    commands.json   - hex command frames built by `build_command` /
                      `print_ready_command`.
    responses.json  - hex response frames plus the values decoded by
                      `SessionInfo`, `Status`, `DeviceInfo` and `Settings`.

The output is deterministic: re-running it must not change the committed files.
"""
from __future__ import annotations

import json
import struct
import sys
from pathlib import Path


def main() -> None:
    if len(sys.argv) != 3:
        sys.exit("usage: generate_golden.py <canon_zoemini2/src> <output dir>")
    src, out = Path(sys.argv[1]).resolve(), Path(sys.argv[2])
    sys.path.insert(0, str(src))
    from zoemini import protocol as p  # noqa: E402  (path set at runtime)

    out.mkdir(parents=True, exist_ok=True)
    write(out / "commands.json", commands(p))
    write(out / "responses.json", responses(p))


def write(path: Path, data: object) -> None:
    path.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {path}")


def commands(p) -> dict:
    c = p.Command
    frames = {
        "startSession": p.build_command(c.START_SESSION),
        "status": p.build_command(c.STATUS),
        "getInfo": p.build_command(c.GET_INFO),
        "readSettings": p.build_command(c.SETTING),
        "writeAutoOff3": p.build_command(c.SETTING, bytes([3]), write=True),
        "writeAutoOff5": p.build_command(c.SETTING, bytes([5]), write=True),
        "writeAutoOff10": p.build_command(c.SETTING, bytes([10]), write=True),
        "printReady0": p.print_ready_command(0),
        "printReady1": p.print_ready_command(1),
        "printReady1157644": p.print_ready_command(1157644),
        "printReadyMax": p.print_ready_command(0xFFFFFFFF),
        # protocol.md §3.7: 43 0F 00 01 20 FF FF 01 01 00 ...
        "reboot": p.build_command(c.REBOOT, bytes([1]), write=True),
    }
    return {name: frame.hex() for name, frame in frames.items()}


def response(p, command: int, payload: bytes, *, code: int = 0x21, error: int = 0) -> bytes:
    head = p.RESPONSE_START + struct.pack(">HBHB", p.DEVICE_TYPE, code, command, error)
    return (head + payload).ljust(p.FRAME_LEN, b"\x00")


def frame_fields(f) -> dict:
    return {
        "deviceType": f.device_type,
        "deviceCode": f.device_code,
        "command": f.command,
        "status": f.status,
    }


def power(w) -> dict:
    return {"battery": w.battery, "charging": w.on_mains, "voltageRaw": w.voltage_raw}


def status_payload(power_word: int, error: int, queue: int, flags: int, progress: int) -> bytes:
    return struct.pack(">HBBHb", power_word, error, queue, flags, progress)


def responses(p) -> dict:
    c = p.Command
    out: dict = {"session": [], "status": [], "deviceInfo": [], "settings": []}

    # --- START_SESSION (protocol.md §6 typical frame + an on-battery variant) ---
    for name, raw in {
        "typical": bytes.fromhex("43f0000121000000" "018264ffff"),
        "battery42Mtu650": response(p, c.START_SESSION, struct.pack(">BHH", 1, 0x7A2A, 650)),
    }.items():
        raw = raw.ljust(p.FRAME_LEN, b"\x00")
        f = p.Frame.parse(raw)
        s = p.SessionInfo.from_frame(f)
        out["session"].append({
            "name": name, "hex": raw.hex(), "frame": frame_fields(f),
            "power": power(s.power), "mtu": s.mtu, "unknown8": s.unknown8,
        })

    # --- STATUS ---
    cases = {
        "typicalReadyMains": bytes.fromhex("43f0000121010100" "81e40000000000"),
        "batteryOnly55": response(p, c.STATUS, status_payload(0x9037, 0, 0x00, 0, 0)),
        "preparation25": response(p, c.STATUS, status_payload(0x81E4, 0, 0x01, 0, 25)),
        "printing50": response(p, c.STATUS, status_payload(0x81E4, 0, 0x04, 0, 50)),
        "printing75": response(p, c.STATUS, status_payload(0x81E4, 0, 0x04, 0, 75)),
        "doneReady100": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0, 100)),
        "paperJam": response(p, c.STATUS, status_payload(0x81E4, 0, 0x10, 0, 50)),
        "transientError": response(p, c.STATUS, status_payload(0x81E4, 0x12, 0xF0, 0, 0)),
        "recoverableError": response(p, c.STATUS, status_payload(0x81E4, 0x23, 0xF1, 0, 25)),
        "coverOpen": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x01, 0)),
        "noPaper": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x02, 0)),
        "wrongPaper": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x04, 0)),
        "calibrating": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x08, 0)),
        "smartSheetError": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x10, 0)),
        "coverOpenAndNoPaper": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x03, 0)),
        "unknownFlagBits": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0x8020, 0)),
        "busyError": response(p, c.STATUS, status_payload(0x81E4, 0x11, 0x00, 0, 0)),
        "batteryTooLow": response(p, c.STATUS, status_payload(0x6405, 0x14, 0x00, 0, 0)),
        "unknownError": response(p, c.STATUS, status_payload(0x81E4, 0x3C, 0x00, 0, 0)),
        "unknownQueueStatus": response(p, c.STATUS, status_payload(0x81E4, 0, 0x42, 0, 0)),
        "negativeProgress": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0, -1)),
        "productCode20": response(p, c.STATUS, status_payload(0x81E4, 0, 0x00, 0, 0), code=0x20),
        "printReceiveDataAck": response(p, c.PRINT_RECEIVE_DATA_ACK, status_payload(0x81E4, 0, 0, 0, 0)),
    }
    for name, raw in cases.items():
        raw = raw.ljust(p.FRAME_LEN, b"\x00")
        f = p.Frame.parse(raw)
        s = p.Status.from_frame(f)
        out["status"].append({
            "name": name, "hex": raw.hex(), "frame": frame_fields(f),
            "power": power(s.power), "error": s.error, "errorName": p.ErrorCode.describe(s.error),
            "queueStatus": s.queue_status, "queueStatusName": s.queue_status_name,
            "queueFlags": int(s.queue_flags), "progress": s.progress,
            "blockingReason": s.blocking_reason(),
        })

    # --- GET_INFO ---
    def info_payload(mac: str, serial: bytes, model: bytes) -> bytes:
        return bytes.fromhex(mac.replace(":", "")) + bytes([len(serial)]) + serial + bytes([len(model)]) + model

    for name, raw in {
        "navyWhite": response(p, c.GET_INFO, info_payload("00:1B:DC:0F:A1:B2", b"EMFEMUL00001", b"PV223")),
        "pearlWhite": response(p, c.GET_INFO, info_payload("AA:BB:CC:DD:EE:FF", b"XXBQ12345678", b"PV223")),
        "productCode22": response(p, c.GET_INFO, info_payload("01:02:03:04:05:06", b"ABA000000001", b"PV223"), code=0x22),
        "emptyStrings": response(p, c.GET_INFO, info_payload("00:00:00:00:00:00", b"", b"")),
        # serial length larger than the payload: decoders must clamp, not crash
        "oversizedSerialLength": response(
            p, c.GET_INFO, bytes.fromhex("112233445566") + bytes([0xFF]) + b"ABCDEFGHIJKLMNOPQRS"),
    }.items():
        f = p.Frame.parse(raw)
        d = p.DeviceInfo.from_frame(f)
        out["deviceInfo"].append({
            "name": name, "hex": raw.hex(), "frame": frame_fields(f),
            "productCode": d.product_code, "btAddress": d.mac, "serial": d.serial, "model": d.model,
        })

    # --- SETTING ---
    for name, raw in {
        "typical": bytes.fromhex("43f0000121010300" "0301040d0518000b000002"),
        "tenMinutes": response(p, c.SETTING, struct.pack(">B3sBBHBH", 10, bytes([2, 0, 1]), 5, 0x1A, 1234, 0, 7)),
        "maxCounters": response(p, c.SETTING, struct.pack(">B3sBBHBH", 5, bytes([255, 255, 255]), 0, 0xFF, 0xFFFF, 3, 0xFFFF)),
    }.items():
        raw = raw.ljust(p.FRAME_LEN, b"\x00")
        f = p.Frame.parse(raw)
        s = p.Settings.from_frame(f)
        out["settings"].append({
            "name": name, "hex": raw.hex(), "frame": frame_fields(f),
            "autoOffMinutes": s.auto_power_off, "firmware": s.firmware_str, "tmdVersion": s.tmd_str,
            "photosPrinted": s.photos_printed, "colourId": s.color_id,
            "unknown4": s.unknown4, "unknown9to10": s.unknown9_10,
        })

    return out


if __name__ == "__main__":
    main()
