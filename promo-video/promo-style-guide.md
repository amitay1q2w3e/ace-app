# Ace investor promo: style guide

**Source.** No reference video (ref.mp4) was given, so this guide is not derived from one (tip 2 marks
it optional). It comes from the owner's brief, "3D animation and motion graphics, a promo for investors,
with an Apple product-launch vibe, tone and look", from Ace's own assets (the logo the owner supplied,
the app's colour tokens, real emulator screenshots) and from tips 4-5.
"Apple vibe" means the look only: no Apple logo, fonts, music, product shapes or footage, and no
copy of any real Apple film.

## Format
1920 x 1080 (16:9: pitch decks, investor emails, websites), 30 fps, 36 s = 1080 frames.
Music at 120 BPM: a beat lasts 15 frames, and every cut lands on a multiple of 15.
Keep text and the main action inside the safe area (x 160-1760, y 90-990).

## Look
- A black void (#000000). Colour comes only from light: soft glows in Ace's palette behind the product
  (pink #FF4F9A, violet #8B5CF6, teal #46D0C9, orange #FF9A3C) at low strength.
- Studio lighting: a soft key light from the top left, rim lights in Ace pink and teal, and reflections
  from a studio environment map. Surfaces are glossy and precise.
- A subtle vignette and 1.5% film grain. Nothing else: no sparkles, no lens flares, no neon outlines.

## The objects
- **The Ace icon:** the real Ace logo on a thick rounded-square tile (like an app icon made of glass),
  with bevelled edges that catch the light. The logo image is never redrawn.
- **The phone:** a generic modern Android phone, no brand marks. A graphite metal frame, black glass
  front with a clearcoat, thin even bezels. Its screen is an unlit plane showing a real Ace screenshot
  (1080 x 2340), so it is always bright and readable.
- **UI layers:** parts of a real screenshot (the quality rows, the "Video found" card, the progress bar,
  a library thumbnail) can be cut out and lifted off the glass in 3D. They are cut from the real PNGs,
  never redrawn.
- **Light bars and waveform:** simple 3D bars filled with the app's own gradient
  (teal → violet → pink → orange), lit from inside.

## Type
Inter (SIL OFL 1.1), the closest free match to the clean launch-film look.
- Headlines: Inter Bold 700, 112-128 px, tracking -3%, white.
- One word per film section may carry the Ace gradient as its fill (e.g. "quality").
- Support lines: Inter Medium 500, 44 px, grey #9A9AA3.
- At most 5 words on screen (small print on the end card excepted). Centred, sentence case, no emoji.

## Motion (tips 4-5)
- **The camera never stops**, including on the last frame. Base move: a slow push-in (about 2% a second)
  with a gentle orbit (±6° yaw). Moves ease with cubic or quintic in-out. Nothing bounces.
- **One hero moment per shot, on a beat**, done the launch-film way: a band of light sweeps across the
  glass and the object settles with a tiny, precise scale (1.00 → 1.04 → 1.00 over 10 frames).
  No camera shake and no white flash.
- **No cross dissolves, wipes or fades between shots.** Each shot ends with an object that physically
  becomes the next one (flip, lift, fold, stretch, zoom into the screen). That object stays centred.
- **Text enters word by word**, a new word every 3 frames, each sliding up 40 px out of a mask with an
  ease-out, fully opaque from its first frame. It leaves by sliding up into the mask on the shot's
  last beat.

## Content rules for investors
- No made-up numbers: no user counts, ratings, revenue or speed claims that were not measured.
- No third-party brands: screens that list YouTube and other sites are left out. The film playing in the
  screenshots is Big Buck Bunny (Blender Foundation, CC BY 3.0), credited in the end card's small print.
- Every screen is a real Ace 1.1 screenshot from the emulator.

## Sound (only after the picture is approved; tips 7-8)
- One `cues.json` lists the frame of every event; the animation and the sound both read it.
- Original sound made from code (`sound/build_audio.py`; Freesound bars automated access, see
  `sound/CREDITS.txt`) and a 120 BPM music bed. Soft whooshes on transforms, clean ticks on words,
  a low hit on each hero moment.
- The master is -14 LUFS with true peaks limited to -1 dB.
