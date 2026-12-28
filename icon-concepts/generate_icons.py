"""
PakGrab icon generator.
Renders the selected.svg design (rounded-square green background + white
download arrow with play-notch) using Pillow's drawing API, since the SVG
is a small set of known shapes.  Produces every required platform asset.

Design (matches selected.svg, viewBox 0 0 512 512):
  - Background: rounded rect 512×512 rx=96, fill #1A7A4A
  - Arrow stem: rect x=216 y=80 w=80 h=230 rx=40, fill white
  - Arrow head: polygon 256,420  108,252  404,252, fill white
  - Base bar:   rect x=128 y=430 w=256 h=22 rx=11, fill white
  - Play notch: polygon 256,140  220,195  292,195, fill #1A7A4A (cut-out)
"""

import os
import struct
import zlib
from math import floor, ceil
from PIL import Image, ImageDraw

# ---------------------------------------------------------------------------
# Drawing helper
# ---------------------------------------------------------------------------

def scale(val, size):
    return val * size / 512

def rounded_rect_mask(draw, x0, y0, x1, y1, rx, fill):
    """Draw a rounded rectangle using Pillow's rounded_rectangle if available,
    otherwise fall back to manual corner circles + rects."""
    try:
        draw.rounded_rectangle([x0, y0, x1, y1], radius=rx, fill=fill)
    except AttributeError:
        # Pillow < 8.2 fallback
        draw.rectangle([x0 + rx, y0, x1 - rx, y1], fill=fill)
        draw.rectangle([x0, y0 + rx, x1, y1 - rx], fill=fill)
        draw.ellipse([x0, y0, x0 + rx * 2, y0 + rx * 2], fill=fill)
        draw.ellipse([x1 - rx * 2, y0, x1, y0 + rx * 2], fill=fill)
        draw.ellipse([x0, y1 - rx * 2, x0 + rx * 2, y1], fill=fill)
        draw.ellipse([x1 - rx * 2, y1 - rx * 2, x1, y1], fill=fill)


def render(size, bg_color="#1A7A4A", fg_color="#FFFFFF", transparent_bg=False):
    """
    Render the PakGrab icon at `size`×`size` pixels.
    transparent_bg=True: background is transparent (notification icon variant).
    """
    s = size / 512  # scale factor

    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)

    bg_r, bg_g, bg_b = int(bg_color[1:3], 16), int(bg_color[3:5], 16), int(bg_color[5:7], 16)
    fg_r, fg_g, fg_b = int(fg_color[1:3], 16), int(fg_color[3:5], 16), int(fg_color[5:7], 16)
    bg_rgba = (bg_r, bg_g, bg_b, 255)
    fg_rgba = (fg_r, fg_g, fg_b, 255)

    if not transparent_bg:
        # Rounded-square background  (rx=96 at 512px)
        rx = max(1, round(96 * s))
        rounded_rect_mask(draw, 0, 0, size - 1, size - 1, rx, bg_rgba)

    # Arrow stem: rect x=216 y=80 w=80 h=230 rx=40
    sx0 = round(216 * s);  sy0 = round(80 * s)
    sx1 = round(296 * s);  sy1 = round(310 * s)
    srx = max(1, round(40 * s))
    rounded_rect_mask(draw, sx0, sy0, sx1, sy1, srx, fg_rgba)

    # Arrow head: polygon 256,420  108,252  404,252
    ah = [(round(256*s), round(420*s)),
          (round(108*s), round(252*s)),
          (round(404*s), round(252*s))]
    draw.polygon(ah, fill=fg_rgba)

    # Base bar: rect x=128 y=430 w=256 h=22 rx=11
    bx0 = round(128*s); by0 = round(430*s)
    bx1 = round(384*s); by1 = round(452*s)
    brx = max(1, round(11*s))
    if by1 > by0:
        rounded_rect_mask(draw, bx0, by0, bx1, by1, brx, fg_rgba)

    # Play notch (negative space): polygon 256,140  220,195  292,195
    # Only draw if size >= 32 — too small to matter at 16px
    if size >= 32:
        notch_color = (0, 0, 0, 0) if transparent_bg else bg_rgba
        pn = [(round(256*s), round(140*s)),
              (round(220*s), round(195*s)),
              (round(292*s), round(195*s))]
        draw.polygon(pn, fill=notch_color)

    return img


def render_notification(size):
    """White symbol on transparent background for Android notification icons."""
    return render(size, fg_color="#FFFFFF", transparent_bg=True)


# ---------------------------------------------------------------------------
# ICO writer (supports multiple sizes)
# ---------------------------------------------------------------------------

