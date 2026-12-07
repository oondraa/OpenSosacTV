# -*- coding: utf-8 -*-
"""Po startu Kodi: obnoví domény Sosáče a podle nastavení otevře OpenSosacTV."""
import os
import sys

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'resources', 'lib'))

import xbmc  # noqa: E402

from osctv import api  # noqa: E402
from osctv.kodi import cached, profile_dir, setting  # noqa: E402

monitor = xbmc.Monitor()

try:
    cached('settings', 0, api.discover_settings)
except api.ApiError:
    pass

marker = os.path.join(profile_dir(), 'selftest.run')
if os.path.exists(marker):
    os.remove(marker)
    monitor.waitForAbort(3)
    xbmc.executebuiltin('RunScript(plugin.video.opensosactv,selftest)')
elif setting('autostart') == 'true':
    # Počkat, až se načte domovská obrazovka skinu, jinak by ji Kodi přepsalo.
    monitor.waitForAbort(2)
    xbmc.executebuiltin('RunScript(plugin.video.opensosactv)')
