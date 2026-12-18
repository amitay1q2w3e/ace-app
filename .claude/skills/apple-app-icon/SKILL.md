---
name: apple-app-icon
description: Design and generate Apple-compliant app icons (iOS, iPadOS, macOS, watchOS) including Liquid Glass layered assets for Icon Composer and a complete Xcode AppIcon.appiconset with light, dark and tinted variants. Also exports Android adaptive-icon layers. Use when asked to make, redesign or export an app icon.
---

# Apple app icons

Pipeline: one master SVG → `scripts/generate_app_icon.py` → layered PNGs + `AppIcon.appiconset` (+ optional Android adaptive icon).

```sh
pip install cairosvg pillow            # once
python3 scripts/generate_app_icon.py assets/icon.svg --out build/icon            # Apple outputs
python3 scripts/generate_app_icon.py assets/icon.svg --out build/icon --android android/app/src/main/res
```

## Rules (Apple Human Interface Guidelines, app icons)

1. **Canvas.** Design on a full-bleed **1024×1024** square. Fill every pixel of the background.
   **Do not bake in rounded corners, a border or a drop shadow.** The OS applies its own squircle mask,
   and on macOS its own shadow. Transparent corners show up as black or as a gap.
2. **Safe zone.** Keep the focal glyph inside the **inner ~60%** (about 614×614 px, centred). Nothing
   important outside the inner 80%: masks, Liquid Glass edges and small sizes crop or blur it.
3. **One idea.** A single bold, simple glyph that reads at 29 pt (58–87 px). No words, no screenshots,
   no photos, no thin lines under ~16 px at 1024. Never use Apple hardware or Apple's own icons.
4. **Layers for Liquid Glass.** Build the SVG as three groups with these ids, back to front:
   - `bg` — full-bleed background (gradient or flat colour). Opaque.
   - `midground` — a frosted container or soft shape behind the glyph. Partly transparent is fine.
   - `foreground` — the crisp vector glyph. Flat colours; the system adds the glass, highlights and depth.
   Icon Composer takes these as separate PNGs (`bg.png`, `midground.png`, `foreground.png`).
   Keep specular highlights and blur **out** of the layers when you hand them to Icon Composer; the
   flattened `AppIcon-1024.png` may include them for older OS versions.
5. **Appearances.** Ship three 1024 PNGs:
   - **Light (any)**: the full design.
   - **Dark**: same glyph, darker or transparent-feeling background, glyph slightly brighter. Keep contrast.
   - **Tinted**: grayscale; the system colours it. Glyph light on a dark/black background.
6. **Colour and contrast.** sRGB or Display P3, no alpha in the flattened light icon. Test on light and
   dark wallpapers, at small sizes, and in tinted mode.
7. **Consistency.** Same glyph across platforms; on macOS the icon may sit on a slightly lifted shape,
   but it is still delivered as a full-bleed square from this pipeline.

## Android (adaptive icon), for the same master

- Canvas 108×108 dp; the launcher shows the inner **72 dp** (66.7%) and masks it (circle, squircle, …).
  Keep the glyph in the inner **66 dp** circle (61%) — the same idea as Apple's 60% rule.
- `background` = the `bg` layer, `foreground` = `midground` + `foreground`, `monochrome` = the glyph as
  a single-colour alpha mask (Android 13 themed icons).
- The generator writes `mipmap-*/ic_launcher_foreground.png`, `_background.png`, `_monochrome.png`
  (mdpi 108 px … xxxhdpi 432 px) and the `mipmap-anydpi-v26/ic_launcher(.xml|_round.xml)` that use them.

## Checklist before shipping

- [ ] 1024 master, no rounded corners, no transparency in the light PNG
- [ ] Glyph inside the inner 60%
- [ ] `bg`, `midground`, `foreground` groups present in the SVG
- [ ] Light, dark, tinted look right at 1024 and at 64 px
- [ ] `Contents.json` lists all three appearances
- [ ] Not a copy of another app's icon or brand