def make_ico(images):
    """
    Build an .ico binary from a list of PIL RGBA images (various sizes).
    Uses PNG compression for sizes > 48, BMP for <= 48.
    Returns bytes.
    """
    import io
    entries = []
    for img in images:
        buf = io.BytesIO()
        img.save(buf, format="PNG")
        entries.append((img.size[0], img.size[1], buf.getvalue()))

    # ICO header: ICONDIR
    n = len(entries)
    header = struct.pack("<HHH", 0, 1, n)   # reserved, type=1(icon), count

    offset = 6 + n * 16  # header + n ICONDIRENTRY structs
    icondirs = b""
    data = b""
    for w, h, png_bytes in entries:
        size_bytes = len(png_bytes)
        bw = w if w < 256 else 0
        bh = h if h < 256 else 0
        icondirs += struct.pack("<BBBBHHII",
            bw, bh,    # width, height (0 = 256)
            0,          # color count (0 = more than 256)
            0,          # reserved
            1,          # planes
            32,         # bit count
            size_bytes,
            offset)
        offset += size_bytes
        data += png_bytes

    return header + icondirs + data


# ---------------------------------------------------------------------------
# Output paths
# ---------------------------------------------------------------------------

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

ANDROID_RES     = os.path.join(ROOT, "android", "app", "src", "main", "res")
ASSETS_ICONS    = os.path.join(ROOT, "assets", "icons")
EXT_ICONS       = os.path.join(ROOT, "extension", "icons")
WEBSITE_ASSETS  = os.path.join(ROOT, "website", "assets")

os.makedirs(ASSETS_ICONS,   exist_ok=True)
os.makedirs(EXT_ICONS,      exist_ok=True)
os.makedirs(WEBSITE_ASSETS, exist_ok=True)

# ---------------------------------------------------------------------------
# Android legacy launcher PNGs
# ---------------------------------------------------------------------------

android_densities = {
    "mipmap-mdpi":    48,
    "mipmap-hdpi":    72,
    "mipmap-xhdpi":   96,
    "mipmap-xxhdpi":  144,
    "mipmap-xxxhdpi": 192,
}

for density, px in android_densities.items():
    out_dir = os.path.join(ANDROID_RES, density)
    os.makedirs(out_dir, exist_ok=True)
    img = render(px)
    img.save(os.path.join(out_dir, "ic_launcher.png"))
    # Round icon variant (circle crop)
    round_img = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    mask = Image.new("L", (px, px), 0)
    md = ImageDraw.Draw(mask)
    md.ellipse([0, 0, px-1, px-1], fill=255)
    round_img.paste(img, mask=mask)
    round_img.save(os.path.join(out_dir, "ic_launcher_round.png"))
    print(f"  Android {density}: ic_launcher.png + ic_launcher_round.png ({px}px)")

# Android notification icon (white on transparent, 24dp → use 96px for xxhdpi)
notif_dir = os.path.join(ANDROID_RES, "drawable")
os.makedirs(notif_dir, exist_ok=True)
notif_img = render_notification(96)
notif_img.save(os.path.join(notif_dir, "ic_notification.png"))
print("  Android notification icon: drawable/ic_notification.png (96px)")

# ---------------------------------------------------------------------------
# Windows .ico  (16, 24, 32, 48, 64, 128, 256)
# ---------------------------------------------------------------------------

ico_sizes = [16, 24, 32, 48, 64, 128, 256]
ico_images = [render(s) for s in ico_sizes]
ico_bytes = make_ico(ico_images)
ico_path = os.path.join(ASSETS_ICONS, "pakgrab.ico")
with open(ico_path, "wb") as f:
    f.write(ico_bytes)
print(f"  Windows ICO: {ico_path} ({', '.join(str(s) for s in ico_sizes)}px)")

# Also save individual PNGs for Linux
linux_sizes = [16, 24, 32, 48, 64, 128, 256, 512]
for s in linux_sizes:
    img = render(s)
    img.save(os.path.join(ASSETS_ICONS, f"pakgrab_{s}.png"))
print(f"  Linux PNGs: {', '.join(str(s) for s in linux_sizes)}px")

# Copy master SVG as pakgrab.svg
import shutil
src_svg = os.path.join(ROOT, "icon-concepts", "selected.svg")
shutil.copy(src_svg, os.path.join(ASSETS_ICONS, "pakgrab.svg"))
print("  Linux SVG: assets/icons/pakgrab.svg")

# ---------------------------------------------------------------------------
# Extension icons  (16, 32, 48, 128)
# ---------------------------------------------------------------------------

for s in [16, 32, 48, 128]:
    img = render(s)
    img.save(os.path.join(EXT_ICONS, f"icon{s}.png"))
print("  Extension icons: 16, 32, 48, 128 px")

# ---------------------------------------------------------------------------
# Website favicon + 512px PNG
# ---------------------------------------------------------------------------

favicon_images = [render(s) for s in [16, 32, 48]]
favicon_bytes = make_ico(favicon_images)
with open(os.path.join(WEBSITE_ASSETS, "favicon.ico"), "wb") as f:
    f.write(favicon_bytes)

render(512).save(os.path.join(WEBSITE_ASSETS, "icon512.png"))
render(128).save(os.path.join(WEBSITE_ASSETS, "icon128.png"))
render(512).save(os.path.join(WEBSITE_ASSETS, "icon512.webp"), format="WEBP", quality=90, method=6)
render(128).save(os.path.join(WEBSITE_ASSETS, "icon128.webp"), format="WEBP", quality=90, method=6)
print("  Website: favicon.ico (16/32/48px), icon512.png, WebP icons")

print("\nAll icons generated successfully.")
