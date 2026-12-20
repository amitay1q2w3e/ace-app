# Ace Android (APK) → Ace Web (iPhone) feature parity

Goal (Amitay, 2026-12-20): *every feature in the APK should also be in the
web/Shortcut app.* This file is the honest matrix. Nothing is silently
dropped: each APK feature is **Done**, **Equivalent** (different iOS-shaped
route to the same outcome), **Impossible on iOS** (with the reason),
**Planned** (feasible, not built yet, with the reason it waits), or
**Dropped by Amitay** (decided against; do not build).

Decision rule (Amitay, 2026-12-20): a feature that would make Ace Web
much more complicated may be dropped — but ask Amitay first. Never drop
one silently; record the decision here.

How the two apps differ in shape: Android Ace runs everything on the phone
(no server). Ace Web is a private server + PWA + Shortcut, because iOS
cannot run yt-dlp/ffmpeg in a web page, cannot register a share target,
and Safari is the only way to save large files into Files. Downloads run
on the server; the iPhone saves finished files to Files and plays in VLC
(or streams in Ace Web's own player).

## Comfort / simplification (2026-12-20)

Simple mode is the default first screen (paste → sticky Download → Save to Files; quality collapsed to a summary with Change; search/check-link/more-options/recents hidden until **All features**). Nothing was removed — parity features remain one tap away. Added: dynamic Download label, empty-state actions, one-tap Save-for-trip preset, Yalla Labs hub in Settings. Dropped features stay dropped.

## Downloading

| APK feature | Web status |
| --- | --- |
| Share to Ace from any app | **Equivalent** — iOS PWAs cannot be share targets. The “Save with Ace” Shortcut is the share-sheet entry; it opens Ace with the link filled in. |
| Paste a link / smart link bar | **Done** — Paste button, link detection, host preview, friendly validation. |
| Clipboard detection on focus (“Link on your clipboard”) | **Done** — offered when iOS has granted clipboard permission; otherwise Paste button / long-press paste. Can be turned off in Settings. |
| Analyze: title, thumbnail, site, duration, real sizes | **Done** — “Check link” (yt-dlp `-J` on the server). |
| Quality choices (plain first) | **Done** — Best / Smaller / Audio only cards, remembered. |
| Exact format picker | **Done** — More options → Exact format, from Analyze, with sizes. |
| Audio only MP3 or M4A | **Done** — format toggle under Audio only. |
| Subtitles embedded, chosen languages | **Done** — toggle + English / עברית / Both (`--embed-subs`). |
| Batch paste (“Add many links”) | **Done** — paste many links, one per line; all queued. |
| Download presets | **Done** — save/apply presets (quality + audio format + subtitles), stored on the iPhone. |
| Queue: parallel 1–4 | **Done** — server queue, Settings controls concurrency 1–4; default 1 job × 8 connections (APK per-file socket budget). |
| Queue: cancel / retry | **Done** — per-job Cancel and Try again, with plain-language errors + suggestions. |
| Queue: pause/resume a running video download | **Done** (kept by Amitay, 2026-12-20) — Pause terminates yt-dlp and keeps `.part` files; Resume re-runs in the same folder with `--continue`, continuing from the partial. Progress/stage are kept and shown honestly. Cancel cleans partials up. |
| Pause all / resume all | **Done** — Queue header buttons; paused jobs hold no download slot. |
| Wi-Fi-only mode / waiting for Wi-Fi | **Equivalent** — downloads run on the server, not the phone, so phone Wi-Fi doesn't gate them. Saving to Files is user-tapped in Safari. |
| Foreground service, screen-off downloads | **Equivalent** — server queue continues with Ace closed / phone locked. The final save to Files is a foreground Safari download (iOS rule). |
| Watch while it downloads / stream fragments | **Dropped by Amitay (2026-12-20) — do not build.** Finished files still stream in the built-in player. |
| Direct-file multi-connection engine, pause/resume with unchanged-file check | **Done (v1.4.0)** — aria2c `-x 8 -s 8 -k 512K` (APK: 8 connections, segment ≥512KiB), process-group kill on pause/cancel, `.aria2` control files excluded from finished scan; resume continues partials. |
| Fragment parallelism | **Done (v1.4.0)** — `--concurrent-fragments 8` (APK `-N` default 8), `--buffer-size 64K`, socket-timeout 20s, retries/fragment-retries 10. Server runs 1 job by default so total sockets = one APK job (8), limiting bot-check risk; Settings can raise jobs. |
| Engine self-update (daily, Wi-Fi) | **Equivalent** — yt-dlp updates by rebuilding the Docker image / `pip install --upgrade yt-dlp`; documented in README. Automatic scheduled update on the server is a deploy choice, not app code. |
| “Not encrypted” label for http links | **Done** — validation rejects non-http(s); http links are accepted but the host preview shows the site. (Explicit “not encrypted” chip: planned polish.) |
| No login cookies, no DRM bypass | **Done** — same rule, enforced in argv construction + tests. |

## Built-in browser

| APK feature | Web status |
| --- | --- |
| Built-in browser with “Video found” detection | **Impossible on iOS as built** — a PWA cannot embed a real browser, intercept media, or read other pages. **Equivalent provided:** “Open link” opens the page in Safari; share back via “Save with Ace”, or copy the link and Ace offers it from the clipboard. |
| Browser tabs, bookmarks, saved start-page sites, recent searches/visited | **Equivalent** — Safari itself (tabs/bookmarks/history) + Ace Recent links. Duplicating a browser inside a PWA would be worse than Safari. |
| Ad/pop-up blocker in browser | **Equivalent** — Safari content blockers; Ace never shows ads. |
| Search from the link bar / online suggestions (YouTube, SoundCloud…) | **Done** (kept by Amitay, 2026-12-20) — Search card (YouTube / SoundCloud via yt-dlp `ytsearch:`/`scsearch:` only; no piracy indexes, no login cookies, no DRM bypass), thumbnail/title/duration/channel cards, Check → Analyze or Download directly, 5-minute result cache + rate limit. |
| Get music / free films (Archive) discovery screens | **Partly done** — music/video discovery is the Search card above. Curated free-film (Archive) feeds are not built; search covers finding content today. |
| WhatsApp Status saver | **Dropped by Amitay (2026-12-20) — do not build.** Not necessary. (Also impossible on iOS: status media is sandboxed, with no folder Ace Web can read.) |

## Library & playback

| APK feature | Web status |
| --- | --- |
| Library grid/list of finished downloads | **Done** — server Library tab (survives server restarts via persisted index). |
| Library search / filters / sort | **Done** — search, All/Video/Audio, Newest/Oldest/Largest/Name. |
| Storage assistant / space used | **Done** — server storage total shown; per-file sizes; delete from Library. |
| Multi-select bulk actions | **Planned** — single-item Keep/Rename/Delete today. |
| Rename / delete file | **Done**. |
| Keep vs auto-delete retention | **Done** — unkept files auto-delete after the TTL (Settings); **Keep** pins a file forever until manually deleted. |
| Re-download / save again | **Done** — “Save file to Files” on every ready item, Range-streamed, no size cap. |
| Built-in video player | **Done** — streams from the server with seek (Range), resume position, speed. |
| Music player: queue, shuffle, repeat, seek, speed | **Done** — Music tab + player sheet (prev/next/shuffle/repeat/speed/resume). |
| Playlists | **Done** (kept by Amitay, 2026-12-20) — named playlists in Library: create/rename/delete, add/remove/reorder (↑/↓), Play all / play-from-item with the player queue following playlist order. Persisted server-side (`.ace-playlists.json`), survive restarts. **Playlist files never auto-delete while in a playlist** (same protection as Keep). |
| Background audio / mini-player / lock-screen controls | **Impossible in a PWA reliably** — iOS suspends web audio. **Equivalent:** save to Files and play in VLC for screen-off listening (stated in the UI). |
| Picture-in-picture | **Equivalent** — Safari's native video PiP may work from the player on iOS; not guaranteed in standalone PWA. VLC covers it after saving. |
| Lyrics | **Planned** — needs a lyrics source + matching; not started. |
| Listening stats / Ace Wrapped | **Planned** — local play counts could power a simple version; privacy-first, on-device only. |
| Equalizer / bass boost / skip silence | **Impossible-ish in web audio** for streamed files without WebAudio re-routing (breaks background/lock-screen). **Equivalent:** VLC's equalizer after saving. |
| Cover art inside songs / title+artist tagging | **Done** (Amitay, 2026-12-20) — cover art downloads with the media (`--write-thumbnail`, Settings toggle, on by default), shows in Library/Music/player, embeds into M4A/MP3 with title/artist via ffmpeg (original kept if embedding fails), and is downloadable on its own (“Cover art” / “Save cover art”). Missing art is handled gracefully. |
| Save to Movies/Music/Download folders, custom folder | **Equivalent** — Safari saves to the Files folder chosen in iOS Settings → Safari → Downloads. A PWA cannot pick folders per file. |

## App shell

| APK feature | Web status |
| --- | --- |
| First-run guide | **Done** — shown once, reopenable from Settings. |
| Settings (quality, concurrency, subtitles, clipboard offer…) | **Done** — server-backed settings + on-device toggles. |
| Appearance / theme / reduce motion / app icon variants | **Equivalent** — follows iOS light/dark + Reduce Motion automatically; one Yalla Y icon (iOS PWAs can't swap icons). |
| Feedback + crash report to ace-reviews@muse.ai | **Done** — Settings → Send feedback / Report a problem (prefilled mail, nothing auto-sends). |
| Safe mode / crash guard | **Equivalent** — “Reset Ace on this iPhone” clears local data + caches; server files/settings untouched. A web page can't crash-loop the phone. |
| In-app update check + previous version | **Equivalent** — Settings shows the server version and “Check for updates” refreshes the PWA shell; updates deploy server-side, no reinstall. Rollback = redeploy previous server version. |
| Notifications when done | **Dropped by Amitay (2026-12-20) — do not build.** No Web Push/VAPID. Queue badge + ready toast while Ace is open remain. |
| Uninstall / clear browsing data | **Equivalent** — delete the Home Screen icon; Reset clears Ace's on-device data. |
| Open-source licences / About | **Done-ish** — Settings About text + repo LICENSE (GPL-3.0). |

## Retention design (so nothing the user kept is deleted)

- Every finished download lands in the **Library** with an expiry time
  (default 6 h, Settings up to 7 days).
- **Keep** pins an item: cleanup skips kept items and their folders,
  across server restarts (persisted `.ace-library.json` in the download
  volume).
- **Playlist membership also protects**: a file in any playlist never
  auto-deletes while it stays in that playlist (persisted
  `.ace-playlists.json`). Removing it from every playlist returns it to
  normal TTL expiry; deleting the playlist does not delete files.
- Unkept, unlisted expired items are deleted by the hourly cleanup;
  queued/running/**paused** jobs (and their partial files) are never
  cleaned up.
- Deleting from Library removes the server file immediately.

## Honest iOS limits (summary)

1. No share target → Shortcut is the equivalent.
2. No embedded browser / media sniffing → Safari + share-back.
3. No background save to Files → server downloads in background; the
   Safari save tap is foreground.
4. No reliable background/lock-screen audio in a PWA → VLC after saving.
5. No reading other apps' media (Status saver) → impossible.
