# -*- coding: utf-8 -*-
"""Vstup pro vlastní obrazovky: RunScript(plugin.video.opensosactv[,pair|selftest])."""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'resources', 'lib'))

from osctv import windows  # noqa: E402

arg = sys.argv[1] if len(sys.argv) > 1 else ''

if arg == 'pair':
    from osctv.pairing import pair
    pair()
elif arg == 'selftest':
    from osctv.selftest import start
    start()
    windows.open_window(windows.Home)
elif arg == 'serial' and len(sys.argv) > 2:
    from osctv.catalog import Catalog
    windows.open_window(windows.Detail, catalog=Catalog(), item={'kind': 'serial', 'id': int(sys.argv[2]), 'title': ''}, partial=True)
else:
    windows.main()
