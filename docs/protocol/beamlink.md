# BeamLink Protocol Contract

## Scope

BeamLink protocol version `2` carries a direct LAN, explicitly paired audio/video session from the macOS host to the Android client.

- Transport: QUIC connection.
- Control path: one reliable bidirectional QUIC stream.
- Video path: QUIC DATAGRAM chunks only, stream ID `1`.
- Audio path: QUIC DATAGRAM packets only, stream ID `2`.
- Media: H.264 Annex-B access units plus AAC LC audio packets.
- Security: QR-assisted local pairing plus self-signed host certificate pinned by explicit SHA-256 fingerprint verification on Android.

M1 has no account, relay, cloud, signaling, discovery, clipboard, file transfer, adaptive bitrate, or alternate transport path.

## Version

- `protocol_version` is `2`.
- Every control message and every video datagram header carries `protocol_version`.
- Any peer receiving a different version fails fast:
  - send `ERROR` with `PROTOCOL_VERSION_MISMATCH` when the reliable stream is available;
  - stop accepting further control messages and video chunks;
  - close the session.
- Version negotiation is not part of M1.

## Session handshake

1. macOS displays a local QR payload containing `{name, host, port, fingerprint, protocol, version}`.
2. Android scans the QR payload and requires explicit user verification of the displayed SHA-256 fingerprint.
3. Android opens a QUIC connection to the QR `host` and `port` on the LAN only.
4. During QUIC TLS setup, Android validates the presented self-signed host certificate against the verified SHA-256 hex fingerprint.
5. If the fingerprint differs, Android rejects the connection with `PIN_MISMATCH`. No Trust On First Use is allowed.
6. Android opens the reliable control stream and sends `PAIRING_REQUEST` with its persistent `device_id` UUID and public key fingerprint.
7. macOS replies with `PAIRING_RESPONSE` after explicit approval, or `PAIRING_REJECT` and closes without storing trust state.
8. After accepted pairing, Android sends `HELLO` with `protocol_version=2` and client capabilities.
9. macOS validates the version and replies with `HELLO` containing the selected `session_id` UUID.
10. Android sends `START_VIDEO` when ready to receive frames.
11. macOS starts sending H.264 video as QUIC DATAGRAM chunks with the selected `session_id`.

Reconnect creates a new QUIC connection and a new `session_id`. Frame monotonicity resets only after reconnect.

## Control stream

Control messages are UTF-8 JSON objects carried on the reliable stream. Each object is length-prefixed by a 32-bit unsigned big-endian byte count.

Required message types:

- `HELLO`
- `PAIRING_REQUEST`
- `PAIRING_RESPONSE`
- `PAIRING_REJECT`
- `AUDIO_CONFIG`
- `START_VIDEO`
- `STOP_VIDEO`
- `REQUEST_KEYFRAME`
- `TELEMETRY_REPORT`
- `ERROR`
- `DISCONNECT`

Control messages must include:

- `type`: one of the required message types.
- `protocol_version`: UInt16, always `2` in M2.
- `session_id`: UUID string after the host assigns it; absent in pairing messages and the first Android `HELLO`.

`REQUEST_KEYFRAME` is sent by Android when the decoder cannot continue from available frames, after an incomplete frame drop, or after reconnect. The host must encode the next available frame as an IDR and include SPS/PPS before it.

`AUDIO_CONFIG` is sent on the reliable control stream before audio datagrams are decoded. It must include `stream_id=2`, `sample_rate`, `channels`, and `codec` (`aac` for M1). Android drops audio datagrams received before a valid `AUDIO_CONFIG`.

## Video datagram stream

Each QUIC DATAGRAM contains one binary chunk:

```text
Datagram = DatagramHeader || payload
```

All integer fields are unsigned big-endian.

| Field | Type | Bytes | Rule |
|---|---:|---:|---|
| `protocol_version` | UInt16 | 2 | Must equal `2`. |
| `session_id` | UUID bytes | 16 | Must match the active session. |
| `stream_id` | UInt16 | 2 | `1` for M1 video. |
| `frame_id` | UInt64 | 8 | Strictly increasing per encoded frame. |
| `chunk_index` | UInt16 | 2 | Zero-based index in the frame. |
| `chunk_count` | UInt16 | 2 | Total chunks for the frame; must be `>= 1`. |
| `timestamp_us` | UInt64 | 8 | Capture timestamp in microseconds. |
| `flags` | UInt16 | 2 | Bit flags defined below. |
| `payload_len` | UInt16 | 2 | Payload byte length following the header. |

