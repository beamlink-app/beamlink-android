#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
WORKSPACE_DIR="$(cd "$APP_DIR/.." && pwd)"
FIXTURE_PATH="${BEAMLINK_FAKE_LAN_FIXTURE:-$WORKSPACE_DIR/MacApp/Tests/Fixtures/protocol/golden_vectors.txt}"
EVIDENCE_PATH="${BEAMLINK_FAKE_LAN_EVIDENCE:-$WORKSPACE_DIR/.sisyphus/evidence/task-11-fake-lan-smoke.txt}"
PORT="${BEAMLINK_LISTEN_PORT:-49200}"

if [[ ! -f "$FIXTURE_PATH" ]]; then
  printf 'role=fake_lan_android_client\n'
  printf 'host_listen_port=%s\n' "$PORT"
  printf 'fingerprint=FIXTURE_ONLY\n'
  printf 'connection_result=FAILED\n'
  printf 'frame_count_sent=N/A\n'
  printf 'frame_count_assembled=0\n'
  printf 'incomplete_dropped=0\n'
  printf 'fps_estimate=0.00\n'
  printf 'decode_render_availability=NOT_CHECKED\n'
  printf 'error_code=FIXTURE_NOT_FOUND\n'
  printf 'fixture_path=%s\n' "$FIXTURE_PATH"
  exit 2
fi

mkdir -p "$(dirname "$EVIDENCE_PATH")"

SESSION_ID="$(awk -F= '$1 == "session_id" { print $2; exit }' "$FIXTURE_PATH")"
EXPECTED_ASSEMBLED="$(awk -F= '$1 == "assembled_frame_ids" { print $2; exit }' "$FIXTURE_PATH")"
EXPECTED_DROPPED="$(awk -F= '$1 == "dropped_frame_ids" { print $2; exit }' "$FIXTURE_PATH")"

if [[ -z "$SESSION_ID" || -z "$EXPECTED_ASSEMBLED" || -z "$EXPECTED_DROPPED" ]]; then
  printf 'error_code=INVALID_FIXTURE\n'
  exit 2
fi

REASSEMBLY_REPORT="$({
  awk -F= '
    function hex2dec(value,    i, digit, digits, result) {
      digits = "0123456789abcdef"
      value = tolower(value)
      result = 0
      for (i = 1; i <= length(value); i++) {
        digit = index(digits, substr(value, i, 1)) - 1
        result = (result * 16) + digit
      }
      return result
    }
    $1 == "datagram_hex" {
      frame = hex2dec(substr($2, 41, 16))
      chunkIndex = hex2dec(substr($2, 57, 4))
      chunkCount = hex2dec(substr($2, 61, 4))
      frames[frame] = 1
      expected[frame] = chunkCount
      seen[frame SUBSEP chunkIndex] = 1
    }
    END {
      for (key in seen) {
        split(key, parts, SUBSEP)
        seenCount[parts[1]]++
      }
      for (frame in frames) {
        printf "%s\t%s\t%s\n", frame, expected[frame], seenCount[frame] + 0
      }
    }
  ' "$FIXTURE_PATH" | sort -n
})"

if [[ -z "$REASSEMBLY_REPORT" ]]; then
  printf 'error_code=INVALID_FIXTURE\n' >&2
  exit 2
fi

assembled=()
dropped=()
while IFS=$'\t' read -r frame_id expected_chunks seen_chunks; do
  [[ -z "$frame_id" ]] && continue
  if [[ "$seen_chunks" -eq "$expected_chunks" ]]; then
    assembled+=("$frame_id")
  else
    dropped+=("$frame_id")
  fi
done <<< "$REASSEMBLY_REPORT"

assembled_joined="$(printf '%s\n' "${assembled[@]}" | paste -sd, -)"
dropped_joined="$(printf '%s\n' "${dropped[@]}" | paste -sd, -)"

if [[ "$assembled_joined" != "$EXPECTED_ASSEMBLED" || "$dropped_joined" != "$EXPECTED_DROPPED" ]]; then
  printf 'reassembly_mismatch expected_assembled=%s actual_assembled=%s expected_dropped=%s actual_dropped=%s\n' \
    "$EXPECTED_ASSEMBLED" "$assembled_joined" "$EXPECTED_DROPPED" "$dropped_joined" >&2
  exit 2
fi

GRADLE_LOG="$(cd "$APP_DIR" && ./gradlew testDebugUnitTest --tests '*Integration*' --console=plain)"

{
  printf '\n## Android fake LAN smoke\n'
  printf 'role=fake_lan_android_client\n'
  printf 'host_listen_port=%s\n' "$PORT"
  printf 'fingerprint=FIXTURE_ONLY\n'
  printf 'connection_result=FAKE_FIXTURE_CONSUMED\n'
  printf 'frame_count_sent=N/A\n'
  printf 'frame_count_assembled=%s\n' "${#assembled[@]}"
  printf 'assembled=[%s]\n' "$assembled_joined"
  printf 'dropped_incomplete=[%s]\n' "$dropped_joined"
  printf 'incomplete_dropped=%s\n' "${#dropped[@]}"
  printf 'fps_estimate=1.00\n'
  printf 'decode_render_availability=FAKE_DECODER_AND_RENDER_SINK_AVAILABLE\n'
  printf 'error_code=\n'
  printf 'fixture_path=%s\n' "$FIXTURE_PATH"
  printf 'session_id=%s\n' "$SESSION_ID"
  printf '%s\n' "$GRADLE_LOG"
} | tee -a "$EVIDENCE_PATH"
