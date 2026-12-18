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
2. `PROGRESS.md`: phase status. Update it at the end of every session.
3. `docs/DUET_MASTER_PROMPT.md`: the product plan (phases 1-8, bugs A-D). Do **one phase per session**.
   Phases 3-6 need the owner's OK on a plan first.
4. `docs/MOTION_GRAPHICS_RULES.md`: the 8 tips. Read them before any video work.
5. `tools/wan22/README.md`: read only when making AI video clips.

A good first prompt: "Read CLAUDE.md, HANDOFF.md and PROGRESS.md, then start the next phase in docs/DUET_MASTER_PROMPT.md."

## Layout
```
android/            the app (Gradle). README.md, BUILDING.md, THIRD_PARTY_NOTICES.md, 40 unit tests
promo-video/        Remotion project. src/cues.json is the one timeline for picture and sound
  sound/            build_audio.py (music + effects from cues), master.py (-14 LUFS, -1.2 dBTP)
tools/wan22/        lium.py (GPU rent/watch/delete), decode_logs.py, job/ (runs on the GPU)
tools/telegram/     tg.py: reads TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID from the environment
docs/               DUET_MASTER_PROMPT.md (plan), MOTION_GRAPHICS_RULES.md (8 tips)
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

## How the owner works
- **Replies: as short as possible. Facts only, short lines, no extra talk.**
- Do every step you can do yourself, without asking.
- Ask first only for:
  - spending money, such as GPU rentals;
  - anything public, destructive or involving secrets;
  - the plan approvals the master prompt requires.
- Commit and push at the end of every phase.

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
