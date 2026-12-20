<div align="center">

<img src="android/app/src/main/res/drawable-nodpi/ace_logo.webp" alt="Ace logo" width="160">

# Ace

**Download video, audio, and files on Android — share a link, pick a quality, save it.**

[![License: GPL-3.0](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
[![Platform: Android 10+](https://img.shields.io/badge/platform-Android%2010%2B-green.svg)](android/BUILDING.md)
[![Language: Kotlin](https://img.shields.io/badge/language-Kotlin-purple.svg)](android/README.md)

[Features](#features) · [Install](#install) · [Privacy](#privacy-and-security) ·
[Build](#build-from-source) · [Contributing](#contributing) · [License](#license)

**No account · No server · No analytics · Everything runs on your phone**

</div>

Ace is a native Android video and file downloader written in Kotlin with Jetpack Compose
and Material 3. Share or paste a link, see exactly what you are getting — title,
thumbnail, site, duration, and the real size of every quality — then save it, including
**audio only** as MP3 or M4A.

## Three easy ways to download

1. **Share to Ace** — from any app (browser, video app, chat), share a link to Ace.
2. **Paste a link** — copy a link, open Ace, and tap paste in the smart link bar.
3. **Browse, play it, then save it** — use the built-in browser; when a video or song
   starts playing, a "Video found" card offers the download.

Nothing downloads until you tap.

## Features

| Area | What Ace does |
| --- | --- |
| **Video engine** | yt-dlp for hundreds of sites, fragment parallelism, FFmpeg merging/conversion, H.264 preferred for wide player compatibility. The engine updates itself at most once a day, on Wi-Fi only. |
| **File engine** | Multi-connection downloads for direct links, with pause/resume that continues where it stopped and checks the server file is unchanged before resuming. |
| **Queue** | Parallel downloads (1–4), pause/resume/retry, pause all, Wi-Fi-only mode, and a foreground service so downloads continue with the screen off. A single video download can start playing right away. |
| **Browse** | Built-in browser with bookmarks, saved start-page sites, tabs, and an ad/pop-up blocker. |
| **Music** | On-device library, playlists, liked and recently played songs, background playback, lock-screen controls, lyrics, and streamed or downloaded music from YouTube Music. |
| **Search & discovery** | Recent searches, browser suggestions, online music search, public music home rows, and batch analysis of up to 50 links. |
| **Library** | Search, filters, sorting, multi-select actions, built-in playback, and a storage check that lists large, duplicate, old, unfinished, or missing downloads without deleting anything automatically. |
| **Subtitles** | Captions saved inside the video, in chosen languages. |
| **Saving** | Finished files go to `Movies/Ace`, `Music/Ace`, or `Download/Ace` through MediaStore — no storage permission needed. A custom save folder is also supported. |
| **Updates** | In-app updates from this repository's manifest, verified by size and SHA-256, installed over the old app with downloads and settings kept. |
| **Crash safety** | A startup crash guard opens a safe screen that can install the latest version. |

## Install

- **Requirements:** Android 10 or newer. Current builds target arm64 phones, with a
  32-bit build for older phones.
- **Current release:** 3.0.10 (versionCode 20); see [`PROGRESS.md`](PROGRESS.md) for release history.
- **Updates:** installed copies update in-app from the manifest in
  [`updates/`](updates/README.md), with size and SHA-256 verification before install.
- **Build it yourself:** see [Build from source](#build-from-source) and
  [`android/BUILDING.md`](android/BUILDING.md).

## Privacy and security

- No account, no server, no analytics. Network traffic goes only to the sites you
  choose, plus GitHub for the daily video-engine update check on Wi-Fi.
- Only the launcher/share entry point is exported; the download service is not.
- The clipboard is read only when the app gains focus, skipping content marked
  sensitive, and this can be turned off in Settings.
- Plain `http://` links are labelled "Not encrypted" before download. HTTPS uses the
  system trust store only.
- The browser blocks mixed content and third-party cookies, and never opens `file:`,
  `content:`, `javascript:`, or `intent:` addresses.
- Login cookies are never passed to the downloader, and DRM-protected streams cannot
  be downloaded.

Details: [`android/README.md`](android/README.md#security-and-privacy).

## Known limits

- Ace cannot bypass login requirements or platform restrictions. Some supported page-reader
  flows can use content visible in the in-app browser session; browser cookies are not passed to
  yt-dlp.
- Some players are invisible to the browser's detection; the toolbar download button
  still tries the page.
- Some networks trigger bot checks on some sites.

## Build from source

You need JDK 17+, the Android SDK with platform 35 and build-tools 35, and bash for
the release script. Full steps are in [`android/BUILDING.md`](android/BUILDING.md).

```sh
cd android
./gradlew assembleDebug                 # debug APK (arm64 phones)
./gradlew testReleaseUnitTest           # unit tests
./gradlew lintRelease                   # Android Lint
./tools/build-release.sh                # signed release APK (needs your own keystore)
```

Release signing keys are never in this repository. A release build without
`keystore.properties` is signed with the debug key, which will not install over a
properly signed copy.

## Project structure

```text
android/       Ace for Android (Kotlin, Jetpack Compose) — the app
assets/        icon artwork sources
docs/          product plan, audit, and reports
promo-video/   investor promo video (Remotion + three.js)
scripts/       icon generation and helper scripts
tools/         supporting tools (video clips, file delivery)
updates/       in-app update manifest and release APKs (release process only)
```

## Contributing

Ace is developed by a small team with AI assistants in defined roles: changes land as
pull requests on `muse/<topic>` branches, are reviewed and tested before merge, and
releases are published only with the owner's approval after the launch test passes.

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for the workflow and rules, and
[`SECURITY.md`](SECURITY.md) for reporting security issues.

## Support

Found a bug or have an idea? Open an issue with the
[bug report](https://github.com/amitay1q2w3e/ace-app/issues/new?template=bug_report.yml)
or
[feature request](https://github.com/amitay1q2w3e/ace-app/issues/new?template=feature_request.yml)
template. For security issues, follow [`SECURITY.md`](SECURITY.md) instead of filing
a public issue.

## License

Ace is free software under the **GNU General Public License v3.0** — see
[`LICENSE`](LICENSE). Third-party components (including yt-dlp, FFmpeg, and
youtubedl-android) are listed in
[`android/THIRD_PARTY_NOTICES.md`](android/THIRD_PARTY_NOTICES.md).

## Legal note

Download only content you have the right to download, and respect each site's terms
of service. Ace does not bypass DRM, logins, or platform restrictions.

---

<div align="center">

**Ace** — share a link, pick a quality, save it.

</div>
