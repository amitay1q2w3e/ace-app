# Ace investor promo: storyboard (approved; v1 with sound built from it)

Replaces the beginner explainer: no hardware or cable shots; this film sells the product.
Look and rules: `promo-style-guide.md` (black void, studio light, glossy 3D, big clean type).

1920 x 1080, 30 fps, 36 s (1080 frames), 120 BPM: a beat every 15 frames, every cut on a beat.
Each shot has one **hero moment** and ends with an object that **becomes** the next shot's object (→).
The camera never stops. Text slides up word by word. Every screen is a real Ace 1.1 screenshot.

| # | frames | what we see | text | sound (planned, added after the picture is approved) |
|---|---|---|---|---|
| 1 | 0-89 (3 s) | Black. A thin line of gradient light slides in: the lit edge of the Ace icon tile, seen edge-on and very close. The camera glides along it. **Hero f45:** the light reaches the corner and glints. → The tile starts to turn toward us. | (none) | A low swell; a glint on f45 |
| 2 | 90-209 (4 s) | The tile finishes its turn: the real Ace logo on a thick glass tile, floating in the void. **Hero f135:** it settles as a band of light crosses its face. → It flies toward the camera and shrinks into the screen of a phone rising into frame, like an app opening. | **Meet Ace.** | The beat starts on f90; a low hit on f135 |
| 3 | 210-329 (4 s) | The phone at three-quarter view, showing Big Buck Bunny's quality list (720p, 360p, 300p, with sizes). **Hero f240:** the three quality rows lift off the glass into floating layers. → The rows drop back as the phone flips on its vertical axis. | **Every video.** / **Every** *quality.* (gradient) | A tick per word; a whoosh through the flip |
| 4 | 330-449 (4 s) | The flip lands on the Browse tab: a video on archive.org and the "Video found" card. **Hero f360:** the card lifts off the glass, its rainbow border lit. → It slides back and the phone turns a quarter; edge-on, the screen changes to Downloads. | **Press play.** / **Ace finds it.** | A hit on f360 |
| 5 | 450-539 (3 s) | Close on the Downloads screen and its gradient progress bar. **Hero f480:** the bar lifts out of the glass as a 3D light bar and stretches across the frame, filled by one sweep of light. → The bar breaks into vertical segments. | **Downloads that never quit.** | A rising whoosh into f480, then a hit |
| 6 | 540-629 (3 s) | The segments become a 3D audio waveform in front of the phone, which shows "Audio only: MP3 19.1 MB, M4A 9.5 MB". **Hero f570:** the waveform peaks on the beat. → The bars fold flat into tiles that slide into place as the Library grid. | **Just the sound.** / MP3 · M4A | The waveform moves with the music; a hit on f570 |
| 7 | 630-749 (4 s) | The phone shows the Library. **Hero f660:** a thumbnail lifts off the glass and opens into the player, floating in front and showing Big Buck Bunny. → The player slides back into the screen and the phone turns away. | **Your library.** / Beautifully kept. | A soft pop on f660 |
| 8 | 750-869 (4 s) | The phone turns back; edge-on, its screen switches to dark mode. **Hero f780:** a band of light crosses the dark glass. → The phone spins and shrinks into the Ace icon tile. | **No account. No cloud.** | A hit on f780; a whoosh into the spin |
| 9 | 870-1079 (7 s) | The icon tile, centred on black. **Hero f900:** it settles with a sweep of light. The camera keeps pushing in to the last frame. Small print slides up at the bottom: "Real Ace app screens. Big Buck Bunny © Blender Foundation, CC BY 3.0. Android 10 and later." | **Download at lightning speed.**, then **Built for Android.** | A hit and a soft chime on f900; the music ends on the last beat |

## Choices you can change when you approve
- **16:9 landscape**, the usual shape for pitch decks, emails and websites. A 9:16 phone cut can follow.
- **36 seconds.** Launch films run 30-60 s; this keeps every feature to one idea.
- **No contact slide.** If you want one (company name, email, website), send the exact text.
- **Investor-safe content:** no invented numbers (users, ratings, speeds) and no third-party site names or
  logos. That is why the Browse start page (which lists YouTube and others) is not used.

## How it will be made
- Remotion with three.js (already set up here), rendered frame by frame, then encoded with ffmpeg.
  Remotion is free for individuals and companies of up to 3 people; a bigger company needs its paid licence.
- **Tip 7:** one `cues.json` holds every hero moment, word, transform and cut; the picture and, later,
  the sound both read it. The first cut you see is silent.
- **Tip 6:** after each render I score the 9 hero frames (concept, motion, look, rhythm, polish) from 1 to
  10 and fix anything under 8 before you see it.
- **Tip 8:** planned as CC0 sounds from Freesound; made from code instead (see "Sound" below), master limited
  to -1 dB true peak.

## Changes made while building silent cut v1 (from the tip-6 review)
All timings live in `src/cues.json`; these are the differences from the table above.
- **Shot 2:** "Meet Ace." enters at f132 and leaves at f165, so it is gone before the tile flies toward the camera.
  The phone's screen stays off (black glass) until the tile lands at f206 and becomes the screen; before,
  the screen showed twice while the tile flipped.
- **Shot 4:** the text leaves at f424, before the quarter turn. On the archive.org page, the site's donation
  banner and logo bar are blurred, so no third-party logo is on screen.
- **Shot 5:** a medium shot instead of a close-up. Close up, the white headline sat on the white Downloads
  screen and could not be read. The light bar is thicker and shaded like a glass tube.
- **Shot 8:** the text leaves at f835, before the spin into the icon.
- **Shots 1 and 9:** the glint is a soft highlight with no streak, because the style guide rules out flares.

## Sound (added after the picture was approved)
- Freesound was not used: its robots.txt bars Claude's crawler from the whole site and all bots from its search
  pages, and its API needs a personal key. All music and effects are original, made from code in
  `sound/build_audio.py`, so no licence applies. Notes and how to rebuild: `sound/CREDITS.txt`.
- The script reads `src/cues.json`, the file that drives the picture (tip 7). The table's sound column is followed:
  the beat starts on f90; hits on f135, f360, f480, f570, f780 and f900; a rising whoosh into f480; a tick per
  headline word; a chime on f900; the music ends on the final downbeat at f1020 and rings out to the last frame.
  Also: a glint on f45, a pop on f660, and whooshes, lifts and drops on every move, each loudest on the frame
  where the rendered picture moves fastest (drops land where the motion stops).
- Master (`sound/master.py`): -14 LUFS integrated, true peak -1.2 dBTP; measured in the delivered MP4:
  -14.0 LUFS and -1.1 dBTP. The picture stream is copied unchanged from the approved silent cut.
- Files: `out/ace-promo-v1.mp4` (28.7 MB, sent to Telegram), `out/ace-promo-v1-master.mp4` (58.7 MB, from the
  high-bitrate master).
