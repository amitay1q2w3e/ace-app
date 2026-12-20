# Ace for Android

*Download at lightning speed.* (Formerly "PRISM"; the package name is still `dev.prism.android`.)

A native Android video and file downloader: paste or share a link, pick a quality, download.
Written in Kotlin with Jetpack Compose and Material 3, with an Apple-inspired layout
(large titles, grouped cards, light and dark mode) in the colours of the Ace logo. Everything runs on the phone:
no account, no server, no analytics.

- **Current release:** 3.0.10 (versionCode 20). See [`PROGRESS.md`](../PROGRESS.md) for the
  release history and [`updates/README.md`](../updates/README.md) for in-app update instructions.
- **Install:** `dist/Ace-release.apk` (Android 10+, arm64 phones). See `BUILDING.md`.
- **Licence:** GPL-3.0 (see `LICENSE` and `THIRD_PARTY_NOTICES.md`).

## Features

- **Smart link bar:** paste with one tap. Links you copy are offered when you return to the app.
  The clipboard is read only on focus, skipping content marked sensitive. You can turn this off.
- **Share to Ace** from any app (browser, YouTube, a chat). Shared text is scanned for the first web link.
- **Browse tab (1.1):** a built-in browser. When a video or song starts playing (with sound or
  its controls showing), a "Video found" card slides up; **Download · choose quality** opens the
  same quality list as a pasted link (every video quality yt-dlp finds, plus audio only). It
  also notices video files and HLS/DASH playlists the page loads, for players that hide their
  video element, and the download button in the toolbar looks for videos on any page. Ace tries
  the player's own address first (often an embed), then the page, then the file itself.
- **Music:** an on-device library with playlists, liked and recently played songs, background
  playback, lock-screen controls, lyrics, an equalizer where the phone supports one, and streamed
  or downloaded music from YouTube Music.
- **Search and discovery:** recent searches, browser suggestions, online music search, and public
  music home rows. Batch analysis accepts up to 50 links.
- **Library tools:** sorting, multi-select actions, and a storage check that identifies large,
  duplicate, old, unfinished, or missing downloads without deleting anything automatically.
- **Analysis before download:** title, thumbnail, site and duration. A list of qualities
  (2160p…144p) shows the real size of each, plus **Audio only** as MP3 or M4A. Direct file
  links show size, type and whether they can resume.
- **Video engine:** yt-dlp (hundreds of sites), with fragment parallelism, merging and conversion
  by FFmpeg. H.264 is preferred by default for the widest player compatibility. yt-dlp updates
  itself at most once a day, on Wi-Fi only, and never while a video is downloading; Settings has
  a button to update now.
- **File engine:** multi-connection downloads (8 by default, up to 16) with work stealing and
  a live map of the parts in flight. Pause and resume continue where they stopped. Before
  resuming, Ace checks that the server file is unchanged (ETag/Last-Modified with `If-Range`).
- **Queue:** parallel downloads (1-4), pause/resume/retry, pause all, Wi-Fi-only mode. A
  foreground service keeps downloads running with the screen off, with progress and
  completion notifications.
- **Library:** grid of finished downloads with search, filters (All/Videos/Music/Files) and
  missing-file detection. A built-in player (Media3) handles video and music. Also open with,
  share and delete.
- **Saving:** finished files go to `Movies/Ace`, `Music/Ace` or `Download/Ace` through
  MediaStore, so no storage permission is needed.
- **Settings:** default quality, H.264 preference, MP3/M4A, parallel downloads, connections per
  file, stream fragments, Wi-Fi only, metadata, clipboard detection, clear browsing data, theme,
  and the video-engine updater.

## Security and privacy

- Only `MainActivity` is exported (launcher and share intake). The download service isn't
  exported, and all PendingIntents are immutable.
- `allowBackup=false`. Work files live in `noBackupFilesDir` and are cleaned on start.
- Downloaded file names are sanitized and confined to their folder (covered by unit tests).
- Plain `http://` links are allowed (many mirrors still use it) but labelled "Not encrypted"
  before download. HTTPS uses the system trust store only.
- The browser: JavaScript on (video sites need it), file and content access off, mixed content
  blocked, third-party cookies off, no geolocation, camera or microphone. `file:`, `content:`,
  `javascript:` and `intent:` addresses are never opened (an `intent:` link's web fallback is);
  other apps open only from a tapped link. The page script can only report "something started
  playing" (plain strings, checked again in Kotlin); nothing downloads until you tap.
- Library CVE fixes: Jackson, Commons IO and Commons Compress are raised to patched versions.
- Network: only the sites you choose, and GitHub (yt-dlp's official releases) for the daily
  engine update on Wi-Fi or when you tap "Update video engine".

## Architecture

```
UI (Compose) ── MainViewModel ── DownloadManager ──┬── SegmentedDownloader  (direct files)
   └ Browse tab: BrowserController (WebView) + MediaSniffer  →  MainViewModel.analyzeAny
                                                  ├── MediaEngine (yt-dlp/FFmpeg via youtubedl-android)
                                                  ├── Publisher (MediaStore)
                                                  └── TaskStore (atomic JSON) + DownloadService
```

## Version history

- **1.1.0:** the Browse tab. Fixes found while testing on the emulator:
  - Opening the Library tab crashed 1.0.0 (a negative padding value). Fixed.
  - An MP3 conversion cut off by closing or updating the app could be saved as a short file on
    resume. yt-dlp writes the conversion straight to the final name, so Ace now discards it
    while the downloaded original is still there and converts again, without downloading again.
  - Settings showed "…" instead of the yt-dlp version until the first engine update. It now
    asks the engine itself.
  - Text scrolling under the tab bar showed through. The bar is now opaque.
  - Library captions were clipped by the card's rounded corner.
  - "Clear browsing data" no longer starts a throwaway browser just to empty the cache (it
    could freeze a slow phone). Cookies and site data are cleared in the background, and the
    cache is emptied when the browser next opens.
- **1.0.0:** first release.

Changes after 1.1.0 are tracked by release in [`PROGRESS.md`](../PROGRESS.md).

## Known limits

- Some sites require sign-in or restrict access. Ace does not pass browser cookies to yt-dlp;
  supported page-reader flows can use content visible in the in-app browser session, but cannot
  bypass a login or platform restriction.
- Some players are invisible to the browser's detection (a video drawn on a canvas, for one);
  the toolbar's download button still tries the page.
- Some networks (VPNs, data centres) get YouTube's "confirm you're not a bot" check.
- DRM-protected streams (most paid streaming services) cannot be downloaded.
- Download only what you have the right to download, and respect each site's terms.
