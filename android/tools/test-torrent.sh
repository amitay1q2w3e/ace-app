#!/usr/bin/env bash
# Tests the torrent engine, then the app's torrent code against a real peer on this computer.
set -euo pipefail
cd "$(dirname "$0")/.."
T="${CARGO_TARGET_DIR:-$PWD/native/torrent/target}"; export CARGO_TARGET_DIR="$T"
(cd native/torrent && cargo test --locked && cargo build --locked --lib --example seed)
SEED=$(mktemp -d); "$T/debug/examples/seed" "$SEED" & P=$!
# Gradle looks for this computer's build of the engine here (ignored by git).
mkdir -p app/src/test/jniLibs && cp "$T/debug/libacetorrent.so" app/src/test/jniLibs/
trap 'kill $P 2>/dev/null; rm -rf "$SEED" app/src/test/jniLibs' EXIT
for _ in $(seq 100); do [ -f "$SEED/test.torrent" ] && break; sleep 0.2; done
ACE_TORRENT_SEED="$SEED" ./gradlew -q testReleaseUnitTest --tests '*TorrentsTest' --rerun
