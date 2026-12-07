# -*- coding: utf-8 -*-
"""Sosáč a Streamuj API. Přepis src/api/*.ts, jen standardní knihovna.

Položky jsou slovníky se stejnými klíči jako modely webu (models.ts), takže
doporučování i UI mluví stejným jazykem na webu, ve Windows i v Kodi.
"""
import hashlib
import json
import re
import ssl
import time
import urllib.error
import urllib.parse
import urllib.request

AUTH_SALT = 'EWs5yVD4QF2sshGm22EWVa'
DEFAULT_SOSAC_DOMAIN = 'kodi-api.sosac.to'
DEFAULT_STREAMING_PROVIDER = 'www.streamuj.tv'
SETTINGS_URL = 'https://%s/settings' % DEFAULT_SOSAC_DOMAIN
CLIENT_VERSION = '19'
PAGE_SIZE = 40
FINISHED_RATIO = 0.8
PERSONAL_LISTS = ('queue', 'unfinished', 'finished')

STREAM_QUALITIES = ['UHD', 'FHD', 'HD', 'SD']
TITLE_PREFERENCE = ['cs', 'sk', 'en', 'us', 'uk']
ORIGINAL_PREFERENCE = ['en', 'us', 'uk']

GENRES = [
    'action', 'adventure', 'animation', 'biography', 'cartoons', 'comedy', 'crime',
    'disaster', 'documentary', 'drama', 'erotic', 'experimental', 'fairytales',
    'family', 'fantasy', 'history', 'horror', 'imax', 'krimi', 'music', 'mystery',
    'psychological', 'publicistic', 'realitytv', 'romance', 'sci-fi', 'sport',
    'talkshow', 'thriller', 'war', 'western',
]
GENRE_LABELS = {
    'action': 'Akční', 'adventure': 'Dobrodružné', 'animation': 'Animované', 'biography': 'Životopisné',
    'cartoons': 'Kreslené', 'comedy': 'Komedie', 'crime': 'Krimi', 'disaster': 'Katastrofické',
    'documentary': 'Dokumenty', 'drama': 'Drama', 'erotic': 'Erotické', 'experimental': 'Experimentální',
    'fairytales': 'Pohádky', 'family': 'Rodinné', 'fantasy': 'Fantasy', 'history': 'Historické',
    'horror': 'Horory', 'imax': 'IMAX', 'krimi': 'Kriminálky', 'music': 'Hudební', 'mystery': 'Mysteriózní',
    'psychological': 'Psychologické', 'publicistic': 'Publicistika', 'realitytv': 'Reality TV',
    'romance': 'Romantické', 'sci-fi': 'Sci-fi', 'sport': 'Sportovní', 'talkshow': 'Talk show',
    'thriller': 'Thrillery', 'war': 'Válečné', 'western': 'Westerny',
}
_GENRE_BY_LABEL = dict((v.lower(), k) for k, v in GENRE_LABELS.items())
_GENRE_ALIASES = {
    'akční': 'action', 'dobrodružný': 'adventure', 'animovaný': 'animation', 'životopisný': 'biography',
    'komedie': 'comedy', 'krimi': 'crime', 'dokumentární': 'documentary', 'horor': 'horror',
    'rodinný': 'family', 'historický': 'history', 'hudební': 'music', 'mysteriózní': 'mystery',
    'romantický': 'romance', 'thriller': 'thriller', 'válečný': 'war', 'western': 'western', 'pohádka': 'fairytales',
}


def genre_slug(name):
    """Český název žánru z API ("Krimi") → slug pro procházení ("crime")."""
    k = (name or '').strip().lower()
    if k in GENRE_LABELS:
        return k
    return _GENRE_BY_LABEL.get(k) or _GENRE_ALIASES.get(k)


class ApiError(Exception):
    def __init__(self, kind, message, status=None):
        Exception.__init__(self, message)
        self.kind = kind
        self.status = status


def md5(text):
    return hashlib.md5(text.encode('utf-8')).hexdigest()


def sosac_password_hash(username, password):
    """md5(md5("user:heslo") + sůl). Čisté heslo se nikde neukládá."""
    return md5(md5('%s:%s' % (username, password)) + AUTH_SALT)


def streamuj_password_hash(password):
    return md5(password)


def redact(url):
    return re.sub(r'(password|pass|login|username)=[^&]*', r'\1=***', url, flags=re.I)


