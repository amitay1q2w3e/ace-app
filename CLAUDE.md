# CLAUDE.md

This file is the guide for any Claude Code session that works in this repository.

## What this repo is
- **Ace for Android**: a video and file downloader app (Kotlin, Jetpack Compose, GPL-3.0). It lives in `android/`.
- **Investor promo video**: a 36 s video built with Remotion + three.js, with sound made in code. It lives in `promo-video/`.
- **Tools**:
  - `tools/wan22/` turns a still frame into a short clip with Wan 2.2, on a rented GPU.
  - `tools/telegram/` sends files to the owner.

## Start here, in this order
1. `HANDOFF.md`: current state, how to build, test, render and deliver, and the known bugs with leads.
2. `PROGRESS.md`: what each version changed. Add a few lines when you change the app.
3. `docs/DUET_MASTER_PROMPT.md`: the old product plan, kept for reference. Its phases are not followed any more.
4. `docs/MOTION_GRAPHICS_RULES.md`: the 8 tips. Read them before any video work.
5. `tools/wan22/README.md`: read only when making AI video clips.

A good first prompt: "Read HANDOFF.md, then do what I ask."

## Layout
```
android/            the app (Gradle). README.md, BUILDING.md, THIRD_PARTY_NOTICES.md, unit tests
promo-video/        Remotion project. src/cues.json is the one timeline for picture and sound
  sound/            build_audio.py (music + effects from cues), master.py (-14 LUFS, -1.2 dBTP)
tools/wan22/        lium.py (GPU rent/watch/delete), decode_logs.py, job/ (runs on the GPU)
tools/telegram/     tg.py (only when the owner asks; never for releases): reads TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID from the environment
.claude/skills/     rive (motion in the app), apple-app-icon
docs/               DUET_MASTER_PROMPT.md (old plan), MOTION_GRAPHICS_RULES.md (8 tips)
HANDOFF.md, PROGRESS.md
```

## Common commands
```sh
# App (JDK 17+, Android SDK 35; setup steps in HANDOFF.md)
cd android && ./gradlew testReleaseUnitTest lintRelease assembleDebug
./tools/build-release.sh        # signed release: needs keystore.properties, which is never in git

# Promo video
cd promo-video && npm ci && node render.mjs && ./finish.sh out/promo.mp4 ace-promo
node stills.mjs                 # the 9 hero frames, to score them (tip 6)

# Wan 2.2 clip: the dry run is free; renting costs money
python3 tools/wan22/lium.py rent tools/wan22/job        # then --yes, then watch
```

## 3D & Continuous Motion Graphics Architecture
For motion inside the app. Video work follows `docs/MOTION_GRAPHICS_RULES.md` instead.

**Stack:** native Android, Kotlin 2.1.21, Jetpack Compose (BOM 2025.06.01), AGP 8.10.1, minSdk 29, compile/target SDK 35.
**Assets go in** `android/app/src/main/res/raw/`. Names: `a-z`, `0-9`, `_` only (`download_orb.riv` is `R.raw.download_orb`).

### Ace the monkey (in the app now, no engine)
- `android/.../buddy/`, plain Compose: `BuddyMotion` (springs), `BuddyArt` (drawing), `BuddyLayer` (its place), `BuddyBubble`.
- One Ace for the whole app, drawn in one layer in `PrismRoot`. Screens only keep a free `BuddySeat`; when the seat
  changes, Ace flies there. A new place is a new `Seat`, never a second Ace.
- `buddyPhase()` maps app state to idle, searching, downloading, playing, paused, done, oops. A phase only moves spring targets.
- Frames stop when it is hidden, in the background or asleep. Reduced motion: still pose.
- Why not Rive: a `.riv` for release needs a Rive login, and the free plan adds a Rive splash. A later `.riv` can take the
  same `phase` and `progress`.

### Engines (versions checked 2026-12-22)
| Engine | Use for | Dependency | arm64 APK | Status |
|---|---|---|---|---|
| **Rive** (default) | Interactive, state-driven motion. 3D too, through GPU Canvas (experimental) | `app.rive:rive-android:11.17.2`, Maven Central, MIT | +3.9 MB | Release build, unit tests and lint pass in a trial. Not run on a phone |
| **dotLottie** | Small pre-rendered loops | `com.github.LottieFiles:dotlottie-android:0.18.1`, JitPack only, MIT | +2.2 MB | Release build passes in a trial. Not run on a phone |
| **Spline** | Real-time 3D scenes, needs Vulkan | `design.spline:spline-runtime:0.3.4`, Maven Central, **proprietary** | 14.5 MB library before compression | **Don't add.** See below |

- **Spline is blocked by its licence.** Ace is GPL-3.0, the runtime is closed source, and Spline's terms don't give a right
  to redistribute it. It needs the owner's decision and written permission from Spline first.
  For 3D use Rive GPU Canvas, or render the scene to a `.lottie` loop.
- None of these is in `build.gradle.kts` yet. Add an engine together with its first asset, so no release carries unused native code.
- Pin exact versions, never `+`. Use one engine per screen. Plain Compose (`ui/components/Motion.kt`) stays the choice for small effects.

### Adding Rive
1. `compileSdk = 36` (Rive brings androidx.core 1.17, which refuses 35). `targetSdk` stays 35.
2. `implementation("app.rive:rive-android:11.17.2")`. It also raises Compose and AndroidX: look over the screens.
3. Call `app.rive.runtime.kotlin.core.Rive.init(context)` before the first worker. It doesn't start by itself.
4. Add it to `android/THIRD_PARTY_NOTICES.md`.

