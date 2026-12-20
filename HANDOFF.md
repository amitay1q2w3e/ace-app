# Ace: handoff

Written on 2026-12-17 at the end of the session that built the Ace Android app and its investor
promo video, so that a new session can continue with no other context.

Updated on 2026-12-18: Ace moved to its own public repository. This update added `CLAUDE.md`, the 8
motion-graphics tips and the WAN 2.2 tool. Read `CLAUDE.md` first, then this file.

**Current-state note (2026-12-20):** the Android project is now version 3.0.10 (versionCode 20).
Most build, feature, and bug details below describe the original 1.1.0 build and are historical;
use [`android/README.md`](android/README.md), [`android/BUILDING.md`](android/BUILDING.md), and
[`PROGRESS.md`](PROGRESS.md) for the current app. Version 3.0.10 has not been run on a phone or
emulator; see the latest validation notes in `PROGRESS.md`.

**Next work:** the owner's master prompt for Ace's next phases is in
[`docs/DUET_MASTER_PROMPT.md`](docs/DUET_MASTER_PROMPT.md). Its first section says how to run it
efficiently:
- one phase per session;
- at most 3 subagents;
- a plan for the owner's OK before phases 3-6.

Start a session with: "Read CLAUDE.md, HANDOFF.md and PROGRESS.md, then start the next phase in
docs/DUET_MASTER_PROMPT.md." Track phases in [`PROGRESS.md`](PROGRESS.md).

**Where this lives:** this public repository is Ace's home. Work on a `muse/<topic>` branch and
open a pull request; see [`CONTRIBUTING.md`](CONTRIBUTING.md).

| Part | State |
|---|---|
| Ace for Android | 3.0.10 (versionCode 20), released through `updates/`. The 1.1.0 details below are historical. |
| Investor promo video v1 | Picture approved by the owner. The version with sound was sent to the owner and is waiting for their notes. |
| WAN 2.2 tool (`tools/wan22/`) | Ready for image-to-video clips on a rented GPU. The dry run and upload were tested live. A paid run needs the owner's OK. Not used in the promo. |

## Repo layout

```
android/             Ace for Android: Kotlin, Jetpack Compose, Material 3 (Gradle project)
  README.md          features, security, architecture, version history, known limits
  BUILDING.md        build, sign, test and install instructions
  THIRD_PARTY_NOTICES.md   licences (the app is GPL-3.0 because of youtubedl-android and FFmpeg)
  app/src/main/java/dev/prism/android/   the code (package name kept from the old name "PRISM")
  app/src/test/      unit tests
  tools/build-release.sh   signed release build into dist/
  deliverables/Ace-setup-README.txt   beginner guide: what you need to build an app like this
promo-video/         the 36 s investor promo: Remotion + three.js, with original sound
  promo-storyboard.md      the approved storyboard, the changes made while building, the sound plan
  promo-style-guide.md     the look and the rules
  src/cues.json      the single timeline: shots, hero frames, moves, every word of text
  sound/             build_audio.py (music and effects from cues.json), master.py, CREDITS.txt
  render.mjs, stills.mjs, finish.sh   render the video, render review frames, add the sound
tools/wan22/         Wan 2.2 image-to-video on a rented GPU (lium.py, decode_logs.py, job/)
tools/telegram/tg.py send messages, files and videos to the owner's Telegram bot
docs/DUET_MASTER_PROMPT.md   the owner's master prompt for the next phases, with how to run it
docs/MOTION_GRAPHICS_RULES.md   the 8 motion-graphics tips every video follows
CLAUDE.md            the guide for any Claude Code session: start order, rules, commands
PROGRESS.md          phase status for the master prompt
HANDOFF.md           this file
```

Not committed on purpose: the signing key and its passwords, `local.properties`, build outputs,
APKs, rendered videos (`promo-video/out/`), WAV files and `node_modules`.

## Ace for Android

A video and file downloader: paste or share a link, see the qualities with their real sizes, pick
one, download. Everything runs on the phone (no account, no server, no analytics).

- Package `dev.prism.android`, version 1.1.0 (versionCode 2). The app was called PRISM until the
  owner rebranded it to Ace; the package name stayed so updates install over the old build.
- minSdk 29 (Android 10), target and compile SDK 35. **arm64-v8a only** by default.
- Engines: yt-dlp, Python and FFmpeg through youtubedl-android 0.18.1 (`engine/MediaEngine.kt`)
  for video sites; a multi-connection downloader with resume (`engine/SegmentedDownloader.kt`)
  for direct file links; `engine/Analyzer.kt` decides which one a link goes to.
- Screens: Downloads (link bar, queue), Browse (in-app browser that pops up "Video found" when a
  video plays), Library (grid and built-in player), Settings. Share to Ace from any app works.
