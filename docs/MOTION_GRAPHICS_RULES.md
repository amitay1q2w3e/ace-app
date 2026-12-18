# Motion-graphics rules: the 8 tips

These rules apply to every video in this project, such as `promo-video/` and any future app video.
They come from Tamar Dobrin's guide "8 tips for Motion Graphics with Claude", which she shared with the owner.
Her Claude Code plugins are at [github.com/tamardobrin/claude-plugins](https://github.com/tamardobrin/claude-plugins).
This page is our own short summary, not a copy of the guide.

Claude doesn't make video. It writes code that a video engine renders.
This project uses **Remotion**. HyperFrames, HeyGen's open-source engine, works the same way.

## Before starting
- An `assets/` folder holds the real material: the logo (SVG or a large PNG), product screenshots, brand colors and fonts.
- Optional: a reference video you like, saved as `ref.mp4`.
- Work in stages and stop for the owner's OK at each stage.

## The 8 tips
1. **Real assets only.** Build from the files in `assets/`. Never invent a logo, colors or UI. If something is missing, ask for it.
   Invented material looks like a template.
2. **A reference, not a description.** If there is a `ref.mp4`, sample a frame every 0.5 s and write `style-guide.md`: palette, type, shot lengths, transition types, camera moves, texture, and how text enters and leaves.
   Take its style only, never its content, logos, characters or text.
3. **Storyboard before code.** Make a numbered table with shot, frames, what we see and what we hear.
   120 BPM is a beat every 15 frames at 30 fps, and every cut lands on a beat. Wait for the owner's OK.
   A table row takes a second to change. A rendered video takes much longer.
4. **No cross-dissolves.** Each shot ends on an object that turns into the next shot's object: a cup becomes a clock, the clock an app icon, the icon a phone.
   Keep the main action in the center so the eye never has to jump.
5. **No frozen frame.** The camera always moves: push in, pull out, a slight 3D turn.
   Each shot has exactly one hero moment: a scale overshoot, a flash and a small shake.
   Text enters word by word, sliding up. No fades, no bounces.
6. **Self-critique to 8.** Pull frames at every hero moment. Score each from 1 to 10 on concept, motion, look, rhythm, sound and polish.
   Compare with the reference, not with your last draft. Be harsh: a first draft does not get a 9.
   Fix every category under 8, render again and show the new scores.
   For a targeted fix: lock everything that works and change only the one thing named.
7. **Sound last.** Add no sound until the owner approves the picture.
   Then one cues file holds the frame of every event, and both the animation timing and the sound are built from it.
   Any timing change after the sound is in breaks the sync.
8. **Real sound effects.** Don't synthesize sound effects in code. Use real effects from an `sfx/` folder.
   Place each on its exact frame from the cues file: whooshes and hits by their peak, clicks and chimes by their start.
   Keep effects under the music and limit the master to -1 dB.
   Free sources:
   - [Pixabay](https://pixabay.com/sound-effects/): free, no credit needed.
   - [Mixkit](https://mixkit.co/free-sound-effects/): free.
   - [Freesound](https://freesound.org): check each file's CC license.
   - [Openverse](https://openverse.org/audio): check each file's license.
   Log every file and its license in `CREDITS.txt`.

## How promo v1 met them
| Tip | Status in `promo-video/` |
|---|---|
| 1 | Met: the real logo, emulator screenshots of Ace and the app's color tokens. |
| 2 | No `ref.mp4` was given. `promo-style-guide.md` was built from the assets instead. |
| 3 | Met: `promo-storyboard.md` was approved before any code. |
| 4, 5 | Met: object hand-offs between shots, a moving camera, one hero moment per shot. |
| 6 | Met: all 9 hero frames scored 8 or more before the picture was approved. |
| 7 | Met: `src/cues.json` drives both the picture and the sound. |
| 8 | **Not met.** Freesound blocks automated downloads (robots.txt), so v1's music and effects are made in code (`sound/build_audio.py`). To meet it: download real effects into `promo-video/sound/sfx/`, log their licenses in `sound/CREDITS.txt`, and place them from `cues.json`. |
