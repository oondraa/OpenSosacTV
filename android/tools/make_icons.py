# -*- coding: utf-8 -*-
"""Ikona a banner pro Android TV z ikony webu (public/icon-512.png).

    python android/tools/make_icons.py
Banner 320x180 (xhdpi) se ukazuje v řadě aplikací na Android TV.
"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
RES = os.path.join(HERE, '..', 'app', 'src', 'main', 'res')
BG = (5, 5, 5, 255)
INK = (245, 245, 247, 255)

icon = Image.open(os.path.join(ROOT, 'public', 'icon-512.png')).convert('RGBA')

for folder, px in (('mipmap-mdpi', 48), ('mipmap-hdpi', 72), ('mipmap-xhdpi', 96), ('mipmap-xxhdpi', 144), ('mipmap-xxxhdpi', 192)):
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    icon.resize((px, px), Image.LANCZOS).save(os.path.join(RES, folder, 'ic_launcher.png'))


def font(size):
    for name in ('segoeuib.ttf', 'arialbd.ttf', 'DejaVuSans-Bold.ttf'):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


def banner(w, h):
    img = Image.new('RGBA', (w, h), BG)
    s = int(h * 0.5)
    img.alpha_composite(icon.resize((s, s), Image.LANCZOS), (int(h * 0.12), (h - s) // 2))
    d = ImageDraw.Draw(img)
    x = int(h * 0.12) + s + int(h * 0.06)
    size = int(h * 0.2)
    while True:  # největší písmo, které se vejde do zbytku šířky
        f = font(size)
        box = d.textbbox((0, 0), 'OpenSosacTV', font=f)
        if box[2] - box[0] <= w - x - int(h * 0.1) or size < 10:
            break
        size -= 1
    d.text((x, (h - (box[3] - box[1])) // 2 - box[1]), 'OpenSosacTV', font=f, fill=INK)
    return img


for folder, scale in (('drawable-xhdpi', 1), ('drawable-xxhdpi', 1.5)):
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    banner(int(320 * scale), int(180 * scale)).save(os.path.join(RES, folder, 'banner.png'))
print('ikony hotové')