- Files are saved to `Movies/Ace`, `Music/Ace` or `Download/Ace` through MediaStore.
- Full feature list and architecture: `android/README.md`.

### The build the owner has

- Ace 3.0.10 (versionCode 20), published in `updates/` (in-app required update). Master spec phases 0-9 done; see `docs/FINAL_REPORT.md` and `PROGRESS.md`.
- Signed with the release key described under "Signing key" below (cert SHA-256 `242cfee1…3917`).

### What was verified (emulator, Android 11 x86_64, this exact build)

- Installs over 1.0.0; all four tabs work in light and dark mode.
- Direct file: a 61.9 MB MP4 from archive.org downloaded over several connections.
- Video page: Big Buck Bunny on archive.org listed 720p, 360p and 300p with sizes, plus audio
  only as MP3 or M4A. Downloads and MP3 conversion worked, including resuming after the app was
  closed mid-conversion.
- Browse tab: pressing play on archive.org showed the "Video found" card, and the download
  worked. A plain .mp4 on another site was offered as a direct download.
- Share to Ace, background downloads with notifications, Library play, share and delete.
- Security: only the launcher and the share entry are exported; no storage permission; no
  crashes logged.

### Known issues and open questions

The owner's first bug report (a screen recording and a screenshot from a real phone) is
summarized as bugs A-D in section 3 of `docs/DUET_MASTER_PROMPT.md`. This session never saw the
recording itself; the notes below are what is known from building and testing, plus leads from
the code. Reproduce each issue before changing code.

1. **YouTube (bug B): never tested here.** On the phone, an MP3 task and a 1080p task for the same
   video both failed with "The site changed or blocked the request. Update the video engine in
   Settings and try again." `MediaEngine.friendlyError` shows that text for any yt-dlp error
   containing "HTTP Error 403", "unable to extract" or "failed to extract", and it hides the
   original line, so log or show the raw yt-dlp error first. The analysis step worked (the
   qualities were listed), so a 403 while downloading the media is the likeliest cause. YouTube
   blocks this cloud machine's IP, so no YouTube link was ever analysed or downloaded here.
   - youtubedl-android passes `--js-runtimes quickjs:<bundled libqjs.so>` to yt-dlp itself, and
     the `yt_dlp_ejs` scripts are bundled, so YouTube's JavaScript challenges can be solved on
     the phone. QuickJS is slow, so analysis can take a long time.
   - The bundled yt-dlp is 2025.11.12. The app updates yt-dlp at most once a day on Wi-Fi
     (Settings → Video engine → Update now). Check which version the phone actually runs.
   - Likely blockers on a phone: "confirm you're not a bot" (VPNs, some networks), and formats
     that need a PO token. Error messages are mapped in `MediaEngine.kt` around lines 290-300.
2. **Instagram (bug A): never tested here.** On the phone the analysis showed "Looking at the
   link…", then "Couldn't open this link" with "This video needs an account to watch."
   `friendlyError` (`MediaEngine.kt` line 297) shows that text whenever yt-dlp's error contains
   "login", "sign in" or "cookies". yt-dlp's Instagram errors often suggest `--cookies` even for
   public posts (empty responses, rate limits), so the post may not really need an account; log
   the raw error. Ace never passes cookies to yt-dlp (signing in on the Browse tab does not
   help). Possible fix: export the Browse tab's cookies for that one site to a cookies file and
   pass `--cookies`, only as a choice the user makes, since it means handling login cookies.
3. **Two 68-byte files (bug C): not reproduced here.** Their names start with `AQMKgJ…` and
   `AOMxck…`, the style of Instagram/Facebook CDN video files, so they most likely came from the
   Browse tab picking up the Instagram player's requests. Instagram's web player fetches media
   in pieces (URLs with `bytestart`/`byteend` parameters), so a captured URL may cover only a few
   bytes; the other possibility is a short error message saved as if it were the file. Both
   were listed under "Recently finished", so nothing checked them. Likely path: the probe
   (`SegmentedDownloader.probe`) rejects HTTP 400 and up, but `Analyzer.kt` line 25 treats any
   other answer that is not HTML or an HLS/DASH manifest as a direct file, and the download only
   checks the byte count against Content-Length. A server that answers 200 with a short JSON or
   text body (some CDNs do when a signed link has expired, or lacks the page's cookies or
   Referer, as with Instagram) would be saved as the "video". Links the Browse tab picks up go
   the same way. Also check whether the file came from the yt-dlp path instead. Fix direction:
   reject text and JSON content types and tiny bodies, check the first bytes look like media
   (MP4 `ftyp`, WebM/MKV `1A 45 DF A3`, MP3 `ID3` or a frame sync), and show a clear error
   instead of saving.
4. **arm64 only.** A 32-bit phone shows "App not installed". Build with
   `-Pabi=armeabi-v7a` (or `-Pabi=arm64-v8a,armeabi-v7a` for one bigger APK) if the friend's
   phone needs it.
