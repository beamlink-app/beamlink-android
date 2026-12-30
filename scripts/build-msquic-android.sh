#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MSQUIC_DIR="${ROOT_DIR}/third_party/msquic/src"
OUT_DIR="${ROOT_DIR}/third_party/msquic/android"
VERSION="v2.5.7"

if [[ ! -d "${MSQUIC_DIR}" ]]; then
  echo "msquic source missing. Run: AndroidApp/scripts/fetch-msquic.sh" >&2
  exit 1
fi

if [[ -z "${ANDROID_NDK_HOME:-}" && -z "${ANDROID_NDK_ROOT:-}" ]]; then
  echo "Android NDK missing. Set ANDROID_NDK_HOME or ANDROID_NDK_ROOT to the installed NDK path." >&2
  exit 1
fi

NDK_PATH="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT}}"
TOOLCHAIN="${NDK_PATH}/build/cmake/android.toolchain.cmake"
TOOLCHAIN_BIN="${NDK_PATH}/toolchains/llvm/prebuilt/darwin-x86_64/bin"
if [[ ! -f "${TOOLCHAIN}" ]]; then
  echo "Android NDK toolchain not found at ${TOOLCHAIN}" >&2
  exit 1
fi

if [[ ! -d "${TOOLCHAIN_BIN}" ]]; then
  echo "Android NDK LLVM toolchain bin directory not found at ${TOOLCHAIN_BIN}" >&2
  exit 1
fi

export ANDROID_NDK_HOME="${NDK_PATH}"
export ANDROID_NDK_ROOT="${NDK_PATH}"
export PATH="${TOOLCHAIN_BIN}:${PATH}"

PLATFORM_CMAKE="${MSQUIC_DIR}/src/platform/CMakeLists.txt"
if grep -q 'set(SOURCES ${SOURCES} certificates_posix.c selfsign_openssl.c)' "${PLATFORM_CMAKE}"; then
  perl -0pi -e 's/elseif\(CX_PLATFORM STREQUAL "linux"\)\n\s+set\(SOURCES \$\{SOURCES\} certificates_posix\.c selfsign_openssl\.c\)/elseif(CX_PLATFORM STREQUAL "linux")\n        if (ANDROID)\n            set(SOURCES \$\{SOURCES\} certificates_posix.c)\n        else()\n            set(SOURCES \$\{SOURCES\} certificates_posix.c selfsign_openssl.c)\n        endif()/g' "${PLATFORM_CMAKE}"
fi

for ABI in arm64-v8a armeabi-v7a; do
  BUILD_DIR="${ROOT_DIR}/build/msquic-${ABI}"
  INSTALL_DIR="${OUT_DIR}/${ABI}"
  cmake -S "${MSQUIC_DIR}" -B "${BUILD_DIR}" \
    -DCMAKE_TOOLCHAIN_FILE="${TOOLCHAIN}" \
    -DANDROID_ABI="${ABI}" \
    -DANDROID_PLATFORM=android-26 \
    -DCMAKE_BUILD_TYPE=Release \
    -DQUIC_BUILD_SHARED=ON \
    -DQUIC_BUILD_TOOLS=OFF \
    -DQUIC_BUILD_TEST=OFF \
    -DCMAKE_INSTALL_PREFIX="${INSTALL_DIR}"
  cmake --build "${BUILD_DIR}" --target msquic --config Release
  mkdir -p "${INSTALL_DIR}/lib"
  LIB_OUTPUT="${BUILD_DIR}/bin/Release/libmsquic.so"
  if [[ ! -f "${LIB_OUTPUT}" ]]; then
    LIB_OUTPUT="${BUILD_DIR}/bin/libmsquic.so"
  fi
  if [[ ! -f "${LIB_OUTPUT}" ]]; then
    echo "Built libmsquic.so not found under ${BUILD_DIR}/bin" >&2
    exit 1
  fi
  cp "${LIB_OUTPUT}" "${INSTALL_DIR}/lib/libmsquic.so"
done

printf 'microsoft/msquic %s\n' "${VERSION}" > "${ROOT_DIR}/third_party/msquic/VERSION.txt"
echo "Built msquic ${VERSION} for Android ABIs under ${OUT_DIR}"
