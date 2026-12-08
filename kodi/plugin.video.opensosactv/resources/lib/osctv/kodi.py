# -*- coding: utf-8 -*-
"""Lepidlo mezi API a Kodi: nastavení, cache na disku, ListItem."""
import hashlib
import json
import os
import time

import xbmc
import xbmcaddon
import xbmcgui
import xbmcvfs

from . import api

ADDON_ID = 'plugin.video.opensosactv'


def addon():
    return xbmcaddon.Addon(ADDON_ID)


def setting(key, default=''):
    v = addon().getSetting(key)
    return v if v != '' else default


def set_setting(key, value):
    addon().setSetting(key, '' if value is None else str(value))


def log(msg, level=xbmc.LOGINFO):
    xbmc.log('[OpenSosacTV] %s' % msg, level)


def notify(msg, title='OpenSosacTV', ms=4000):
    xbmcgui.Dialog().notification(title, msg, os.path.join(addon_path(), 'icon.png'), ms)


def addon_path():
    return addon().getAddonInfo('path')


def profile_dir():
    p = xbmcvfs.translatePath(addon().getAddonInfo('profile'))
    if not os.path.isdir(p):
        os.makedirs(p)
    return p


# ------------------------------------------------------------------ cache

def _cache_file(key):
    d = os.path.join(profile_dir(), 'cache')
    if not os.path.isdir(d):
        os.makedirs(d)
    return os.path.join(d, hashlib.md5(key.encode('utf-8')).hexdigest() + '.json')


def cached(key, ttl, fn):
    """Výsledek fn() z disku, pokud je mladší než ttl sekund. Při chybě API vrátí starý."""
    path = _cache_file(key)
    old = None
    try:
        with open(path, 'r', encoding='utf-8') as f:
            old = json.load(f)
        if time.time() - old['t'] < ttl:
            return old['v']
    except (IOError, OSError, ValueError, KeyError):
        old = None
    try:
        value = fn()
    except api.ApiError:
        if old is not None:
            return old['v']
        raise
    try:
        with open(path, 'w', encoding='utf-8') as f:
            json.dump({'t': time.time(), 'v': value}, f)
    except (IOError, OSError):
        pass
    return value


def clear_cache(personal_only=False):
    d = os.path.join(profile_dir(), 'cache')
    if os.path.isdir(d):
        for name in os.listdir(d):
            try:
                os.remove(os.path.join(d, name))
            except OSError:
                pass


# ------------------------------------------------------------------ klienti

def clients():
    settings = cached('settings', 6 * 3600, api.discover_settings)
    sosac = api.SosacClient(settings['sosacDomain'], setting('sosac_user') or None, setting('sosac_hash') or None)
    streamuj = api.StreamujClient(settings['streamingProvider'], setting('streamuj_user') or None,
                                  setting('streamuj_hash') or None, int(setting('location', '0') or 0) + 1)
    return sosac, streamuj, settings


def is_logged_in():
    return bool(setting('sosac_user') and setting('sosac_hash'))


def stream_prefs():
    quality = ['UHD', 'FHD', 'HD', 'SD'][int(setting('quality', '1') or 1)]
    first = ['CZ', 'SK', 'EN'][int(setting('lang1', '0') or 0)]
    langs = [first] + [l for l in ('CZ', 'SK', 'EN') if l != first]
    return langs, quality


# ------------------------------------------------------------------ text

QUALITY_LABELS = {'uhd': '4K', 'fhd': 'Full HD', 'hd': 'HD', 'sd': 'SD', 'kinorip': 'Kino', 'tvrip': 'TV'}
LANG = {'cz': 'CZ', 'cs': 'CZ', 'sk': 'SK', 'en': 'EN'}


def plural(n, one, few, many):
    if n == 1:
        return one
    if 2 <= n <= 4:
        return few
    return many


def duration_label(seconds):
    if not seconds or seconds < 60:
        return ''
    m = int(round(seconds / 60.0))
    h = m // 60
    return '%d h %d min' % (h, m % 60) if h else '%d min' % m


def remaining_label(item):
    w = item['watch']
    if not w['position'] or not item.get('duration') or w['finished']:
        return ''
    left = duration_label(item['duration'] - w['position'])
    return 'zbývá %s' % left if left else ''


def language_label(t):
    a = LANG.get(t['audio'].lower(), t['audio'].upper())
    if t.get('subtitles'):
        return '%s + %s titulky' % (a, LANG.get(t['subtitles'].lower(), t['subtitles'].upper()))
    return '%s dabing' % a if a in ('CZ', 'SK') else '%s zvuk' % a