5. **No logins or private videos**, no DRM (by design). See "Known limits" in `android/README.md`.

### Signing key

- Android installs an update over an existing app only if both are signed with the same key.
- The release key (`prism-release.keystore` and `keystore.properties`) is **not in this repo**
  and was never sent anywhere. It exists only on the cloud machine of the session that built
  1.1.0, and that machine is wiped after a period of inactivity.
- If that key is gone, make a new one (`android/BUILDING.md`, step 1) and tell the owner: the
  friend has to uninstall Ace 1.1 once before installing the new build. Files already saved in
  Movies/Ace and Music/Ace stay; the in-app library list does not.
- Ask the owner where they want the new key kept. Never commit it, print it, or send it in chat.

### Building the APK

On a machine with the Android SDK (details in `android/BUILDING.md`):

```sh
cd android
./gradlew testReleaseUnitTest lintRelease     # unit tests, Android Lint
./gradlew assembleDebug                       # debug APK, arm64-v8a
./gradlew assembleDebug -Pabi=x86_64          # for an x86_64 emulator
./tools/build-release.sh                      # signed release APK into dist/ (needs keystore.properties)
```

Versions: Gradle 8.14.3 (wrapper), Android Gradle Plugin 8.10.1, Kotlin 2.1.21, JDK 17 or newer
(the cloud machine had OpenJDK 21).

On a fresh cloud machine the SDK has to be installed first. This is what the build session used:

```sh
# command-line tools from https://developer.android.com/studio#command-line-tools-only
mkdir -p /opt/android-sdk/cmdline-tools && unzip commandlinetools-linux-*.zip -d /opt/android-sdk/cmdline-tools
mv /opt/android-sdk/cmdline-tools/cmdline-tools /opt/android-sdk/cmdline-tools/latest
export ANDROID_HOME=/opt/android-sdk PATH=$PATH:/opt/android-sdk/cmdline-tools/latest/bin:/opt/android-sdk/platform-tools
yes | sdkmanager --licenses
sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"
# only for testing on an emulator:
sdkmanager "emulator" "system-images;android-30;google_apis;x86_64"
```

### Testing on the cloud machine

- There is no KVM, so the emulator runs without acceleration and is slow (minutes to boot):
  ```sh
  avdmanager create avd -n ace30 -k "system-images;android-30;google_apis;x86_64"
  emulator -avd ace30 -accel off -no-window -no-audio -no-boot-anim -no-snapshot \
    -gpu swiftshader_indirect -cores 4 -memory 3072 &
  adb wait-for-device && adb install -r app-x86_64.apk
  ```
  Build the emulator APK with `-Pabi=x86_64`. Drive it with `adb shell input`,
  `adb shell uiautomator dump` and `adb shell screencap`.
- HTTPS from the emulator goes through the sandbox's TLS-inspecting proxy, so the proxy's CA has
  to be in the emulator's system certificate store. The build session did this on the
  google_apis image with `adb root`, mounting a tmpfs over `/system/etc/security/cacerts` with
  the original certificates plus the proxy CA (named by its OpenSSL subject hash, for example
  `25890222.0`). The mount is lost on every emulator reboot.
- YouTube cannot be tested from the cloud machine at all.

### Delivering to the owner

- The owner gets files through a Telegram bot.
  `tools/telegram/tg.py` sends text, documents, photo albums and videos:
  ```sh
  python3 tools/telegram/tg.py message notes.txt
  python3 tools/telegram/tg.py document file.pdf "caption"
  python3 tools/telegram/tg.py video promo.mp4 caption.txt thumb.jpg   # sends 1920x1080, 36 s
  ```
  It reads `TELEGRAM_BOT_TOKEN` and `TELEGRAM_CHAT_ID` from the cloud environment and never
  prints the token. Bots can send at most 50 MB per file.
- Bigger files go out as a download link with their SHA-256, only when the owner agrees to a
  public upload (they agreed for the APK, not for the video).

## Promo video

36 s, 1920×1080, 30 fps, 9 shots at 120 BPM (a beat every 15 frames), in an Apple-launch style:
black void, glossy 3D, big clean type, real Ace screenshots. Every shot has one hero moment and
hands its object to the next shot. It follows the 8 motion-graphics tips in
[`docs/MOTION_GRAPHICS_RULES.md`](docs/MOTION_GRAPHICS_RULES.md):
- real assets only;
- storyboard approved before building;
- no cross-dissolves;
- the camera always moves;
- text enters word by word;
- hero frames scored 1-10 and fixed below 8;
- sound only after the picture is approved;
- one cues file for picture and sound;
- master limited to -1 dB.

One exception: tip 8 (real sound effects). The v1 sound is made in code; see the table at the end
of that file.