_CTX = ssl.create_default_context()


def http(url, method='GET', body=None, content_type=None, timeout=20, raw=False):
    headers = {'User-Agent': 'OpenSosacTV-Kodi/1.0'}
    data = None
    if body is not None:
        data = body.encode('utf-8') if isinstance(body, str) else body
        if content_type:
            headers['Content-Type'] = content_type
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout, context=_CTX) as res:
            payload = res.read()
    except urllib.error.HTTPError as e:
        if e.code == 401:
            raise ApiError('unauthorized', 'Neplatné přihlašovací údaje k Sosáči', 401)
        raise ApiError('http', 'HTTP %s pro %s' % (e.code, redact(url)), e.code)
    except (urllib.error.URLError, OSError) as e:
        raise ApiError('network', 'Síťová chyba: %s' % e)
    if raw:
        return payload
    text = payload.decode('utf-8', 'replace').strip()
    return text


def http_json(url, **kw):
    text = http(url, **kw)
    try:
        return json.loads(text)
    except ValueError:
        raise ApiError('parse', 'Neplatný JSON z %s: %s' % (redact(url), text[:120]))


def build_url(base, path, params):
    q = urllib.parse.urlencode([(k, v) for k, v in params.items() if v is not None])
    return base + path + ('?' + q if q else '')


# ------------------------------------------------------------------ discovery

_HOST = re.compile(r'^[a-z0-9.-]+\.[a-z]{2,}$', re.I)


def parse_settings(raw, now=None):
    raw = raw or {}
    topic = None
    if raw.get('current_topic'):
        parts = raw['current_topic'].split('|')
        topic = {'en': parts[0], 'cs': parts[-1]}
    domain = raw.get('domain')
    provider = raw.get('streaming_provider')
    return {
        'sosacDomain': domain if isinstance(domain, str) and _HOST.match(domain) else DEFAULT_SOSAC_DOMAIN,
        'streamingProvider': provider if isinstance(provider, str) and _HOST.match(provider) else DEFAULT_STREAMING_PROVIDER,
        'currentTopic': topic,
        'fetchedAt': now if now is not None else time.time(),
    }


def discover_settings():
    try:
        return parse_settings(http_json(SETTINGS_URL, timeout=10))
    except ApiError:
        return parse_settings({}, 0)


# ------------------------------------------------------------------ normalize

def normalize_names(raw):
    out = {}
    if not isinstance(raw, dict):
        return out
    for key, value in raw.items():
        values = value if isinstance(value, list) else [value]
        values = [v for v in values if isinstance(v, str) and v]
        if values:
            out[key] = values
    return out


def pick_name(names, preference=TITLE_PREFERENCE):
    for key in preference:
        v = names.get(key)
        if v:
            return v[0]
    for v in names.values():
        return v[0]
    return None


def secure_url(url):
    v = url[0] if isinstance(url, list) and url else url
    if not v or not isinstance(v, str):
        return None
    if re.search(r'/defaultni[a-z]*\.(jpg|png)$', v, re.I):
        return None
    return re.sub(r'^http://', 'https://', v, flags=re.I)


def parse_cz_date(raw):
    m = re.match(r'^(\d{1,2})\.(\d{1,2})\.(\d{4})$', (raw or '').strip())
    if not m:
        return None
    d, mo, y = m.groups()
    return '%s-%s-%s' % (y, mo.zfill(2), d.zfill(2))


def parse_language(raw):
    parts = raw.split('+')
    audio = parts[0] or raw
    sub = None
    if len(parts) > 1 and parts[1].endswith('tit'):
        sub = parts[1][:-3] or None
    return {'audio': audio, 'subtitles': sub, 'raw': raw}


def to_int(v):
    if v is None or v == '':
        return None
    try:
        return int(float(v))
    except (TypeError, ValueError):
        return None


def str_list(v):
    if isinstance(v, list):
        return [x for x in v if isinstance(x, str) and x]
    if isinstance(v, str) and v:
        return [v]
    return []


def watch_state(position, duration):
    pos = position if isinstance(position, (int, float)) else None
    progress = min(1.0, float(pos) / duration) if pos is not None and duration else 0.0
    return {'position': pos, 'duration': duration, 'progress': progress, 'finished': progress > FINISHED_RATIO}


