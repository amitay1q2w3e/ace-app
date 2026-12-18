#!/usr/bin/env python3
"""Generate app icons from one layered master SVG.

The SVG is 1024x1024 and has three groups, back to front, with ids:
  bg         full-bleed background
  midground  frosted container / soft shape
  foreground the crisp glyph

Outputs (in --out):
  layers/bg.png, layers/midground.png, layers/foreground.png   for Apple Icon Composer (Liquid Glass)
  AppIcon.appiconset/ with Contents.json and 1024 light, dark and tinted PNGs
  preview.png                                                   the three appearances side by side, masked
With --android RES_DIR also: adaptive-icon PNGs (foreground, background, monochrome) at all densities
and mipmap-anydpi-v26/ic_launcher.xml + ic_launcher_round.xml.

Needs: pip install cairosvg pillow
"""
import argparse
import io
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    import cairosvg
    from PIL import Image, ImageChops, ImageDraw, ImageOps
except ImportError:
    sys.exit("Needs: pip install cairosvg pillow")

SVG_NS = "http://www.w3.org/2000/svg"
ET.register_namespace("", SVG_NS)
ET.register_namespace("xlink", "http://www.w3.org/1999/xlink")
LAYERS = ("bg", "midground", "foreground")
SIZE = 1024
ANDROID = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}


def find_layers(root):
    found = {}
    for el in root.iter():
        if el.get("id") in LAYERS:
            found[el.get("id")] = el
    missing = [l for l in LAYERS if l not in found]
    if missing:
        sys.exit(f"The SVG needs groups with these ids: {', '.join(missing)}")
    return found


def render(svg_bytes, keep, size=SIZE):
    """Renders only the layers in `keep` (others hidden), as RGBA."""
    root = ET.fromstring(svg_bytes)
    for lid, el in find_layers(root).items():
        if lid not in keep:
            el.set("display", "none")
    data = ET.tostring(root)
    png = cairosvg.svg2png(bytestring=data, output_width=size, output_height=size)
    return Image.open(io.BytesIO(png)).convert("RGBA")


def flatten(img, color=(0, 0, 0)):
    base = Image.new("RGBA", img.size, color + (255,))
    base.alpha_composite(img)
    return base.convert("RGB")


def squircle_mask(size, radius_ratio=0.2237):
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size - 1, size - 1], radius=int(size * radius_ratio), fill=255)
    return m


def dark_variant(bg, mid, fg):
    # Dark: background pushed to near-black, glyph and container kept (slightly brighter).
    dark_bg = Image.new("RGBA", bg.size, (12, 12, 16, 255))
    tint = ImageOps.colorize(ImageOps.grayscale(bg.convert("RGB")), (6, 6, 10), (40, 40, 52)).convert("RGBA")
    out = Image.blend(dark_bg, tint, 0.5)
    out.alpha_composite(mid)
    bright = fg.copy()
    r, g, b, a = bright.split()
    bright = Image.merge("RGBA", [p.point(lambda v: min(255, int(v * 1.08 + 6))) for p in (r, g, b)] + [a])
    out.alpha_composite(bright)
    return out.convert("RGB")


def tinted_variant(mid, fg):
    # Tinted: grayscale glyph on black; the system adds the colour.
    out = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 255))
    for layer, gain in ((mid, 0.55), (fg, 1.0)):
        gray = ImageOps.grayscale(layer.convert("RGB")).point(lambda v: min(255, int(v * gain + (1 - gain) * 40)))
        g = Image.merge("RGBA", (gray, gray, gray, layer.split()[3]))
        out.alpha_composite(g)
    return out.convert("RGB")


def safe_zone_report(fg):
    bbox = fg.split()[3].point(lambda a: 255 if a > 24 else 0).getbbox()
    if not bbox:
        return "foreground is empty"
    w, h = bbox[2] - bbox[0], bbox[3] - bbox[1]
    inner = SIZE * 0.6
    lo = (SIZE - inner) / 2
    inside = bbox[0] >= lo - 1 and bbox[1] >= lo - 1 and bbox[2] <= SIZE - lo + 1 and bbox[3] <= SIZE - lo + 1
    return f"glyph {w}x{h}px at {bbox}; inner 60% safe zone: {'OK' if inside else 'OUTSIDE - move it in'}"


