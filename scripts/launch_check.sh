#!/usr/bin/env bash
# Installs the debug APK in a running emulator, starts Ace and fails if it closes or logs a crash.
set -u
APK=$(ls apk/*.apk | head -1)
PKG=dev.prism.android
adb install -r "$APK" || { echo "Install failed"; exit 1; }
adb logcat -c
adb shell am start -n "$PKG/.MainActivity" || { echo "Could not start Ace"; exit 1; }
sleep 30
if ! adb shell pidof "$PKG" >/dev/null 2>&1; then
  echo "Ace closed during start"
  adb logcat -d | grep -E "FATAL EXCEPTION|$PKG" | tail -60
  exit 1
fi
if adb logcat -d | grep -q "FATAL EXCEPTION"; then
  echo "Crash in log"
  adb logcat -d | grep -B2 -A20 "FATAL EXCEPTION" | head -80
  exit 1
fi
echo "Launch check passed"
