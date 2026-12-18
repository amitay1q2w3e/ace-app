# Ace explainer: style guide

**Source.** No reference video (ref.mp4) was given; tip 2 marks it optional. This guide is therefore
**not derived from a reference video**. It comes from Ace's own materials in `assets/` (the Ace logo
the owner supplied, the app's colour tokens and its system font) and from tips 4-5 of the
motion-graphics doc.

## Format
1080 x 1920 (vertical, phone-first), 30 fps, 24 s = 720 frames. Music at 120 BPM, so a beat lasts
15 frames and every cut lands on a multiple of 15. Keep text and the main action inside the centre
safe area (x 90-990, y 260-1540), clear of the play controls in Telegram and other phone players.

## Palette (assets/palette.json, nothing added)
- Canvas: the logo's deep purple, night #1C103B to #130A26 (top to bottom), plus a soft vignette.
- Neon accents, from the logo and the app: pink #FF4F9A, orange #FF9A3C, amber #FFB020,
  yellow #FFC93C, teal #46D0C9, sky #38A3E0 and violet #8B5CF6.
- Progress bars use the app's own gradient: teal → violet → pink → orange.
- The app's UI colours appear only inside the real screenshots. They are never redrawn.
- Main text: #FFFFFF. Secondary text: #EEE8FF at 60%.

## Type
Roboto (the app's system font, assets/fonts, SIL OFL 1.1).
- Hero words: weight 900, 128-150 px, tracking -2%.
- Support lines: weight 500, 56-64 px, tracking 0.
- At most 5 words on screen, centred, sentence case, no emoji.

## Shots
- 2 s (4 beats) or 3 s (6 beats). Cuts land on beats.
- Each shot has exactly **one hero moment**, on a beat: a scale overshoot (1.00 → 1.12 → 1.00 over
  9 frames, a spring with no second wobble), a white flash (additive, 0 → 35% → 0 over 4 frames)
  and a small camera shake (8 px, decaying over 8 frames).

## Transitions (tip 4)
- No cross dissolves, wipes or fades. Every shot ends with an object that physically transforms
  into the next shot's object, through morph, fold, flip, bend or stretch:
  logo → floppy disk → phone → (flip) → phone → progress bar → laptop → phone → cable → gear →
  floppy disk → logo.
- The object being transformed stays dead-centre, so the eye never jumps.

## Camera (tip 5)
- The camera never stops, including on the last frame.
- The base move is a slow push-in (about 3% a second) with a slight 3D orbit (±8° yaw, ±2° roll).
- Pull-outs reveal new objects. Moves ease with cubic in-out.

## Texture
- The Ace logo is the real image, shown on a thin 3D card with a neon rim light; it is never
  redrawn. Floppy disks and progress bars are simple 3D shapes in the logo's colours, glowing
  softly (emissive, with bloom).
- Phone and laptop bodies are matte deep purple (#1F1439, #2A1C4A) with a thin pink rim light.
  Screens are unlit planes that show the real PNG screenshots.
- Neon sparkles drift in the background. Film grain at 2-3% and a dark vignette.

## Text in and out
- Text enters **word by word**, a new word every 3 frames. Each word slides up 48 px out of a mask
  with an ease-out, at full opacity from the first frame: **no fades, no bounces**.
- Text leaves by sliding up into the same mask on the shot's last beat, or is carried away by the
  transforming object.

## Sound (only after the picture is approved; tips 7-8)
- One `cues.json` lists the frame of every event. The animation timing and the sound are both built
  from that file.
- Real sound effects only, never synthesised. Source: Freesound, CC0 only; Pixabay, Mixkit and
  Openverse block this machine.
- Placement: whooshes and hits by their peak, clicks and chimes by their start.
- The effects sit under a 120 BPM CC0 music loop. The master is limited to -1 dB.
