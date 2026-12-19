# Ace audit (spec Phase 0), 2026-12-19, base 2.2.0 (versionCode 11)

## 1. Current architecture
- One Gradle module `android/app`, package `dev.prism.android`. Kotlin + Jetpack Compose (Material 3, own iOS-style design system), minSdk 29, target/compile 35.
- One activity (`MainActivity`) and one `MainViewModel`. Navigation: a custom bottom tab bar, `Tab` enum (Downloads, Browse, Library, Music, Settings), with in-screen stacks via `BackHandler`. No Navigation-Compose.
- **Engine A, downloads** (`DownloadManager`, `engine/`, `service/DownloadService`):
  - Queue with persisted state (`data/TaskStore`, atomic JSON).
  - Foreground service, and a network callback for Wi-Fi-only mode and waiting for the network.
  - Three pipelines:
    - `SegmentedDownloader`: multi-connection direct files with resume.
    - `PageExtractor`: a hidden WebView reads the post's own data (Instagram, TikTok, Facebook, X).
    - `MediaEngine`: yt-dlp + ffmpeg + QuickJS through youtubedl-android 0.18.1.
  - `Analyzer` routes a link to one of them; `Publisher` saves to MediaStore or a SAF folder.
- **Engine B, music:**
  - `music/YtMusic` (YouTube Music web API: search, albums, artists, playlists; paged, cached).
  - `music/MusicLibrary` (MediaStore index, playlists, recently played).
  - `playback/` (Media3 `MediaSessionService` with notification, lock-screen and Bluetooth controls through the session; queue; resume position).
- **Engine C, media:**
  - Library screen (Ace's downloads, multi-select, share, delete).
  - Video player (Media3, picture-in-picture).
  - WhatsApp Status saver (SAF).
- **Storage:** `SharedPreferences` (`data/Settings` Prefs, recent searches, bookmarks, tabs, icon); `tasks.json`; music playlists in prefs. No Room/SQL database.
- **Background work:** foreground `DownloadService`, `PlaybackService`. No WorkManager.
- **Browser:**
  - `BrowserController` (one WebView, tabs saved, bookmarks, media sniffing, third-party cookies off).
  - JavaScript on, file access off.
- **Updates:** `update/Updater` reads `updates/latest.json` from the public repo and checks the APK's sha256.
- **Permissions:** INTERNET, network state, foreground service (dataSync, mediaPlayback), POST_NOTIFICATIONS, READ_MEDIA_AUDIO (asked only for "all music"), REQUEST_INSTALL_PACKAGES, picture-in-picture.

## 2. Working components
- Direct-file downloads: segmented, resume, If-Range, free-space check.
- yt-dlp pipeline:
  - Format list, audio extraction (MP3/M4A) and video+audio merge to MP4.
  - Subtitles, metadata, song tags and square covers.
  - Retries with other YouTube clients; the engine updates itself.
- Page reader for public Instagram, TikTok, Facebook and X posts.
- Download states persist across restarts:
  - Saved: QUEUED, WAITING_NETWORK, RUNNING, PROCESSING, PAUSED, COMPLETED, FAILED, CANCELED.
  - On restart, running tasks are re-queued.
- Pause, resume, cancel, retry.
- Search from the link bar (yt-dlp `ytsearch`/`scsearch`).
- Get music: top 30 + ♻️, albums, artists, playlists, all albums of an artist.
- Music player: queue, shuffle, repeat, speed, Now Playing, mini-player, playlists.
- Browser tabs, bookmarks, start page.
- Switchable launcher icons.
- In-app updates; recent searches.
- 73 unit tests.

## 3. Broken or weak components, checked against the reported bugs
- **BUG 001, Instagram:**
  - The page reader waits its full timeout (25 s by default) even when Instagram shows a login wall. Then the yt-dlp fallback runs too (more seconds, and retries meant for YouTube), and ends with "needs an account".
  - The total wait was long and the message never said what to do. There was no cap on the whole analysis.
- **BUG 002/003, YouTube:**
  - Retested here with the newest yt-dlp and a JS runtime: MP3 and merged MP4 both download and pass ffprobe (2026-12-19, newest yt-dlp, Node as the JS runtime here; the phone uses the bundled QuickJS 2025-04-26, which yt-dlp supports).
  - The likely causes on the phone:
    - The bundled yt-dlp is old until the first update, and auto-update ran only on Wi-Fi.
    - After a failure-triggered update, Ace retried only with the forced fallback clients (`tv`, `android_vr`/`mweb`), never again with yt-dlp's own client choice. Those clients often offer only 360p, so a 1080p choice ended in "format not available" or 403, and then the generic "site changed" message.
    - yt-dlp's cache (player JS) was not cleared after an update.
- **BUG 004, 68-byte files:** today's check (`MediaCheck`) rejects text replies and files under 16 KB, so a 68-byte file can't complete any more. But:
  - It only reads magic bytes; a valid header on a broken file passes.
  - A rejected file stayed in the work folder, so Retry could pick the same bad file up again.
- **BUG 005, states:** present and persisted. "Analyzing" is the analyze sheet, before a task exists. Real speed, ETA and progress are shown.
- **Mini-player ✕:** stopped a paused song, and the bar came back on every track change. The spec says the ✕ must only hide it.
- **Icons:** the Festive icon was time-limited (1/3/7 days, with an alarm). The spec says no time-based switching.

## 4. Shared technical problems
- YouTube and Instagram share only the yt-dlp fallback and its retry loop. YouTube-only client switching ran for every site.
- Errors were mapped to one generic message for many different causes.

## 5. Outdated dependencies
- youtubedl-android 0.18.1 (current); yt-dlp itself updates at runtime.
- Media3 1.7.1, Compose BOM and Coil 3.2 are recent. Nothing blocking.
- Jackson, commons-io and commons-compress are pinned for CVEs.

## 6. Reusable components
SegmentedDownloader, PageExtractor, MediaEngine, YtMusic, Playback, MusicLibrary, Glass/Components design system, RecentSearches/RecentChips, Updater.

## 7. Recommended changes (in spec order)
- **Phase 1:** the fixes in section 3.
- **Phase 2:** search history and suggestions for Browse, as one reusable search component.
- **Phase 3:** per-site adapters behind one interface, presets.
- **Phase 4/5:** extend the existing music stack. It does not need a rewrite.
- **Later:** a database (Room) only when the music and history data need queries.

## 8. Risks
- **YouTube:** changes often. It is only testable from a phone network; the cloud machine gets bot checks and 429s.
- **Instagram:** can't be reached from the cloud machine at all. The page reader is tested with saved page shapes only.
- **No emulator runs (owner's call):** UI changes are checked by build, lint and unit tests only.
- **Accounts:** sign-ins with Spotify, Apple and Deezer need developer credentials and their terms allow no downloading. Ace keeps to metadata and to sources it may legally use.
