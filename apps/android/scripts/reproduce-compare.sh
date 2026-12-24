#!/usr/bin/env bash
# IMPORTEDB8 (A9): reproducible-build comparison. Builds the
# arm64 deliverable twice from clean and compares SHA-256.
# Byte-identical rebuilds were first observed in DEEP-LEVEL
# Job 1/5; this script makes the check one command instead
# of a memory. Original code (the pattern — build, hash,
# rebuild, compare — follows the Upstream kit's compare.py idea;
# no code is shared).
#
# Usage: scripts/reproduce-compare.sh
# Exit 0: both builds byte-identical. Exit 1: they differ
# (the two hashes and sizes are printed; investigate before
# delivering — a non-reproducible build means something in
# the tree embeds time, randomness or machine state).
set -euo pipefail

cd "$(dirname "$0")/.."

APK="app/build/outputs/apk/debug/app-arm64-v8a-debug.apk"

if [ -x ./gradlew ]; then
    GRADLE="./gradlew"
else
    GRADLE="gradle"
fi

build_once() {
    "$GRADLE" :app:clean :app:assembleDebug >/dev/null
    sha256sum "$APK" | awk '{print $1}'
}

echo "== reproduce: build 1 =="
HASH1="$(build_once)"
SIZE1="$(stat -c%s "$APK")"
echo "build 1: $HASH1 ($SIZE1 bytes)"

echo "== reproduce: build 2 (clean) =="
HASH2="$(build_once)"
SIZE2="$(stat -c%s "$APK")"
echo "build 2: $HASH2 ($SIZE2 bytes)"

if [ "$HASH1" = "$HASH2" ] && [ "$SIZE1" = "$SIZE2" ]; then
    echo "REPRODUCIBLE: both builds byte-identical."
else
    echo "FAIL: builds differ — $HASH1 vs $HASH2. Do not deliver until explained." >&2
    exit 1
fi
