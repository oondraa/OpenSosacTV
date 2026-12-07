# -*- coding: utf-8 -*-
"""Data pro obrazovky: řady na Domů, doporučení, podobné tituly.

Stejné řady a stejná logika jako web (src/app/hooks/catalog.ts,
src/ui/recommendations.ts). Požadavky běží paralelně a ukládají se na disk.
"""
import datetime
from concurrent.futures import ThreadPoolExecutor

from . import api, recommend
from .kodi import cached, clients, is_logged_in, log

LIST_TTL = 10 * 60
PERSONAL_TTL = 2 * 60


def _items(fn):
    try:
        return fn()['items']
    except api.ApiError as e:
        log('seznam selhal: %s' % e)
        return []


def parallel(fns):
    with ThreadPoolExecutor(max_workers=8) as pool:
        return list(pool.map(lambda f: f(), fns))


class Catalog(object):
    def __init__(self):
        self.sosac, self.streamuj, self.settings = clients()
        self.logged_in = is_logged_in()
        self.user = self.sosac.username or 'anon'

    # ---- seznamy s cache

    def movies(self, kind, page=1):
        ttl = PERSONAL_TTL if kind in api.PERSONAL_LISTS else LIST_TTL
        return cached('%s:m:%s:%s' % (self.user, kind, page), ttl, lambda: self.sosac.movie_list(kind, page))

    def serials(self, kind, page=1):
        ttl = PERSONAL_TTL if kind in api.PERSONAL_LISTS else LIST_TTL
        return cached('%s:s:%s:%s' % (self.user, kind, page), ttl, lambda: self.sosac.serial_list(kind, page))

    def episodes(self, kind, page=1):
        return cached('%s:e:%s:%s' % (self.user, kind, page), LIST_TTL, lambda: self.sosac.episode_list(kind, page))

    def genre(self, media, genre, page=1):
        fn = self.sosac.movie_genre if media == 'movie' else self.sosac.serial_genre
        return cached('%s:%s:g:%s:%s' % (self.user, media, genre, page), LIST_TTL, lambda: fn(genre, page))

    def search(self, media, query):
        fn = self.sosac.movie_search if media == 'movie' else self.sosac.serial_search
        return fn(query)

    def movie(self, movie_id):
        return self.sosac.movie(movie_id)

    def serial(self, serial_id, known=None):
        if known:
            return known, self.sosac.serial_episodes(serial_id, known['title'])
        return self.sosac.serial_overview(serial_id)

    # ---- doporučení

    def history(self):
        if not self.logged_in:
            return {'finished': [], 'unfinished': [], 'queue': []}
        r = parallel([
            lambda: _items(lambda: self.movies('finished')), lambda: _items(lambda: self.serials('finished')),
            lambda: _items(lambda: self.movies('unfinished')), lambda: _items(lambda: self.serials('unfinished')),
            lambda: _items(lambda: self.movies('queue')), lambda: _items(lambda: self.serials('queue')),
        ])
        return {'finished': r[0] + r[1], 'unfinished': r[2] + r[3], 'queue': r[4] + r[5]}

    def recommendations(self, history=None):
        h = history or self.history()
        signals = [{'item': i, 'weight': 1.0} for i in h['finished']]
        signals += [{'item': i, 'weight': 0.6} for i in h['unfinished']]
        signals += [{'item': i, 'weight': 0.8} for i in h['queue']]
        exclude = set('%s:%s' % (i['kind'], i['id']) for i in h['finished'] + h['unfinished'] + h['queue'])
        taste = recommend.build_taste(signals)
        slugs = [s for s in (api.genre_slug(g) for g in recommend.top_genres(taste)) if s][:3]
        fns = [
            lambda: _items(lambda: self.movies('news-top-rated')), lambda: _items(lambda: self.movies('news-popular')),
            lambda: _items(lambda: self.movies('news-with-dubbing')), lambda: _items(lambda: self.movies('last-added')),
            lambda: _items(lambda: self.movies('top-rated')), lambda: _items(lambda: self.serials('news-top-rated')),
            lambda: _items(lambda: self.serials('news-popular')), lambda: _items(lambda: self.serials('top-rated')),
        ]
        for slug in slugs:
            fns.append(lambda s=slug: _items(lambda: self.genre('movie', s)))
            fns.append(lambda s=slug: _items(lambda: self.genre('serial', s)))
        pool = [i for chunk in parallel(fns) for i in chunk]
        for_you = recommend.recommend(pool, taste, signals, exclude=exclude, limit=30)
        shown = set('%s:%s' % (r['item']['kind'], r['item']['id']) for r in for_you[:12])
        year = datetime.date.today().year
        recent = [i for i in pool if i.get('year') and i['year'] >= year - 1]
        best_new = recommend.recommend(recent, recommend.build_taste([]), [], exclude=exclude | shown, limit=30, min_quality=0.62)
        return {'forYou': for_you, 'bestNew': best_new, 'personal': taste['size'] > 0}

    def similar(self, item):
        slug = next((s for s in (api.genre_slug(g) for g in item['genres']) if s), None)
        if not slug:
            return []
        pages = parallel([lambda: _items(lambda: self.genre(item['kind'], slug, 1)),
                          lambda: _items(lambda: self.genre(item['kind'], slug, 2))])
        signals = [{'item': item, 'weight': 1.0}]
        return recommend.recommend(pages[0] + pages[1], recommend.build_taste(signals), signals,
                                   exclude={'%s:%s' % (item['kind'], item['id'])}, limit=20, min_quality=0.45)

    # ---- Domů

    def home_rows(self):
        """Řady jako na webu. Každá: id, title, layout (poster|wide), action (play|detail), items, reasons."""
        topic = (self.settings.get('currentTopic') or {}).get('cs')
        jobs = []
        if self.logged_in:
            jobs += [
                ('continue-movies', 'Pokračovat ve sledování', 'wide', 'play', lambda: _items(lambda: self.movies('unfinished'))),
                ('continue-serials', 'Rozkoukané seriály', 'wide', 'detail', lambda: _items(lambda: self.serials('unfinished'))),
            ]
        jobs += [('reco', None, None, None, None)]
        jobs += [('new-episodes', 'Nové epizody', 'wide', 'play', lambda: _items(lambda: self.episodes('last-added')))]
        if self.logged_in:
            jobs += [('queue-movies', 'Chci vidět', 'poster', 'detail', lambda: _items(lambda: self.movies('queue')))]
        if topic:
            jobs += [('current-topic', topic, 'poster', 'detail', lambda: _items(lambda: self.movies('current-topic')))]
        jobs += [
            ('news-dubbing', 'Novinky s dabingem', 'poster', 'detail', lambda: _items(lambda: self.movies('news-with-dubbing'))),
            ('popular-movies', 'Populární filmy', 'poster', 'detail', lambda: _items(lambda: self.movies('popular'))),
            ('popular-serials', 'Populární seriály', 'poster', 'detail', lambda: _items(lambda: self.serials('popular'))),
            ('top-movies', 'Nejlépe hodnocené', 'poster', 'detail', lambda: _items(lambda: self.movies('top-rated'))),
        ]

        def run(job):
            if job[0] == 'reco':
                return self.recommendations()
            return job[4]()

        results = parallel([lambda j=j: run(j) for j in jobs])
        rows = []
        for job, res in zip(jobs, results):
            if job[0] == 'reco':
                rows.append({'id': 'for-you', 'title': 'Pro tebe' if res['personal'] else 'Doporučujeme', 'layout': 'poster',
                             'action': 'detail', 'items': [r['item'] for r in res['forYou']], 'reasons': [r['reason'] for r in res['forYou']]})
                rows.append({'id': 'best-new', 'title': 'Nejlépe hodnocené novinky', 'layout': 'poster', 'action': 'detail',
                             'items': [r['item'] for r in res['bestNew']], 'reasons': [r['reason'] for r in res['bestNew']]})
            else:
                rows.append({'id': job[0], 'title': job[1], 'layout': job[2], 'action': job[3], 'items': res, 'reasons': None})
        return [r for r in rows if r['items']]
