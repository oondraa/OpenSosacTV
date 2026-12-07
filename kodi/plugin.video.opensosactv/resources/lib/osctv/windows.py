# -*- coding: utf-8 -*-
"""Obrazovky: Domů, Detail, Mřížka (Filmy, Seriály, Můj seznam, Hledání).

Každé okno je xbmcgui.WindowXML z resources/skins/Default/1080i, takže
vypadá stejně v jakémkoliv skinu. Data se tahají ve vláknech, okno se
ukáže hned a obsah do něj dobíhá. Fokus sleduje vlákno, které podle
vybrané karty mění velký náhled nahoře (jako billboard na webu).
"""
import os
import threading

import xbmc
import xbmcgui

from . import api, player
from .catalog import Catalog
from .kodi import addon_path, clear_cache, is_logged_in, list_item, log, meta_line, notify, score, set_setting

BACK = (9, 10, 92)
UP, DOWN = 3, 4
CONTEXT = (117, 101)
XML_ARGS = ('Default', '1080i')

PRESETS = [('popular', 'Populární'), ('top-rated', 'Nejlépe hodnocené'), ('news-popular', 'Novinky'), ('last-added', 'Nově přidané')]
GENRE_ORDER = ['action', 'comedy', 'drama', 'thriller', 'sci-fi', 'crime', 'horror', 'animation', 'family',
               'fantasy', 'romance', 'documentary', 'adventure', 'war', 'history', 'mystery', 'krimi', 'western', 'fairytales']

TONE = {'good': 'FF46D369', 'mid': 'FFF5C518', 'low': 'FFEBEBF5'}


def colored_meta(item, seasons=None):
    """[COLOR]72 %[/COLOR] ČSFD   ·   2026   ·   2 h 41 min… (hodnocení barevně jako na webu)."""
    text, value = score(item)
    meta = meta_line(item, seasons)
    if not text:
        return meta
    tone = 'good' if value >= 70 else ('mid' if value >= 50 else 'low')
    src = 'ČSFD' if (item.get('ratings') or {}).get('csfd') else 'IMDb'
    head = '[COLOR %s][B]%s[/B][/COLOR] [COLOR 61EBEBF5]%s[/COLOR]' % (TONE[tone], text, src)
    return head + ('   ·   ' + meta if meta else '')


def run(fn, *args):
    def safe():
        try:
            fn(*args)
        except Exception:  # noqa: BLE001 - chyba ve vlákně by jinak zmizela beze stopy
            import traceback
            log('chyba ve vlákně %s: %s' % (getattr(fn, '__name__', fn), traceback.format_exc()), xbmc.LOGERROR)
            owner = getattr(fn, '__self__', None)
            if isinstance(owner, xbmcgui.Window):
                owner.setProperty('status', 'Něco se pokazilo. Zkus to znovu.')
    t = threading.Thread(target=safe)
    t.daemon = True
    t.start()
    return t


class Base(xbmcgui.WindowXML):
    def __init__(self, *args, **kwargs):
        xbmcgui.WindowXML.__init__(self)
        self.closing = False
        self.catalog = None
        self.started = False

    def onAction(self, action):
        if action.getId() in BACK:
            if not self.on_back():
                self.closing = True
                self.close()
        elif action.getId() in CONTEXT:
            item = self.focused_item()
            if item:
                context_menu(self, item)

    def focused_item(self):
        return None

    def on_back(self):
        """Vrátí True, když Zpět jen přesunulo fokus a okno má zůstat."""
        return False

    def prop(self, key, value):
        self.setProperty(key, '' if value is None else str(value))

    def watch_focus(self, handler, interval=0.12):
        """Vlákno: když se změní vybraná položka, zavolá handler(control_id, pozice)."""
        def loop():
            last = None
            monitor = xbmc.Monitor()
            while not self.closing and not monitor.abortRequested():
                try:
                    fid = self.getFocusId()
                    pos = self.getControl(fid).getSelectedPosition() if fid else -1
                except (RuntimeError, TypeError, AttributeError):
                    fid, pos = None, -1
                if (fid, pos) != last:
                    last = (fid, pos)
                    try:
                        handler(fid, pos)
                    except Exception as e:  # noqa: BLE001 - vlákno nesmí spadnout
                        log('focus: %s' % e, xbmc.LOGWARNING)
                monitor.waitForAbort(interval)
        run(loop)


