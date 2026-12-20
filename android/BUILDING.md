# Building and installing Ace for Android

## What you need

- JDK 17 or newer (Android Studio's bundled JDK works).
- Android SDK with platform 35 and build-tools 35. Set `ANDROID_HOME` (or open the project in
  Android Studio, which writes `local.properties` for you).
- bash for the release script (macOS, Linux, or Git Bash on Windows).

## Debug build (for development)

```sh
./gradlew assembleDebug                      # phones (arm64-v8a)
./gradlew assembleDebug -Pabi=x86_64         # Android emulator on an Intel/AMD computer
./gradlew assembleDebug -Pabi=arm64-v8a,x86_64
```

The APK is written to `app/build/outputs/apk/debug/`.

## Release build

1. Create your signing key once, and back it up together with its password. Android installs
   an update only if it is signed with the same key.

   ```sh
   keytool -genkeypair -keystore ace-release.keystore -storetype PKCS12 \
     -alias ace -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Next to it, create `keystore.properties` (both files are ignored by git):

   ```
   storeFile=ace-release.keystore
   storePassword=...
   keyAlias=ace
   keyPassword=...
   ```

3. Build:

   ```sh
   ./tools/build-release.sh              # dist/Ace-release.apk        (phones, arm64-v8a)
   ./tools/build-release.sh armeabi-v7a  # dist/Ace-release-armeabi-v7a.apk (older 32-bit phones)
   ./tools/build-release.sh x86_64       # dist/Ace-release-x86_64.apk (emulator)
   ```

   The script runs `assembleRelease` (R8 minification and resource shrinking, signed with your
   key), copies the APK to `dist/`, verifies the signature and alignment, and prints the size and
   SHA-256. The phone APK is about 60 MB: most of it is the video engine (Python, yt-dlp, FFmpeg),
   shipped exactly as youtubedl-android builds it. That is over Telegram's 50 MB limit for bots,
   so share it through a cloud drive or a download link.

   `./gradlew assembleRelease` alone also works (the APK is in `app/build/outputs/apk/release/`).
   Without `keystore.properties`, release builds are signed with the debug key. That's fine for
   your own phone, but later updates won't install over it.

## Tests and checks

```sh
./gradlew testReleaseUnitTest   # unit tests for download, media parsing/validation, music, updates and startup safety
./gradlew lintRelease           # Android Lint (0 errors at release)
```

## Installing

- **Copy and tap:** copy `dist/Ace-release.apk` to the phone (USB, cloud drive or a chat app), tap
  it, and allow "Install unknown apps" for the app you opened it from.
- **adb:** enable Developer options and USB debugging, then `adb install -r dist/Ace-release.apk`.
- Check the file: `sha256sum dist/Ace-release.apk` (macOS: `shasum -a 256`, Windows:
  `certutil -hashfile dist\Ace-release.apk SHA256`) must match the value the build printed.

## Updating the video engine

- **Users:** nothing to do on Wi-Fi: the app checks for a new stable yt-dlp at most once a day
  (only on an unmetered network, never during a video download). Settings → Video engine →
  Update checks now. Sites change often, and this is the usual fix when a site stops working.
- **Developers:** raise `io.github.junkfood02.youtubedl-android` in `app/build.gradle.kts` to
  ship newer bundled yt-dlp, Python and FFmpeg builds, then rebuild with `tools/build-release.sh`.

## Project layout

```
app/src/main/java/dev/prism/android/
  PrismApp.kt, MainActivity.kt     app start, share/clipboard intake, notification routing
  DownloadManager.kt               queue, pause/resume, Wi-Fi-only, saving to MediaStore
  engine/SegmentedDownloader.kt    multi-connection direct downloads (resume, If-Range checks)
  engine/MediaEngine.kt            yt-dlp: analysis, download options, progress, errors
  engine/MediaOptions.kt           quality list, format selectors, progress-line parsing
  engine/Analyzer.kt               decides: direct file or video page
  engine/Publisher.kt              copies finished files to Movies/Music/Download/Ace
  service/                         foreground service and notifications
  ui/                              Compose screens, design system, view model
tools/                             release script
```
