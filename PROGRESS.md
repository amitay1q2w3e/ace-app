# Ace: progress

The table below is history from the old plan (`docs/DUET_MASTER_PROMPT.md`); it isn't followed any more. What each
version changed is under Phase notes.

| Phase | What | Status |
|---|---|---|
| 1 | Audit the existing project, write the technical report | Not started |
| 2 | Critical bugs: Instagram (A), YouTube (B), 68-byte files (C), download states (D) | Not started |
| 3 | Modular downloader architecture | Not started (plan needs the owner's OK) |
| 4 | Snaptube-inspired features (browser, batch, share, management) | Done in 2.0.0 (owner approved the plan) |
| 5 | Music player (library, playback service, playlists, queue, Now Playing) | Done in 2.0.0 (owner approved the plan) |
| 6 | UI polish and navigation | Not started (plan needs the owner's OK) |
| 7 | QA: the full acceptance tests | Not started |
| 8 | Final APK | Not started |

## Starting point (2026-12-17)

- Ace 1.1.0 (versionCode 2) is the build the owner and a tester have. What it does, what was
  verified and the known issues are in `HANDOFF.md`.
- The release signing key is not in the repo. See "Signing key" in `HANDOFF.md` before building
  an update for the tester's phone.

## Phase notes

(For each phase: what changed, what works, what was tested and how, known limits, next step.)

### 2026-12-18: Ace 1.2.0 (versionCode 3)
- Fixes: auto-update yt-dlp on a blocked download, then retry; retry as other YouTube clients (tv/web_safari, then android_vr/ios/mweb); optional YouTube PO token (Settings); real yt-dlp error shown as "Details"; tiny/text "videos" rejected (bug C); 32-bit APK for older phones.
- Features: playlists, channel video lists and Instagram profile reels queue all items (video up to the preferred height, or audio). Copied-link offer already existed.
- Held: login cookies (owner's OK needed). Instagram stories need login, so they wait for that.
- Tests: 48 unit tests pass, lint clean. Signed with the 1.1 key (installs as an update).
- Not testable here: YouTube and Instagram (blocked from the cloud machine).

### 2026-12-18: Ace 1.3.0 (versionCode 4)
- Subtitles (Settings > Subtitles): captions saved inside the video, chosen languages, auto captions as fallback.
- In-app updates from GitHub releases of this repo: daily check, one-tap install, same package and key so files and settings stay.
- "What's new" shown once after each update: the release notes (owner writes them on the GitHub release), else `android/app/src/main/assets/whatsnew.txt`.
- Login cookies dropped for good (owner: no credentials, open source). No lock folder.
- Release steps: bump versionCode/versionName, build with tools/build-release.sh, create a GitHub release tagged vX.Y.Z with assets named Ace-X.Y.Z-arm64.apk and Ace-X.Y.Z-32bit-older-phones.apk.
- 1.3.1: in-app updates read `updates/latest.json` in this repo (owner's choice), not GitHub Releases. APK size and SHA-256 are checked before install. Release steps: `updates/README.md`.
- 1.3.2: required updates (Ace checks each time it is opened; the update dialog cannot be closed until installed). All in-app icons are Material Symbols Rounded outline, weight 400 (`ui/icons/AceIcons.kt`); material-icons-extended removed. versionCode 6. Not released yet: the 1.3.1 signing key is not on the cloud machine. Release key cert SHA-256 `242cfee1…3917`. Next session: owner sets ACE_KEYSTORE_B64 / ACE_STORE_PASSWORD / ACE_KEY_ALIAS / ACE_KEY_PASSWORD env vars, run `android/tools/keystore-from-env.sh`, then `android/tools/build-release.sh arm64-v8a armeabi-v7a`, check the cert matches, update `updates/` and push to main.
  1.3.2 `notes` for latest.json (owner's exact text): "What's new in Ace 1.3.2\n- Fresh, modern icons\n- Subtitles for your downloads\n- Dark mode follows your phone\n- Playlists and YouTube fixes\n- Updates now arrive right inside the app". After pushing to main, send the raw APK link with `tools/telegram/tg.py`.

### 2026-12-18: Ace 2.0.0 (versionCode 7), released to everyone (required update)
- Page reader first for Instagram, TikTok, Facebook, X: a hidden WebView reads the video the page shows (`engine/PageScript.kt`, `engine/PageExtractor.kt`), then Ace downloads it in parts; on failure it re-reads the page once, then falls back to yt-dlp. Anonymous, no login. Settings: page-first, yt-dlp fallback, wait time.
- Music tab (`music/`, `ui/screens/MusicScreen.kt`): songs from Ace and (with permission) the phone, albums, artists, playlists, Liked songs, recently played. Media3 `PlaybackService` (background audio, lock-screen controls), mini-player, full Now Playing with queue, shuffle, repeat, speed; resume where stopped.
- Video: floating window (PiP) on leaving Ace; background audio switch.
- Search from the link bar (yt-dlp `ytsearchN:` / `scsearchN:`), results with multi-select.
- Browser: bookmarks, start-page tiles, tabs (up to 12, saved; a tab keeps its page, not its history).
- Library: multi-select (play, queue, share, delete); WhatsApp Status saver (SAF on the .Statuses folder; copies picked items).
- Save location: any folder via the system picker.
- New launcher icon: the owner's monkey artwork. Start screen with "Made with Claude Code" (switchable). Playful update button (switchable; works from the next update on).
- Apple icon pipeline: `.claude/skills/apple-app-icon/SKILL.md`, `scripts/generate_app_icon.py`, starter `assets/icon.svg` (code-themed, not used by the Android app).
- Tests: 59 unit tests pass, lint 0 errors. No emulator run (owner: skip). Instagram/TikTok can't be reached from the cloud machine, so the page reader was tested with saved page shapes only.
- APKs: arm64 60,429,445 bytes sha256 6a0177a9…e788; 32-bit 53,776,315 bytes sha256 8c7331e5…f473. Cert 242cfee1…3917.

### 2026-12-18: Ace 2.0.1 (versionCode 8), released (required update)
- Switchable launcher icons via activity-alias (`appicon/AppIcons.kt`): usual icon Monkey (default, owner's choice) or Code; Festive icon for 1/3/7 days, restored on app open or by an alarm. Settings > App icon.
- 59 unit tests pass, lint 0 errors. Same release key.

### 2026-12-18: Ace 2.1.0 (versionCode 9), released (required update)
- Get music (Music tab › Get music), spotDL's approach built natively: `music/YtMusic.kt` reads YouTube Music's web API (no account, no key) for search (songs, albums, artists, playlists), album pages, artist pages (top songs, albums, singles) and playlists (paged, up to 500). Audio comes from yt-dlp.
- Every song gets title, artist, album artist, album, year and track number (yt-dlp `meta_` fields via `--parse-metadata`) and a square cover (`--embed-thumbnail`, crop in `MediaEngine.COVER_CROP`). Verified with yt-dlp 2026.12.12 + ffmpeg on a local test file: tags and a 360×360 cover in MP3 and M4A, without mutagen.
- One-tap download of a song, album, playlist or an artist's top songs; per-song state (arrow, ring, tick) and a batch progress card. Files named "Artist - Title" (switch). Settings › Get music: cover on/off, file names, a separate folder for songs.
- Spotify links: not supported (needs a Spotify developer app and a secret that can't ship in an open-source APK; Spotify's terms also bar using its data for downloads). Ace asks to search by name instead.
- Tests: 69 unit tests pass (parsers checked against trimmed real YouTube Music answers in `src/test/resources/ytmusic`), lint 0 errors. Not run on a phone.

### 2026-12-18: Ace 2.1.1 (versionCode 10), released (required update)
- Liquid Glass on the music screens (owner's request): `ui/components/Glass.kt` (see-through panels with a bright rim; the cover blurred behind, Android 12+, dimmed on older phones). Used by Now Playing (controls on one glass panel), the mini-player, Get music album/artist/playlist headers, the batch card and the Music tab card.
- 69 unit tests pass, lint 0 errors. Not checked on a screen (no emulator, owner's call).
- Spotify import still not built (see 2.1.0); the socialsave-android reference (GPL-3.0) was not used.


### 2026-12-18: Ace 2.2.0 (versionCode 11), released (required update)
Tester feedback, built overnight:
- Recent searches: link bar (shown while typing, when search is on) and Get music; tap to search again, × to forget; Settings › Search › Clear recent searches. Kept on the phone only (`data/RecentSearches.kt`).
- Get music shows the top 30, then ♻️ "Next 30" with none repeated (`MusicSearch`: YouTube Music next pages, de-duplicated, next batch read ahead). First 20 show as soon as they arrive.
- Artist page: "Download all albums" (albums, or albums + singles and EPs) reads the artist's full album list (`MPAD…` page) and the albums 4 at a time; each song keeps its album tags. Top songs come from the artist's full songs list, 30 at a time with ♻️.
- Mini-player: × closes it until the next song (a paused song is stopped); it also hides while the keyboard is open. The Settings switch still turns it off for good.
- Faster: YouTube Music answers cached for 15 minutes (back, reopen and "more" are instant), shorter timeouts, start screen 0.8 s instead of 1.4 s.
- Tests: 73 unit tests pass, lint 0 errors. A one-off live check (not committed): search 30 + next 30 with no overlap; Daft Punk all albums 11, 175 songs read in about 1.3 s; a cached page 4 ms. Not run on a phone.

### 2026-12-19: Ace 3.0.1 (versionCode 14), released (owner asked: faster streaming, publish as 3.0.1)
- **Streaming starts faster** (`playback/StreamLinks.kt`): queued songs carry an `ace-stream:` address that the player resolves when it opens it (Media3 ResolvingDataSource), so playback starts at once and an expired link is fetched again by itself.
- Links are cached until 10 min before their `expire` time; the same song is never looked up twice at once.
- Prefetch: the top 3 song results when a search shows, and the next 2 songs whenever a song starts (2 background threads, low priority).
- Tapping a song plays it and the rest of that list as a queue (up to 50).
- Quick start: playback begins after 1 s buffered (was 2.5 s), 2 s after a stall (was 5 s).
- Lower-quality-first was not added: audio is AAC ~128 kbit/s (small); the wait is the link lookup, which prefetch removes.
- Tests: 103 pass (2 new in `StreamLinksTest`), lint 0 errors. Not tried on a phone.

### 2026-12-19: Ace master spec, Phase 9 (final APK): Ace 3.0.0 (versionCode 13), released (owner: publish after all 9 phases; no Telegram)
- Report: `docs/FINAL_REPORT.md`. 101 tests pass, lint 0 errors, both APKs signed with the release key. arm64 sha256 15d2dc29…ed23, 32-bit 237b75a2…4f1a.
- Phases 2-8 below were built as 2.4.0 locally and ship together in 3.0.0.

### 2026-12-19: Ace master spec, Phase 8 (design polish), not released
- **Music entrance animation** (`ui/components/MusicIntro.kt`): dark purple wash, a pink-to-violet sound wave, the cover of what is playing (or the Ace picture) scaling in, then the Music screen rises in. About 0.9 s; touches and playback are never blocked; the mini-player is untouched. Plays once per app start, not on every return.
- **Reduce motion:** new switch in Settings; the phone's "remove animations" setting is respected too. With either, Music simply appears.
- **Not verified:** the animation was not watched on a phone (no device here).
- **Tests:** 101 pass, lint 0 errors.

### 2026-12-19: Ace master spec, Phase 7 (media management), not released
- Already there (audit): video player (full screen, picture-in-picture), Library with thumbnails, filter, search, multi-select, share, delete, missing-file detection, total size.
- **Sorting:** Newest, Oldest, Largest, Name.
- **Smart storage assistant:** Library → Check storage lists large files (200 MB+), duplicates (same name and size; the newest copy is left out), downloads older than 90 days, missing files and unfinished downloads. "Select" only puts them in a selection to review; deleting still needs the usual confirmation. Nothing is deleted automatically.
- **Not done:** private folder with device authentication (needs the biometric library and a separate hidden store; planned), rename and move.
- **Tests:** 101 pass (1 new `StorageCheckTest`), lint 0 errors.

### 2026-12-19: Ace master spec, Phase 6 (discovery), not released
- **Listening statistics:** every song that starts (downloaded or streamed; not videos) is counted per year, per song and per artist, on the phone only (`data/ListeningStats.kt`).
- **Ace Wrapped:** a card on My Music ("Ace Wrapped 2026 · N plays · most: artist") opens this year's top 5 songs and artists, totals, and Reset.
- **Recommendations:** the music home starts with "Because you listen to <artist>" rows (albums by the two artists played most this year).
- **Not done, needs credentials or a service:** music recognition (needs an ACRCloud or AudD API key); AI DJ (needs an AI API key with spoken voice); artist radio and mood playlists (not built yet; YouTube Music's own mood rows show on the home when it sends them).
- **Tests:** 100 pass (1 new `ListeningStatsTest`), lint 0 errors.

### 2026-12-19: Ace master spec, Phase 5 (online music, one provider: YouTube Music), not released
- **Music home:** Get music opens with rows from YouTube Music (e.g. "Today's biggest hits", seasonal rows) and "New releases" (this week's albums). Tap a card to open the album, playlist or artist. Loading and error states; search still works when the home fails.
- **Streaming:** tap a song to listen now (streamed through the same video engine, YouTube client retries included); the arrow on the right still downloads it. Clear message when it can't play.
- **Provider architecture:** YouTube Music is the one provider (no account needed). Spotify, Apple Music and Deezer sign-ins and playlist import are **not done**: they need developer credentials from those companies (Spotify Web API client ID, Apple MusicKit developer token, Deezer app ID) and their terms forbid downloading; nothing is faked.
- **Not verified:** streaming was not tried on a phone (no device; YouTube blocks this cloud machine).
- **Tests:** 99 pass (2 new in `MusicHomeTest`, small fixtures `ytmusic/home.json`, `ytmusic/new_releases.json`), lint 0 errors. The home endpoints were checked live.

### 2026-12-19: Ace master spec, Phase 4 (local music), not released
- Already there (audit): library with automatic indexing, Now Playing, mini-player, background playback, playlists, queue, speed, skip silence.
- **Lyrics:** a Lyrics button on Now Playing. From LRCLIB (lrclib.net, free, no account or key); only title, artist, album and length are sent, and only when Lyrics is opened. Timed lyrics light the current line, follow the song, and a tap jumps there; plain lyrics otherwise; clear messages for none / offline / instrumental. Downloaded titles are cleaned ("Artist - Title (Official Video)").
- **Audio settings:** Equalizer (the phone's own presets, hidden when the phone has none) and Bass boost (Off / Some / More), on Ace's own audio session so other apps are not changed. Skip silence now applies at once.
- **Tests:** 97 pass (3 new in `LyricsTest`), lint 0 errors. LRCLIB checked live.

### 2026-12-19: Ace master spec, Phase 3 (download engine), not released (published after Phase 9, owner's words)
- **Site adapters:** `engine/Sites.kt`, one entry per platform (Instagram, TikTok, Facebook, X: page reader first; YouTube, Reddit, Vimeo, SoundCloud: yt-dlp; YouTube alone gets client retries). The page reader and YouTube checks use it. Other sites and direct files work as before.
- **Presets:** Settings → Downloads → Download preset: Ask, Music (MP3), Video (your resolution), Low data (smallest of at least 360p), Original (best there is). It preselects the choice when a link opens and is used for batches. Only qualities the site offers are picked.
- **Batch:** Downloads → More → Add many links (up to 50, from any text). Sharing text with several links into Ace opens the same box. Each link is analyzed and queued with the preset; links already in Downloads are skipped; a line shows progress; the result says added / already there / couldn't be read.
- **Storage:** Settings shows the space Ace's downloads use and how many files.
- Already present before (audit): queue, limits, pause/resume/retry/cancel, speed, ETA, size, thumbnail, duplicate check, Wi-Fi only, notifications, validation, share in/out.
- **Not done:** scheduled downloads; an "original container" (WebM) option: videos are still saved as MP4.
- **Tests:** 94 pass (3 new in `Phase3Test`), lint 0 errors.

### 2026-12-19: Ace master spec, Phase 2 (core search UX + browser): Ace 2.4.0 (versionCode 13), built, NOT released (waits for owner OK)
- **Browse opens with history:** up to 5 recent searches (words and addresses kept apart: magnifier vs link icon, no duplicates) and 5 recently visited pages, each with × and a Clear link. Tapping one runs it again. Kept on the phone only (`RecentSearches` key `browse`, new `VisitedPages`).
- **One autocomplete everywhere** (`search/Suggestions.kt` + `ui/components/SuggestionList.kt`):
  - Browse address bar: bookmarks, pages visited, recent searches, DuckDuckGo suggestions (the browser's own search engine); an address shows "Open this address" and is never sent for suggestions.
  - Downloads link bar: recent searches, downloaded titles, YouTube suggestions (when the link bar searches YouTube).
  - Get music: recent searches, the person's own artists/albums/songs, YouTube Music suggestions.
  - My Music and Library: on-phone only (artists → open artist, albums → open album, songs; file names and sites). Recent searches per screen.
  - Empty field = recent searches. Labelled "Suggestions", not results. Arrow fills the field, × forgets a recent one, clear buttons in fields.
  - 250 ms pause before an online request; a newer query cancels the older one; answers cached 5 min; spinner while loading; "Offline: showing only what's on this phone" when the network fails.
  - New setting "Online suggestions" (on by default) with a privacy note; "Clear search history" and "Clear pages visited" in Settings.
- **Browser:** a More menu with Forward, Share page, Bookmark, Add to start page. A page that cannot load (no connection, unknown address, TLS failure...) shows a clear card with Try again and Start page instead of the WebView error page.
- **Tests:** 91 unit tests pass (12 new in `SuggestionsTest`, fixtures in `app/src/test/resources/suggest/`), lint 0 errors. The three suggestion services were checked live from here. Signed APKs built (arm64 sha256 68c128d3…54b0, 32-bit 8f9bcad8…6409, same release key).
- **Not done:** not tested on a phone (owner's choice: no emulator). Not published to `updates/` yet.

### 2026-12-19: Ace master spec, Phase 0 (audit) and Phase 1 (critical fixes): Ace 2.3.0 (versionCode 12), released (required update, owner OK)
The spec is in the owner's Story-studio repo, branch `ace`, `docs/ACE_MASTER_SPEC.md` (commit dba685f). The audit is in `docs/AUDIT.md`.
- **BUG 001, Instagram:**
  - The hidden page reader now sees a sign-in wall: a login or challenge address, or a password box with no video. It stops at once with the real reason, without the 25 s wait or the yt-dlp fallback.
  - The message says that Ace saves public posts without an account. If the person can see the post when signed in, they can sign in on the site in Ace's Browse tab (same cookie jar, stays on the phone) and try again.
  - A whole analysis is capped at the page time + 90 s, so "Looking at the link…" always ends.
- **BUG 002/003, YouTube:**
  - Client switching is now YouTube-only.
  - After a failure, a newer yt-dlp (if one is installed) first retries with its own client choice, then the fallback clients.
  - yt-dlp's cache is cleared after every update.
  - An engine more than 10 days old updates on mobile data too (before: Wi-Fi only).
  - The 403/extract message says what Ace already tried.
  - Checked here: MP3 and merged MP4 with the newest yt-dlp + a JS runtime pass ffprobe. The phone has QuickJS 2025-04-26, which yt-dlp supports.
- **BUG 004/005, validation:**
  - Besides the byte check, Android's media reader must find a picture stream for a video and a sound stream for audio.
  - A rejected file's work folder is deleted, so Retry starts clean.
  - Video labels tell the truth: e.g. "360p (1080p not offered)".
  - States were already reliable and persisted (audit §2).
- **Mini-player:**
  - The × only hides it. Playback, queue, position and notification stay.
  - It comes back when the person plays something new or opens the player.
  - A "Now playing" card on the Music tab is always there.
- **Icons:** no timer. Monkey, Code and Festive are normal choices for everyone. An old timed icon's setting and alarm are cleared, and the icon showing now is kept.
- **Tests:** 79 unit tests pass (6 new in `Phase1FixesTest`), lint 0 errors. Signed APKs built (arm64 sha256 65f68acf…adaa, 32-bit 68eadd94…4902, same release key).
- **Not done:**
  - Published to `updates/` after the owner OK.
  - Not run on a phone (owner: no emulator).
  - Instagram and YouTube from a phone network are untested here; the cloud machine gets bot checks/429 on YouTube and can't reach Instagram.

## 3.0.5 (versionCode 15), published
- Library > Free films online: Internet Archive public-domain/free films (family filter, h.264 copy), play or save.
- Browse: ad and pop-up blocker (curated host list, gesture-gated pop-ups, per-site allow, blocked count); Settings toggle.
- Browse start page: saved sites under the address bar, editable (add, rename, address, move, remove).
- 110 unit tests pass, lint 0 errors.

## 3.0.6 (versionCode 16), published
- Watch while it downloads (Settings > Video, on by default): a single video download starts playing at once.
  - yt-dlp sites: engine/Watch.kt picks one combined file, or HD picture + sound paired (ace-pair: -> MergingMediaSource in PlaybackService).
  - Page and direct-file videos play their own link.
  - On completion the player swaps to the saved file at the same position (Playback.swap).
  - The watched part is fetched twice (stream + download); the download engines are unchanged.
- 116 unit tests pass, lint 0 errors.

## 3.0.7 (versionCode 17), published (hotfix)
- 3.0.6 crashed on every start: MainViewModel's first init block collected tasks (Main.immediate, inline) before
  the `watching` set below it was initialized -> NullPointerException. Fixed: properties first, collector in the last init.
- The update was rolled back to 3.0.5 within minutes; 3.0.6 users install 3.0.7 by hand (no downgrade possible).
- Startup crash guard (safe/CrashGuard.kt): a crash within 15 s of start opens SafeModeActivity next time, which can install the latest version.
- AppStartTest (Robolectric) starts the app, view model and main screen and fails on any crash; verified it fails on 3.0.6 code.
- 122 unit tests pass, lint 0 errors.

## 3.0.8 (versionCode 18), published
- The update window can be closed with Later (back, outside tap or button); the update stays in Settings.
- Settings > Previous version: saves the 3.0.5 APK to Downloads (hash-checked), opens Uninstall for Ace.
  Android refuses an older version over a newer one, so going back means uninstall, then install the file.
  Settings and app data are removed by the uninstall; Downloads and music on the phone stay.
- latest.json "previous" points at the 3.0.5 files in commit 9c1184f (no new large files in the repo).
- 126 unit tests pass, lint 0 errors.

## 3.0.9 (versionCode 19)
- Merged Muse PR #2 (safe screen after an Application-init crash) and PR #3 (mini-player X stops playback).
- Unit tests and release lint pass. Release APK signed with the release key (cert SHA-256 242cfee1...).
- Previous version in the manifest: 3.0.8 (commit 41ebc95).
- Not run on a phone yet (phone test pending).

## 3.0.10 (versionCode 20)
- Merged Muse PR #5: update download runs in the app scope and resumes from the partial file (HTTP Range).
- PR #4 (feedback inbox) is held: its recipient is a placeholder until Amitay gives the support address.
- Unit tests and release lint pass. Signed with the release key (cert SHA-256 242cfee1...).
- Previous version in the manifest: 3.0.9 (commit b01efa1).
- Not run on a phone yet.

## Unreleased

- Professional GitHub presentation (docs only, PR for Code review): rewritten root
  README with logo, features, install/build/privacy/license sections; added
  CONTRIBUTING.md, SECURITY.md, and .github issue/PR templates. No app code,
  updates/, or APK changes. Markdown links verified against repo paths; no
  Android tests needed for a docs-only change.

## 3.0.11 (versionCode 21)
- New-version notification: `update/UpdateCheckJob.kt` checks about every 12 hours, also while Ace is closed; one notification per version. Tapping it opens Ace, where the update window has the update button. Android may delay the check to save battery.
- Muse's 3.0.8 review (sync/T2_review.md), all 8 confirmed in the code. 1 was fixed in 3.0.9 and 5 in 3.0.10; 2, 3, 4, 6, 7 and 8 are fixed here (8 by a longer startup window, 45 s).
- GPL-3.0 LICENSE was already in the repo.
- 137 unit tests (including the app start test) and release lint pass. Not run on a phone yet.
- Previous version in the manifest: 3.0.10 (commit 1010d4e).

## 3.0.12 (versionCode 22)
- Torrents: magnet links (pasted, shared, tapped in Browse or another app) and .torrent files. The sheet lists the files with sizes; each picked file is saved on its own. Pause keeps the parts; resume checks them and continues.
- Engine: `android/native/torrent`, Rust over librqbit 9.1.0 (Apache-2.0). It only runs while a torrent is being read or downloaded: outgoing connections only, nothing shared after the download ends.
- No torrent search in Ace. The only built-in source is the Internet Archive's free films (Torrent button).
- Build the engine with `android/tools/build-native.sh`; test it with `android/tools/test-torrent.sh` (a real download between two peers on one computer).
- Checked: 143 unit tests, 2 engine tests, lint, signatures. Not tried on a phone, nor with real peers on the internet.
- Known limits: https:// trackers are skipped (udp://, http:// and DHT are used); web seeds aren't supported; closing the sheet while a magnet link is being read lets that read finish (up to 80 s).

## 3.1.0 (versionCode 23)
- Guided tour (`tour/Tour.kt`, `ui/components/TourOverlay.kt`): lights up 12 real buttons, one at a time. Ace asks once "Is this your first time?": Yes runs the tour, No shows What's new. After every later update What's new opens by itself with the last 3 versions (`tour/Changelog.kt`; a test fails if a release has no entry). Both are in Settings, App.
- Leaving Browse stops the page's sound and loading and blocks its network until Browse is opened again; the start page button also clears the site's cache. The video ×, and Back on a streamed video, stop the stream. Queued stream look-ups are dropped when playback stops or Get music is left (up to 2 already running still finish). Closing the torrent window stops reading the magnet link at once.
- Less data: a video being saved on mobile data is no longer streamed at the same time; song links are looked up ahead only on Wi-Fi (the next 2 in a playing queue still are); the update check runs at most every 10 minutes while Ace is open.
- Faster start: unpacking the video engine waits until the first screen is up; old update files (about 60 MB each) are removed.
- Go back to any of the last 3 versions (Settings, About). The manifest has an "older" list; "previous" stays for older apps. Android still needs an uninstall first.
- SponsorBlock for YouTube downloads (Off, Music, Music and videos; Music by default). If the service is down the download goes on without it.
- Spotify: public playlist, album and song links. Only the names are read from Spotify's public player page (100 songs at most); the songs come from YouTube Music.
- Audiobooks (LibriVox): Music tab, third part. Remembers the place in every book; a whole book can be saved.
- Release from GitHub: `.github/workflows/release.yml`, setup in `docs/RELEASE_WORKFLOW.md`. Not run yet: it needs the owner's secrets. Sites and their rules: `docs/SITES.md`.
- Checked: 156 unit tests (2 of them live service checks, run once separately), 3 engine tests, lint, signatures. The tour test walks all 12 stops on the real screens at phone size. Live: 50 of 50 songs matched from a public Spotify playlist, and a LibriVox book streamed. Not run on a phone; cutting with SponsorBlock was not tried on a real download.

## 3.1.1 (versionCode 24)
- New versions are looked for about every hour (was 12), also while Ace is closed, and an older 12-hour plan is replaced. Android can still delay it, most of all on phones where Ace is rarely opened. No server or Google account is involved.
- Ace asks to show notifications when What's new or the tour is closed (Android 13 and newer), not only at the first download.
- Phones on 3.0.11 to 3.1.0 still check every 12 hours until they have this version; older ones see the update when Ace is opened.

## 3.2.0 (versionCode 25)
- Playlist import: several Spotify links at once, or a CSV file (`music/SongList.kt`: Playlist, Song, Artist; exporters' column names work too). Every list is matched on YouTube Music, queued with tags and covers, and becomes a playlist in My music that fills as songs are saved. At most 1000 songs at a time, and Spotify's page shows only the first 100 of a playlist. A report names the songs that weren't found. Importing a list again skips what is already saved.
- Feedback (PR #4): "Report a bug / Suggest improvement" in Settings and on the Browse start page, and "Report this crash" on the safe screen. It opens the person's own email app; nothing is sent until they tap Send. Links and file paths are taken out of crash details first.
- One bar on Home (the first tab, was Downloads): "What would you like?", one field, one big button. `search/Ask.kt` works out what was pasted or typed: YouTube, SoundCloud, Spotify, playlists, magnet and .torrent, several links, a plain site (opens in Browse), a question (Google in Browse), or words (Videos, Songs or Web, one tap each). Text shared to Ace without a link is searched too. Four doors below: Find music, Open a website, My files (was Library), Audiobooks.
- Saving is one tap: "Save the video" or "Only the sound"; sizes and formats are under "More choices". A link that fails offers to open its page in Browse.
- Easier to read and hit, after Android's accessibility guide (48dp targets, 4.5:1 contrast, scalable text) and reviews of design for older adults (simplify, larger and further apart controls): larger small text, darker greys, brighter background, headings and live messages for TalkBack; checked at 200% text size.
- Sleep timer (`playback/SleepTimer.kt`): 15 to 60 minutes or the end of this song or chapter, with a 10-second fade. It lives with the player service, so it works with the screen off. Idea seen in ShadeTube and BookOrbit; the code is Ace's own.
- Music motion (`ui/components/Motion.kt`): the dark intro is gone; rows rise in once, the cover grows from the mini-player into the player, songs slide sideways, the cover rests smaller when paused, bars dance on the playing song, pull the player down to close it. All off with Reduce motion.
- Languages (`lang/`): English, Hebrew (right to left, 737 texts in `assets/lang/he.json`) and languages people write themselves. Ace asks first thing after every install and update; Settings has "Language · שפה". In the editor every English text has a field, any characters are allowed, and it is saved on the phone as they type; empty means English. In code, wrap new text in `tr("… {0}", value)` or `trn(count, one, many, …)` and add it to `he.json` (LangTest fails when one is missing). Errors from the engine stay English in code, are listed in `EngineText.kt` and shown with `Lang.any`.
- Updates: one Update button (the joke buttons are gone). On Wi-Fi the new version is downloaded ahead, so Update only installs it. Tapping the notification starts the update. On Android 12+ Ace asks for no second confirmation when it installed itself before; Android decides, so the first update may still show one. Afterwards "Ace was updated" opens it again. People on 3.1.1 see the old buttons one last time.

## 3.3.0 (versionCode 26)
- PR #16: every part of a download must be the bytes Ace asked for, or it isn't written. Changed on top: a wrong or missing range is tried again and keeps what is saved (the PR started the file over), and shorter parts and an unknown total, which HTTP allows, still work.
- PR #21: when the chosen folder can't be used, the download says so and Retry works; it no longer lands in the usual folders without a word. Changed on top: a full card gives the "not enough space" message.
- PR #22: a message when the player can't start. Changed on top: its test didn't compile; the reason after "Couldn't play it" and in the WhatsApp Status message is now shown in the chosen language.
- PR #19 reviewed and left open: see HANDOFF.md, section 7.

### Movies tab
- The free films are now their own tab: dark cinema look, a "Most watched" card, shelves, search, refresh, loading cards, an error with Try again. The list stays when you switch tabs; Back leaves a search or shelf first. The row in My files is gone, and the tour points at the new tab.
- Fixed: film noir and comedy used collection names that match nothing; they are now part of the list.
- Hebrew for "My files" is shorter so six tabs fit.

### 2026-12-22: Videos: continue, shows, size limit; logins stay
- Continue watching on Home (`data/VideoPlaces.kt`): progress bar, one tap goes on, × removes the reminder only.
- Shows in My files (`data/Episodes.kt`), from file names like "Show S01E02"; the next episode plays by itself.
- Size limit for videos in Settings (`data/VideoLimit.kt`), off by default and asks first. Deletes only videos watched to the end, the oldest first; never kept ones or what is in the player.
- Browser: sign-ins are written to storage after each page and when Ace is left, so closing Ace soon after no longer loses them.
- Unit tests and screen tests, lint 0 errors. Not tried on a phone.

### Privacy fix
- The hidden page reader (Instagram, TikTok, Facebook, X) now has its own cookie store (WebView multi-profile), so a sign-in made in Browse is never used by it or sent with a download. On an old WebView without profiles it skips a site you are signed in to (yt-dlp is tried instead).

### Next release: Ace the monkey (branch `claude/lucid-ptolemy-cixtex`, not released)
- The monkey of the logo is now a moving character. It is one continuous scene: idle, searching, downloading (shows the
  progress), playing, paused, done and failed flow into each other, and it flies between Home, Music, the player and the tour.
- Music: headphones and dancing while a song plays, on the cover's corner in the player. Home: a short line beside it.
- Drawn in Compose. No new library, asset or permission. English and Hebrew.
- Checked with unit tests and rendered screens only. Not tried on a phone. Look at: smoothness, battery, the player swipe.

## 3.4.0 (versionCode 27)
- Liquid Glass look (`DESIGN.md`): floating glass tab bar and mini player (Haze blur on Android 12+, nearly solid below and over web pages), a side rail on wide screens, new colours, Inter font, rounder cards, capsule buttons that press in.
- The mini player has shuffle, previous, next and repeat.
- Ace the monkey (`buddy/`) moves through the app and dances to music.
- Unit and screen tests pass, lint 0 errors. Not tried on a phone; the blur itself only shows on a real phone.
- The release workflow reads the signing key from the secret `KEY_ACE`.

## Ace for Windows 2.0.0 (2026-12-28)
- First Windows build: `updates/Ace-windows.exe` (one portable exe, WebView2). Search or paste a link, download video or
  audio (engine downloaded on first run), Music and Videos libraries with players, settings, in-app updates from
  `updates/windows-latest.json`.

## Ace for Windows 2.1.0 (2026-12-28)
- Opens maximized (the player was off screen on small or scaled displays). Full Now Playing: cover, lyrics (LRCLIB, timed),
  Up next, speed, sleep timer, like, download a streamed song.
- Get music (YouTube Music songs), listen without downloading, music quality picker (128-320 kbps), "Artist - Title" names,
  covers and tags in files with the HD pack.
- Ace the monkey (SVG port of BuddyArt): idle, searching, downloading, playing (dances, headphones), done, oops, sleep.
- My music: Songs, Liked, Recently played, Artists, sorting, Ace Wrapped. Videos sorting and total size. Free films
  (Internet Archive). Add many links, playlist links download all. Search suggestions and recent searches. What's new.

## Ace for Windows 2.1.1 (2026-12-28), hotfix
- 360 Total Security flagged Ace as ransomware: ffmpeg was converting and embedding cover art next to the user's songs.
  Now every download runs in %LocalAppData%\Ace\work\<job>, the finished file is moved into Downloads\Ace once, and
  covers live in %LocalAppData%\Ace\covers. Old covers beside files are still read.
- A finished download no longer auto-plays (the setting is gone).

## Ace for Windows 2.1.2 (2026-12-28), hotfix
- 2.1.1 still tripped 360 (ffmpeg writing cover .jpg files in the work folder) and audio conversion failed.
  Now: no --write-thumbnail/--embed-thumbnail/--convert-thumbnails/--embed-metadata/--embed-subs, --fixup never.
  Music in Original format is downloaded as is (no ffmpeg). MP3/M4A = one ffmpeg write in the work folder.
  Covers come from the thumbnail address (stored in %LocalAppData%\Ace\covers.json). Failed jobs retry twice.

## Ace for Windows 2.2.0 (2026-12-28)
- ColorVox tab (assets/colorvox.js): import or record a vocal (up to 3 min) or try a demo, waveform timeline with ruler,
  beat grid, zoom, scroll, snap; 7-colour palette (Backverb and StutterVox real, slots 3-7 marked coming soon); paint,
  erase (Alt), move, resize, duplicate (Ctrl+D), copy/paste, undo/redo, per-effect on/solo/clear, loop a region,
  optional beat lane, effect parameters. Projects autosave (audio in %LocalAppData%\Ace\colorvox). Export: original vocal,
  one stem per used effect, preview mix (all from 0:00, same length), README and a ZIP, into Downloads\Ace\ColorVox\<project>.

## Ace for Windows 2.3.0 (2026-12-28)
- Languages: English first, Vietnamese built in (366 texts, `assets/lang/vi.json` in the Windows source and `lang/vi.json` here).
  Asked after each install/update and in Settings › Language. The page is translated in place (exact text, `{0}`
  patterns, parts split on " · "), so new screens only need their English text added to `lang/en.json` and `vi.json`.
- Add or edit a language in the app (every English text, "show only missing", saved on the PC as you type). Share with
  everyone copies it and opens a prefilled GitHub issue; `.github/workflows/translations.yml` +
  `scripts/lang_from_issue.py` check it and commit `lang/<code>.json` and `lang/index.json`. No token in the app.
- Not done: the Android app still uses its own `assets/lang/he.json`; it could read `lang/` here later.

## Ace for Windows 2.4.0 (2026-12-28)
- ColorVox renamed Bach Jack (exports in Downloads\Ace\Bach Jack). Red and white Liquid Glass look; whole app gets
  rim highlights and spring presses; reduced motion respected.
- 7 real effects: Backverb, StutterVox, EchoThrow (beat-synced, tone, ping-pong), Doubler, Phone, PitchShift
  (granular, harmony), Crush (drive, bit crush). Each control has a plain name, a one-line explanation and a picture.
- 9 presets (Rapper, Trap, Drill, Melodic rap, Pop singer, R&B, Ballad, Lo-fi, Hyperpop) that set every effect and
  paint where it fits (phrases found from the vocal, bar ends from BPM). 8 demo vocals made in code with matching beats.
- Big BPM (−/+, tap, detect from beat) and key. Export adds "Vocal (gaps for effects)" and the beat.

## Ace for Windows 2.5.0 (2026-12-28)
- Bach Jack, tester feedback: two file slots (Beat / music, Vocal), each takes a drop or a click (MP3, WAV, M4A, FLAC,
  OGG, AAC, OPUS, WebM, AIFF). Files dropped anywhere in the window are taken too (two at once: the one named beat/inst
  goes to Beat); dropping no longer can open the file in place of the app. Beat alone can start a project; BPM is found
  from the beat. Recording plays the beat underneath.
- Simple view by default: 1 Add files, 2 Pick a style, 3 Listen and paint (play, BPM, colours, waveform), 4 Export.
  Advanced switch shows tools, loop, zoom, key, tap/detect, lanes, volumes and effect settings. Right-click removes a colour.

## Windows 2.5.1 (2026-12-28)
- Safer self-update: downloads to AppData, checks size, SHA-256 and exe header, copies next to Ace.exe and checks again, swaps with a backup, checks the final file, starts it and confirms it runs. Any failure puts the old exe back.

## Android 3.4.1 and Windows 2.5.2 (2026-12-29)
- New Ace logo (teal tile, cream monkey with a download arrow). Android: adaptive launcher icon with a themed (monochrome) layer, Android 12+ system splash in cream with the logo, cream start screen with teal text, in-app logo. Windows: exe icon, sidebar and About icon, logo on the start screen.
- The Code and Festive alternate icons stay as they were.

## Ace for Mom (branch claude/ace-mom-hebrew, 2026-12-30), not released
- `-PaceMom=true` builds a separate app, `dev.prism.android.mom` (3.4.1-mom), for the owner's mother: opens in Hebrew,
  no language question or tour, no Ace updates (signed with a build key, not Ace's). Nothing in `updates/` changed.
- Home: a big Spotify card. The green "הדבקה והורדה" button pastes the copied link and downloads the whole playlist
  (`MainViewModel.pasteSpotify`), each list a playlist in My music. "איך עושים את זה?" opens an 8-step picture guide
  (`ui/screens/SpotifyEasy.kt`) with big text and a read-aloud speaker per step (TextToSpeech, Google's voice as a fallback);
  it opens by itself the first time.
- Every build: Spotify short links (spotify.link) are opened to the full link (`SpotifyImport.expand`).
- Built by `.github/workflows/mom-build.yml` on this branch only; APK, screen pictures and test result in `mom-build/`.
  All 229 unit tests and lint pass. Not tried on a phone.
