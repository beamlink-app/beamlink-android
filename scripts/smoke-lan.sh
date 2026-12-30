#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
WORKSPACE_DIR="$(cd "$APP_DIR/.." && pwd)"

HOST="${BEAMLINK_HOST_IP:-${1:-}}"
PORT="${BEAMLINK_HOST_PORT:-${2:-49200}}"
FINGERPRINT="${BEAMLINK_HOST_FINGERPRINT:-${3:-}}"
LOG_PATH="${BEAMLINK_SMOKE_LOG:-$WORKSPACE_DIR/.sisyphus/evidence/manual-android-lan-smoke.log}"

mkdir -p "$(dirname "$LOG_PATH")"

if [[ -z "$HOST" || -z "$FINGERPRINT" ]]; then
  {
    printf 'role=android_client\n'
    printf 'host_listen_port=%s\n' "$PORT"
    printf 'fingerprint=%s\n' "${FINGERPRINT:-MISSING}"
    printf 'connection_result=NOT_RUN_MISSING_MANUAL_HOST_OR_FINGERPRINT\n'
    printf 'frame_count_sent=N/A\n'
    printf 'frame_count_assembled=0\n'
    printf 'incomplete_dropped=0\n'
    printf 'fps_estimate=0.00\n'
    printf 'decode_render_availability=NOT_CHECKED\n'
    printf 'error_code=MISSING_MANUAL_INPUT\n'
  } | tee "$LOG_PATH"
  exit 2
fi

{
  printf 'role=android_client\n'
  printf 'host_ip=%s\n' "$HOST"
  printf 'host_listen_port=%s\n' "$PORT"
  printf 'fingerprint=%s\n' "$FINGERPRINT"
  printf 'connection_result=MANUAL_DEVICE_E2E_REQUIRED\n'
  printf 'frame_count_sent=N/A\n'
  printf 'frame_count_assembled=0\n'
  printf 'incomplete_dropped=0\n'
  printf 'fps_estimate=0.00\n'
  printf 'decode_render_availability=JVM_FAKE_PATH_VERIFIED_BY_GRADLE_TESTS\n'
  printf 'error_code=REAL_DEVICE_NOT_AUTOMATED\n'
  (cd "$APP_DIR" && ./gradlew testDebugUnitTest --tests '*Integration*' --console=plain)
} | tee "$LOG_PATH"
