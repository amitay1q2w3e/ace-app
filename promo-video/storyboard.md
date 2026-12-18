# Ace explainer: storyboard (for approval, no code yet)

Rebranded from the earlier PRISM draft: same rules, now built from the Ace logo and Ace 1.1's real screens.

1080 x 1920, 30 fps, 720 frames (24 s), 120 BPM: a beat every 15 frames, and every cut lands on a beat.
Each shot has one **hero moment** (a scale overshoot, a flash and a small shake) and ends with an object
that **transforms** into the next shot's object (→). The camera never stops. Text slides in word by word.
Everything on the screens is real: the Ace logo you sent and the emulator screenshots in `assets/screens/`.

| # | frames | what we see | what we hear (planned; added only after the picture is approved) |
|---|---|---|---|
| 1 | 0-59 (4 beats) | Deep-purple night with neon sparkles drifting. The real Ace logo swings in as a tilted 3D card. **Hero f30:** the logo lands, the neon progress bar under it fills in one sweep, and the sparkles burst. Camera pushes in with a slight yaw. Text: **Ace** / *Download at lightning speed.* → A floppy disk from the logo spins out to the centre and its metal shutter slides open into a glowing screen. | Whoosh peaking at f30, an impact on the landing, and music starting on beat 1 |
| 2 | 60-149 (6 beats) | The glowing screen becomes a 3D Android phone showing **qualities.png** (1080p…144p and their sizes). **Hero f90:** the phone snaps upright. Camera pulls out and orbits slightly. Text: **Paste a link.** / *Pick a quality.* → The phone starts to flip on its vertical axis. | Hit at f90 and soft clicks as the words land |
| 3 | 150-239 (6 beats) | The flip finishes. The screen changed edge-on, mid-turn, and now shows **video-found.png** (the Browse tab's "Video found" card). **Hero f180:** the flip lands and the card on the screen pops. Camera pushes in. Text: **Press play.** / *Ace offers the download.* → The phone spins a full turn. | Whoosh through the flip peaking at f165, then a hit at f180 |
| 4 | 240-299 (4 beats) | The spin settles on **downloads.png** (progress bars in the Ace gradient). **Hero f255:** the spin locks and a neon progress bar shoots out of the screen. Camera makes a slow 3D turn. Text: **Fast. Resumable.** → The progress bar stretches wide and a lid rises from it. | Hit at f255 and a rising whoosh into the lid |
| 5 | 300-389 (6 beats) | The lid finishes rising: it is now a 3D laptop, with the emulator showing **settings.png** on its screen. **Hero f330:** the lid snaps open. Camera pulls out. Text: **You need: a computer** / *16 GB RAM is comfy.* → The laptop closes into a thin slab that stands up. | A latch-like click at f330 and a hit |
| 6 | 390-479 (6 beats) | The slab becomes a phone showing **library.png**. **Hero f420:** it lands. Camera pushes in and rolls slightly. Text: **An Android phone** / *Android 10 or newer.* → A USB-C plug slides out of its port and the camera follows it down. | Hit at f420 and a slide whoosh |
| 7 | 480-569 (6 beats) | A 3D USB-C cable fills the centre. **Hero f510:** the plug clicks into a port. Camera arcs around the plug. Text: **A data USB cable** / *Not charge-only.* → The cable coils into a ring. | A real plug click at f510 and a hit |
| 8 | 570-659 (6 beats) | The ring locks into a 3D gear. **Hero f600:** the gear snaps into place. Camera orbits slowly. Text: **Free tools** / *Android Studio · Kotlin · yt-dlp.* → The gear's teeth fold in to a square: a floppy disk again. | Mechanical click at f600 and a riser starting at f630 |
| 9 | 660-719 (4 beats) | The floppy disk flies back into the Ace logo, which fills the frame. **Hero f675:** the logo's progress bar hits 100% and the sparkles burst. Camera keeps pushing in to the last frame. Text: **Ace for Android** / *Build it yourself.* | Hit plus a chime at f675, and the music ending on the last beat |

## The plan after approval
- **Tip 7:** `cues.json` holds the frame of every hero moment, word, flip and cut. Both the animation
  and, later, the sound read that one file.
- **Tip 6:** after each render I extract the 9 hero frames and score concept, motion, look, rhythm,
  sound and polish from 1 to 10 against this style guide (there is no reference video). A first draft
  should not get a 9. Every category below 8 is fixed, and I report the scores again. Later fixes
  follow "lock everything that works, change only X".
- **Tip 8:** real CC0 sound effects and a 120 BPM CC0 loop from Freesound, each licence recorded in
  `sfx/CREDITS.txt`, with the master limited to -1 dB.
- **Screens (real, from the Ace 1.1 emulator run):** qualities.png, video-found.png, downloads.png,
  settings.png and library.png.