def _ratings(raw):
    r = {}
    if raw.get('c'):
        r['csfd'] = raw['c']
    if raw.get('cp'):
        r['csfdVotes'] = raw['cp']
    if raw.get('m'):
        r['imdb'] = raw['m'] / 10.0
    if raw.get('mp'):
        r['imdbVotes'] = raw['mp']
    return r


def _base(raw, names):
    title = pick_name(names) or '#%s' % raw.get('_id')
    original = pick_name(names, ORIGINAL_PREFERENCE)
    duration = to_int(raw.get('dl'))
    age = raw.get('a')
    return {
        'id': raw.get('_id'),
        'title': title,
        'originalTitle': original if original and original != title else None,
        'year': to_int(raw.get('y')),
        'description': raw.get('p') or None,
        'poster': secure_url(raw.get('i')),
        'backdrop': secure_url(raw.get('b')),
        'quality': raw.get('q') or None,
        'languages': [parse_language(x) for x in (raw.get('d') or []) if isinstance(x, str)],
        'genres': str_list(raw.get('g')),
        'countries': str_list(raw.get('o')),
        'ratings': _ratings(raw),
        'ageRating': age if age and age != 99 else None,
        'duration': duration,
        'date': parse_cz_date(raw.get('r')),
        'audioFormat': raw.get('e') or None,
        'watch': watch_state(raw.get('w'), duration),
    }


def normalize_movie(raw):
    item = _base(raw, normalize_names(raw.get('n')))
    item.update({
        'kind': 'movie',
        'streamId': raw.get('l') or None,
        'directors': str_list(raw.get('s')),
        'writers': str_list(raw.get('h')),
        'cast': str_list(raw.get('f')),
    })
    return item


def normalize_serial(raw):
    item = _base(raw, normalize_names(raw.get('n')))
    item.update({
        'kind': 'serial',
        'seasonCount': to_int(raw.get('z')),
        'episodeCount': to_int(raw.get('v')),
        'directors': str_list(raw.get('s')),
        'writers': str_list(raw.get('h')),
        'cast': str_list(raw.get('f')),
    })
    return item


def format_episode_code(season, episode):
    return 'S%02dE%02d' % (season or 0, episode or 0)


def normalize_episode(raw, serial_id=None, serial_title=None):
    separate = 'ne' in raw
    serial_names = normalize_names(raw.get('n')) if separate else {}
    episode_names = normalize_names(raw.get('ne') if separate else raw.get('n'))
    s_title = pick_name(serial_names) or serial_title
    season = to_int(raw.get('s')) or 0
    episode = to_int(raw.get('ep')) or 0
    ep_title = pick_name(episode_names) or 'Epizoda %d' % episode
    item = _base(raw, serial_names if separate else episode_names)
    item.update({
        'kind': 'episode',
        'title': '%s %s' % (s_title, format_episode_code(season, episode)) if s_title else ep_title,
        'streamId': raw.get('l') or None,
        'season': season,
        'episode': episode,
        'episodeTitle': ep_title,
        'serialTitle': s_title,
        'serialId': to_int(raw.get('id')) or serial_id,
        'thumbnail': secure_url(raw.get('ie')) or (None if separate else item['poster']),
        'directors': [], 'writers': [], 'cast': [],
    })
    return item


def normalize_serial_detail(serial_id, raw, serial_title=None):
    seasons = []
    for season_key, eps in (raw or {}).items():
        try:
            number = int(season_key)
        except ValueError:
            continue
        episodes = []
        for ep_key, ep in (eps or {}).items():
            ep = dict(ep)
            ep.setdefault('s', number)
            if ep.get('ep') is None:
                ep['ep'] = to_int(ep_key)
            episodes.append(normalize_episode(ep, serial_id, serial_title))
        episodes.sort(key=lambda e: e['episode'])
        seasons.append({'number': number, 'episodes': episodes})
    seasons.sort(key=lambda s: s['number'])
    return seasons


def find_continue_episode(seasons):
    """První rozkoukaná, jinak první po posledním dokoukaném dílu."""
    eps = [e for s in seasons for e in s['episodes']]
    for e in eps:
        if (e['watch']['position'] or 0) > 0 and not e['watch']['finished']:
            return e
    last = -1
    for i, e in enumerate(eps):
        if e['watch']['finished']:
            last = i
    if last + 1 < len(eps):
        return eps[last + 1]
    return eps[0] if eps else None