def open_window(cls, **attrs):
    win = cls('osctv-%s.xml' % cls.XML, addon_path(), *XML_ARGS)
    for k, v in attrs.items():
        setattr(win, k, v)
    win.doModal()
    win.closing = True
    del win


def open_detail(catalog, item, focus_episode=None):
    if item['kind'] == 'episode':
        if item.get('serialId'):
            known = {'kind': 'serial', 'id': item['serialId'], 'title': item.get('serialTitle') or item['title'],
                     'backdrop': item.get('backdrop'), 'poster': item.get('poster')}
            open_window(Detail, catalog=catalog, item=known, partial=True, focus_episode=item['id'])
        else:
            player.play(catalog, item)
        return
    open_window(Detail, catalog=catalog, item=item, partial=item['kind'] == 'serial' and not item.get('genres'),
                focus_episode=focus_episode)


def context_menu(win, item):
    catalog = win.catalog
    options, actions = [], []
    if item['kind'] != 'serial':
        options.append('Přehrát od začátku')
        actions.append(lambda: player.play(catalog, item, from_start=True))
    if item['kind'] != 'episode':
        options.append('Detail')
        actions.append(lambda: open_detail(catalog, item))
    if catalog.logged_in and item['kind'] in ('movie', 'serial'):
        queued = item['id'] in catalog.sosac.queue_ids(item['kind'])
        options.append('Odebrat z Chci vidět' if queued else 'Přidat do Chci vidět')
        actions.append(lambda: toggle_queue(catalog, item, not queued))
    if catalog.logged_in and item['kind'] != 'serial' and item.get('duration'):
        options.append('Označit jako zhlédnuté')
        actions.append(lambda: mark_watched(catalog, item))
    if not options:
        return
    i = xbmcgui.Dialog().contextmenu(options)
    if i >= 0:
        actions[i]()


def toggle_queue(catalog, item, add):
    try:
        catalog.sosac.set_queued(item['kind'], item['id'], add)
        clear_cache()
        player.state['dirty'] = True
        notify('Přidáno do Chci vidět' if add else 'Odebráno z Chci vidět', ms=2500)
        return True
    except api.ApiError as e:
        notify(str(e))
        return False


def mark_watched(catalog, item):
    try:
        catalog.sosac.save_watching_time(item['kind'], item['id'], item['duration'])
        clear_cache()
        player.state['dirty'] = True
        notify('Označeno jako zhlédnuté', ms=2500)
    except api.ApiError as e:
        notify(str(e))


# ======================================================================= Domů

CUR = {'poster': 301, 'wide': 331}
NXT = {'poster': 302, 'wide': 332}
RAIL_ID = 50
RAIL_HOME = 1
RAIL = [('Hledat', 'magnifying-glass'), ('Domů', 'house'), ('Filmy', 'film-slate'),
        ('Seriály', 'television-simple'), ('Můj seznam', 'stack'), ('Profil', 'user')]


