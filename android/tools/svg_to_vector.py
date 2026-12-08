# -*- coding: utf-8 -*-
"""Ikony Phosphor (z node_modules/@phosphor-icons/react, stejné jako web) → Android ic_*.xml.

Web používá váhu Regular, jen Play a CheckCircle jsou Fill. Spustit z kořene:
    python android/tools/svg_to_vector.py
"""
import os
import re

HERE = os.path.dirname(os.path.abspath(__file__))
DEFS = os.path.join(HERE, '..', '..', 'node_modules', '@phosphor-icons', 'react', 'dist', 'defs')
OUT = os.path.join(HERE, '..', 'app', 'src', 'main', 'res', 'drawable')
FILL = {'play', 'check-circle'}


def pascal(name):
    return ''.join(p.capitalize() for p in name.split('-'))


for f in sorted(os.listdir(OUT)):
    if not (f.startswith('ic_') and f.endswith('.xml')):
        continue
    name = f[3:-4].replace('_', '-')
    src = os.path.join(DEFS, pascal(name) + '.es.js')
    if not os.path.exists(src):
        print('chybí', name)
        continue
    js = open(src, encoding='utf-8').read()
    weight = 'fill' if name in FILL else 'regular'
    block = re.search(r'\[\s*"%s",(.*?)\n  \]' % weight, js, re.S).group(1)
    paths = [d for d in re.findall(r'd: "([^"]+)"', block)]
    body = ''.join('    <path android:fillColor="#FFFFFFFF" android:pathData="%s"/>\n' % d for d in paths)
    xml = ('<?xml version="1.0" encoding="utf-8"?>\n'
           '<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp"\n'
           '    android:viewportWidth="256" android:viewportHeight="256">\n%s</vector>\n') % body
    open(os.path.join(OUT, f), 'w', encoding='utf-8', newline='\n').write(xml)
print('ikony hotové')