def write_appiconset(out, light, dark, tinted):
    d = out / "AppIcon.appiconset"
    d.mkdir(parents=True, exist_ok=True)
    light.save(d / "AppIcon-1024.png")
    dark.save(d / "AppIcon-1024-dark.png")
    tinted.save(d / "AppIcon-1024-tinted.png")
    contents = {
        "images": [
            {"filename": "AppIcon-1024.png", "idiom": "universal", "platform": "ios", "size": "1024x1024"},
            {"appearances": [{"appearance": "luminosity", "value": "dark"}], "filename": "AppIcon-1024-dark.png",
             "idiom": "universal", "platform": "ios", "size": "1024x1024"},
            {"appearances": [{"appearance": "luminosity", "value": "tinted"}], "filename": "AppIcon-1024-tinted.png",
             "idiom": "universal", "platform": "ios", "size": "1024x1024"},
        ],
        "info": {"author": "xcode", "version": 1},
    }
    (d / "Contents.json").write_text(json.dumps(contents, indent=2) + "\n")
    return d


def write_android(res, bg, mid, fg):
    res = Path(res)
    front = mid.copy()
    front.alpha_composite(fg)
    # The adaptive icon's 108 dp canvas holds the 1024 design at its inner 72 dp (what the launcher shows),
    # so the design is scaled to 2/3 and centred on a 1536 px canvas.
    def on_canvas(img, fill=None):
        canvas = Image.new("RGBA", (1536, 1536), fill or (0, 0, 0, 0))
        if fill is not None:
            big = img.resize((1536, 1536), Image.LANCZOS)  # backgrounds fill the whole canvas
            canvas.alpha_composite(big)
        else:
            canvas.alpha_composite(img, (256, 256))
        return canvas
    back = on_canvas(bg, fill=(0, 0, 0, 255))
    fore = on_canvas(front)
    alpha = fg.split()[3]
    mono = Image.merge("RGBA", (Image.new("L", fg.size, 255),) * 3 + (alpha,))
    mono = on_canvas(mono)
    for density, px in ANDROID.items():
        d = res / f"mipmap-{density}"
        d.mkdir(parents=True, exist_ok=True)
        back.resize((px, px), Image.LANCZOS).convert("RGB").save(d / "ic_launcher_background.png")
        fore.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_foreground.png")
        mono.resize((px, px), Image.LANCZOS).save(d / "ic_launcher_monochrome.png")
        # Legacy (pre-Android 8) square and round icons.
        legacy = 48 * px // 108
        flat = Image.alpha_composite(bg.copy(), front).resize((legacy, legacy), Image.LANCZOS)
        flat.convert("RGB").save(d / "ic_launcher.png")
        round_mask = Image.new("L", (legacy, legacy), 0)
        ImageDraw.Draw(round_mask).ellipse([0, 0, legacy - 1, legacy - 1], fill=255)
        r = flat.copy()
        r.putalpha(round_mask)
        r.save(d / "ic_launcher_round.png")
    xml = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@mipmap/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
    <monochrome android:drawable="@mipmap/ic_launcher_monochrome" />
</adaptive-icon>
"""
    a = res / "mipmap-anydpi-v26"
    a.mkdir(parents=True, exist_ok=True)
    (a / "ic_launcher.xml").write_text(xml)
    (a / "ic_launcher_round.xml").write_text(xml)
    return res


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("svg", type=Path)
    ap.add_argument("--out", type=Path, default=Path("build/icon"))
    ap.add_argument("--android", type=Path, help="Android res/ folder to write adaptive icons into")
    a = ap.parse_args()
    svg = a.svg.read_bytes()
    out = a.out
    (out / "layers").mkdir(parents=True, exist_ok=True)

    bg = render(svg, {"bg"})
    mid = render(svg, {"midground"})
    fg = render(svg, {"foreground"})
    for name, img in (("bg", bg), ("midground", mid), ("foreground", fg)):
        img.save(out / "layers" / f"{name}.png")

    light = flatten(render(svg, set(LAYERS)))
    dark = dark_variant(bg, mid, fg)
    tinted = tinted_variant(mid, fg)
    iconset = write_appiconset(out, light, dark, tinted)

    # Preview: the three appearances with the system's rounded mask, plus a small size check.
    mask = squircle_mask(320)
    prev = Image.new("RGB", (3 * 340 + 20 + 120, 360), (230, 230, 235))
    for i, img in enumerate((light, dark, tinted)):
        tile = img.resize((320, 320), Image.LANCZOS)
        prev.paste(tile, (20 + i * 340, 20), mask)
    small = light.resize((64, 64), Image.LANCZOS)
    prev.paste(small, (3 * 340 + 30, 150), squircle_mask(64))
    prev.save(out / "preview.png")

    print(f"layers:      {out / 'layers'}")
    print(f"appiconset:  {iconset}")
    print(f"preview:     {out / 'preview.png'}")
    print(safe_zone_report(fg))
    if light.getextrema() and Image.Image.getbands(light) == ("R", "G", "B"):
        print("light icon: opaque RGB, no alpha: OK")
    if a.android:
        print(f"android:     {write_android(a.android, bg, mid, fg)}")


if __name__ == "__main__":
    main()
