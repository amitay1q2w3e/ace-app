# In-app updates

Ace reads `latest.json` here once a day. If `version` is newer than the installed app, it offers the update,
downloads the APK for the phone (`arm64` or `32bit`), checks its size and SHA-256, and installs it over the old app.
Downloads and settings stay (same package name, same signing key).

To release: bump `versionCode`/`versionName`, build with `android/tools/build-release.sh arm64-v8a armeabi-v7a`,
copy the two APKs here as `Ace-arm64.apk` and `Ace-32bit.apk`, update `latest.json` (version, notes, size, sha256).
`notes` is the "What's new" text users see after updating.
