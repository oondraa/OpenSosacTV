# -*- coding: utf-8 -*-
"""Přehrávání: Streamuj → Kodi přehrávač, pozice na Sosáč, další díl.

Stejná pravidla jako web (playback.ts, progress.ts):
- pozice se ukládá každých 30 s a při konci,
- posledních 60 s se ukládá jako celá délka (= dokoukáno),
- seriál po konci nabídne další díl s odpočtem.
"""
import threading
import time

import xbmc
import xbmcgui

from . import api
from .kodi import addon_path, clear_cache, list_item, log, notify, set_video_info, setting, stream_prefs

SAVE_EVERY = 30
NEXTUP_AT = 25

# Okna se po návratu z přehrávače obnoví, když se něco změnilo.
state = {'dirty': False}


class NextUp(xbmcgui.WindowXMLDialog):
    def onInit(self):
        self.choice = None

    def onClick(self, cid):
        self.choice = 'play' if cid == 10 else 'close'
        self.close()

    def onAction(self, action):
        if action.getId() in (9, 10, 92, 216, 247, 257, 275):
            self.choice = 'close'
            self.close()


def _choose_variant(options):
    langs, quality = stream_prefs()
    if setting('choose_stream') == 'true' and len(options['variants']) > 1:
        labels = ['%s · %s' % (v['language'], v['quality']) for v in options['variants']]
        i = xbmcgui.Dialog().select('Zvuk a kvalita', labels)
        if i < 0:
            return None
        return options['variants'][i]
    return api.pick_variant(options['variants'], langs, quality)


def play(catalog, item, from_start=False, seasons=None):
    """Spustí film nebo epizodu. Vrací hned, sledování běží ve vlákně."""
    busy = xbmcgui.DialogProgress()
    busy.create('OpenSosacTV', 'Připravuji %s…' % (item.get('serialTitle') or item['title']))
    try:
        fresh = item
        if catalog.sosac.is_authenticated:
            try:
                fresh = catalog.sosac.movie(item['id']) if item['kind'] == 'movie' else catalog.sosac.episode(item['id'])
                if item['kind'] == 'episode':
                    fresh['serialTitle'] = fresh.get('serialTitle') or item.get('serialTitle')
                    fresh['serialId'] = fresh.get('serialId') or item.get('serialId')
            except api.ApiError:
                fresh = item
        stream_id = fresh.get('streamId') or item.get('streamId')
        if not stream_id:
            raise api.ApiError('stream', 'Titul nemá přiřazený stream')
        busy.update(40, 'Hledám stream…')
        options = catalog.streamuj.stream_options(stream_id)
        if not options['variants']:
            raise api.ApiError('stream', options['warning'] or 'Žádný dostupný stream')
        busy.close()
        variant = _choose_variant(options)
        if not variant:
            return
        url = catalog.streamuj.resolve(variant)
    except api.ApiError as e:
        busy.close()
        xbmcgui.Dialog().ok('OpenSosacTV', str(e))
        return
    finally:
        try:
            busy.close()
        except Exception:
            pass
    if options.get('warning'):
        notify(options['warning'], ms=6000)

    li = list_item(fresh)
    li.setPath(url)
    langs, _ = stream_prefs()
    if setting('auto_subs', 'true') == 'true':
        sub = api.pick_subtitle(options, variant, langs[0])
        if sub:
            li.setSubtitles([sub['url']])
    start = 0 if from_start else api.resume_position(fresh)
    title = fresh['title'] if fresh['kind'] == 'movie' else '%s · %s' % (fresh.get('serialTitle') or '', fresh['episodeTitle'])
    set_video_info(li, title)

    player = xbmc.Player()
    player.play(url, li)
    t = threading.Thread(target=_watch, args=(catalog, fresh, player, start, seasons))
    t.daemon = True
    t.start()


def _watch(catalog, item, player, start, seasons):
    monitor = xbmc.Monitor()
    # Počkat, až video opravdu běží.
    for _ in range(120):
        if player.isPlayingVideo() or monitor.abortRequested():
            break
        monitor.waitForAbort(0.25)
    if not player.isPlayingVideo():
        return
    if start > 0:
        monitor.waitForAbort(0.5)
        try:
            if player.getTime() < start - 5:
                player.seekTime(float(start))
        except RuntimeError:
            pass

    nxt = None
    if item['kind'] == 'episode':
        try:
            if not seasons and item.get('serialId'):
                seasons = catalog.sosac.serial_episodes(item['serialId'], item.get('serialTitle'))
            nxt = api.find_next_episode(seasons or [], item)
        except api.ApiError:
            nxt = None

    last_time, total, last_saved = 0.0, float(item.get('duration') or 0), time.time()
    shown = False
    while not monitor.abortRequested() and player.isPlayingVideo():
        try:
            last_time = player.getTime()
            total = player.getTotalTime() or total
        except RuntimeError:
            break
        if time.time() - last_saved >= SAVE_EVERY:
            _save(catalog, item, last_time, total)
            last_saved = time.time()
        if nxt and not shown and total and total - last_time <= NEXTUP_AT:
            shown = True
            if _nextup(nxt, total - last_time, player, monitor) == 'play':
                _save(catalog, item, total, total)
                nxt['serialTitle'] = nxt.get('serialTitle') or item.get('serialTitle')
                play(catalog, nxt, seasons=seasons)
                return
        monitor.waitForAbort(1)
    _save(catalog, item, last_time, total)
    state['dirty'] = True
    clear_cache()
    # Seriál bez "Další díl" dialogu (krátký konec): pustit další, pokud video doběhlo.
    if nxt and not shown and total and total - last_time <= 3:
        play(catalog, nxt, seasons=seasons)


def _save(catalog, item, position, total):
    if not catalog.sosac.is_authenticated or position <= 0:
        return
    try:
        catalog.sosac.save_watching_time(item['kind'], item['id'], api.normalize_position(position, total))
    except api.ApiError as e:
        log('pozice se neuložila: %s' % e)


def _nextup(nxt, remaining, player, monitor):
    dlg = NextUp('osctv-nextup.xml', addon_path(), 'Default', '1080i')
    dlg.setProperty('n.thumb', nxt.get('thumbnail') or '')
    dlg.setProperty('n.code', api.format_episode_code(nxt['season'], nxt['episode']))
    dlg.setProperty('n.title', nxt['episodeTitle'])
    dlg.choice = None
    dlg.show()
    end = time.time() + remaining
    try:
        while not monitor.abortRequested() and player.isPlayingVideo() and dlg.choice is None:
            left = int(end - time.time())
            dlg.setProperty('n.countdown', 'Další díl za %d s' % max(0, left))
            if left <= 0:
                dlg.choice = 'play'
                break
            monitor.waitForAbort(0.25)
    finally:
        dlg.close()
    return dlg.choice or ('play' if not player.isPlayingVideo() else 'close')
