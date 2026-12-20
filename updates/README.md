# In-app updates

Ace reads `latest.json` here once a day. If `version` is newer than the installed app, it offers the update,
downloads the APK for the phone (`arm64` or `32bit`), checks its size and SHA-256, and installs it over the old app.
Downloads and settings stay (same package name, same signing key).

To release:

1. Bump `versionCode` and `versionName` in `android/app/build.gradle.kts`.
2. From the Android project, build both release APKs:

   ```sh
   cd android
   ./tools/build-release.sh arm64-v8a armeabi-v7a
   ```

3. Copy the script's outputs into this directory:

   ```sh
   cp dist/Ace-release.apk ../updates/Ace-arm64.apk
   cp dist/Ace-release-armeabi-v7a.apk ../updates/Ace-32bit.apk
   stat -c '%n %s bytes' ../updates/Ace-arm64.apk ../updates/Ace-32bit.apk
   sha256sum ../updates/Ace-arm64.apk ../updates/Ace-32bit.apk
   ```

   macOS alternative to `stat -c`: `stat -f '%N %z bytes'`.
4. Update `latest.json` with the new `version`, `notes`, each APK's `size`, and `sha256`.
   The `notes` value is the "What's new" text users see after updating.
