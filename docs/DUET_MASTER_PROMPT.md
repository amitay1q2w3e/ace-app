# How to run the ACE master prompt (read first)

The next session starts with: "Pull the latest ACE repo, read HANDOFF.md, then docs/DUET_MASTER_PROMPT.md."

1. One phase per session. Phases 1+2 (audit, critical bugs) in the first session. The music player (phase 5) may take two sessions. Never start a phase you can't finish.
2. Read only the master prompt sections for the current phase. Don't reload the whole prompt each time.
3. Before coding a phase, use up to 3 subagents: an explorer (read-only, maps the code the phase touches), a planner (files to change, tests to run, risks), a QA reviewer (checks the plan against the acceptance rules). Run read-only work in parallel. No extra agents beyond that.
4. Before writing code for phases 3 to 6, post a short plan (under 150 words) to the owner and wait for their OK. Phases 1, 2 and 7 can go ahead.
5. Don't waste tokens or attempts: reproduce a bug with a small test first; if an approach fails twice, stop and rethink, don't retry blindly; check and update the extraction engine (e.g. yt-dlp) before deeper YouTube debugging; build the APK only at the end of a phase; grep and read slices, never dump big logs or files.
6. End every phase by running its tests, committing and pushing, updating HANDOFF.md and PROGRESS.md (phase status, what works, what's tested, known limits, next step), then stopping.
7. A feature counts as done only when a real file downloads and plays. Keep the prompt's limits: no bypassing logins or platform restrictions, no fake features.

---

ACE — MASTER PRODUCT DEVELOPMENT PROMPT

Android Video Downloader + Media Manager + Offline Music Player

You are acting as a senior Android engineer, software architect, UI/UX designer and QA engineer.

Your task is to evolve the existing ACE Android application into a polished, reliable, multifunctional media downloader and offline media player.

We are currently developing the Android APK only.

Do not start a new project. Work inside the existing repository and preserve all working functionality.

⸻

1. PRODUCT VISION

ACE should combine the strongest concepts from three reference applications:

Reference 1 — BlackHole

Role: Core downloader experience.

Use its simplicity as the foundation:

* Paste a link.
* Recognize the platform.
* Analyze the media.
* Show available download formats.
* Choose quality.
* Download.
* Save the file locally.

The process must be extremely simple and fast.

Reference 2 — Snaptube

Role: Expanded downloader functionality.

Study its feature set and implement appropriate features:

* Built-in browser.
* Multi-platform media detection.
* URL-based downloading.
* Search and discovery.
* Video and audio formats.
* Multiple resolutions.
* MP3/M4A conversion where supported.
* Batch downloading.
* Share-to-ACE integration.
* Background downloads.
* Download queue.
* Pause, resume, cancel and retry.
* Download history.
* Internal video player.
* Music discovery.
* Night mode.
* Multilingual architecture.

Reference 3 — Spotify

Role: Offline music experience.

Build a dedicated music player for downloaded audio files.

The player should feel premium, modern and intuitive:

* Music library.
* Album artwork.
* Artist and album organization.
* Playlists.
* Favorites.
* Queue.
* Shuffle and repeat.
* Lyrics.
* Background playback.
* Lock-screen controls.
* Notification controls.
* Search.
* Recently played.
* Now Playing screen.

IMPORTANT:
These are references for functionality and design direction. Do not copy proprietary assets, branding or protected UI implementations.

⸻

2. FIRST PRIORITY — AUDIT THE EXISTING PROJECT

Before making changes:

1. Inspect the entire repository.
2. Identify the Android framework and architecture.
3. Identify all current screens and navigation.
4. Identify the download engine.
5. Identify the media extraction libraries.
6. Identify browser/WebView implementation.
7. Identify file-storage implementation.
8. Identify the download database and state management.
9. Identify the existing video player.
10. Identify existing permissions and background services.

Create a technical report containing:

* Existing architecture.
* Working components.
* Broken components.
* Outdated dependencies.
* Shared dependencies causing multiple failures.
* Recommended changes.
* Potential regressions.

Do not replace working code without a reason.

Do not start redesigning until you understand the existing implementation.

⸻

3. FIX EXISTING CRITICAL BUGS

The user supplied a screen recording and a screenshot documenting real failures.

Treat these as mandatory reproduction cases.

BUG A — Instagram

Observed behavior:

* Instagram URL opens in the internal browser.
* Instagram content does not successfully render.
* Loading state displays "Looking at the link…"
* Eventually displays "Couldn't open this link."
* Additional message: "This video needs an account to watch."

Investigate:

* WebView behavior.
* URL normalization.
* Instagram page accessibility.
* Authentication and cookies.
* Media extraction implementation.
* Network responses.
* Error handling.

Expected behavior:

* Detect supported Instagram URLs.
* Process publicly accessible media.
* Support user-controlled authenticated sessions where technically and legitimately possible.
* Display a useful message when authentication is required.
* Never leave the user with an indefinite loading screen.

Do not bypass authentication or platform access restrictions.

BUG B — YouTube MP3 and video downloads

Observed behavior:
Two separate download tasks for the same YouTube video fail.

Formats:

* MP3
* 1080p

Visible error:
"The site changed or blocked the request. Update the video engine in Settings and try again."

Investigate:

* Extraction engine version.
* Dependency compatibility.
* YouTube player changes.
* Signature deciphering.
* HTTP request handling.
* FFmpeg integration, if present.
* Download worker.
* Error reporting.

Expected behavior:

* Supported videos should resolve correctly.
* Available formats should be displayed accurately.
* Audio and video extraction should be handled independently.
* Unsupported or restricted media should produce meaningful errors.

Only support downloading content the user has permission to download.

BUG C — Suspicious 68-byte files

The Downloads screen shows two files under Recently Finished:

* AQMKgJtFEd_zjF5OQvtcoUEYj33rWI5p…
* AOMxckwOG4NhH4VUoP5Ku2a30-TVOT…

Both show a file size of 68 B.

Investigate whether these are:

* Error responses.
* Empty downloads.
* Invalid media files.
* Failed extraction output incorrectly marked as completed.

Implement media validation.

A file must never be marked completed just because an HTTP request returned successfully.

Validate:

* Actual file size.
* File signature.
* MIME type.
* Container format.
* Audio/video stream presence.
* Duration when applicable.
* Playback compatibility.

If validation fails, mark the task as failed and clean up the invalid file.

BUG D — Download states

Create reliable download states:

* Pending.
* Analyzing.
* Waiting.
* Downloading.
* Paused.
* Processing.
* Completed.
* Failed.
* Cancelled.

The UI, database and background worker must agree on the current state.

Implement:

* Retry.
* Pause/resume where supported.
* Cancellation.
* Progress tracking.
* Error details.
* Persistence after app restart.

⸻

4. DOWNLOADER EXPERIENCE

Make the download workflow the primary function.

Main paste interface

The user should be able to:

* Paste a URL.
* Automatically detect copied URLs.
* Share a URL from another Android application into ACE.
* Open supported URLs inside the browser.
* Analyze a URL without immediately downloading.

Do not repeatedly display clipboard permission prompts.

Media detection

When a supported URL is entered:

1. Normalize the URL.
2. Detect its platform.
3. Extract accessible metadata.
4. Identify available media streams.
5. Retrieve title and thumbnail when available.
6. Display available formats.
7. Let the user select the format and quality.
8. Start downloading only after confirmation.

Format selection

Support available formats where technically possible:

Video:

* MP4.
* WebM.
* Other supported media containers.

Audio:

* MP3.
* M4A.
* Original audio stream when appropriate.

Quality:

* 144p.
* 240p.
* 360p.
* 480p.
* 720p.
* 1080p.
* 1440p.
* 2160p.

Never display unavailable qualities as selectable options.

Do not falsely promise that every website supports every format.

Download manager

Create a proper download manager with:

* Multiple concurrent downloads, with configurable limits.
* Queue management.
* Pause/resume.
* Retry.
* Cancel.
* Progress percentage.
* Download speed.
* Estimated remaining time.
* File size.
* Thumbnail.
* Source platform.
* Download destination.
* Completed download actions.

Add an option to open the downloaded file, share it, rename it or delete it.

⸻

5. SNAPTUBE-INSPIRED FEATURES

Research the current Snaptube feature set and implement compatible features selectively.

A. Built-in browser

* Address/search bar.
* Back and forward.
* Reload.
* Bookmarks.
* Recently visited pages.
* Share page.
* Download detection.
* Loading indicator.
* Browser error states.

B. Multi-platform support

Build a modular extraction architecture.

Each platform should have its own adapter where needed.

The architecture must support adding and updating platform integrations without rewriting the entire application.

Prioritize:

* Instagram.
* YouTube, subject to applicable restrictions.
* TikTok.
* Facebook.
* Reddit.
* X.
* Vimeo.
* SoundCloud.
* Other supported direct media URLs.

Do not assume that a platform supports extraction merely because its website can open in a browser.

C. Batch downloading

Allow users to:

* Add multiple supported URLs.
* Analyze them together.
* Select items.
* Add them to the download queue.
* Monitor each task independently.

D. Background downloads

Downloads should continue when the user navigates to other screens or minimizes ACE.

Use appropriate Android background execution mechanisms.

Handle:

* Network interruptions.
* App process termination.
* Device restart where appropriate.
* Storage restrictions.

E. Share integration

Register ACE as a target for supported Android sharing intents.

When a user shares a URL into ACE:

* Extract the URL.
* Identify the source.
* Open the analysis screen.
* Show available download options.

F. Music discovery

Provide a music-focused discovery area for supported and lawful sources.

Do not build unauthorized access to paid streaming catalogs.

⸻

6. NEW FEATURE — ACE MUSIC PLAYER

This is a major part of the application, not a small addition.

Build a Spotify-inspired offline music player that automatically discovers and plays downloaded audio files.

The player's primary source should be audio files stored locally on the Android device, especially files downloaded through ACE.

A. Music library

Automatically scan/index accessible audio files.

Use Android MediaStore and appropriate permissions.

Organize the library into:

* All Songs.
* Recently Added.
* Recently Played.
* Favorites.
* Artists.
* Albums.
* Playlists.
* Folders.
* Downloads.

Support:

* MP3.
* M4A/AAC.
* FLAC.
* WAV.
* OGG.
* Other formats supported by the chosen playback engine.

Read embedded ID3 metadata:

* Song title.
* Artist.
* Album.
* Album artist.
* Track number.
* Genre.
* Year.
* Embedded artwork.

If metadata is missing, provide a clean fallback.

B. Spotify-inspired Now Playing screen

Create a beautiful full-screen player.

Required elements:

* Large album artwork.
* Song title.
* Artist.
* Album.
* Favorite button.
* Playback progress.
* Current timestamp.
* Total duration.
* Previous track.
* Play/pause.
* Next track.
* Shuffle.
* Repeat.
* Queue access.
* Lyrics access.
* More options.

The screen should feel immersive and premium.

Use smooth animations and subtle transitions.

Do not overload the screen.

C. Mini-player

Create a persistent mini-player above the bottom navigation.

Display:

* Thumbnail.
* Track title.
* Artist.
* Play/pause.
* Next track.

Tapping it opens the full player.

The mini-player must remain synchronized with the playback service.

D. Background playback

Implement a proper Android media playback service.

Requirements:

* Playback continues when the screen is locked.
* Playback continues when navigating away from the player.
* Notification controls.
* Lock-screen controls.
* Bluetooth headset controls.
* Audio focus handling.
* Headphone disconnection handling.
* Media session integration.

Use the appropriate Android media APIs and a maintained playback library.

E. Playlists

Allow users to:

* Create playlists.
* Rename playlists.
* Delete playlists.
* Add songs.
* Remove songs.
* Reorder songs.
* Play a playlist.
* Shuffle a playlist.

Include:

* Liked Songs.
* Recently Played.
* Recently Added.

Persist playlists locally.

F. Queue

Implement a functional playback queue.

Users must be able to:

* View upcoming tracks.
* Remove tracks.
* Reorder tracks.
* Add tracks to the queue.
* Play next.
* Clear the queue.

G. Lyrics

Where lyrics are available:

* Display synchronized lyrics.
* Highlight the current line.
* Allow scrolling.
* Provide a clean full-screen lyrics mode.

Do not fabricate lyrics when none are available.

H. Audio controls

Consider:

* Equalizer.
* Bass boost.
* Playback speed.
* Sleep timer.
* Crossfade, if supported reliably.
* Gapless playback, if supported.

Keep advanced settings optional.

I. Local file integration

Every successfully completed audio download must automatically appear in the Music Library.

Do not require users to manually import their own downloaded MP3 files.

External audio files should also be discoverable with user-granted permissions.

When a download is deleted, handle the corresponding library entry correctly.

⸻

7. APP NAVIGATION AND INFORMATION ARCHITECTURE

Unify everything into one application.

Proposed bottom navigation:

1. Downloads
2. Browse
3. Music
4. Library
5. Settings

Downloads

* Paste URL.
* Active downloads.
* Queue.
* Completed.
* Failed.

Browse

* Search/address bar.
* Built-in browser.
* Bookmarks.
* Supported platforms.
* Download detection.

Music

* Music home.
* Recently played.
* Playlists.
* Favorites.
* Artists.
* Albums.
* All songs.

Library

* Downloaded videos.
* Downloaded audio.
* Files.
* Folders.
* Search.
* Sort and filter.

Settings

* Download preferences.
* Video engine.
* Storage.
* Audio player.
* Equalizer.
* Appearance.
* Language.
* Privacy.
* About.

The mini-player should appear above the navigation bar whenever audio is playing.

⸻

8. DESIGN DIRECTION

ACE must look like a premium modern Android application.

Design inspiration:

* Apple's simplicity and attention to detail.
* Spotify's music-player experience.
* Snaptube's functional feature organization.
* BlackHole's simple paste-and-download workflow.

Keep the existing visual identity where it works, but improve consistency.

Design requirements:

* Dark theme as the primary theme.
* Deep black/dark surfaces.
* Purple or magenta accent colors consistent with existing branding.
* Carefully selected typography.
* Consistent spacing.
* Rounded but restrained components.
* Smooth animations.
* Clear loading states.
* Good empty states.
* Useful error states.
* Proper responsive layouts.
* Accessibility and readable contrast.

Avoid:

* Excessive gradients.
* Unnecessary visual effects.
* Cluttered screens.
* Tiny buttons.
* Too many dialogs.
* Fake progress animations.

The application must feel like one coherent product.

⸻

9. ARCHITECTURE AND CODE QUALITY

Keep the architecture modular.

Separate:

* UI.
* Navigation.
* Download engine.
* Platform extraction adapters.
* Browser.
* Media metadata.
* Storage.
* Database.
* Audio playback.
* Background services.
* Settings.

Use established and maintained Android libraries.

Avoid unnecessary dependencies.

Ensure:

* Proper error handling.
* Logging.
* Database consistency.
* Lifecycle safety.
* Permission handling.
* Memory efficiency.
* Battery efficiency.
* Network resilience.

Never hardcode credentials or private API keys.

Do not depend on unofficial APIs without evaluating their reliability, legality and maintenance requirements.

If a feature requires an external service or unavailable capability, document the limitation instead of pretending it works.

⸻

10. TESTING AND QUALITY ASSURANCE

Test every major feature.

Downloader tests

* Valid URL.
* Invalid URL.
* Unsupported platform.
* Restricted content.
* Authentication-required content.
* Network interruption.
* Retry.
* Pause/resume.
* Multiple downloads.
* App restart during download.
* Storage full.
* Corrupted response.
* File integrity.

Music tests

* MP3 playback.
* M4A playback.
* FLAC playback where supported.
* Missing metadata.
* Missing album art.
* Playlist creation.
* Queue management.
* Background playback.
* Screen locked.
* Bluetooth controls.
* Audio interruption.
* App restart.

UI tests

* All navigation tabs.
* Empty states.
* Loading states.
* Error states.
* Mini-player.
* Full player.
* Dark mode.
* Different screen sizes.

Critical acceptance rule

A successful download means an actual playable media file exists.

A successful playback test means the actual local file plays correctly.

A screen that merely looks correct is not a passing test.

⸻

11. DEVELOPMENT EXECUTION PLAN

Work in phases.

PHASE 1 — Audit
Understand the project and document the existing architecture.

PHASE 2 — Critical bug fixes
Fix Instagram, YouTube extraction, file validation and download state management.

PHASE 3 — Downloader architecture
Build a reliable modular downloading system.

PHASE 4 — Snaptube-inspired features
Implement browser improvements, share integration, batch downloads and enhanced management.

PHASE 5 — Music player
Build the local music library, playback service, playlists, queue and Spotify-inspired UI.

PHASE 6 — UI polish
Unify all screens and navigation.

PHASE 7 — QA
Run the complete acceptance tests.

PHASE 8 — APK
Build the final Android APK.

⸻

12. STRICT DEVELOPMENT RULES

1. Do not delete existing working functionality.
2. Do not rewrite the entire application without proving it is necessary.
3. Do not implement fake functionality.
4. Do not mark invalid downloads as completed.
5. Do not hide extraction failures.
6. Do not use placeholder media to simulate a working player.
7. Do not add buttons that do nothing.
8. Do not sacrifice reliability for visual appearance.
9. Do not change unrelated screens unnecessarily.
10. Do not stop after creating a technical plan.

Inspect, diagnose, implement, build and test.

If the complete scope is too large for one development session, finish each phase properly and preserve a working build before proceeding.

⸻

13. FINAL DELIVERABLE

Produce:

* Updated Android project source.
* Working downloader.
* Improved browser.
* Download manager.
* Local music library.
* Spotify-inspired offline music player.
* Background playback.
* Playlists and queue.
* Updated settings.
* APK installation package.
* Build instructions.
* Test report.
* List of known limitations.

The final APK must install and run on Android.

FINAL PRODUCT PRINCIPLE

ACE is not just a video downloader anymore.

It is a unified personal media application:

Paste a link → Download media → Organize files → Play music → Manage everything locally.

Reliability first. User experience second. Visual polish third.

All three must ultimately work together.
