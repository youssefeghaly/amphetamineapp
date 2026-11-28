from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont
import numpy as np

ROOT = Path(__file__).resolve().parent.parent
DOCS = ROOT / "docs"
DOCS.mkdir(exist_ok=True)
SCALE = 2
ICON = 460 * SCALE

def hexrgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))

def gradient(size, c1, c2, horizontal=0.35):
    w, h = size
    top, bottom = np.array(hexrgb(c1), float), np.array(hexrgb(c2), float)
    y = np.linspace(0, 1, h)[:, None, None]
    x = np.linspace(0, 1, w)[None, :, None]
    t = np.clip(y * 0.85 + x * horizontal, 0, 1)
    arr = top[None, None, :] * (1 - t) + bottom[None, None, :] * t
    return Image.fromarray(arr.astype(np.uint8), "RGB").convert("RGBA")

def icon_mask(kind, size):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    if kind == "circle":
        d.ellipse((0, 0, size - 1, size - 1), fill=255)
    else:
        d.rounded_rectangle((0, 0, size - 1, size - 1), radius=int(size * 0.245), fill=255)
    return m

def pill_layer(size):
    # Local canvas, horizontal capsule, then rotate.
    w, h = int(size * 1.55), int(size * 0.85)
    layer = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)

    pw, ph = int(size * 0.65), int(size * 0.30)   # 300 x 140 at 460
    x0, y0 = (w - pw) // 2, (h - ph) // 2
    x1, y1 = x0 + pw, y0 + ph
    r = ph // 2

    # soft shadow inside the pill
    sh = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    sd.rounded_rectangle((x0 + 6, y0 + 14, x1 + 6, y1 + 14), radius=r, fill=(60, 20, 0, 120))
    sh = sh.filter(ImageFilter.GaussianBlur(12))
    layer.alpha_composite(sh)

    # amber gradient fill, clipped to capsule
    fill = gradient((pw, ph), "#FFE082", "#FFB300").resize((pw, ph))
    fill_mask = Image.new("L", (pw, ph), 0)
    ImageDraw.Draw(fill_mask).rounded_rectangle((0, 0, pw - 1, ph - 1), radius=r, fill=255)
    layer.paste(fill, (x0, y0), fill_mask)

    # darker rim for separation from orange
    d.rounded_rectangle((x0, y0, x1, y1), radius=r, outline=(150, 54, 0, 230), width=8)

    # score line
    cx = (x0 + x1) // 2
    d.rounded_rectangle((cx - 7, y0 + 18, cx + 7, y1 - 18), radius=7, fill=(196, 74, 0, 235))

    # top gloss
    gloss = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(gloss)
    gd.rounded_rectangle((x0 + 34, y0 + 20, x1 - 34, y0 + 62), radius=21,
                         fill=(255, 255, 255, 55))
    gloss = gloss.filter(ImageFilter.GaussianBlur(5))
    layer.alpha_composite(gloss)

    return layer.rotate(30, resample=Image.BICUBIC, expand=True)

def render_icon(kind, size):
    base = gradient((size, size), "#FFA000", "#E65100", horizontal=0.25)
    content = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    content.alpha_composite(base)

    # faint glow behind the pill
    glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse((size*0.14, size*0.20, size*0.86, size*0.80), fill=(255, 183, 77, 70))
    glow = glow.filter(ImageFilter.GaussianBlur(size*0.08))
    content.alpha_composite(glow)

    pill = pill_layer(size)
    content.alpha_composite(pill, ((size - pill.width)//2, (size - pill.height)//2))

    content.putalpha(icon_mask(kind, size))
    return content

canvas = Image.new("RGBA", (1200, 720), (14, 14, 16, 255))
d = ImageDraw.Draw(canvas)

try:
    font_big = ImageFont.truetype("/System/Library/Fonts/Helvetica.ttc", 46, index=1)
    font_small = ImageFont.truetype("/System/Library/Fonts/Helvetica.ttc", 25, index=0)
except Exception:
    font_big = ImageFont.load_default()
    font_small = ImageFont.load_default()

title = "Amphetamine"
tw = d.textlength(title, font=font_big)
d.text(((1200 - tw)//2, 38), title, font=font_big, fill=(245, 245, 245, 255))

for kind, cx, label in (("circle", 350, "Circle mask"), ("squircle", 850, "Squircle mask")):
    icon = render_icon(kind, ICON).resize((460, 460), Image.LANCZOS)
    # drop shadow
    sh = Image.new("RGBA", (520, 520), (0, 0, 0, 0))
    sd = ImageDraw.Draw(sh)
    if kind == "circle":
        sd.ellipse((30, 40, 490, 500), fill=(0, 0, 0, 170))
    else:
        sd.rounded_rectangle((30, 40, 490, 500), radius=112, fill=(0, 0, 0, 170))
    sh = sh.filter(ImageFilter.GaussianBlur(22))
    canvas.alpha_composite(sh, (cx - 260, 108))
    canvas.alpha_composite(icon, (cx - 230, 110))
    lw = d.textlength(label, font=font_small)
    d.text((cx - lw/2, 608), label, font=font_small, fill=(160, 160, 165, 255))

canvas.convert("RGB").save(DOCS / "icon-preview.png", "PNG", quality=95)
icon = render_icon("squircle", 1024).resize((512, 512), Image.LANCZOS)
icon.save(DOCS / "icon.png", "PNG")
print(DOCS / "icon.png")
print(DOCS / "icon-preview.png")