class Home(Base):
    """Jedna aktivní řada vždy na stejném místě, nahoru/dolů přepíná řady."""
    XML = 'home'

    def onInit(self):
        self.prop('icon', os.path.join(addon_path(), 'icon.png'))
        if not self.started:
            self.started = True
            rail = self.getControl(RAIL_ID)
            for name, icon in RAIL:
                li = xbmcgui.ListItem(name, offscreen=True)
                li.setArt({'icon': 'icons/%s.png' % icon})
                rail.addItem(li)
            rail.selectItem(RAIL_HOME)
            self.rows, self.cur, self.sel, self.cache = [], 0, {}, {}
            self.prop('status', 'Načítám…')
            run(self.load, True)
            self.watch_focus(self.on_focus)
        elif player.state['dirty']:
            player.state['dirty'] = False
            run(self.load, False)

    def load(self, first):
        self.catalog = Catalog()
        try:
            rows = self.catalog.home_rows()
        except api.ApiError as e:
            self.prop('status', 'Sosáč nejde načíst: %s' % e)
            return
        current = self.rows[self.cur]['id'] if self.rows and not first else None
        self.rows, self.cache = rows, {}
        if not first:
            # stejná řada a stejný titul jako před přehráváním
            self.cur = next((i for i, r in enumerate(rows) if r['id'] == current), 0)
        else:
            self.cur, self.sel = 0, {}
        self.prop('status', '' if rows else 'Nic k zobrazení. Zkontroluj připojení.')
        if rows:
            self.show_row(self.cur, focus=self.getFocusId() != RAIL_ID)

    def items_for(self, i):
        if i not in self.cache:
            row = self.rows[i]
            reasons = row.get('reasons') or [None] * len(row['items'])
            self.cache[i] = [list_item(it, reasons[n], row['layout'] == 'wide') for n, it in enumerate(row['items'])]
        return self.cache[i]

    def show_row(self, i, focus=True):
        row = self.rows[i]
        cid = CUR[row['layout']]
        other = 331 if cid == 301 else 301
        # Nejdřív naplnit a zaměřit novou řadu, až pak vyprázdnit starou,
        # jinak by Kodi mezitím poslalo fokus jinam.
        ctl = self.getControl(cid)
        ctl.reset()
        ctl.addItems(self.items_for(i))
        ctl.selectItem(min(self.sel.get(i, 0), len(row['items']) - 1))
        if focus:
            self.setFocusId(cid)
        self.getControl(other).reset()
        for nid in (302, 332):
            self.getControl(nid).reset()
        self.prop('row.cur', row['title'])
        if i + 1 < len(self.rows):
            nxt = self.rows[i + 1]
            self.getControl(NXT[nxt['layout']]).addItems(self.items_for(i + 1))
            self.prop('row.next', nxt['title'])
        else:
            self.prop('row.next', '')
        self.on_focus(cid, self.sel.get(i, 0))

    def onAction(self, action):
        aid = action.getId()
        fid = self.getFocusId()
        if fid in (301, 331) and aid in (UP, DOWN) and self.rows:
            step = -1 if aid == UP else 1
            target = self.cur + step
            if 0 <= target < len(self.rows):
                self.sel[self.cur] = self.getControl(fid).getSelectedPosition()
                self.cur = target
                self.show_row(target)
            return
        Base.onAction(self, action)

    def on_back(self):
        if self.getFocusId() == RAIL_ID:
            return False
        self.setFocusId(RAIL_ID)
        try:
            self.getControl(RAIL_ID).selectItem(RAIL_HOME)
        except (RuntimeError, TypeError):
            pass
        return True

    def focused_item(self):
        fid = self.getFocusId()
        if fid not in (301, 331) or not self.rows:
            return None
        pos = self.getControl(fid).getSelectedPosition()
        items = self.rows[self.cur]['items']
        return items[pos] if 0 <= pos < len(items) else None

    def on_focus(self, fid, pos):
        if fid not in (301, 331) or not self.rows or pos < 0:
            return
        row = self.rows[self.cur]
        if pos >= len(row['items']):
            return
        item = row['items'][pos]
        reasons = row.get('reasons')
        ep = item['kind'] == 'episode'
        self.prop('hero.fanart', item.get('backdrop') or item.get('thumbnail') or item.get('poster'))
        self.prop('hero.title', (item.get('serialTitle') or item['title']) if ep else item['title'])
        self.prop('hero.reason', (reasons[pos] if reasons else '') or (
            '%s · %s' % (api.format_episode_code(item['season'], item['episode']), item['episodeTitle']) if ep else ''))
        self.prop('hero.meta', colored_meta(item))
        self.prop('hero.genres', ', '.join(item['genres'][:3]))
        self.prop('hero.plot', item.get('description'))

    def onClick(self, cid):
        if not self.catalog:
            return
        if cid == RAIL_ID:
            self.rail(self.getControl(RAIL_ID).getSelectedPosition())
        elif cid in (301, 331):
            item = self.focused_item()
            if not item:
                return
            if self.rows[self.cur]['action'] == 'play' and item['kind'] != 'serial':
                player.play(self.catalog, item)
            else:
                open_detail(self.catalog, item)

    def rail(self, pos):
        if pos == 0:
            search(self.catalog)
        elif pos == 1:
            if self.rows:
                self.show_row(self.cur)
        elif pos == 2:
            open_window(Grid, catalog=self.catalog, mode=('browse', 'movie'))
        elif pos == 3:
            open_window(Grid, catalog=self.catalog, mode=('browse', 'serial'))
        elif pos == 4:
            if not self.catalog.logged_in:
                return self.ask_login()
            open_window(Grid, catalog=self.catalog, mode=('my', None))
        elif pos == 5:
            if profile_menu(self.catalog):
                run(self.load, True)

    def ask_login(self):
        if xbmcgui.Dialog().yesno('OpenSosacTV', 'Můj seznam potřebuje účet Sosáč. Přihlásit teď?'):
            from .pairing import pair
            if pair():
                run(self.load, True)