def find_next_episode(seasons, current):
    eps = [e for s in seasons for e in s['episodes']]
    for i, e in enumerate(eps):
        if e['season'] == current['season'] and e['episode'] == current['episode']:
            return eps[i + 1] if i + 1 < len(eps) else None
    return None


def resume_position(item):
    pos = item['watch']['position'] or 0
    dur = item.get('duration') or 0
    if pos < 10 or (dur and pos > dur - 60):
        return 0
    return pos


# ------------------------------------------------------------------ Sosáč

class SosacClient(object):
    def __init__(self, domain=DEFAULT_SOSAC_DOMAIN, username=None, password_hash=None, page_size=PAGE_SIZE):
        self.domain = domain
        self.username = username or None
        self.password_hash = password_hash or None
        self.page_size = page_size

    @property
    def is_authenticated(self):
        return bool(self.username and self.password_hash)

    def url(self, path, params=None):
        p = dict(params or {})
        if self.is_authenticated:
            p['username'] = self.username
            p['password'] = self.password_hash
        return build_url('https://%s/' % self.domain, path, p)

    def _require_auth(self, what):
        if not self.is_authenticated:
            raise ApiError('unauthorized', '%s vyžaduje přihlášení k Sosáči' % what)

    def _page(self, path, params, page, mapper):
        p = dict(params)
        p.update({'pocet': self.page_size, 'stranka': page})
        raw = http_json(self.url(path, p))
        items = raw if isinstance(raw, list) else list((raw or {}).values())
        return {'items': [mapper(x) for x in items if isinstance(x, dict)], 'page': page,
                'hasMore': len(items) >= self.page_size}

    # filmy
    def movie_list(self, kind, page=1):
        if kind in PERSONAL_LISTS:
            self._require_auth('Seznam "%s"' % kind)
        return self._page('movies/lists/%s' % kind, {}, page, normalize_movie)

    def movie_genre(self, genre, page=1):
        return self._page('movies/lists/by-genre', {'g': genre}, page, normalize_movie)

    def movie_search(self, query, page=1):
        return self._page('movies/simple-search', {'q': query}, page, normalize_movie)

    def movie(self, movie_id):
        return normalize_movie(http_json(self.url('movies/%s' % movie_id)))

    # seriály
    def serial_list(self, kind, page=1):
        if kind in PERSONAL_LISTS:
            self._require_auth('Seznam "%s"' % kind)
        return self._page('serials/lists/%s' % kind, {}, page, normalize_serial)

    def serial_genre(self, genre, page=1):
        return self._page('serials/lists/by-genre', {'g': genre}, page, normalize_serial)

    def serial_search(self, query, page=1):
        return self._page('serials/simple-search', {'q': query}, page, normalize_serial)

    def serial_episodes(self, serial_id, serial_title=None):
        return normalize_serial_detail(serial_id, http_json(self.url('serials/%s' % serial_id)), serial_title)

    def serial_overview(self, serial_id):
        """Metadata seriálu přes jeho první epizodu (API nemá endpoint pro seriál)."""
        raw_detail = http_json(self.url('serials/%s' % serial_id))
        first = None
        for eps in (raw_detail or {}).values():
            for ep in (eps or {}).values():
                first = ep.get('_id')
                break
            break
        if first is None:
            raise ApiError('http', 'Seriál %s nemá žádné epizody' % serial_id)
        raw = http_json(self.url('episodes/%s' % first))
        for k in ('ne', 'ie', 's', 'ep', 'id', 'l', 'w', 'dl'):
            raw.pop(k, None)
        raw['_id'] = serial_id
        serial = normalize_serial(raw)
        return serial, normalize_serial_detail(serial_id, raw_detail, serial['title'])

    # epizody
    def episode_list(self, kind, page=1):
        return self._page('episodes/lists/%s' % kind, {}, page, normalize_episode)

    def episode(self, episode_id):
        return normalize_episode(http_json(self.url('episodes/%s' % episode_id)))

    # zápisy
    def save_watching_time(self, kind, item_id, seconds):
        self._require_auth('Ukládání pozice')
        media = 'movies' if kind == 'movie' else 'episodes'
        body = json.dumps({'time': max(0, int(round(seconds)))})
        http(self.url('%s/%s/watching-time' % (media, item_id), {'d': CLIENT_VERSION}), method='POST',
             body=body, content_type='application/json')

    def set_queued(self, kind, item_id, queued):
        self._require_auth('Fronta')
        media = 'movies' if kind == 'movie' else 'serials'
        http(self.url('%s/%s/%s' % (media, item_id, 'into-queue' if queued else 'off-queue')), method='POST', body='')

    def queue_ids(self, kind):
        lst = self.movie_list('queue') if kind == 'movie' else self.serial_list('queue')
        return set(i['id'] for i in lst['items'])

    def verify(self):
        self._require_auth('Ověření')
        http_json(self.url('movies/lists/queue', {'pocet': 1, 'stranka': 1}))


