#!/usr/bin/env bash
# Builds signed release APKs into dist/.
#   ./tools/build-release.sh               -> dist/Ace-release.apk (arm64-v8a, for phones)
#   ./tools/build-release.sh armeabi-v7a   -> dist/Ace-release-armeabi-v7a.apk (32-bit phones)
#   ./tools/build-release.sh x86_64        -> dist/Ace-release-x86_64.apk (emulators)
# Needs: ANDROID_HOME, JDK 17+, and keystore.properties (see BUILDING.md).
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_HOME:?set ANDROID_HOME to your Android SDK folder}"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
# Without keystore.properties Gradle would sign with the debug key, and later updates would not install over it.
[ -f keystore.properties ] || { echo "keystore.properties is missing - see BUILDING.md"; exit 1; }
mkdir -p dist
for ABI in "${@:-arm64-v8a}"; do
  ./gradlew -q :app:assembleRelease -Pabi="$ABI"
  NAME=Ace-release; [ "$ABI" = arm64-v8a ] || NAME="Ace-release-$ABI"
  cp app/build/outputs/apk/release/app-release.apk "dist/$NAME.apk"
  "$BT/apksigner" verify "dist/$NAME.apk"
  "$BT/zipalign" -c -p 4 "dist/$NAME.apk"
  echo "$(stat -c %s "dist/$NAME.apk") bytes  $(sha256sum "dist/$NAME.apk")"
done