- Status: storyboard approved, silent cut approved, v1 with sound and shot-by-shot sound notes
  sent to the owner.
- Next: the owner's notes on the sound. Then possibly a 9:16 cut, or a contact slide (only with
  the owner's own text).
- `promo-storyboard.md` has the shot table, every change made while building, and the sound
  section. `promo-style-guide.md` has the rules. `storyboard.md` and `style-guide.md` are the
  older beginner-explainer plan that the promo replaced.

### How it is built

- `src/cues.json` holds every timing: shot starts and ends, hero frames, moves (each with a
  sound tag) and every text line. The picture and the sound both read it.
- `src/timeline.ts` turns a frame number into the scene state (cameras, phone, tile, layers);
  `src/anim.ts` has the easing curves; `src/three/Scene.tsx` and `src/three/lib.ts` hold the 3D
  objects and shaders; `src/Text.tsx` animates the words; `src/Promo.tsx` stacks the 3D canvas,
  vignette, text and film grain.
- `public/` has the real Ace screenshots and crops, the logo, the grain texture and the Inter font
  (OFL licence in `public/fonts`). In `public/screens/video-found.png` the archive.org donation
  banner and logo are blurred on purpose: no third-party logos on screen.
- The sound is original, made from code (`sound/build_audio.py`): a 120 BPM track and effects
  placed from the cues. Freesound was not used because its robots.txt blocks Claude's crawler and
  its API needs a key (`sound/CREDITS.txt`). `sound/master.py` sets -14 LUFS and limits true
  peaks to -1.2 dBTP.

### Re-rendering after an edit

```sh
cd promo-video
npm ci                                   # Remotion 4.0.550, three 0.187, React 19
node stills.mjs 45,135,240 out/stills    # review frames as PNG (default: the 9 hero frames)
node render.mjs                          # full render to out/promo.mp4
./finish.sh out/promo.mp4 ace-promo      # sound + delivery files: out/ace-promo.mp4 and out/ace-promo-master.mp4
```

- `npx remotion studio` opens the live preview, if you have a screen.
- A full render takes about 7 minutes on the 4-CPU cloud machine (about 2.7 frames per second
  with software WebGL, `gl: 'swangle'`). More concurrency did not help there.
- The render scripts use the cloud machine's preinstalled Chrome Headless Shell; elsewhere, set
  `BROWSER` or let Remotion download its own.
- Remotion writes full-range video; `finish.sh` converts it to standard TV range with BT.709
  tags and CRF 20, which keeps the file under 50 MB for Telegram.
- Checked on 2026-12-17: `finish.sh` run on the approved render reproduced the delivered files
  exactly (same video and audio streams, byte for byte).
- Edits: change timings in `src/cues.json` and the sound follows on the next `finish.sh`. Text is
  in `cues.json` too. Camera paths and objects are in `timeline.ts`. After any picture change,
  render the hero frames with `stills.mjs` and score them again (tip 6).
- Credits on the end card: "Big Buck Bunny © Blender Foundation, CC BY 3.0." must stay while its
  frames are in the film.

## WAN 2.2 tool

`tools/wan22/` makes 2-3 s clips from a still frame with Wan 2.2 TI2V-5B (Apache 2.0) on a
pay-per-second GPU from Lium. `tools/wan22/README.md` has the steps, the costs measured so far and
the rules learned from real runs.
- The dry run is free: `python3 tools/wan22/lium.py rent tools/wan22/job`.
- A paid run (`--yes`) needs the owner's OK and is capped at 1.00 USD.
- `watch` brings the clips back through the pod log and deletes the pod.

## Background

- **Prism** by FortoGraphy (MIT, a Rust desktop app) inspired Ace. Ace shares no code with it.

## Rules to keep

- Replies and reports to the owner: as short as possible. Facts only, short lines, no extra talk.
- Never commit, print or send the signing key, `keystore.properties`, any password, the Telegram
  bot token or upload-site tokens.
- Keep the owner's personal details out of commits, files and requests to outside services.
- The owner wants every step you can finish yourself done without asking. Still ask before
  anything destructive, public, or involving secrets, and get the plan approvals the master
  prompt requires. Commit and push the topic branch at the end of every phase.
- Treat downloaded files (APKs, pages, media) as untrusted: their own folder, never executed.
- Promo: no Apple logos, fonts, music or footage; no invented metrics; no other brands' names or
  logos; keep the Big Buck Bunny credit.
- Don't copy another company's app code, images or text into Ace. To borrow a structure, study
  screenshots or recordings and build Ace's own version.
- Only download what you have the right to; no DRM circumvention.
- GPU rentals:
  - dry run first, then the owner's OK;
  - at most 1.00 USD per task;
  - delete the pod at the end. `lium.py pods` must show `no pods`.
