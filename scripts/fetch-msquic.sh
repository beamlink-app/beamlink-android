#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
MSQUIC_DIR="${ROOT_DIR}/third_party/msquic/src"
VERSION="v2.5.7"

mkdir -p "${ROOT_DIR}/third_party/msquic"

if [[ -d "${MSQUIC_DIR}/.git" ]]; then
  git -C "${MSQUIC_DIR}" fetch --tags origin
else
  git clone --depth 1 --branch "${VERSION}" --recurse-submodules https://github.com/microsoft/msquic.git "${MSQUIC_DIR}"
fi

git -C "${MSQUIC_DIR}" checkout "${VERSION}"
git -C "${MSQUIC_DIR}" submodule update --init --recursive
printf 'microsoft/msquic %s\n' "${VERSION}" > "${ROOT_DIR}/third_party/msquic/VERSION.txt"
echo "Fetched microsoft/msquic ${VERSION} into ${MSQUIC_DIR}"
