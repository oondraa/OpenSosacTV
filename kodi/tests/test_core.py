# -*- coding: utf-8 -*-
"""Stejné případy jako tests/recommend.test.ts a části tests/api.test.ts.

Spuštění:  python -m unittest discover -s kodi/tests
"""
import os
import sys
import time
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'plugin.video.opensosactv', 'resources', 'lib'))

from osctv import api, recommend as rec  # noqa: E402

NOW = time.mktime((2026, 12, 7, 0, 0, 0, 0, 0, -1))


def movie(i, **over):
    m = {'id': i, 'kind': 'movie', 'title': 'Film %d' % i, 'genres': [], 'countries': [], 'ratings': {},
         'watch': {'position': None, 'progress': 0, 'finished': False}, 'directors': [], 'writers': [], 'cast': [],
         'year': None, 'date': None}
    m.update(over)
    return m


class RecommendTest(unittest.TestCase):
    def test_taste_from_genres(self):
        taste = rec.build_taste([
            {'item': movie(1, genres=['Krimi', 'Drama']), 'weight': 1},
            {'item': movie(2, genres=['Krimi']), 'weight': 1},
            {'item': movie(3, genres=['Komedie']), 'weight': 0.6},
        ])
        self.assertEqual(rec.top_genres(taste, 1), ['krimi'])
        self.assertEqual(taste['size'], 3)

    def test_votes_matter(self):
        few = rec.quality_score(movie(1, ratings={'csfd': 95, 'csfdVotes': 12}))
        many = rec.quality_score(movie(2, ratings={'csfd': 85, 'csfdVotes': 20000}))
        self.assertGreater(many, few)

    def test_freshness(self):
        self.assertGreater(rec.freshness_score(movie(1, year=2026), NOW), rec.freshness_score(movie(2, year=2015), NOW))

    def test_taste_wins(self):
        signals = [{'item': movie(1, genres=['Krimi', 'Thriller'], title='Trýzeň'), 'weight': 1}]
        taste = rec.build_taste(signals)
        r = {'csfd': 75, 'csfdVotes': 5000}
        out = rec.recommend([movie(10, genres=['Komedie'], year=2026, ratings=r),
                             movie(11, genres=['Krimi', 'Thriller'], year=2026, ratings=r)], taste, signals, now=NOW)
        self.assertEqual(out[0]['item']['id'], 11)
        self.assertIn('jako Trýzeň', out[0]['reason'])

    def test_excludes_seen_and_weak(self):
        out = rec.recommend([movie(1, ratings={'csfd': 80, 'csfdVotes': 9000}),
                             movie(2, ratings={'csfd': 20, 'csfdVotes': 9000}),
                             movie(3, ratings={'csfd': 70})], rec.build_taste([]), [], exclude={'movie:1'}, now=NOW)
        self.assertEqual([r['item']['id'] for r in out], [3])

    def test_no_history(self):
        out = rec.recommend([movie(1, year=2010, ratings={'csfd': 70, 'csfdVotes': 5000}),
                             movie(2, year=2026, ratings={'csfd': 82, 'csfdVotes': 5000})], rec.build_taste([]), [], now=NOW)
        self.assertEqual(out[0]['item']['id'], 2)
        self.assertEqual(out[0]['reason'], 'Vysoce hodnocená novinka')


class ApiTest(unittest.TestCase):
    def test_hash(self):
        # Stejný výsledek jako hash.ts (md5(md5("user:heslo") + sůl)).
        inner = api.md5('user:heslo')
        self.assertEqual(api.sosac_password_hash('user', 'heslo'), api.md5(inner + api.AUTH_SALT))

    def test_language(self):
        self.assertEqual(api.parse_language('en+cztit'), {'audio': 'en', 'subtitles': 'cz', 'raw': 'en+cztit'})

    def test_pick_variant(self):
        vs = [{'language': 'EN', 'quality': 'FHD', 'resolveUrl': 'a'},
              {'language': 'CZ', 'quality': 'HD', 'resolveUrl': 'b'},
              {'language': 'CZ', 'quality': 'UHD', 'resolveUrl': 'c'}]
        self.assertEqual(api.pick_variant(vs)['resolveUrl'], 'b')

    def test_genre_slug(self):
        self.assertEqual(api.genre_slug('Krimi'), 'krimi')  # Sosáč má žánr krimi i crime, web volí stejně
        self.assertEqual(api.genre_slug('Akční'), 'action')

    def test_serial_detail(self):
        seasons = api.normalize_serial_detail(5, {'1': {'2': {'_id': 12, 'n': {'cs': 'Dva'}, 'w': 3000, 'dl': 3000},
                                                       '1': {'_id': 11, 'n': {'cs': 'Jedna'}}}})
        self.assertEqual([e['episode'] for e in seasons[0]['episodes']], [1, 2])
        self.assertEqual(api.find_continue_episode(seasons)['id'], 11)


@unittest.skipUnless(os.environ.get('OSCTV_LIVE'), 'živé API jen s OSCTV_LIVE=1')
class LiveTest(unittest.TestCase):
    def test_catalog(self):
        s = api.discover_settings()
        c = api.SosacClient(s['sosacDomain'])
        page = c.movie_list('news-top-rated')
        self.assertTrue(page['items'])
        m = c.movie(page['items'][0]['id'])
        self.assertTrue(m['title'])
        seasons = c.serial_episodes(6608)
        self.assertTrue(seasons and seasons[0]['episodes'])


if __name__ == '__main__':
    unittest.main()
