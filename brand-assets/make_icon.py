# -*- coding: utf-8 -*-
"""拾题 brand icon builder: one transparent mark master -> all platform assets."""
import os
import sys
from PIL import Image

BASE = os.path.dirname(os.path.abspath(__file__))
RAW = os.path.join(BASE, "icon-raw-blue.png")
BRAND_BG = (247, 250, 255, 255)   # #F7FAFF white-blue base
CONTENT_RATIO = 0.62              # mark height relative to canvas


def load_mark():
    img = Image.open(RAW).convert("RGBA")
    bbox = img.getbbox()
    if bbox:
        img = img.crop(bbox)
    return img


def fit(mark, canvas_px, ratio=CONTENT_RATIO):
    h = int(canvas_px * ratio)
    w = int(round(mark.width * h / mark.height))
    return mark.resize((w, h), Image.LANCZOS)


def compose(canvas_px, radius_ratio=0.0, bg=BRAND_BG, ratio=CONTENT_RATIO):
    mark = fit(load_mark(), canvas_px, ratio)
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    if radius_ratio:
        from PIL import ImageDraw
        layer = Image.new("RGBA", (canvas_px, canvas_px), bg)
        mask = Image.new("L", (canvas_px, canvas_px), 0)
        r = int(canvas_px * radius_ratio)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, canvas_px - 1, canvas_px - 1], radius=r, fill=255)
        canvas.paste(layer, (0, 0), mask)
    else:
        canvas = Image.new("RGBA", (canvas_px, canvas_px), bg)
    canvas.alpha_composite(mark, ((canvas_px - mark.width) // 2, (canvas_px - mark.height) // 2))
    return canvas


def save(img, name):
    path = os.path.join(BASE, name)
    img.save(path)
    print("saved", name, img.size)
    return path


if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "preview"
    if mode == "preview":
        save(compose(512, radius_ratio=0.22), "preview-512.png")
        save(compose(160, radius_ratio=0.22), "preview-160.png")
        save(compose(32, radius_ratio=0.22), "preview-32.png")
    elif mode == "all":
        # web / favicon
        save(compose(512, radius_ratio=0.22), "shiti-icon-512.png")
        save(compose(192, radius_ratio=0.22), "shiti-icon-192.png")
        save(compose(180, radius_ratio=0.22), "shiti-icon-180.png")
        save(compose(64, radius_ratio=0.22), "shiti-icon-64.png")
        save(compose(32, radius_ratio=0.22), "shiti-icon-32.png")
        # android adaptive foreground: 1024px nodpi transparent, mark inside safe zone
        fg = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
        m = fit(load_mark(), 1024, 0.62)
        fg.alpha_composite(m, ((1024 - m.width) // 2, (1024 - m.height) // 2))
        save(fg, "android-foreground-1024.png")
        fg.save(os.path.join(BASE, "android-foreground-1024.webp"), lossless=True, quality=95)
        # android legacy full-bleed square (round icon uses same art)
        for dpi, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
            save(compose(px, radius_ratio=0.0, ratio=0.66), "android-legacy-%s-%d.png" % (dpi, px))
            # circular variant for ic_launcher_round
            from PIL import ImageDraw
            circle = compose(px, radius_ratio=0.0, ratio=0.66)
            mask = Image.new("L", (px, px), 0)
            ImageDraw.Draw(mask).ellipse([0, 0, px - 1, px - 1], fill=255)
            round_img = Image.new("RGBA", (px, px), (0, 0, 0, 0))
            round_img.paste(circle, (0, 0), mask)
            save(round_img, "android-legacy-round-%s-%d.png" % (dpi, px))
