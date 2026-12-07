# -*- coding: utf-8 -*-
"""Vyrobí textury pro okna doplňku: přechody, zaoblené masky, pilulky, ikony.

Kodi neumí SVG ani CSS, takže vše, co web kreslí stylem, tu je PNG. Barvy
jsou bílé a obarvují se v XML přes colordiffuse, aby šly měnit bez nového PNG.

    python kodi/tools/make_assets.py          # textury (Pillow)
    node   kodi/tools/icons.mjs               # ikony Phosphor Fill → PNG (@resvg/resvg-js)
"""
import os

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
MEDIA = os.path.join(HERE, '..', 'plugin.video.opensosactv', 'resources', 'skins', 'Default', 'media')
SS = 4  # supersampling pro hladké hrany


def save(img, name):
    os.makedirs(MEDIA, exist_ok=True)
    img.save(os.path.join(MEDIA, name), optimize=True)


def rounded(w, h, r, fill=255, outline=None):
    """Bílý zaoblený obdélník (maska nebo výplň). outline=šířka rámečku → jen rámeček."""
    big = Image.new('L', (w * SS, h * SS), 0)
    d = ImageDraw.Draw(big)
    if outline:
        d.rounded_rectangle((0, 0, w * SS - 1, h * SS - 1), r * SS, fill=fill)
        o = outline * SS
        d.rounded_rectangle((o, o, w * SS - 1 - o, h * SS - 1 - o), max(0, r - outline) * SS, fill=0)
    else:
        d.rounded_rectangle((0, 0, w * SS - 1, h * SS - 1), r * SS, fill=fill)
    alpha = big.resize((w, h), Image.LANCZOS)
    img = Image.new('RGBA', (w, h), (255, 255, 255, 0))
    img.putalpha(alpha)
    return img


def gradient(w, h, stops, horizontal):
    """stops: [(pozice 0–1, alfa 0–255)], barva bílá (obarví se v XML)."""
    img = Image.new('RGBA', (w, h), (255, 255, 255, 0))
    px = img.load()
    n = w if horizontal else h
    for i in range(n):
        t = i / float(n - 1)
        a = stops[-1][1]
        for (p0, a0), (p1, a1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                k = (t - p0) / (p1 - p0) if p1 > p0 else 0
                k = k * k * (3 - 2 * k)  # smoothstep, měkčí přechod
                a = int(a0 + (a1 - a0) * k)
                break
        if horizontal:
            for y in range(h):
                px[i, y] = (255, 255, 255, a)
        else:
            for x in range(w):
                px[x, i] = (255, 255, 255, a)
    return img


def main():
    save(Image.new('RGBA', (4, 4), (255, 255, 255, 255)), 'white.png')
    # Pozadí za textem vlevo a dole, stejné jako .stage__shade na webu.
    save(gradient(960, 4, [(0, 255), (0.25, 245), (0.55, 150), (1, 0)], True), 'shade_left.png')
    save(gradient(4, 540, [(0, 0), (0.45, 170), (1, 255)], False), 'shade_bottom.png')
    save(gradient(4, 200, [(0, 160), (1, 0)], False), 'shade_top.png')
    # Karty: maska obrázku (diffuse) a rámeček fokusu.
    save(rounded(240, 360, 16), 'mask_poster.png')
    save(rounded(480, 270, 14), 'mask_wide.png')
    save(rounded(240, 360, 16, outline=4), 'focus_poster.png')
    save(rounded(480, 270, 14, outline=4), 'focus_wide.png')
    # Pilulka a kruh pro tlačítka (9-slice přes border="40").
    save(rounded(80, 80, 40), 'pill.png')
    save(rounded(80, 80, 40, outline=2), 'pill_outline.png')
    save(rounded(40, 40, 10), 'rect.png')
    save(rounded(8, 8, 4), 'bar.png')
    print('textury hotové:', MEDIA)


if __name__ == '__main__':
    main()
