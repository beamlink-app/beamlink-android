# BeamLink Messages Contract

## Encoding

Control messages use UTF-8 JSON over the reliable QUIC stream. Every message is prefixed by a 32-bit unsigned big-endian byte length.

All control messages include:

| Field | Type | Rule |
|---|---|---|
| `type` | String | One of the message types in this document. |
| `protocol_version` | UInt16 | Must be `2`. |
| `session_id` | UUID string | Required after the host assigns a session. |
| `timestamp_us` | UInt64 | Sender wall or monotonic event time in microseconds. |

Unknown message types or wrong versions are fatal protocol errors.

## QR pairing payload

macOS renders the local-only pairing QR code as UTF-8 JSON. The connection coordinates do not grant trust by themselves. The on-screen QR also carries an optional single-use `pairing_secret`: whoever scanned it was in front of the Mac, so a pairing request that returns it is approved without the approval prompt.

```json
{
  "name": "MacBook Pro",
  "host": "192.168.0.9",
  "port": 49200,
  "fingerprint": "AB:CD:...",
  "protocol": "beamlink",
  "version": 1
}
```

| Field | Type | Rule |
|---|---|---|
| `name` | String | Human-readable macOS host name. |
| `host` | String | LAN host address or local DNS name. No relay/cloud endpoint. |
| `port` | UInt16 | QUIC UDP listen port. |
| `fingerprint` | String | SHA-256 public key/certificate fingerprint; user verification is mandatory. |
| `protocol` | String | Must be `beamlink`. |
| `version` | UInt16 | QR payload version, currently `1`. |
| `pairing_secret` | String | Optional. 32 random bytes, base64url without padding. Only in the QR drawn on the Mac screen (never in the copied pairing code or CLI output). Lives 10 minutes, single use: a new one replaces it after use or expiry. Clients that do not know the key ignore it. |

The Android client must verify the displayed fingerprint with explicit user approval before sending pairing messages. Trust On First Use is forbidden.

## `HELLO`

Direction: Android to macOS, then macOS to Android.

Android request fields:

| Field | Type | Rule |
|---|---|---|
| `type` | String | `HELLO` |
| `protocol_version` | UInt16 | `2` |
| `client_name` | String | Human-readable client label. |
| `supports_datagram` | Boolean | Must be `true`. |
| `requested_video_stream_id` | UInt16 | `1` for M1. |

macOS response fields:

| Field | Type | Rule |
|---|---|---|
| `type` | String | `HELLO` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | New session UUID. |
| `video_stream_id` | UInt16 | `1`. |
| `default_width` | UInt16 | `1280`. |
| `default_height` | UInt16 | `720`. |
| `default_fps` | UInt16 | `30`. |
| `target_bitrate_bps` | UInt32 | `4000000`. |

Version mismatch must return `ERROR` with `PROTOCOL_VERSION_MISMATCH` when possible and then close.

## `PAIRING_REQUEST`

Direction: Android to macOS.

Sent after scanning the QR payload and before `HELLO`. It requests explicit local pairing for a persistent Android device identity.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `PAIRING_REQUEST` |
| `protocol_version` | UInt16 | `2` |
| `device_name` | String | Human-readable Android device name; non-empty. |
| `device_id` | UUID string | Persistent Android device UUID. |
| `public_key_fingerprint` | String | SHA-256 public key fingerprint; non-empty and explicitly verified. |
| `pairing_secret` | String | Optional. The QR's `pairing_secret`, returned verbatim (QR path only). A match with the Mac's live offer burns the offer and pairs without the approval prompt; a missing, wrong or expired secret falls back to the prompt. A blocked device is rejected either way. |

Only a connection the user started may send `PAIRING_REQUEST`. Automatic reconnects without a stored token end with a re-pair notice instead, and a `PAIRING_REJECT` ends the attempt on every other address of the same Mac.

## `PAIRING_RESPONSE`

Direction: macOS to Android.

