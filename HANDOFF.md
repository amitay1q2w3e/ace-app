# Ace: handoff

Written 2026-12-22, right after 3.2.0 went live, for the next session. Read this file first; you need nothing
else to start. **Where another file says something different, this one wins** (see "Old notes" at the end).

Good first message: "Read HANDOFF.md, then do what I ask."

## 1. Where things are

| | |
|---|---|
| Live version | **Ace 3.2.0** (versionCode 25), commit `1e69dee`, optional update, published 2026-12-22 |
| Files | arm64 63,535,743 bytes `228f9a9f…0549a`, 32-bit 56,599,683 bytes `b4ff6279…203e0`, both downloaded again and compared |
| Checks | 197 unit tests, 0 failed, 3 skipped; Android Lint 0 errors |
| **Not tried on a phone** | 3.2.0. No version since 3.0.9 has a confirmed phone test |
| Released | 3.4.0 (versionCode 27: glass look, monkey). Was: Movies tab, continue watching, shows, video size limit, the fixes of #16, #21, #22, and a privacy fix. Check `updates/latest.json` to see if the run finished. See PROGRESS.md |
| Unfinished code | None. `main` is all there is; the branch `next/3.2.0` is the release commit and can be ignored |
| Waiting for the owner | The first release run (section 3), and what the phone test shows |

**New in 3.2.0**
- One bar on Home: paste any link or type anything (`search/Ask.kt` decides). Saving is one tap: the video, or only the sound.
- Hebrew (right to left), and "make your own language". Bigger buttons, clearer text, brighter background.
- Updates in one tap, downloaded ahead on Wi-Fi.
- Several Spotify playlist links at once, or a CSV song list. Every list becomes a playlist.
- Sleep timer. New music motion. "Report a bug" by email.

**First things to try on the phone**
1. Paste a YouTube link, tap "Save the video". Then the same with "Only the sound".
2. Play a song, open the player, pull it down.
3. Switch to Hebrew, then back.
4. Paste two Spotify playlist links in Get music.
5. Does the notification for the next version arrive, and does Update need only one tap?
6. Still open from before: the guided tour, closing a video (does it stop at once?), an audiobook, a torrent of a free film.

## 2. The owner's rules

- **Answers: very short, facts only, plain words.** No long lists, no reports nobody asked for.
- **The best option the first time.** Do every step you can do yourself. Ask only when it is really the owner's choice.
- **Publish only on the owner's OK in chat** (standing rule below). Outside a speed run, finish everything, then ask one question.
- **No agent handles signing keys.** Never ask for the keystore or its passwords, never read, copy, print or move them.
- **First look at the saved repos**, on every task: is there code or an idea that helps, or another way to do it?
  The list is `company/inspiration-repos.md` in the owner's private company repo. This repo is public, so its name isn't
  written here: `list_repos` shows it. Its contents stay private too: nothing from it goes here, to Slack or to other people.
  Check the licence before using code (Ace is GPL-3.0), and credit it.
- No emulator, and no long test rounds: the owner tries it on a phone. Unit tests and lint before a release stay.
- No Telegram for releases. No alerts 23:00 to 07:00 Bangkok.
- Ask before spending money, before deleting anything outside this repo, and before writing in other people's repos.
  Rented GPU: at most 1.00 USD per task, and only after an OK.
- This repo is public: no names, emails, phone numbers, keys, tokens or passwords. Say owner, tester, Muse, Duet, Code.
- No DRM bypass and no login cookies. No pirate sites: don't build catalogues, shortcuts, sign-ins or search for services
  that share films, music or software without the rights holders' permission; a person's own server and licensed services
  don't count as that. Torrents: legal sources only, and no torrent search in Ace.
- Never copy another app's code, pictures or text without a licence that allows it.

**The team:** Code (you) builds, reviews and merges. Duet is the owner's coordinating chat. The tester has a phone and an AI
called Muse (Floopi), who sends pull requests. Lines to Muse are "FYI" or a suggestion, never an order: the tester decides
what Muse does. Team notes are on the branch `sync` (`sync/RULES.md`, `sync/NEXT_RELEASE.md`).

## 3. Releasing

Phones only look at `updates/latest.json` on `main`. **Pushing code or docs to `main` tells nobody. Changing that file, with
the two APKs next to it, is the release.**

### Setup, once, by the owner (reported done 2026-12-22; a cloud session can't check it)

Full steps: `docs/RELEASE_WORKFLOW.md`. On GitHub: Settings, Environments, new environment `Ace app`, required reviewer = the
owner, branch `main` only. Then four environment secrets:

| Secret | Value |
|---|---|
| `ACE_KEYSTORE_BASE64` | the key file as base64 text |
| `ACE_STORE_PASSWORD` | the store password |
| `ACE_KEY_ALIAS` | the alias |
| `ACE_KEY_PASSWORD` | the key password |

