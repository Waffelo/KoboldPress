# Printer protocol notes

These are KoboldPress's developer notes for the Canon Zoemini 2 / Ivy 2 (PV-223) Bluetooth protocol. They summarise what the app implements. They are not a full specification.

The authoritative reference is [`protocol.md` in m4mmon/canon_zoemini2](https://github.com/m4mmon/canon_zoemini2/blob/main/protocol.md) (MIT, by "The zoemini contributors", written against commit `ccd2d7a`). If this file and that one disagree, theirs wins. Tell the owner and fix this file. The original reverse engineering came from [dtgreene/ivy2](https://github.com/dtgreene/ivy2). KoboldPress credits both in the README and NOTICE.

All multi-byte integers are big-endian. `p[n]` means payload byte `n`, which is frame byte `8 + n`.

## 1. Transport

| Item | Value |
|---|---|
| Radio | Bluetooth Classic (BR/EDR), not BLE |
| Profile | RFCOMM (SPP), **channel 1** |
| SPP UUID | `00001101-0000-1000-8000-00805f9b34fb` |
| Other RFCOMM services | Channels 22, 23, 25 exist. They do not carry the protocol. Ignore them |
| Name | `Canon (XX:XX) Mini Printer` (the official app also accepts `... Instant Camera`) |
| Pairing | Just Works, no PIN |
| Connections | One at a time. If the Canon app is connected, ours fails |
| Exchange | Strict request/response. Send one command, wait for its answer, then send the next |
| Response delay | 0.1 to 0.7 s typical. Use a timeout of several seconds |
| Link drop | The printer closes the link about 20 s after a print. This is normal. Reconnect for the next job |

## 2. Frame layout

Every frame, in both directions, is **34 bytes**: an 8-byte header and a 26-byte payload. Unused bytes are `0x00`.

| Bytes | Field | Command (host to printer) | Response (printer to host) |
|---|---|---|---|
| 0-1 | Start code | `43 0F` | `43 F0` |
| 2-3 | Device type | `00 01` (`FF FF` for START_SESSION) | `00 01` |
| 4 | Device code | `20` (`FF` for START_SESSION) | Product code (`21` on the Zoemini 2) |
| 5-6 | Command | Command code | Code of the command answered |
| 7 | Access / error | `00` = read, `01` = write | Error code (section 6) |
| 8-33 | Payload | 26 bytes | 26 bytes |

The incoming RFCOMM stream has no other framing. Collect bytes and resync on `43 F0`.

## 3. Commands

| Code | Name | Used by KoboldPress | Notes |
|---|---|---|---|
| `0x0000` | START_SESSION | Yes | Returns battery and MTU |
| `0x0101` | STATUS | Yes | Battery, state, flags, progress |
| `0x0102` | GET_INFO | Yes | Bluetooth address, serial number, model |
| `0x0103` | SETTING | Yes | Read or write settings (section 5) |
| `0x0301` | PRINT_READY | M2 | Announces the JPEG size. p[0-3] = size (uint32), p[4] = `01`, p[5] = `01` |
| `0x0302` | PRINT_RECEIVE_DATA_ACK | M2 | Sent by the printer after the last JPEG byte. Means "received", not "printed" |
| `0xFFFF` | REBOOT | **No** | Not used by the app |
| `0x0201`-`0x0203` | Firmware update | **Never** | Could brick the printer. The protocol module must refuse to build them |

START_SESSION response: p[0] = `01` (unknown), p[1-2] = power word, p[3-4] = MTU (uint16, `0xFFFF` on the Zoemini 2, treated as "no limit").

GET_INFO response: p[0-5] Bluetooth address, p[6] = n, then n bytes of serial number, then one byte m, then m bytes of model (`PV223`). Total n + m is at most 18.

## 4. STATUS

| Payload | Field | Decoding |
|---|---|---|
| p[0-1] | Power word | Bits 0-6: battery %. Bit 7: charging. High byte: raw voltage (unit unknown, ignored) |
| p[2] | Error code | Section 6 |
| p[3] | Queue status | Table below |
| p[4-5] | Flags (uint16) | Table below |
| p[6] | Print progress | 25, 50, 75, 100 during a print. Stays 100 after READY |

Queue status:

| Value | Name | Meaning |
|---|---|---|
| `0x00` | READY | Idle. If a print was running, it is done |
| `0x01` | PRINT_PREPARATION | Preparing. Can also appear briefly after printing |
| `0x04` | PRINT_PRINTING | Printing |
| `0x10` | PAPER_JAM | Paper jam |
| `0xF0` | TRANSIENT_ERROR | See error code |
| `0xF1` | RECOVERABLE_ERROR | See error code |

Flags (these are the only way an idle printer reports an open cover or no paper, so check them before every print):

| Bit | Meaning |
|---|---|
| 0 | Cover open |
| 1 | Out of paper |
| 2 | Wrong paper |
| 3 | Reading the blue Smart Sheet (about 35 s after loading a new pack). Do not print while set |
| 4 | Smart Sheet error |

## 5. Settings

SETTING read: `43 0F 00 01 20 01 03 00 ...`. Write: same, with byte 7 = `01` and p[0] = minutes.

**The auto power-off delay can be written over the protocol.** Allowed values are 3, 5 and 10 minutes. The printer stores it and keeps it across power cycles. No commit command is needed. This answers the open question in CLAUDE.md section 15.

A read or write answers with:

| Payload | Field |
|---|---|
| p[0] | Auto power-off delay (minutes) |
| p[1-3] | Firmware version, shown as `a.b.c` (`01 04 0D` is 1.4.13) |
| p[5] | TMD version, shown as `0.0.x` |
| p[6-7] | Photos printed (uint16, calibration sheets not counted) |
| p[4], p[8-10] | Unknown, ignored |

## 6. Error codes and messages

Error codes appear in frame byte 7 of responses and in STATUS p[2]. `0x1X` codes stop a print before it starts. `0x2X` codes happen during a print. A paper jam has no error code; it is queue status `0x10`.

All user-facing text lives in `strings.xml` (en, cs, sk, de, ru). The English text below is the intended wording.

| Code | Name | Message we show |
|---|---|---|
| `0x11` | BUSY | Printer is busy |
| `0x12` | HIGH_TEMPERATURE | Printer is too hot. Wait a moment |
| `0x13` | LOW_TEMPERATURE | Printer is too cold. Wait a moment |
| `0x14` | BATTERY_TOO_LOW | Charge the printer |
| `0x15` | OPEN_COVER | Close the printer cover |
| `0x16` | PAPER_EMPTY | Load paper |
| `0x17` | WRONG_SMART_SHEET | Wrong Smart Sheet. Use the blue sheet from this pack |
| `0x21` | PRINT_DATA_ERROR | The printer rejected the image |
| `0x22` | PRINT_OPEN_COVER | Close the printer cover |
| `0x23` | PRINT_PAPER_EMPTY | Load paper |
| `0x24` | PRINT_WRONG_SMART_SHEET | Wrong Smart Sheet. Use the blue sheet from this pack |
| `0x25` | CAMERA_WRITE_ERROR | Not expected on this printer. Show a generic error |
| queue `0x10` | PAPER_JAM | Paper jam. Open the cover and remove the sheet |

Flags map to the same messages: bit 0 is "Close the printer cover", bit 1 is "Load paper", bit 2 and bit 4 are "Wrong Smart Sheet", bit 3 is "Printer is preparing new paper. Please wait". Unknown codes show a generic error with the raw code.

## 7. Print sequence

1. Connect RFCOMM channel 1.
2. START_SESSION. Read battery and MTU.
3. STATUS. Require READY, error `0x00`, flags 0-4 clear. Wait while flag 3 is set.
4. PRINT_READY with the JPEG size. A non-zero error byte means refused.
5. Write the raw JPEG in chunks (at most MTU; we use 4 KB so progress is exact). No header, no per-chunk ack, no pacing. About 100 KB/s.
6. The printer sends PRINT_RECEIVE_DATA_ACK.
7. Poll STATUS every 2 s (limit 5 s) until READY. There is no end-of-print message. A print takes about 50 s after the transfer.
8. If the link drops after progress reached 100 %, count the print as done.

**A print cannot be cancelled once the JPEG transfer starts.** The UI must say so.

The image format (640 x 1608, rotation, edge fill, JPEG 4:4:4 quality 90) belongs to the render pipeline, see CLAUDE.md section 6.

### First real print (2026-12-14, firmware 1.4.13)

213 088 bytes of JPEG, sent and acknowledged in 1.8 s. STATUS was polled every 2 s.

| Seconds after the acknowledgement | Queue status | Progress |
|---|---|---|
| 4 | PRINT_PREPARATION | 25 |
| 8 to 16 | PRINT_PRINTING | 25 |
| 20 to 28 | PRINT_PRINTING | 50 |
| 33 to 37 | PRINT_PRINTING | 75 |
| 41 to 49 | PRINT_PRINTING | 100 |
| 53 | PRINT_PREPARATION | 100 |
| 55 | READY | 100 |

The reported battery level fell from 58 % to 40 % at READY. The app closes the link itself after a print, so the time until the printer drops it is still unknown.

## 8. How KoboldPress maps this

Names marked (planned) are intended for M1 and may change.

| Module | Piece | Role |
|---|---|---|
| `protocol` (pure Kotlin, no `android.*`) | `PrinterTransport` interface | `connect`, `write`, `incoming`, `close` |
| | `Frame` (planned) | 34-byte frame, header fields, payload accessors |
| | `CommandFrames` (planned) | Builders for START_SESSION, STATUS, GET_INFO, SETTING. No builder for `0x0201`-`0x0203`; REBOOT has a builder but the UI never exposes it |
| | `FrameReader` (planned) | Accumulates the byte stream, resyncs on `43 F0` |
| | Decoders (planned) | Status, power word, queue status, flags, error codes, info, settings |
| | `PrinterClient` (planned) | Request/response over a `PrinterTransport`, with timeouts. Print state machine comes in M2 |
| `bluetooth` (Android) | `RfcommTransport` (planned) | `createInsecureRfcommSocketToServiceRecord(SPP_UUID)`, fallback to reflection `createInsecureRfcommSocket(1)` |
| | Pairing (planned) | CompanionDeviceManager association filtered by name `^Canon\s(.*?)\s(Mini Printer\|Instant Camera)$`. Fallback: open Bluetooth settings. No scan or location permission |
| | Saved printers (planned) | DataStore: nickname, MAC, model, firmware, last battery |

Tests use golden frames from m4mmon's Python tool (see section 4 of their document for typical frames) and a fake `PrinterTransport`.

## 9. Open questions for the real printer

These cannot be answered from m4mmon's notes. Status queries and connecting are fine at any time. **Anything that needs a real print is M2 only, and each real print needs the owner's explicit OK, because every sheet costs paper.**

| Question | Why it matters | Needs a print? |
|---|---|---|
| Time between each 25 % progress step | Print animation estimate | Yes |
| Exact time until the link drops after a print | Reconnect logic | Yes |
| Several prints in one session without reconnecting | Queue speed | Yes |
| Does a write of the power-off delay persist on our unit | Settings screen | No |
| Behaviour with low battery, or cover opened mid-print | Error handling | Partly (risky) |
| Meaning of unknown fields (START_SESSION p[0], PRINT_READY p[4-5], SETTING p[4], p[8-10]) | Not needed now | No |

Log the timestamp of every STATUS change during the first real print into `docs/` so the animation can match it.

As seen by the owner: the sheet starts to come out about 29 s after tapping Print, long after the first
25 % report, and it leaves the printer with the top of the picture first.