# ======================================================================= Detail

class Detail(Base):
    XML = 'detail'

    def onInit(self):
        if not self.started:
            self.started = True
            self.seasons = []
            self.season = None
            self.similar = []
            self.queued = False
            self.show_item(self.item)
            self.prop('status', '' if not getattr(self, 'partial', False) else 'Načítám…')
            run(self.load)
            self.watch_focus(self.on_focus)
        elif player.state['dirty']:
            player.state['dirty'] = False
            run(self.load)

    def load(self):
        c = self.catalog
        try:
            if self.item['kind'] == 'movie':
                self.item = c.movie(self.item['id'])
            else:
                serial, seasons = c.serial(self.item['id'], None if getattr(self, 'partial', False) else self.item)
                self.item, self.seasons = serial, seasons
        except api.ApiError as e:
            self.prop('status', str(e))
            return
        self.prop('status', '')
        if c.logged_in:
            try:
                self.queued = self.item['id'] in c.sosac.queue_ids(self.item['kind'])
            except api.ApiError:
                self.queued = False
        self.show_item(self.item)
        if self.item['kind'] == 'serial':
            self.show_seasons()
        run(self.load_similar)

    def load_similar(self):
        self.similar = [r['item'] for r in self.catalog.similar(self.item)]
        ctl = self.getControl(600)
        ctl.reset()
        ctl.addItems([list_item(i) for i in self.similar])
        self.prop('d.similartitle', 'Podobné tituly' if self.similar else '')

    def show_item(self, item):
        self.prop('d.fanart', item.get('backdrop') or item.get('poster'))
        self.prop('d.title', item['title'])
        self.prop('d.original', item.get('originalTitle'))
        self.prop('d.meta', colored_meta(item, self.seasons) if item.get('ratings') is not None else '')
        self.prop('d.plot', item.get('description'))
        facts = []
        if item.get('directors'):
            facts.append('[COLOR 61EBEBF5]Režie:[/COLOR] %s' % ', '.join(item['directors'][:3]))
        if item.get('cast'):
            facts.append('[COLOR 61EBEBF5]Hrají:[/COLOR] %s' % ', '.join(item['cast'][:5]))
        if item.get('genres'):
            facts.append('[COLOR 61EBEBF5]Žánry:[/COLOR] %s' % ', '.join(item['genres'][:4]))
        self.prop('d.facts', '[CR]'.join(facts))
        self.prop('d.kind', item['kind'])
        logged = self.catalog and self.catalog.logged_in
        self.prop('d.queue', ('V seznamu' if self.queued else 'Chci vidět') if logged else '')
        self.prop('d.queueicon', 'icons/check.png' if self.queued else 'icons/plus.png')
        if item['kind'] == 'movie' and item.get('watch'):
            resume = api.resume_position(item) > 0
            self.prop('d.play', 'Pokračovat' if resume else 'Přehrát')
            self.prop('d.resume', '1' if resume else '')
            from .kodi import remaining_label
            self.prop('d.note', remaining_label(item) or ('Zhlédnuto' if item['watch']['finished'] else ''))
        elif item['kind'] == 'serial':
            nxt = api.find_continue_episode(self.seasons) if self.seasons else None
            if nxt:
                started = (nxt['watch']['position'] or 0) > 0 or nxt['episode'] > 1 or nxt['season'] > self.seasons[0]['number']
                self.prop('d.play', '%s %s' % ('Pokračovat' if started else 'Přehrát', api.format_episode_code(nxt['season'], nxt['episode'])))
                from .kodi import remaining_label, duration_label
                self.prop('d.note', '%s · %s%s' % (api.format_episode_code(nxt['season'], nxt['episode']), nxt['episodeTitle'],
                                                   ' · ' + (remaining_label(nxt) or duration_label(nxt.get('duration'))) if nxt.get('duration') else ''))
            else:
                self.prop('d.play', 'Načítám epizody…')
            self.prop('d.resume', '')

    def show_seasons(self):
        nxt = api.find_continue_episode(self.seasons)
        focus_ep = getattr(self, 'focus_episode', None)
        target = None
        if focus_ep:
            for s in self.seasons:
                if any(e['id'] == focus_ep for e in s['episodes']):
                    target = s['number']
        self.season = self.season or target or (nxt['season'] if nxt else (self.seasons[0]['number'] if self.seasons else None))
        ctl = self.getControl(400)
        ctl.reset()
        items = []
        for s in self.seasons:
            li = xbmcgui.ListItem('%d. série' % s['number'], offscreen=True)
            li.select(s['number'] == self.season)
            items.append(li)
        ctl.addItems(items)
        for i, s in enumerate(self.seasons):
            if s['number'] == self.season:
                ctl.selectItem(i)
        self.show_episodes(focus_ep or (nxt['id'] if nxt else None))

    def episodes(self):
        for s in self.seasons:
            if s['number'] == self.season:
                return s['episodes']
        return []

    def show_episodes(self, select_id=None):
        from .kodi import plural, remaining_label
        eps = self.episodes()
        nxt = api.find_continue_episode(self.seasons)
        ctl = self.getControl(500)
        ctl.reset()
        items = []
        for e in eps:
            li = list_item(e)
            status = []
            if nxt and e['id'] == nxt['id']:
                status.append('[COLOR FFFF5A36]%s[/COLOR]' % ('Pokračovat' if e['watch']['position'] else 'Další na řadě'))
            if e['watch']['finished']:
                status.append('[COLOR FF46D369]Zhlédnuto[/COLOR]')
            left = remaining_label(e)
            if left:
                status.append(left)
            li.setProperty('status', '   '.join(status))
            desc = e.get('description')
            li.setProperty('plot', desc if desc and desc != self.item.get('description') else '')
            items.append(li)
        ctl.addItems(items)
        for i, e in enumerate(eps):
            if e['id'] == select_id:
                ctl.selectItem(i)
        n = len(eps)
        self.prop('d.epcount', '%s%d %s' % ('%d. série · ' % self.season if len(self.seasons) == 1 else '', n,
                                            plural(n, 'epizoda', 'epizody', 'epizod')) if n else '')

    def focused_item(self):
        fid = self.getFocusId()
        try:
            pos = self.getControl(fid).getSelectedPosition()
        except (RuntimeError, TypeError):
            return None
        if fid == 500:
            eps = self.episodes()
            return dict(eps[pos], serialTitle=self.item['title'], serialId=self.item['id']) if 0 <= pos < len(eps) else None
        if fid == 600:
            return self.similar[pos] if 0 <= pos < len(self.similar) else None
        return None

    def on_back(self):
        if self.getFocusId() in (301, 302, 303):
            return False
        self.setFocusId(301)
        return True

    def on_focus(self, fid, pos):
        # Při výběru série v pásu hned ukázat její epizody.
        if fid == 400 and 0 <= pos < len(self.seasons) and self.seasons[pos]['number'] != self.season:
            self.season = self.seasons[pos]['number']
            ctl = self.getControl(400)
            for i in range(ctl.size()):
                ctl.getListItem(i).select(i == pos)
            self.show_episodes()

    def onClick(self, cid):
        it = self.item
        if cid == 301:
            if it['kind'] == 'movie':
                player.play(self.catalog, it)
            elif self.seasons:
                nxt = api.find_continue_episode(self.seasons)
                if nxt:
                    player.play(self.catalog, dict(nxt, serialTitle=it['title'], serialId=it['id']), seasons=self.seasons)
        elif cid == 302:
            player.play(self.catalog, it, from_start=True)
        elif cid == 303:
            if toggle_queue(self.catalog, it, not self.queued):
                self.queued = not self.queued
                self.show_item(it)
        elif cid == 400:
            self.setFocusId(500)
        elif cid == 500:
            ep = self.focused_item()
            if ep:
                player.play(self.catalog, ep, seasons=self.seasons)
        elif cid == 600:
            item = self.focused_item()
            if item:
                open_detail(self.catalog, item)