- The owner has a private backup with these four values. In it the first one is called `ACE_KEYSTORE_B64`; it is the same value.
- The key is not in this repo and not on a new cloud machine. **Until the secrets are in, nothing can be released.**
- Every release needs this same key, or Android refuses the update. Certificate SHA-256:
  `242cfee1981528e5c8b2396948b9b76c973f4891c2126d18ff50ef2cf4ff3917`. The workflow checks it.
- Don't use `android/tools/keystore-from-env.sh`: that was the old way, with the key on the build machine.
- A cloud session can't see whether the secrets exist (that part of GitHub's API is blocked). Ask the owner once.

### Each release

1. In `android/app/build.gradle.kts` raise `versionCode` and `versionName`.
2. Add the version at the top of `android/app/src/main/java/dev/prism/android/tour/Changelog.kt`, in the words people read.
   A test fails without it.
3. New text on screen: `tr("… {0}", value)` or `trn(count, one, many)`, plus the Hebrew in `android/app/src/main/assets/lang/he.json`.
   `LangTest` names what is missing.
4. `cd android && ./gradlew testReleaseUnitTest lintRelease`. Add a few lines to `PROGRESS.md`. Commit and push to `main`.
5. Write the "what's new" text (friendly, short, one paragraph: the box on GitHub takes one line) and ask the owner for the go.
6. The owner starts it: GitHub, Actions, "release", Run workflow, paste the text, approve. It tests, builds both APKs, signs,
   checks the certificate, writes `updates/latest.json` with `android/tools/make-manifest.py` and pushes to `main`.
   **This workflow has never run yet**, so watch the first run to the end.
7. Check what is live: download both APKs from `raw.githubusercontent.com/amitay1q2w3e/ace-app/main/updates/` and compare their
   SHA-256 with `latest.json`. GitHub can show the old file for about 5 minutes.

### If a release is bad

- `git revert` the publishing commit and push. Phones that haven't updated yet stop seeing it.
- Phones that have it need a **higher** version: Android never installs an older one over a newer one.
- Add the bad version to `BROKEN` in `make-manifest.py` and in `update/Updater.kt` (one value there today), so nobody is
  offered it later.
- This happened once: 3.0.6 closed at every start. Since then `AppStartTest` starts the app in the tests.

## 4. Updates and notifications

Code: `update/Updater.kt`, `update/UpdateCheckJob.kt`, `service/Notifications.kt`, `ui/MainViewModel.kt`.

- **`updates/latest.json`**: `version`, `notes` (shown in the update window), `apks` (`arm64`, `32bit`: path, size, SHA-256),
  `older` (the last 3 versions, each pinned to its own commit) and `previous` (the first of them, for 3.0.12 and before).
- **Looking for a new version:** about every hour, also when Ace is closed and after a restart of the phone. Android can delay it.
  While Ace is open: at most every 10 minutes. There is no push server and no Google account.
- **Notification:** once per version, only if the person allowed notifications. Tapping it starts the update.
- **Older phones:** 3.0.11 to 3.1.0 look every 12 hours. Before 3.0.11 the update only shows when Ace is opened.
- **Download:** ahead of time on Wi-Fi (not on mobile data, not with under 500 MB free). It continues after a break, and size
  and SHA-256 are checked before it is installed.
- **Installing:** one tap. On Android 12 and newer without a second question if Ace installed itself before; Android decides.
- **Later** closes the window; the update stays in Settings.
- **Going back:** Settings, About: any of the last 3 versions. Ace saves the file to Downloads; Android needs an uninstall first.
- **After a crash at the start** (first 45 seconds) a safe screen opens that can install the newest version (`safe/`).

## 5. What is where

```
android/                    the app: Kotlin, Compose, package dev.prism.android (old name, must stay)
  app/src/main/java/dev/prism/android/
    search/Ask.kt           what was pasted or typed on Home
    engine/                 Analyzer (which engine), MediaEngine (yt-dlp), PageExtractor (reads the page), SegmentedDownloader
                            (direct files), Watch (play while saving), Sites (one entry per platform), MediaCheck, Publisher
    DownloadManager.kt      the queue; service/ keeps it running and shows notifications
    browser/                Browse: tabs, bookmarks, ad blocker, "Video found"
    music/                  library, YouTube Music search, lyrics, Spotify links and CSV lists
    online/                 free films (Internet Archive), audiobooks (LibriVox)
    playback/               the player service, stream links, sleep timer, sound settings
    torrent/                magnet links and .torrent files; the engine is android/native/torrent (Rust, librqbit)
    buddy/                  Ace the monkey: motion, drawing, its seats on the screens, the bubble on Home
    lang/                   Hebrew and own languages; texts in assets/lang/he.json
    tour/                   guided tour and What's new; also update/, safe/, feedback/, status/ (WhatsApp), appicon/
    ui/                     PrismRoot (frame), MainViewModel, screens/, components/, theme/, icons/
  app/src/test/             the tests
  tools/                    build-release.sh, make-manifest.py, build-native.sh, test-torrent.sh
updates/                    the live update file and the two APKs
docs/                       RELEASE_WORKFLOW, SITES (rules of each site), AUDIT, FINAL_REPORT, MOTION_GRAPHICS_RULES
PROGRESS.md                 what every version changed, how it was checked and what was left out
promo-video/                the 36 s investor film (Remotion, three.js); tools/wan22/ makes clips on a rented GPU
```

