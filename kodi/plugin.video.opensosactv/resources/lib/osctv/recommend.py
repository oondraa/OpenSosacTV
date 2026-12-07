# -*- coding: utf-8 -*-
"""Doporučování. Přepis src/lib/recommend.ts, stejné váhy i pořadí.

Vkus = co uživatel dokoukal (váha 1), chce vidět (0.8) a rozkoukal (0.6).
Skóre = shoda s vkusem + hodnocení vyrovnané počtem hlasů + čerstvost.
"""
import math
import time
import datetime


def _key(s):
    return (s or '').strip().lower()


def _normalize(m):
    top = max(list(m.values()) + [0])
    if top > 0:
        for k in m:
            m[k] = m[k] / top


def build_taste(signals):
    taste = {'genres': {}, 'people': {}, 'countries': {}, 'size': 0}
    seen = set()
    for sig in signals:
        item, w = sig['item'], sig['weight']
        ident = '%s:%s' % (item['kind'], item['id'])
        if ident in seen:
            continue
        seen.add(ident)
        taste['size'] += 1
        g = w / math.sqrt(len(item['genres'])) if item['genres'] else 0
        for genre in item['genres']:
            taste['genres'][_key(genre)] = taste['genres'].get(_key(genre), 0) + g
        for p in list(item.get('directors') or []) + list(item.get('cast') or [])[:5]:
            taste['people'][_key(p)] = taste['people'].get(_key(p), 0) + w
        for c in item.get('countries') or []:
            taste['countries'][_key(c)] = taste['countries'].get(_key(c), 0) + w * 0.5
    for k in ('genres', 'people', 'countries'):
        _normalize(taste[k])
    return taste


def quality_score(item):
    prior, m = 0.6, 400
    r = item.get('ratings') or {}
    parts = []
    if r.get('csfd'):
        parts.append((r['csfd'] / 100.0, r.get('csfdVotes') or m))
    if r.get('imdb'):
        parts.append((r['imdb'] / 10.0, r.get('imdbVotes') or m))
    if not parts:
        return prior
    scores = [(v * x + m * prior) / (v + m) for x, v in parts]
    return sum(scores) / len(scores)


def freshness_score(item, now=None):
    now = now or time.time()
    year = datetime.datetime.fromtimestamp(now).year
    age = max(0, year - item['year']) if item.get('year') else 6
    if item.get('date'):
        try:
            added = time.mktime(datetime.datetime.strptime(item['date'], '%Y-%m-%d').timetuple())
            age = min(age, max(0, (now - added) / (365 * 86400.0)))
        except ValueError:
            pass
    return 1.0 / (1 + age / 3.0)


def _affinity(item, taste):
    hits = sorted(((g, taste['genres'].get(_key(g), 0)) for g in item['genres']), key=lambda x: -x[1])
    top = hits[:2]
    genre = sum(v for _, v in top) / max(2, len(top)) if top else 0
    people = 0
    for p in list(item.get('directors') or []) + list(item.get('cast') or [])[:8]:
        people = max(people, taste['people'].get(_key(p), 0))
    country = 0
    for c in item.get('countries') or []:
        country = max(country, taste['countries'].get(_key(c), 0))
    return {'value': min(1, genre * 0.75 + people * 0.2 + country * 0.05),
            'genres': [g for g, v in hits if v >= 0.35], 'people': people}


def _reason(item, aff, quality, fresh, signals):
    if aff['people'] >= 0.5:
        for p in list(item.get('directors') or []) + list(item.get('cast') or []):
            if any(p in (s['item'].get('directors') or []) or p in (s['item'].get('cast') or []) for s in signals):
                return ('Režie: %s' % p) if p in (item.get('directors') or []) else ('Hraje %s' % p)
    if aff['genres']:
        likes = [s for s in signals if s['item']['id'] != item['id'] and any(g in aff['genres'] for g in s['item']['genres'])]
        likes.sort(key=lambda s: -s['weight'])
        genres = ' a '.join(aff['genres'][:2])
        return '%s, jako %s' % (genres, likes[0]['item']['title']) if likes else genres
    if fresh > 0.7 and quality > 0.7:
        return 'Vysoce hodnocená novinka'
    if quality > 0.78:
        return 'Vysoké hodnocení'
    if fresh > 0.7:
        return 'Novinka'
    return ', '.join(item['genres'][:2])


def recommend(candidates, taste, signals, exclude=None, limit=30, now=None, min_quality=0.5):
    exclude = exclude or set()
    personal = taste['size'] > 0
    trust = min(1.0, 0.4 + taste['size'] / 20.0) if personal else 0.0
    w_taste, w_quality, w_fresh = 0.55 * trust, 0.3 + 0.35 * (1 - trust), 0.15 + 0.2 * (1 - trust)
    out = {}
    order = []
    for item in candidates:
        ident = '%s:%s' % (item['kind'], item['id'])
        if ident in exclude or ident in out:
            continue
        quality = quality_score(item)
        if quality < min_quality:
            continue
        fresh = freshness_score(item, now)
        aff = _affinity(item, taste) if personal else {'value': 0, 'genres': [], 'people': 0}
        score = w_taste * aff['value'] + w_quality * quality + w_fresh * fresh
        out[ident] = {'item': item, 'score': score, 'reason': _reason(item, aff, quality, fresh, signals)}
        order.append(ident)
    ranked = sorted((out[i] for i in order), key=lambda r: -r['score'])
    return _diversify(ranked, limit)


def _diversify(ranked, limit):
    used = {}
    adjusted = []
    for r in ranked:
        g = _key(r['item']['genres'][0] if r['item']['genres'] else '')
        n = used.get(g, 0)
        used[g] = n + 1
        adjusted.append((r['score'] * (0.94 ** n), r))
    adjusted.sort(key=lambda x: -x[0])
    return [r for _, r in adjusted[:limit]]


def top_genres(taste, n=3):
    return [g for g, _ in sorted(taste['genres'].items(), key=lambda x: -x[1])[:n]]