# ======================================================================= Mřížka

class Grid(Base):
    XML = 'grid'

    def onInit(self):
        if self.started:
            if player.state['dirty']:
                player.state['dirty'] = False
                run(self.load_page, True)
            return
        self.started = True
        self.items, self.page, self.more, self.loading = [], 1, False, False
        kind, arg = self.mode
        if kind == 'browse':
            self.prop('g.title', 'Filmy' if arg == 'movie' else 'Seriály')
            self.filters = PRESETS + [('g:' + g, api.GENRE_LABELS[g]) for g in GENRE_ORDER]
        elif kind == 'my':
            self.prop('g.title', 'Můj seznam')
            self.filters = [('queue:movie', 'Chci vidět: filmy'), ('queue:serial', 'Chci vidět: seriály'),
                            ('unfinished:movie', 'Rozkoukané filmy'), ('unfinished:serial', 'Rozkoukané seriály'),
                            ('finished:movie', 'Dokoukané filmy'), ('finished:serial', 'Dokoukané seriály')]
        else:
            self.prop('g.title', 'Hledání: %s' % arg)
            self.filters = [('search:movie', 'Filmy'), ('search:serial', 'Seriály')]
        self.filter = 0
        chips = self.getControl(100)
        lis = []
        for i, (_, lbl) in enumerate(self.filters):
            li = xbmcgui.ListItem(lbl, offscreen=True)
            li.select(i == 0)
            lis.append(li)
        chips.addItems(lis)
        run(self.load_page, True)
        self.watch_focus(self.on_focus)

    def fetch(self, page):
        key, _ = self.filters[self.filter]
        c = self.catalog
        kind, arg = self.mode
        if kind == 'browse':
            if key.startswith('g:'):
                return c.genre(arg, key[2:], page)
            return c.movies(key, page) if arg == 'movie' else c.serials(key, page)
        what, media = key.split(':')
        if what == 'search':
            return c.search(media, arg) if page == 1 else {'items': [], 'hasMore': False}
        return c.movies(what, page) if media == 'movie' else c.serials(what, page)

    def load_page(self, reset):
        if self.loading:
            return
        self.loading = True
        try:
            page = 1 if reset else self.page + 1
            if reset:
                self.prop('status', 'Načítám…')
            try:
                res = self.fetch(page)
            except api.ApiError as e:
                self.prop('status', str(e))
                return
            ctl = self.getControl(500)
            if reset:
                ctl.reset()
                self.items = []
            queued = set()
            if self.catalog.logged_in and self.mode[0] == 'browse':
                try:
                    queued = self.catalog.sosac.queue_ids(self.mode[1])
                except api.ApiError:
                    pass
            new = res['items']
            lis = []
            for it in new:
                li = list_item(it)
                if it['id'] in queued:
                    li.setProperty('queued', '1')
                lis.append(li)
            ctl.addItems(lis)
            self.items += new
            self.page, self.more = page, res.get('hasMore')
            self.prop('status', '' if self.items else 'Nic tu není.')
            if reset and self.items and self.getFocusId() not in (100,):
                self.setFocusId(500)
        finally:
            self.loading = False

    def on_back(self):
        if self.getFocusId() == 500:
            self.setFocusId(100)
            return True
        return False

    def focused_item(self):
        if self.getFocusId() != 500:
            return None
        pos = self.getControl(500).getSelectedPosition()
        return self.items[pos] if 0 <= pos < len(self.items) else None

    def on_focus(self, fid, pos):
        if fid == 500 and 0 <= pos < len(self.items):
            it = self.items[pos]
            self.prop('g.fanart', it.get('backdrop') or it.get('poster'))
            if self.more and pos >= len(self.items) - 14 and not self.loading:
                run(self.load_page, False)

    def onClick(self, cid):
        if cid == 100:
            i = self.getControl(100).getSelectedPosition()
            if i != self.filter:
                self.filter = i
                chips = self.getControl(100)
                for j in range(chips.size()):
                    chips.getListItem(j).select(j == i)
                run(self.load_page, True)
            else:
                self.setFocusId(500)
        elif cid == 500:
            item = self.focused_item()
            if item:
                open_detail(self.catalog, item)


