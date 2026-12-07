# -*- coding: utf-8 -*-
"""Vstup z Videa → Doplňky a seznamy pro widgety.

Bez parametrů otevře vlastní obrazovky (RunScript) a seznam zavře, takže
uživatel rovnou vidí OpenSosacTV. Cesty pro widgety jiných skinů:
  plugin://plugin.video.opensosactv/?list=for-you | best-new | continue | queue
  plugin://plugin.video.opensosactv/?play=movie&id=156
"""
import os
import sys
import urllib.parse

sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), 'resources', 'lib'))

import xbmc  # noqa: E402
import xbmcplugin  # noqa: E402

from osctv import player  # noqa: E402
from osctv.catalog import Catalog, _items  # noqa: E402
from osctv.kodi import list_item  # noqa: E402

BASE = sys.argv[0]
HANDLE = int(sys.argv[1])
PARAMS = dict(urllib.parse.parse_qsl(sys.argv[2][1:]))


def widget(name):
    c = Catalog()
    if name in ('for-you', 'best-new'):
        reco = c.recommendations()
        rows = reco['forYou' if name == 'for-you' else 'bestNew']
        entries = [(r['item'], r['reason']) for r in rows]
    elif name == 'continue':
        entries = [(i, None) for i in _items(lambda: c.movies('unfinished')) + _items(lambda: c.serials('unfinished'))]
    elif name == 'queue':
        entries = [(i, None) for i in _items(lambda: c.movies('queue')) + _items(lambda: c.serials('queue'))]
    else:
        entries = []
    for item, reason in entries:
        li = list_item(item, reason)
        li.setProperty('IsPlayable', 'false')
        if item['kind'] == 'serial':
            xbmcplugin.addDirectoryItem(HANDLE, '%s?open=serial&id=%s' % (BASE, item['id']), li, False)
        else:
            xbmcplugin.addDirectoryItem(HANDLE, '%s?play=%s&id=%s' % (BASE, item['kind'], item['id']), li, False)
    xbmcplugin.setContent(HANDLE, 'movies')
    xbmcplugin.endOfDirectory(HANDLE, cacheToDisc=False)


if 'list' in PARAMS:
    widget(PARAMS['list'])
elif 'play' in PARAMS:
    c = Catalog()
    kind, item_id = PARAMS['play'], int(PARAMS['id'])
    item = c.sosac.movie(item_id) if kind == 'movie' else c.sosac.episode(item_id)
    player.play(c, item)
    # Skript musí žít, dokud běží sledování pozice (vlákno v player.py).
    monitor, p = xbmc.Monitor(), xbmc.Player()
    for _ in range(60):
        if p.isPlaying() or monitor.waitForAbort(0.5):
            break
    while p.isPlaying() and not monitor.waitForAbort(2):
        pass
    monitor.waitForAbort(2)
elif PARAMS.get('open') == 'serial':
    xbmc.executebuiltin('RunScript(plugin.video.opensosactv,serial,%s)' % int(PARAMS['id']))
else:
    xbmcplugin.endOfDirectory(HANDLE, succeeded=False)
    xbmc.executebuiltin('RunScript(plugin.video.opensosactv)')
