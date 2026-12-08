# -*- coding: utf-8 -*-
"""Ikony Phosphor Fill (SVG z kodi/tools/icons) → Android vector drawable ic_*.xml.

    python android/tools/svg_to_vector.py
"""
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, '..', '..', 'kodi', 'tools', 'icons')
OUT = os.path.join(HERE, '..', 'app', 'src', 'main', 'res', 'drawable')

for f in sorted(os.listdir(SRC)):
    if not f.endswith('.svg'):
        continue
    svg = open(os.path.join(SRC, f), encoding='utf-8').read()
    vb = re.search(r'viewBox="([\d.\s-]+)"', svg).group(1).split()
    paths = re.findall(r'<path[^>]*\sd="([^"]+)"', svg)
    body = ''.join('    <path android:fillColor="#FFFFFFFF" android:pathData="%s"/>\n' % d for d in paths)
    xml = ('<?xml version="1.0" encoding="utf-8"?>\n'
           '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n'
           '    android:viewportWidth="%s" android:viewportHeight="%s">\n%s</vector>\n') % (vb[2], vb[3], body)
    name = 'ic_' + f[:-4].replace('-', '_') + '.xml'
    open(os.path.join(OUT, name), 'w', encoding='utf-8').write(xml)
print('ikony hotové')