# ======================================================================= ostatní

def search(catalog):
    kb = xbmc.Keyboard('', 'Hledat film nebo seriál')
    kb.doModal()
    if kb.isConfirmed() and kb.getText().strip():
        open_window(Grid, catalog=catalog, mode=('search', kb.getText().strip()))


def profile_menu(catalog):
    from .kodi import setting, addon
    from .pairing import keyboard_login, pair
    d = xbmcgui.Dialog()
    if is_logged_in():
        stream = setting('streamuj_user')
        opts = ['Účet Sosáč: %s' % setting('sosac_user'),
                'Účet Streamuj: %s' % (stream or 'nepřipojen (jen ukázky)'),
                'Nastavení přehrávání', 'Odhlásit']
        i = d.select('Profil', opts)
        if i in (0, 1):
            return pair()
        if i == 2:
            addon().openSettings()
            return True
        if i == 3 and d.yesno('OpenSosacTV', 'Odhlásit z tohoto zařízení?'):
            for k in ('sosac_user', 'sosac_hash', 'streamuj_user', 'streamuj_hash'):
                set_setting(k, '')
            clear_cache()
            return True
        return False
    i = d.select('Přihlásit', ['Přes telefon (doporučeno)', 'Ovladačem', 'Nastavení přehrávání'])
    if i == 0:
        return pair()
    if i == 1:
        return keyboard_login()
    if i == 2:
        addon().openSettings()
    return False


def main():
    from .kodi import setting
    if not is_logged_in() and setting('asked_login') != 'true':
        set_setting('asked_login', 'true')
        if xbmcgui.Dialog().yesno('OpenSosacTV', 'Přihlásit se k účtu Sosáč?[CR]Bez účtu uvidíš katalog, ale ne svůj seznam a rozkoukané.',
                                  nolabel='Později', yeslabel='Přihlásit'):
            from .pairing import pair
            pair()
    open_window(Home)