def score(item):
    r = item.get('ratings') or {}
    if r.get('csfd'):
        v = r['csfd']
        return '%d %%' % v, v
    if r.get('imdb'):
        return '%.1f' % r['imdb'], int(r['imdb'] * 10)
    return '', 0


def meta_line(item, seasons=None):
    """2026 · 2 h 41 min · 12+ · HD · CZ dabing (bez hodnocení, to má vlastní barvu)."""
    parts = []
    if item['kind'] == 'episode':
        parts.append(api.format_episode_code(item['season'], item['episode']))
    if item.get('year') and item['kind'] != 'episode':
        parts.append(str(item['year']))
    if item['kind'] == 'serial':
        n = item.get('seasonCount') or (len(seasons) if seasons else None)
        if n:
            parts.append('%d %s' % (n, plural(n, 'série', 'série', 'sérií')))
        eps = sum(len(s['episodes']) for s in seasons) if seasons else item.get('episodeCount')
        if eps:
            parts.append('%d %s' % (eps, plural(eps, 'epizoda', 'epizody', 'epizod')))
    else:
        d = duration_label(item.get('duration'))
        if d:
            parts.append(d)
    if item.get('ageRating') is not None:
        parts.append('%d+' % item['ageRating'])
    q = QUALITY_LABELS.get((item.get('quality') or '').lower())
    if q:
        parts.append(q)
    if item.get('languages'):
        parts.append(language_label(item['languages'][0]))
    return '   ·   '.join(parts)


# ------------------------------------------------------------------ ListItem

def list_item(item, reason=None, wide=False):
    """Položka pro seznamy v našich oknech. Vše, co XML ukazuje, je ve vlastnostech."""
    ep = item['kind'] == 'episode'
    label = (item.get('serialTitle') or item['title']) if ep else item['title']
    li = xbmcgui.ListItem(label, offscreen=True)
    thumb = (item.get('thumbnail') or item.get('backdrop') or item.get('poster')) if ep else (item.get('backdrop') or item.get('poster'))
    li.setArt({'poster': item.get('poster') or thumb or '', 'fanart': item.get('backdrop') or thumb or '',
               'thumb': thumb or '', 'landscape': thumb or ''})
    s_text, s_val = score(item)
    progress = 100 if item['watch']['finished'] else int(round(item['watch']['progress'] * 100))
    props = {
        'kind': item['kind'], 'id': str(item['id']),
        'title': label,
        'subtitle': '%s · %s' % (api.format_episode_code(item['season'], item['episode']), item['episodeTitle']) if ep else (item.get('originalTitle') or ''),
        'meta': meta_line(item),
        'score': s_text, 'score_tone': 'good' if s_val >= 70 else ('mid' if s_val >= 50 else 'low'),
        'plot': item.get('description') or '',
        'genres': ', '.join(item['genres'][:3]),
        'reason': reason or '',
        'progress': str(progress) if 1 <= progress < 100 else '',
        'seen': '1' if item['watch']['finished'] else '',
        'remaining': remaining_label(item),
        'duration': duration_label(item.get('duration')),
        'number': str(item['episode']) if ep else '',
        'eptitle': item['episodeTitle'] if ep else '',
    }
    for k, v in props.items():
        li.setProperty(k, v)
    resume = None
    if item['watch']['position'] and item.get('duration') and not item['watch']['finished']:
        resume = (float(item['watch']['position']), float(item['duration']))
    set_video_info(li, label, item.get('description') or '', resume)
    return li


def set_video_info(li, title, plot=None, resume=None):
    """Název, popis a pozice pro pokračování. Kodi 20+ má zápis přes InfoTagVideo,
    Kodi 19 Matrix ho nemá (jen čtení), tam platí setInfo a vlastnosti ResumeTime/TotalTime."""
    tag = li.getVideoInfoTag()
    if hasattr(tag, 'setTitle'):
        tag.setTitle(title)
        if plot is not None:
            tag.setPlot(plot)
        if resume:
            tag.setResumePoint(resume[0], resume[1])
        return
    info = {'title': title}
    if plot is not None:
        info['plot'] = plot
    li.setInfo('video', info)
    if resume:
        li.setProperty('ResumeTime', str(resume[0]))
        li.setProperty('TotalTime', str(resume[1]))