# ------------------------------------------------------------------ Streamuj

class StreamujClient(object):
    def __init__(self, provider=DEFAULT_STREAMING_PROVIDER, username=None, password_hash=None, location=1):
        self.provider = provider
        self.username = username or None
        self.password_hash = password_hash or None
        self.location = location

    def api_url(self, params):
        return build_url('https://%s/' % self.provider, 'json_api_player.php', params)

    def check_user(self):
        if not (self.username and self.password_hash):
            return {'valid': False, 'vip': False, 'resultCode': 0, 'message': 'Chybí účet Streamuj'}
        raw = http_json(self.api_url({'action': 'check-user', 'login': self.username,
                                      'password': self.password_hash, 'passwordinmd5': 1}))
        result = to_int(raw.get('result')) or 0
        msg = raw.get('errormessage')
        return {'valid': result in (1, 2), 'vip': result == 2, 'resultCode': result,
                'expiration': raw.get('expiration'), 'message': msg if isinstance(msg, str) and msg else None}

    def stream_options(self, stream_id):
        raw = http_json(self.api_url({
            'action': 'get-video-links', 'd': CLIENT_VERSION, 'link': stream_id,
            'login': self.username, 'password': self.password_hash, 'location': self.location,
        }))
        opts = parse_stream_options(raw)
        if not self.username and opts['variants'] and not opts['warning']:
            opts['warning'] = 'Bez účtu Streamuj se přehraje jen ukázka.'
        return opts

    def resolve(self, variant):
        text = http(variant['resolveUrl'])
        if not re.match(r'^https?://', text, re.I):
            raise ApiError('parse', 'Streamuj nevrátil adresu videa: %s' % text[:160])
        return text


def parse_stream_options(raw):
    variants, subtitles = [], []
    for language, entries in ((raw or {}).get('URL') or {}).items():
        for key, value in (entries or {}).items():
            if key == 'subtitles':
                if isinstance(value, dict):
                    for label, url in value.items():
                        if isinstance(url, str):
                            subtitles.append({'language': language, 'label': label, 'url': url})
                continue
            if isinstance(value, str) and value:
                variants.append({'language': language, 'quality': key, 'resolveUrl': value})
    msg = (raw or {}).get('errormessage')
    msg = msg if isinstance(msg, str) and msg else None
    if not variants and not msg:
        msg = 'Pro tento titul nejsou dostupné žádné streamy.'
    return {'variants': variants, 'subtitles': subtitles, 'warning': msg}


def pick_variant(variants, languages=('CZ', 'SK', 'EN'), quality='FHD'):
    """Jazyk podle priority, v něm přesná kvalita, pak nejbližší horší, pak lepší."""
    if not variants:
        return None
    target = STREAM_QUALITIES.index(quality) if quality in STREAM_QUALITIES else 1

    def rank(q):
        if q not in STREAM_QUALITIES:
            return 1000
        i = STREAM_QUALITIES.index(q)
        return i - target if i >= target else 100 + (target - i)

    langs = [l.upper() for l in languages]
    for v in variants:
        if v['language'] not in langs:
            langs.append(v['language'])
    for lang in langs:
        cands = [v for v in variants if v['language'] == lang]
        if cands:
            return sorted(cands, key=lambda v: rank(v['quality']))[0]
    return variants[0]


def pick_subtitle(options, variant, primary='CZ'):
    """Titulky jen když zvuk není v hlavním jazyce."""
    if not primary or variant['language'] == primary.upper():
        return None
    pool = [s for s in options['subtitles'] if s['language'] == variant['language']] or options['subtitles']
    want = primary.lower()
    for s in pool:
        label = s['label'].lower()
        if want in label or label.startswith('cz'):
            return s
    return pool[0] if pool else None


def normalize_position(position, duration):
    pos = max(0, int(position))
    if duration and pos >= duration - 60:
        return int(duration)
    return pos
