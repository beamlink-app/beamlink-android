#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VERSION_FILE="${ROOT_DIR}/third_party/msquic/VERSION.txt"
CMAKE_FILE="${ROOT_DIR}/app/src/main/cpp/CMakeLists.txt"
GRADLE_FILE="${ROOT_DIR}/app/build.gradle.kts"
MSQUIC_HEADER="${ROOT_DIR}/third_party/msquic/src/src/inc/msquic.h"
EXPECTED="microsoft/msquic v2.5.7"
ABIS=(arm64-v8a armeabi-v7a)

if [[ ! -f "${VERSION_FILE}" ]]; then
  echo "Missing ${VERSION_FILE}. Run: scripts/fetch-msquic.sh" >&2
  exit 1
fi

if [[ "$(tr -d '\r' < "${VERSION_FILE}")" != "${EXPECTED}" ]]; then
  echo "Wrong msquic version. Expected '${EXPECTED}' in ${VERSION_FILE}" >&2
  exit 1
fi

if [[ ! -f "${MSQUIC_HEADER}" ]]; then
  echo "Missing ${MSQUIC_HEADER}. Run: scripts/fetch-msquic.sh" >&2
  exit 1
fi

if ! grep -q 'libmsquic.so' "${CMAKE_FILE}" || ! grep -q 'MSQUIC_VERSION=2.5.7' "${GRADLE_FILE}"; then
  echo "msquic Android NDK linkage is not configured for v2.5.7" >&2
  exit 1
fi

for ABI in "${ABIS[@]}"; do
  ABI_LIB="${ROOT_DIR}/third_party/msquic/android/${ABI}/lib/libmsquic.so"
  if [[ ! -f "${ABI_LIB}" ]]; then
    echo "Missing ${ABI_LIB}. Run: scripts/build-msquic-android.sh" >&2
    exit 1
  fi
done

if [[ -n "${ANDROID_NDK_HOME:-}" && ! -f "${ANDROID_NDK_HOME}/build/cmake/android.toolchain.cmake" ]]; then
  echo "ANDROID_NDK_HOME is set but invalid: ${ANDROID_NDK_HOME}" >&2
  exit 1
fi

echo "msquic v2.5.7 Android NDK linkage configured for: ${ABIS[*]}"