Accepts a valid local pairing request after user approval, or at once when the request carried the live QR `pairing_secret`.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `PAIRING_RESPONSE` |
| `protocol_version` | UInt16 | `2` |
| `accepted` | Boolean | `true` only after explicit macOS approval or a matching single-use QR secret. |
| `device_name` | String | Human-readable macOS host name; non-empty. |
| `message` | String | Stable user-safe status text; non-empty. |

## `PAIRING_REJECT`

Direction: macOS to Android.

Rejects a pairing request without creating trust state.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `PAIRING_REJECT` |
| `protocol_version` | UInt16 | `2` |
| `reason` | String | Stable user-safe rejection reason; non-empty. |

## `START_VIDEO`

Direction: Android to macOS.

Starts video datagrams for the active session.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `START_VIDEO` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `stream_id` | UInt16 | `1`. |

The host must start with an IDR frame containing SPS/PPS.

## `STOP_VIDEO`

Direction: Android to macOS.

Stops video datagrams without closing the control stream.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `STOP_VIDEO` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `reason` | String | Stable diagnostic text. |

## `REQUEST_KEYFRAME`

Direction: Android to macOS.

Requests the next encoded frame to be an IDR access unit with SPS/PPS.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `REQUEST_KEYFRAME` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `reason` | String | `startup`, `incomplete_frame`, `decoder_reset`, or `reconnect`. |
| `last_complete_frame_id` | UInt64 | Last frame assembled by Android, or `0`. |

The host should satisfy this on the next available frame and continue monotonic `frame_id` numbering.

## `TELEMETRY_REPORT`

Direction: Android to macOS.

Reports receive/decode state for diagnostics.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `TELEMETRY_REPORT` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `last_complete_frame_id` | UInt64 | Last assembled frame. |
| `complete_queue_depth` | UInt16 | `0...3`. |
| `inflight_frame_count` | UInt16 | `0...8`. |
| `dropped_incomplete_count` | UInt64 | Count since session start. |
| `rendered_frame_count` | UInt64 | Count since session start. |
| `decoder_ready` | Boolean | Whether MediaCodec can accept frames. |
| `rtt_ms` | UInt32 | Optional. Latest ping round-trip time. |
| `jitter_ms` | UInt32 | Optional. Latest ping jitter. |
| `packet_loss_percent` | Double | Optional. Recent chunk loss ratio, `-1.0` when unknown. |
| `decode_latency_ms` | UInt64 | Optional. Decoder latency; omitted when no samples yet. |
| `render_latency_ms` | UInt64 | Optional. Render latency; omitted when no samples yet. |
| `rendered_fps` | Double | Optional. Client-rendered frames per second. |
| `received_fps` | Double | Optional. Client-received frames per second. |

## `INPUT_EVENT`

Direction: Android to macOS.

Transmits normalized remote-control input from Android. Coordinates are normalized to the current streamed screen, where `0.0,0.0` is the top-left and `1.0,1.0` is the bottom-right.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `INPUT_EVENT` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `timestamp_us` | UInt64 | Event timestamp in microseconds since epoch. |
| `event_type` | String | `mouse_move`, `mouse_down`, `mouse_up`, `mouse_scroll`, `key_down`, or `key_up`. |
| `x` | Float64 | Normalized screen x coordinate `0.0...1.0`; required for mouse events. |
| `y` | Float64 | Normalized screen y coordinate `0.0...1.0`; required for mouse events. |
| `button` | Int | Optional mouse button: `0=left`, `1=right`, `2=middle`; required for `mouse_down` and `mouse_up`. |
| `scroll_delta_x` | Float64 | Horizontal scroll delta; required for `mouse_scroll`. |
| `scroll_delta_y` | Float64 | Vertical scroll delta; required for `mouse_scroll`. |
| `key_code` | Int | Android key code; required for `key_down` and `key_up`. |
| `modifier_flags` | Int | Bitmask: bit 0 shift, bit 1 ctrl, bit 2 alt, bit 3 cmd/meta; required for key events. |

Event-specific required fields:

| `event_type` | Required fields |
|---|---|
| `mouse_move` | `x`, `y` |
| `mouse_down` | `x`, `y`, `button` |
| `mouse_up` | `x`, `y`, `button` |
| `mouse_scroll` | `x`, `y`, `scroll_delta_x`, `scroll_delta_y` |
| `key_down` | `key_code`, `modifier_flags` |
| `key_up` | `key_code`, `modifier_flags` |

## `ERROR`

Direction: either peer.

Reports a stable protocol or runtime error code.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `ERROR` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Required when known. |
| `code` | String | One of the documented error codes. |
| `message` | String | Diagnostic text safe for logs. |
| `fatal` | Boolean | `true` if the session closes after this message. |
| `frame_id` | UInt64 | Optional frame related to the error. |

## `DISCONNECT`

Direction: either peer.

Gracefully closes the active session.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `DISCONNECT` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `reason` | String | Stable diagnostic text. |

After `DISCONNECT`, peers must stop sending video chunks for the session.

## Video datagram header

Video chunks are not JSON. Each QUIC DATAGRAM starts with this fixed binary header followed by payload bytes.

All integer fields are unsigned big-endian.

| Field | Type | Bytes | Rule |
|---|---:|---:|---|
| `protocol_version` | UInt16 | 2 | Must equal `2`. |
| `session_id` | UUID/16 bytes | 16 | Active session UUID bytes. |
| `stream_id` | UInt16 | 2 | `1` for video. |
| `frame_id` | UInt64 | 8 | Strictly increasing per access unit. |
| `chunk_index` | UInt16 | 2 | Zero-based chunk index. |
| `chunk_count` | UInt16 | 2 | Total chunk count; must be `>= 1`. |
| `timestamp_us` | UInt64 | 8 | Capture timestamp in microseconds. |
| `flags` | UInt16 | 2 | Bitset: keyframe/start/end/config. |
| `payload_len` | UInt16 | 2 | Payload byte length. |

Header size is 44 bytes. `payload_len` must match the bytes after the header.

Flag bits:

| Bit | Name | Rule |
|---:|---|---|
| 0 | `KEYFRAME` | Set for IDR access units. |
| 1 | `FRAME_START` | Set on `chunk_index=0`. |
| 2 | `FRAME_END` | Set on `chunk_index=chunk_count-1`. |
| 3 | `CONFIG` | Set when payload includes SPS/PPS. |

## Audio datagram header

Audio packets are not JSON. Each QUIC DATAGRAM starts with this fixed binary header followed by AAC-LC payload bytes.

All integer fields are unsigned big-endian.

| Field | Type | Bytes | Rule |
|---|---:|---:|---|
| `protocol_version` | UInt16 | 2 | Must equal `2`. |
| `stream_id` | UInt16 | 2 | `2` for audio. |
| `packet_id` | UInt64 | 8 | Strictly increasing per AAC packet. |
| `timestamp_us` | UInt64 | 8 | Capture timestamp in microseconds. |

Header size is 20 bytes. Payload is raw AAC-LC (48 kHz stereo, 128 kbps) as advertised by `AUDIO_CONFIG`.

## `AUDIO_CONFIG`

Direction: macOS to Android.

Advertises the audio stream format. Sent with `VIDEO_CONFIG` on `HELLO` and `START_VIDEO`; audio datagrams start and stop with the video stream.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `AUDIO_CONFIG` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `stream_id` | UInt16 | `2`. |
| `codec` | String | `aac`. |
| `sample_rate` | UInt32 | `48000`. |
| `channels` | UInt16 | `2`. |
| `target_bitrate_bps` | UInt32 | `128000`. |

## `PING` / `PONG`

Direction: Android to macOS, then macOS to Android.

Latency probe. The host replies to every `PING` with a `PONG` echoing `timestamp_us` and `sequence` so the client can compute RTT.

| Field | Type | Rule |
|---|---|---|
| `type` | String | `PING` or `PONG` |
| `protocol_version` | UInt16 | `2` |
| `session_id` | UUID string | Active session. |
| `timestamp_us` | UInt64 | Echoed from the `PING`. |
| `sequence` | UInt64 | Echoed from the `PING`. |