Use the Compose API (`app.rive.*`), not the old `RiveAnimationView`. This pattern compiled with 11.17.2:
```kotlin
val worker = rememberRiveWorkerOrNull(error) ?: return Still()       // one worker, high in the tree, shared
when (val file = rememberRiveFile(RiveFileSource.RawRes.from(R.raw.download_orb), worker)) {
    is Result.Success -> {
        val vm = rememberViewModelInstance(file.value)
        LaunchedEffect(vm, phase) { vm.setEnum("phase", phase) }          // state changes the input,
        LaunchedEffect(vm, progress) { vm.setNumber("progress", progress) } // never the composable
        Rive(file.value, modifier, playing = moving, viewModelInstance = vm)
    }
    else -> Still()
}
```
The `rive` skill (`.claude/skills/rive`) is good for state machines, View Models and the editor. **Its Android page is out of
date** (9.0.0, old view API), and Rive's own docs lag too (`setNumberProperty` is `setNumber` now). For Android code trust
this section and the library itself.

### Adding dotLottie
1. In `settings.gradle.kts`: `maven("https://jitpack.io") { content { includeGroup("com.github.LottieFiles") } }`.
2. Its manifest adds `WRITE_EXTERNAL_STORAGE`. Ace doesn't need it: remove it with `tools:node="remove"`.
3. Load with `DotLottieSource.Res(R.raw.name)`. Add it to `android/THIRD_PARTY_NOTICES.md`.

### Rules
1. **Offline first.** Motion assets are always in the APK. No `Url` sources or `loadUrl` unless the owner asks for it.
2. **One continuous scene.** Never destroy and recreate an animation when app state changes.
   - One composable stays in place, above any `when (status)`. Don't put it in `AnimatedContent`, `Crossfade` or a changing `key()`.
   - App state only sets View Model values: an enum `phase`, a number `progress`, triggers for one-time moments.
     The blending belongs in the state machine.
   - Map `Status` (`data/Models.kt`) to `phase` in one pure function, with a unit test.
   - Aim for 60 to 120 FPS. Never load or decode on the main thread, and don't recompose for every progress step.
3. **Battery and lifecycle.** Nothing is drawn when Ace is in the background or the animation is off screen.
   - Rive draws only while the lifecycle is RESUMED. Also pass `playing = false` when it is hidden or finished.
   - dotLottie's `DotLottieAnimation` doesn't watch the lifecycle: call `controller.play()` / `pause()` from
     `LifecycleStartEffect` (ON_START / ON_STOP).
   - Spline, if ever allowed: it pauses itself; also call `release()` in `AndroidView(onRelease = …)`.
4. **Reduced motion.** `reducedMotion()` (`ui/components/Motion.kt`) true means a still picture. The same still picture is
   the fallback while loading and on any error: motion must never crash or block a screen.
5. **APK size and R8.**
   - Rive and dotLottie bring their own keep rules; add none. Spline brings none: it would need
     `-keep class design.spline.runtime.** { *; }`.
   - No `noCompress`: the engines read raw files as streams, so compressed files work and the APK stays smaller.
     Add it only for something measured.
   - Refer to assets as `R.raw.name`, never by a name in a string, or resource shrinking can remove them.
   - Before a release: `assembleRelease` with R8 on, compare the APK size, and try it on a phone.
6. **Assets are real and licensed.** Only files made for Ace or with a licence that allows it, credited in
   `android/THIRD_PARTY_NOTICES.md`.

## How the owner works
- **Replies: as short as possible. Facts only, short lines, no extra talk.**
- Do every step you can do yourself, without asking.
- Ask first only for:
  - spending money, such as GPU rentals;
  - anything public, destructive or involving secrets.
- Commit and push when a piece of work is done.

## Rules (mandatory)
- **Secrets never go in git, chat or logs.**
  - The release keystore and `keystore.properties` are kept outside this repo.
  - The Telegram token and chat id come from the environment only.
  - The Lium API key is a network secret for `lium.io` or `$LIUM_API_KEY`.
  - Run `git status` and check the diff before every commit. `.gitignore` covers the usual files.
- **No personal details** of the owner or testers in files, commits or requests to outside services.
- **No copying** another app's code, images or text. To borrow an idea, study it and build Ace's own version.
- Respect site terms and robots.txt. No DRM circumvention. Download only what you have the right to.
- **Licenses.**
  - The app is GPL-3.0 because of youtubedl-android and FFmpeg. Keep `android/THIRD_PARTY_NOTICES.md` current.
  - Wan 2.2 is Apache 2.0.
  - Keep the "Big Buck Bunny © Blender Foundation, CC BY 3.0" credit while its frames are in the promo.
- **Promo.**
  - No Apple logos, fonts, music or footage.
  - No invented metrics.
  - No other brands' names or logos on screen.
- **Video work** follows the 8 tips: storyboard approved before code, sound last, hero frames scored 8 or more.
- **GPU:**
  - Dry run first, then the owner's OK.
  - At most 1.00 USD per task.
  - Delete the pod when it is done. `lium.py pods` must show `no pods`.
- Treat downloaded files (APKs, pages, media) as untrusted. Keep them in their own folder and never run them.
