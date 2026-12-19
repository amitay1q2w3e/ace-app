# Ace 3.0.0: master spec final report

Ace 3.0.0 (versionCode 13). Phases 0-9 of `ACE_MASTER_SPEC.md`. Details per phase are in `PROGRESS.md`.

## Done
| Phase | What |
|---|---|
| 0 | Audit: `docs/AUDIT.md` |
| 1 | Instagram sign-in wall detection, YouTube retries and engine updates, real media validation, honest quality labels, mini-player ✕, no timed icons (released as 2.3.0) |
| 2 | 5 recent searches and recently visited pages in Browse; one autocomplete in Browse, link bar, Get music, My Music, Library (debounced, cached, offline fallback); Online suggestions setting; Forward, Share page, load-error card |
| 3 | Site adapters (`engine/Sites.kt`), download presets, batch links (menu and share), storage used |
| 4 | Lyrics (LRCLIB, timed), equalizer and bass boost |
| 5 | YouTube Music home rows and new releases; tap a song to stream it |
| 6 | Listening stats, Ace Wrapped, "Because you listen to" rows |
| 7 | Library sorting, smart storage assistant (never deletes by itself) |
| 8 | Music entrance animation, Reduce motion |
| 9 | Signed APKs (arm64, 32-bit), this report |

## Checks
- 101 unit tests pass; Android lint: 0 errors.
- Both APKs signed with the release key (cert SHA-256 242cfee1…3917), versionCode 13.
- Live checks from the build machine: DuckDuckGo, YouTube and YouTube Music suggestions, YouTube Music home and new releases, LRCLIB lyrics.

## Not verified
- No phone or emulator run (owner's choice). Streaming, the entrance animation, the equalizer and the new screens were checked by build, lint and unit tests only.
- YouTube downloads were not re-tested here: YouTube blocks this cloud machine.

## Not done (and why)
- Spotify, Apple Music, Deezer sign-in and playlist import: need developer credentials (Spotify client ID, Apple MusicKit token, Deezer app ID); their terms forbid downloading.
- Music recognition: needs an ACRCloud or AudD API key.
- AI DJ: needs an AI API key with spoken voice.
- Artist radio, mood playlists, scheduled downloads, WebM "original container", private folder with device lock, rename/move: not built yet.