minSdk 29 (Android 10), compile and target SDK 35, Gradle 8.14.3. Licence GPL-3.0.

## 6. Building on a new cloud machine

```sh
# JDK 17 or newer is needed. SDK: "command line tools" from developer.android.com/studio
mkdir -p /opt/android-sdk/cmdline-tools && unzip -q commandlinetools-linux-*.zip -d /opt/android-sdk/cmdline-tools
mv /opt/android-sdk/cmdline-tools/cmdline-tools /opt/android-sdk/cmdline-tools/latest
export ANDROID_HOME=/opt/android-sdk PATH=$PATH:/opt/android-sdk/cmdline-tools/latest/bin
yes | sdkmanager --licenses >/dev/null; sdkmanager "platforms;android-35" "build-tools;35.0.0"
cd android && ./gradlew -q compileReleaseKotlin      # quick check while working
./gradlew testReleaseUnitTest lintRelease            # before a release
```

- Pictures of the screens without an emulator: `ACE_SHOTS=/some/folder ./gradlew testReleaseUnitTest --tests '*HomeTest'`
  (also `*TourTest`). `ACE_LIVE=1` adds the tests that ask the real services.
- An APK built without the key is signed with a debug key and doesn't install over Ace. Never publish one.
- The torrent engine is already built in `app/src/main/jniLibs`. Only after changing `native/torrent`: NDK 27.2.12479018, Rust,
  cargo-ndk, `tools/build-native.sh`, then `tools/test-torrent.sh`.
- YouTube and Instagram block cloud machines, so they can only be tried on a phone.
- From a cloud session use `gh api repos/amitay1q2w3e/ace-app/…`; GraphQL commands such as `gh pr list` are blocked.
- Git warns that the APKs are over 50 MB. That is normal (the limit is 100 MB).

## 7. Open work

**1. The phone test of 3.2.0**, then fix what it finds.

**2. The first run** of the release workflow (the signing secrets are reported added).

**3. Twelve open pull requests**, written on top of 3.0.10. Only #19 has been reviewed against 3.2.0. "Merges" only means that
git finds no conflict. #16, #21 and #22 are merged.

| PR | About | On 3.2.0 |
|---|---|---|
| #19 | Stop when a saved file can't be checked | Reviewed, not merged: it would also delete good videos in formats Android's reader can't open (FLV, for example). Better: only refuse when the format is one Android should be able to read (MP4, WebM, MP3...) |
| #14 | No personal data in crash details | Merges. 3.2.0 already removes links and file paths, so compare |
| #17 | A time limit for reading a link | Conflicts. Partly there since 2.3.0 |
| #20 | Say so when the download list can't be read or saved | Conflicts |
| #9, #13 | Library: "no results" text, bigger touch areas | Conflict. 3.2.0 made buttons bigger, so compare |
| #8, #15 | Simpler save window, clearer quick choice | Conflict. 3.2.0 has a new save window: probably no longer needed |
| #6, #18 | First-run guide | Conflict. The guided tour of 3.1.0 replaced it: probably close |
| #11 | Tests on every pull request, plus an emulator start | Merges, but its run failed and the owner doesn't want the emulator. Only the test part is useful |
| #12 | Ace on the web for iPhone, a prototype | A separate project: the owner decides |

**4. Known limits**
- A Spotify page shows only the first 100 songs of a playlist; longer lists need a CSV. At most 1,000 songs at a time.
- Torrents: `https` trackers and web seeds aren't used. Never tried with real people on the internet.
- Start time and mobile data were improved in 3.1.0 but never measured on a phone.
- SponsorBlock cutting was never tried on a real download.
- Ace never uses logins, so private posts and private videos don't work.

**5. Ideas, nothing started**
- **Undo** after removing something from a list. The owner knows about it; best first one.
- "Wrong match?" to swap a song that came out wrong. A smooth fade between songs.
- Rename and move files, downloads at a set time, a private folder with the phone's lock, artist radio and mood playlists.
- Keep the APKs in GitHub Releases: every release adds about 120 MB to this repo's history. The app must accept the new address first.
- Need accounts or keys from other companies, so not now: Spotify, Apple Music and Deezer sign-in, song recognition, AI DJ.

## 8. Old notes

- `docs/DUET_MASTER_PROMPT.md` is not followed: a later master spec replaced it, and its phases 0 to 9 are done. What was
  left out is in section 7.
- `sync/STATE.md` (3.1.1 is live) is out of date.
- The promo film is waiting for the owner's notes on the sound. How to render it again, and everything about the first
  versions: `git show 1e69dee:HANDOFF.md`. Clips: `tools/wan22/README.md`.

## Releases: the owner's standing rule (2026-12-22, approved by the owner in chat)
- Releases go out on the owner's OK in chat, with no GitHub approval step. In a speed run of several changes, publish without asking.
- Sessions may push release commits to `main` for ace-app.
- The signing key is the environment secret `KEY_ACE`.
