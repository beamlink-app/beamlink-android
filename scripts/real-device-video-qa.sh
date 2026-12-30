#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
WORKSPACE_DIR="$(cd "$APP_DIR/.." && pwd)"

ADB="${ADB:-adb}"
ADB_ENDPOINT="${BEAMLINK_ADB_ENDPOINT:-${1:-}}"
HOST="${BEAMLINK_HOST_IP:-${2:-}}"
PORT="${BEAMLINK_HOST_PORT:-${3:-49200}}"
FINGERPRINT="${BEAMLINK_HOST_FINGERPRINT:-${4:-}}"
EVIDENCE_DIR="${BEAMLINK_E2E_EVIDENCE_DIR:-$WORKSPACE_DIR/.omo/ulw-black-screen/real-device}"
APK_PATH="$APP_DIR/app/build/outputs/apk/debug/app-debug.apk"
PACKAGE="com.getbeamlink"
ACTIVITY="$PACKAGE/.MainActivity"

mkdir -p "$EVIDENCE_DIR"

LOGCAT_PATH="$EVIDENCE_DIR/logcat.txt"
SCREENSHOT_PATH="$EVIDENCE_DIR/screenshot.png"
RAW_SCREENSHOT_PATH="$EVIDENCE_DIR/screenshot.raw"
SUMMARY_PATH="$EVIDENCE_DIR/summary.txt"

fail() {
  printf 'result=FAIL\nreason=%s\n' "$1" | tee "$SUMMARY_PATH"
  exit 1
}

if [[ -z "$HOST" || -z "$FINGERPRINT" ]]; then
  fail "missing host or fingerprint; set BEAMLINK_HOST_IP and BEAMLINK_HOST_FINGERPRINT"
fi

if [[ -n "$ADB_ENDPOINT" ]]; then
  "$ADB" connect "$ADB_ENDPOINT" || true
fi

if ! "$ADB" devices -l | awk 'NR > 1 && $2 == "device" { found=1 } END { exit found ? 0 : 1 }'; then
  fail "no adb device connected"
fi

(cd "$APP_DIR" && ./gradlew assembleDebug --console=plain)

"$ADB" install -r "$APK_PATH"
"$ADB" logcat -c
"$ADB" shell am start -S \
  -n "$ACTIVITY" \
  --es com.getbeamlink.DEBUG_AUTOCONNECT_HOST "$HOST" \
  --ei com.getbeamlink.DEBUG_AUTOCONNECT_PORT "$PORT" \
  --es com.getbeamlink.DEBUG_AUTOCONNECT_FINGERPRINT "$FINGERPRINT"

sleep "${BEAMLINK_E2E_WAIT_SECONDS:-12}"

"$ADB" logcat -d -v time \
  BeamLinkMsQuic:D BeamLinkVideo:D RemoteSurfaceView:D BeamLinkClient:D '*:S' > "$LOGCAT_PATH"
"$ADB" exec-out screencap -p > "$RAW_SCREENSHOT_PATH"
python3 - "$RAW_SCREENSHOT_PATH" "$SCREENSHOT_PATH" <<'PY'
from pathlib import Path
import sys

source = Path(sys.argv[1])
destination = Path(sys.argv[2])
data = source.read_bytes()
png_signature = b"\x89PNG\r\n\x1a\n"
offset = data.find(png_signature)
if offset < 0:
    raise SystemExit("screencap output did not contain a PNG signature")
destination.write_bytes(data[offset:])
PY

native_datagrams="$(grep -c 'beamlink_msquic_video_datagram_received' "$LOGCAT_PATH" || true)"
completed_frames="$(grep -c 'Frame completed frameId=' "$LOGCAT_PATH" || true)"
accepted_frames="$(grep -c 'Video frame accepted count=' "$LOGCAT_PATH" || true)"
rendered_frames="$(grep -c 'Video frame rendered count=' "$LOGCAT_PATH" || true)"
decoded_frames="$(grep -c 'MediaCodec decoded frame count=' "$LOGCAT_PATH" || true)"
protocol_mismatch="$(grep -c 'protocol_version_mismatch' "$LOGCAT_PATH" || true)"
invalid_header="$(grep -c 'invalid_header' "$LOGCAT_PATH" || true)"

{
  printf 'result=%s\n' "PENDING"
  printf 'adb_endpoint=%s\n' "${ADB_ENDPOINT:-}"
  printf 'host=%s\n' "$HOST"
  printf 'port=%s\n' "$PORT"
  printf 'fingerprint=%s\n' "$FINGERPRINT"
  printf 'native_datagrams=%s\n' "$native_datagrams"
  printf 'completed_frames=%s\n' "$completed_frames"
  printf 'accepted_frames=%s\n' "$accepted_frames"
  printf 'decoded_frames=%s\n' "$decoded_frames"
  printf 'rendered_frames=%s\n' "$rendered_frames"
  printf 'protocol_mismatch=%s\n' "$protocol_mismatch"
  printf 'invalid_header=%s\n' "$invalid_header"
  printf 'logcat=%s\n' "$LOGCAT_PATH"
  printf 'screenshot=%s\n' "$SCREENSHOT_PATH"
} > "$SUMMARY_PATH"

if [[ "$protocol_mismatch" != "0" ]]; then
  fail "protocol_version_mismatch appeared in logcat"
fi
if [[ "$native_datagrams" == "0" ]]; then
  fail "no native video datagrams received"
fi
if [[ "$completed_frames" == "0" && "$accepted_frames" == "0" ]]; then
  fail "no Kotlin video frame completed or accepted"
fi
if [[ "$rendered_frames" == "0" && "$decoded_frames" == "0" ]]; then
  fail "no rendered or decoded frame observed"
fi

sed -i.bak 's/^result=PENDING$/result=PASS/' "$SUMMARY_PATH"
rm -f "$SUMMARY_PATH.bak"
cat "$SUMMARY_PATH"