Header size is 44 bytes. A datagram is invalid if `payload_len` does not equal the actual payload length.

## Audio datagram stream

Each audio QUIC DATAGRAM contains one encoded audio access unit:

```text
AudioDatagram = AudioDatagramHeader || payload
```

All integer fields are unsigned big-endian.

| Field | Type | Bytes | Rule |
|---|---:|---:|---|
| `protocol_version` | UInt16 | 2 | Must equal `2`. |
| `stream_id` | UInt16 | 2 | `2` for M1 audio. |
| `packet_id` | UInt64 | 8 | Strictly increasing per encoded packet. |
| `timestamp_us` | UInt64 | 8 | Capture timestamp in microseconds. |

Header size is 20 bytes. Audio payload must be non-empty and no larger than 16 KiB.

### Flags

| Bit | Name | Meaning |
|---:|---|---|
| 0 | `KEYFRAME` | Frame is an IDR access unit. |
| 1 | `FRAME_START` | First chunk of the access unit. |
| 2 | `FRAME_END` | Last chunk of the access unit. |
| 3 | `CONFIG` | Payload includes codec configuration bytes such as SPS/PPS. |

Unused flag bits must be zero.

## Frame IDs, ordering, and wrap

- `frame_id` is UInt64.
- Sender starts at `1` for a new session and increments by `1` per access unit.
- UInt64 wrap is not expected in M1. A sender reaching `UInt64.max` must send `DISCONNECT` and stop video.
- Receiver fails the session if a new frame is non-monotonic, except after reconnect with a new `session_id`.
- Chunks for the same `frame_id` may arrive out of order and are reassembled by `chunk_index`.
- `chunk_index` must be `< chunk_count`. Duplicate chunks are ignored after the first valid copy.

## Reassembly and drop policy

- One H.264 access unit equals one BeamLink frame.
- A frame is complete only when all chunks `0...(chunk_count - 1)` are present and every payload length is valid.
- Incomplete frame timeout: `100ms` from arrival of the first chunk for that `frame_id`.
- On timeout, drop the frame and emit `ERROR` code `INCOMPLETE_FRAME_DROPPED` on the control stream.
- Android should send `REQUEST_KEYFRAME` after dropping an incomplete frame.
- Complete-frame queue bound: maximum `3` complete frames waiting for decode.
- In-flight incomplete-frame bound: maximum `8` frames under reassembly.
- When the complete queue is full, keep the newest frames and drop the oldest complete frame.
- When the in-flight bound is exceeded, drop the oldest incomplete frame and report `INCOMPLETE_FRAME_DROPPED`.

## Security contract

- macOS host presents a self-signed certificate.
- The trust identity is the SHA-256 hex fingerprint of the DER certificate bytes.
- Android requires the user or test harness to explicitly verify the QR fingerprint before connecting.
- Fingerprint comparison is exact after normalizing separators and hex letter case.
- Fingerprint mismatch is `PIN_MISMATCH` and terminates the connection before media is accepted.
- Trust On First Use is forbidden; Android must not silently store an unseen fingerprint as trusted.
- Pairing state is created only after `PAIRING_RESPONSE.accepted=true`; `PAIRING_REJECT` must not persist trust.
- Certificate rotation changes the fingerprint and requires manual Android pin update.

## Media contract

- Codec: H.264.
- Byte stream format: Annex-B start codes.
- Frame mapping: exactly one H.264 access unit per BeamLink `frame_id`.
- SPS/PPS must appear before every IDR access unit.
- B-frames are not allowed.
- IDR interval: `2` seconds.
- Default output: `720p30`.
- Target bitrate: `4 Mbps`.
- Decoder starts rendering only after receiving an IDR with SPS/PPS.

## Required error codes

- `PIN_MISMATCH`
- `PROTOCOL_VERSION_MISMATCH`
- `INCOMPLETE_FRAME_DROPPED`
- `REQUEST_KEYFRAME`
- `SCREEN_RECORDING_PERMISSION_DENIED`
- `MSQUIC_UNAVAILABLE`
