# BeamLink Error Codes

Errors are stable string codes carried in `ERROR.code`, surfaced in logs, and used by tests. Fatal errors close the active session after the `ERROR` message is sent when the control stream is usable.

| Code | Fatal | Source | Meaning | Required handling |
|---|---|---|---|---|
| `PIN_MISMATCH` | Yes | Android security | Presented host certificate SHA-256 hex fingerprint differs from the manually entered pin. | Reject connection, accept no media, require manual pin correction. |
| `PROTOCOL_VERSION_MISMATCH` | Yes | Either peer | `protocol_version` is not `2` in a control message or datagram. | Fail fast, stop all streams for the session, close connection. |
| `INCOMPLETE_FRAME_DROPPED` | No | Android reassembler | A frame missed one or more chunks after `100ms`, or in-flight frame bound was exceeded. | Drop the incomplete frame, increment telemetry, send `REQUEST_KEYFRAME`. |
| `REQUEST_KEYFRAME` | No | Android decoder/reassembler | Decoder needs a fresh IDR with SPS/PPS after startup, reconnect, reset, or incomplete frame drop. | Host encodes next available frame as IDR with SPS/PPS. |
| `SCREEN_RECORDING_PERMISSION_DENIED` | Yes | macOS capture | ScreenCaptureKit permission is not granted for real capture. | Do not crash; report deterministic error and keep fake-source tests usable. |
| `MSQUIC_UNAVAILABLE` | Yes | Either peer transport | Required msquic runtime, source, build artifact, or native linkage is missing. | Fail with actionable setup text; do not silently use another video transport. |

## Error payload rules

`ERROR` control messages include:

| Field | Type | Rule |
|---|---|---|
| `type` | String | `ERROR` |
| `protocol_version` | UInt16 | Must be `2`. |
| `session_id` | UUID string | Required when known. |
| `code` | String | One of the codes in this document. |
| `message` | String | Stable diagnostic text. |
| `fatal` | Boolean | Must match the code table unless a lower-level connection failure prevents delivery. |
| `frame_id` | UInt64 | Optional, only when the error is tied to a frame. |

## Security failures

`PIN_MISMATCH` is decided before media starts. The Android client compares the manually entered SHA-256 hex fingerprint with the DER certificate fingerprint presented by macOS. Separator and hex case normalization are allowed; accepting an unseen fingerprint automatically is forbidden.

## Version failures

`PROTOCOL_VERSION_MISMATCH` applies to both reliable control messages and video datagram headers. The receiver must not attempt compatibility behavior. The session is closed immediately after the error is reported when reporting is possible.

## Frame drop failures

`INCOMPLETE_FRAME_DROPPED` is emitted when:

- all chunks for a `frame_id` are not present within `100ms` of the first chunk;
- more than `8` incomplete frames are in flight and the oldest incomplete frame is evicted;
- a malformed chunk prevents the frame from becoming complete.

The complete-frame queue remains bounded at `3`. When full, the receiver keeps the newest complete frames and drops older complete frames without treating that as a fatal protocol error.

## Keyframe requests

`REQUEST_KEYFRAME` can appear as an error code for telemetry and as a control message type for the actual request. It is not fatal. The host must respond by making the next available frame an IDR access unit and including SPS/PPS before that IDR.

## Runtime availability failures

`SCREEN_RECORDING_PERMISSION_DENIED` and `MSQUIC_UNAVAILABLE` are deterministic runtime errors. They must be logged with enough detail for tests and setup scripts to assert the failure mode.
