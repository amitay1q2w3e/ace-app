#!/usr/bin/env bash
# Builds the torrent engine (native/torrent, Rust) into app/src/main/jniLibs. Run it after changing that folder.
# Needs: ANDROID_HOME with an NDK, Rust with the Android targets, and cargo-ndk.
#   rustup target add aarch64-linux-android armv7-linux-androideabi && cargo install cargo-ndk --locked
set -euo pipefail
cd "$(dirname "$0")/../native/torrent"
: "${ANDROID_HOME:?set ANDROID_HOME to your Android SDK folder}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -1)}"
# 16 KB pages: needed by newer phones. The remap keeps this computer's paths out of the file.
export RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 --remap-path-prefix=$HOME=~ --remap-path-prefix=$PWD=."
cargo ndk -t arm64-v8a -t armeabi-v7a --platform 29 -o ../../app/src/main/jniLibs build --release --locked
ls -l ../../app/src/main/jniLibs/*/libacetorrent.so
