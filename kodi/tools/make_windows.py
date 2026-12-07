# -*- coding: utf-8 -*-
"""Vygeneruje XML okna doplňku (resources/skins/Default/1080i).

Navrženo pro ovladač (jako Netflix nebo Disney+ na TV):
- Domů: svislá lišta vlevo, velký náhled nahoře, jedna aktivní řada vždy na
  stejném místě a pod ní kus další. Nahoru/dolů přepíná řady (řeší Python),
  nic se neposouvá mimo obrazovku a fokus se nikdy neztratí.
- Každý směr šipky má pevný cíl (onup/ondown/onleft/onright s podmínkou).
- Detail: když jde fokus k epizodám nebo podobným, obsah vyjede nahoru.
- Všechny texty mají pevnou pozici a výšku, nic se nepřekrývá.

Okna doplňku nemůžou používat includes skinu, proto opakované kusy skládá
tenhle skript. Barvy odpovídají src/ui/styles/app.css, písma jsou z Estuary.

    python kodi/tools/make_windows.py
"""
import os

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'plugin.video.opensosactv', 'resources', 'skins', 'Default', '1080i')

# Barvy (AARRGGBB), viz :root v app.css
BG = 'FF050505'
INK = 'FFF5F5F7'
INK2 = 'B3EBEBF5'
INK3 = '73EBEBF5'
ACCENT = 'FFFF5A36'
GREEN = 'FF46D369'
GLASS = '29FFFFFF'
DARK = 'FF0A0A0A'

POSTER = dict(w=220, h=330, cell_w=248, cell_h=370)
WIDE = dict(w=420, h=236, cell_w=448, cell_h=370)
RAIL = 120          # šířka sbalené lišty
LEFT = 160          # levý okraj obsahu
RESUME = '!String.IsEmpty(Window.Property(d.resume))'
QUEUE = '!String.IsEmpty(Window.Property(d.queue))'
ROW_Y = 560         # aktivní řada na Domů (nadpis)


# ------------------------------------------------------------------ kousky

def img(left, top, w, h, texture, color=None, extra=''):
    c = ' colordiffuse="%s"' % color if color else ''
    return ('<control type="image"><left>%s</left><top>%s</top><width>%s</width><height>%s</height>'
            '<texture%s>%s</texture>%s</control>' % (left, top, w, h, c, texture, extra))


def label(left, top, w, h, text, font='font27', color=INK, extra='', align='left', aligny='top'):
    return ('<control type="label"><left>%s</left><top>%s</top><width>%s</width><height>%s</height>'
            '<font>%s</font><textcolor>%s</textcolor><align>%s</align><aligny>%s</aligny><label>%s</label>%s</control>'
            % (left, top, w, h, font, color, align, aligny, text, extra))


def textbox(left, top, w, h, text, font='font27', color=INK2, extra=''):
    return ('<control type="textbox"><left>%s</left><top>%s</top><width>%s</width><height>%s</height>'
            '<font>%s</font><textcolor>%s</textcolor><label>%s</label><autoscroll>false</autoscroll>%s</control>'
            % (left, top, w, h, font, color, text, extra))


def visible(cond):
    return '<visible>%s</visible>' % cond


def nav(**dirs):
    """onup/ondown/onleft/onright. Hodnota je id, akce, nebo seznam (podmínka, akce)."""
    out = ''
    for d, v in dirs.items():
        if isinstance(v, list):
            # Kodi spustí všechny akce s pravdivou podmínkou, proto platí jen první vyhovující.
            prev = []
            for cond, act in v:
                full = ' + '.join(['![%s]' % p for p in prev] + ([] if cond == 'true' else ['[%s]' % cond])) or 'true'
                out += '<on%s condition="%s">%s</on%s>' % (d, full, act, d)
                prev.append(cond)
        else:
            out += '<on%s>%s</on%s>' % (d, v, d)
    return out


def pill_button(cid, text, icon, width, extra='', icon_prop=None, navs=''):
    """Tlačítko jako na webu: bílé ve fokusu s tmavým textem, jinak sklo. Ikona vlevo."""
    focus = 'Control.HasFocus(%d)' % cid
    ic = icon_prop or 'icons/%s.png' % icon
    return (
        '<control type="group"><width>%d</width><height>80</height>%s'
        '<control type="button" id="%d"><left>0</left><top>0</top><width>%d</width><height>80</height>'
        '<label>%s</label><font>font30_title</font><textcolor>%s</textcolor><focusedcolor>%s</focusedcolor>'
        '<textoffsetx>88</textoffsetx><align>left</align><aligny>center</aligny>'
        '<texturefocus border="40" colordiffuse="%s">pill.png</texturefocus>'
        '<texturenofocus border="40" colordiffuse="%s">pill.png</texturenofocus>%s</control>'
        '%s%s'
        '<animation effect="zoom" start="100" end="105" center="auto" time="160" tween="cubic" reversible="true" '
        'condition="%s">Conditional</animation></control>'
        % (width, extra, cid, width, text, INK, DARK, INK, GLASS, navs,
           img(34, 22, 36, 36, ic, INK, visible('!' + focus)),
           img(34, 22, 36, 36, ic, DARK, visible(focus)), focus))


def poster_card(focused, list_id, caption=False):
    p = POSTER
    focus = 'Control.HasFocus(%d)' % list_id
    inner = (
        img(14, 20, p['w'], p['h'], 'mask_poster.png', '1FFFFFFF') +
        label(30, 34, p['w'] - 32, p['h'] - 40, '$INFO[ListItem.Label]', 'font27', INK3,
              '<wrapmultiline>true</wrapmultiline>', aligny='bottom') +
        '<control type="image"><left>14</left><top>20</top><width>%d</width><height>%d</height>'
        '<texture diffuse="mask_poster.png" background="true">$INFO[ListItem.Art(poster)]</texture>'
        '<aspectratio>scale</aspectratio><fadetime>160</fadetime></control>' % (p['w'], p['h']) +
        '<control type="progress"><left>28</left><top>%d</top><width>%d</width><height>6</height>'
        '<texturebg colordiffuse="66FFFFFF">bar.png</texturebg><midtexture colordiffuse="%s">bar.png</midtexture>'
        '<info>ListItem.PercentPlayed</info>%s</control>'
        % (20 + p['h'] - 20, p['w'] - 28, ACCENT, visible('Integer.IsGreater(ListItem.PercentPlayed,0)')) +
        img(p['w'] - 30, 32, 34, 34, 'pill.png', ACCENT, visible('!String.IsEmpty(ListItem.Property(queued))')) +
        img(p['w'] - 22, 40, 18, 18, 'icons/check.png', INK, visible('!String.IsEmpty(ListItem.Property(queued))'))
    )
    if not focused:
        return inner
    inner += img(14, 20, p['w'], p['h'], 'focus_poster.png', INK, visible(focus))
    if caption:
        inner += label(14, p['h'] + 26, p['w'], 34, '$INFO[ListItem.Label]', 'font25_title', INK, visible(focus))
    return ('<control type="group"><animation effect="zoom" start="100" end="108" center="%d,%d" time="200" tween="cubic" '
            'reversible="true" condition="%s">Conditional</animation>%s</control>'
            % (14 + p['w'] // 2, 20 + p['h'] // 2, focus, inner))


def wide_card(focused, list_id):
    p = WIDE
    focus = 'Control.HasFocus(%d)' % list_id
    inner = (
        img(14, 20, p['w'], p['h'], 'mask_wide.png', '1FFFFFFF') +
        '<control type="image"><left>14</left><top>20</top><width>%d</width><height>%d</height>'
        '<texture diffuse="mask_wide.png" background="true">$INFO[ListItem.Art(landscape)]</texture>'
        '<aspectratio>scale</aspectratio><fadetime>160</fadetime></control>' % (p['w'], p['h']) +
        img(14, 20 + p['h'] - 70, p['w'], 70, 'shade_bottom.png', 'B3000000') +
        '<control type="progress"><left>30</left><top>%d</top><width>%d</width><height>6</height>'
        '<texturebg colordiffuse="66FFFFFF">bar.png</texturebg><midtexture colordiffuse="%s">bar.png</midtexture>'
        '<info>ListItem.PercentPlayed</info>%s</control>'
        % (20 + p['h'] - 22, p['w'] - 32, ACCENT, visible('Integer.IsGreater(ListItem.PercentPlayed,0)')) +
        # pod kartou vždy název a díl, aby bylo jasné, co se pustí
        label(14, p['h'] + 30, p['w'], 38, '$INFO[ListItem.Label]', 'font30_title' if focused else 'font27', INK if focused else INK2) +
        label(14, p['h'] + 68, p['w'], 32, '$INFO[ListItem.Property(subtitle)]', 'font25_narrow', INK3)
    )
    if not focused:
        return inner
    inner += img(14, 20, p['w'], p['h'], 'focus_wide.png', INK, visible(focus))
    return ('<control type="group"><animation effect="zoom" start="100" end="105" center="%d,%d" time="200" tween="cubic" '
            'reversible="true" condition="%s">Conditional</animation>%s</control>'
            % (14 + p['w'] // 2, 20 + p['h'] // 2, focus, inner))


def hlist(cid, left, top, layout, navs='', extra='', width=None):
    """Vodorovný seznam karet. Fokus jezdí po řadě, seznam se posune až u okraje."""
    p = POSTER if layout == 'poster' else WIDE
    card = (lambda f: poster_card(f, cid)) if layout == 'poster' else (lambda f: wide_card(f, cid))
    return ('<control type="list" id="%d"><left>%d</left><top>%d</top><width>%d</width><height>%d</height>'
            '<orientation>horizontal</orientation><scrolltime tween="cubic" easing="out">240</scrolltime>'
            '<preloaditems>2</preloaditems>%s%s'
            '<itemlayout width="%d" height="%d">%s</itemlayout>'
            '<focusedlayout width="%d" height="%d">%s</focusedlayout></control>'
            % (cid, left - 14, top, width or (1920 - left + 14), p['cell_h'], navs, extra,
               p['cell_w'], p['cell_h'], card(False), p['cell_w'], p['cell_h'], card(True)))


def window(body, default, extra=''):
    return ('<?xml version="1.0" encoding="UTF-8"?>\n<window>'
            '<defaultcontrol always="true">%s</defaultcontrol>%s<controls>'
            '%s</controls></window>\n' % (default, extra, body))


def backdrop(prop, full=False):
    """Fanart vpravo nahoře a stíny jako .stage__shade na webu."""
    x, w = (0, 1920) if full else (520, 1400)
    return (img(0, 0, 1920, 1080, 'white.png', BG) +
            '<control type="image"><left>%d</left><top>0</top><width>%d</width><height>%d</height>'
            '<texture background="true">$INFO[Window.Property(%s)]</texture><aspectratio aligny="top">scale</aspectratio>'
            '<fadetime>400</fadetime>%s</control>' % (
                x, w, 1080 if full else 790, prop,
                '<animation effect="fade" end="35" time="0" condition="true">Conditional</animation>' if full else '') +
            img(x, 0, 1000, 1080, 'shade_left.png', BG) +
            img(0, 260 if not full else 0, 1920, 532 if not full else 1080, 'shade_bottom.png', BG))


def rail(next_focus):
    """Svislá lišta. Sbalená ukazuje ikony, ve fokusu se rozbalí s názvy (jako Netflix TV)."""
    open_ = 'Control.HasFocus(50)'
    item = lambda focused: (
        (img(28, 6, 64, 64, 'pill.png', INK, visible(open_)) if focused else '') +
        img(44, 22, 32, 32, '$INFO[ListItem.Icon]', DARK if focused else INK2,
            visible(open_) if focused else '') +
        (img(44, 22, 32, 32, '$INFO[ListItem.Icon]', INK2, visible('!' + open_)) if focused else '') +
        label(118, 0, 300, 76, '$INFO[ListItem.Label]', 'font30_title' if focused else 'font27',
              INK if focused else INK2, visible(open_), aligny='center') +
        img(36, 70, 48, 4, 'pill.png', ACCENT, visible('String.IsEqual(ListItem.Label,Domů) + !' + open_)))
    n_items = 6  # položky plní Python (seznam s <content> by klik Pythonu nepředal)
    return (
        # tmavý závoj, když je lišta otevřená
        img(0, 0, 1150, 1080, 'shade_left.png', 'FA000000',
            visible(open_) + '<animation effect="fade" time="180">VisibleChange</animation>') +
        img(40, 44, 40, 40, '$INFO[Window.Property(icon)]') +
        label(100, 44, 320, 40, '[COLOR %s]Open[/COLOR][B]Sosac[/B]TV' % INK2, 'font27', INK, visible(open_), aligny='center') +
        '<control type="list" id="50"><left>0</left><top>290</top><width>%d</width><height>%d</height>'
        '<orientation>vertical</orientation>%s<scrolltime>0</scrolltime>'
        '<itemlayout width="420" height="88">%s</itemlayout><focusedlayout width="420" height="88">%s</focusedlayout>'
        '</control>' % (420, 88 * n_items, nav(right=next_focus, left=50, up=50, down=50), item(False), item(True)))


# ------------------------------------------------------------------ Domů

def home():
    hero = (
        '<control type="group"><left>%d</left><top>0</top>' % LEFT +
        label(0, 150, 1100, 40, '$INFO[Window.Property(hero.reason),[COLOR %s]●[/COLOR]  ,]' % ACCENT, 'font25_title', INK) +
        label(0, 192, 1100, 110, '$INFO[Window.Property(hero.title)]', 'font_MainMenu', INK, aligny='center') +
        label(0, 310, 1200, 40, '$INFO[Window.Property(hero.meta)]', 'font27', INK2) +
        label(0, 354, 1100, 36, '$INFO[Window.Property(hero.genres)]', 'font25_narrow', INK3) +
        textbox(0, 400, 980, 120, '$INFO[Window.Property(hero.plot)]') +
        '<animation effect="fade" start="0" end="100" time="250">WindowOpen</animation></control>')
    current = (
        label(LEFT, ROW_Y, 1500, 50, '$INFO[Window.Property(row.cur)]', 'font36_title', INK) +
        hlist(301, LEFT, ROW_Y + 40, 'poster', nav(up=301, down=301, left=50)) +
        hlist(331, LEFT, ROW_Y + 40, 'wide', nav(up=331, down=331, left=50)))
    upcoming = (
        '<control type="group"><top>0</top><animation effect="fade" end="55" time="0" condition="true">Conditional</animation>' +
        label(LEFT, 975, 1500, 50, '$INFO[Window.Property(row.next)]', 'font32_title', INK2) +
        hlist(302, LEFT, 1012, 'poster', extra='<enable>false</enable>') + hlist(332, LEFT, 1012, 'wide', extra='<enable>false</enable>') + '</control>')
    to_row = [('Integer.IsGreater(Container(331).NumItems,0)', 'SetFocus(331)'), ('true', 'SetFocus(301)')]
    body = (
        backdrop('hero.fanart') + hero + current + upcoming +
        label(LEFT, 680, 1400, 60, '$INFO[Window.Property(status)]', 'font30_title', INK2) +
        rail(to_row))
    return window(body, 301)


# ------------------------------------------------------------------ Detail

def detail():
    is_serial = 'String.IsEqual(Window.Property(d.kind),serial)'
    multi = 'Integer.IsGreater(Container(400).NumItems,1)'
    has_eps = 'Integer.IsGreater(Container(500).NumItems,0)'
    has_sim = 'Integer.IsGreater(Container(600).NumItems,0)'
    in_eps = 'Control.HasFocus(400) | Control.HasFocus(500)'
    in_sim = 'Control.HasFocus(600)'

    ep_y = 820          # nadpis Epizody
    eps_h = 172 * 4     # 4 epizody naráz
    sim_serial_y = ep_y + 150 + eps_h + 40
    sim_movie_y = 820

    def ep(focused):
        f = 'Control.HasFocus(500)'
        return (
            (img(0, 4, 1600, 164, 'rect.png', GLASS, visible(f)) if focused else '') +
            label(0, 4, 86, 164, '$INFO[ListItem.Property(number)]', 'font45', INK if focused else INK3, align='center', aligny='center') +
            img(96, 18, 240, 135, 'mask_wide.png', '1FFFFFFF') +
            '<control type="image"><left>96</left><top>18</top><width>240</width><height>135</height>'
            '<texture diffuse="mask_wide.png" background="true">$INFO[ListItem.Art(thumb)]</texture><aspectratio>scale</aspectratio></control>' +
            (img(96, 18, 240, 135, 'focus_wide.png', INK, visible(f)) + img(184, 53, 64, 64, 'pill.png', 'B3000000', visible(f)) +
             img(200, 69, 32, 32, 'icons/play.png', INK, visible(f)) if focused else '') +
            '<control type="progress"><left>108</left><top>140</top><width>216</width><height>6</height>'
            '<texturebg colordiffuse="66FFFFFF">bar.png</texturebg><midtexture colordiffuse="%s">bar.png</midtexture>'
            '<info>ListItem.PercentPlayed</info>%s</control>' % (ACCENT, visible('Integer.IsGreater(ListItem.PercentPlayed,0)')) +
            label(370, 22, 1000, 44, '$INFO[ListItem.Property(eptitle)]', 'font30_title', INK if focused else INK2) +
            label(1360, 22, 210, 44, '$INFO[ListItem.Property(duration)]', 'font27', INK3, align='right') +
            label(370, 66, 1200, 36, '$INFO[ListItem.Property(status)]', 'font25_title', INK2) +
            label(370, 104, 1200, 60, '$INFO[ListItem.Property(plot)]', 'font25_narrow', INK3, '<wrapmultiline>true</wrapmultiline>'))

    def chip(focused):
        f = 'Control.HasFocus(400)'
        base = (img(0, 0, 200, 64, 'pill.png', '1FFFFFFF', visible('!ListItem.IsSelected')) +
                img(0, 0, 200, 64, 'pill.png', '5CFFFFFF', visible('ListItem.IsSelected')))
        if not focused:
            return base + label(0, 0, 200, 64, '$INFO[ListItem.Label]', 'font30_title', INK2, align='center', aligny='center')
        return (base + img(0, 0, 200, 64, 'pill.png', INK, visible(f)) +
                label(0, 0, 200, 64, '$INFO[ListItem.Label]', 'font30_title', DARK, visible(f), align='center', aligny='center') +
                label(0, 0, 200, 64, '$INFO[ListItem.Label]', 'font30_title', INK, visible('!' + f), align='center', aligny='center'))

    btn_down = [(is_serial + ' + ' + multi, 'SetFocus(400)'), (is_serial + ' + ' + has_eps, 'SetFocus(500)'),
                (has_sim, 'SetFocus(600)')]
    head = (
        '<control type="group"><left>%d</left>' % LEFT +
        '<animation effect="fade" end="0" time="200" reversible="true" condition="%s | %s">Conditional</animation>' % (in_eps, in_sim) +
        label(0, 170, 1200, 110, '$INFO[Window.Property(d.title)]', 'font_MainMenu', INK, aligny='center') +
        label(0, 282, 1200, 40, '$INFO[Window.Property(d.original)]', 'font27', INK3) +
        label(0, 326, 1300, 40, '$INFO[Window.Property(d.meta)]', 'font27', INK2) +
        textbox(0, 376, 1000, 120, '$INFO[Window.Property(d.plot)]') +
        '<control type="grouplist" id="300"><left>-6</left><top>526</top><width>1500</width><height>84</height>'
        '<orientation>horizontal</orientation><itemgap>18</itemgap>%s%s%s%s</control>' % (
            '',
            pill_button(301, '$INFO[Window.Property(d.play)]', 'play', 440,
                        navs=nav(down=btn_down, up=301, left=301, right=[(RESUME, 'SetFocus(302)'), (QUEUE, 'SetFocus(303)')])),
            pill_button(302, 'Od začátku', 'arrow-counter-clockwise', 330, visible(RESUME),
                        navs=nav(down=btn_down, up=302, left=301, right=[(QUEUE, 'SetFocus(303)')])),
            pill_button(303, '$INFO[Window.Property(d.queue)]', None, 320, visible(QUEUE), '$INFO[Window.Property(d.queueicon)]',
                        navs=nav(down=btn_down, up=303, left=[(RESUME, 'SetFocus(302)'), ('true', 'SetFocus(301)')], right=303))) +
        label(0, 628, 1300, 40, '$INFO[Window.Property(d.note)]', 'font30_title', INK2) +
        textbox(0, 676, 1300, 112, '$INFO[Window.Property(d.facts)]', 'font25_narrow', INK3) +
        '</control>')

    episodes = (
        '<control type="group">%s' % visible(is_serial) +
        label(LEFT, ep_y, 600, 60, 'Epizody', 'font40_title', INK) +
        label(LEFT + 250, ep_y + 6, 900, 52, '$INFO[Window.Property(d.epcount)]', 'font27', INK3, aligny='center') +
        '<control type="list" id="400"><left>%d</left><top>%d</top><width>1700</width><height>64</height>'
        '<orientation>horizontal</orientation>%s<scrolltime tween="cubic">200</scrolltime>%s'
        '<itemlayout width="220" height="64">%s</itemlayout><focusedlayout width="220" height="64">%s</focusedlayout></control>'
        % (LEFT, ep_y + 74, nav(up=300, down=500), visible(multi), chip(False), chip(True)) +
        '<control type="list" id="500"><left>%d</left><top>%d</top><width>1620</width><height>%d</height>'
        '<orientation>vertical</orientation>%s<scrolltime tween="cubic" easing="out">220</scrolltime>'
        '<itemlayout width="1610" height="172">%s</itemlayout><focusedlayout width="1610" height="172">%s</focusedlayout></control>'
        % (LEFT - 10, ep_y + 160, eps_h,
           nav(up=[(multi, 'SetFocus(400)'), ('true', 'SetFocus(300)')], down=[(has_sim, 'SetFocus(600)')], left=500, right=500),
           ep(False), ep(True)) +
        '</control>')

    # Celý obsah jede nahoru podle toho, kde je fokus. Podmínky se vylučují.
    slide = lambda end, cond: ('<animation effect="slide" end="0,%d" time="320" tween="cubic" easing="out" reversible="true" '
                               'condition="%s">Conditional</animation>' % (end, cond))
    sim_list = hlist(600, LEFT, 0, 'poster', nav(up=[(is_serial + ' + ' + has_eps, 'SetFocus(500)'), ('true', 'SetFocus(300)')]))
    sim_block = lambda y: (label(LEFT, y, 1400, 56, '$INFO[Window.Property(d.similartitle)]', 'font36_title', INK) +
                           sim_list.replace('<top>0</top>', '<top>%d</top>' % (y + 44), 1))
    content = (
        '<control type="group">' +
        slide(-(ep_y - 140), in_eps) +
        slide(-(sim_serial_y - 300), in_sim + ' + ' + is_serial) +
        slide(-(sim_movie_y - 300), in_sim + ' + !' + is_serial) +
        head + episodes +
        '<control type="group"><top>0</top>%s%s</control>' % (
            '<animation effect="slide" end="0,%d" time="0" condition="%s">Conditional</animation>'
            % (sim_serial_y - sim_movie_y, is_serial), sim_block(sim_movie_y)) +
        '</control>')
    body = (backdrop('d.fanart') + content +
            label(LEFT, 540, 1000, 60, '$INFO[Window.Property(status)]', 'font30_title', INK2))
    return window(body, 300)


# ------------------------------------------------------------------ Mřížka

def grid():
    p = POSTER

    def chip(focused):
        f = 'Control.HasFocus(100)'
        base = (img(0, 0, 250, 64, 'pill.png', '1FFFFFFF', visible('!ListItem.IsSelected')) +
                img(0, 0, 250, 64, 'pill.png', '5CFFFFFF', visible('ListItem.IsSelected')))
        if not focused:
            return base + label(0, 0, 250, 64, '$INFO[ListItem.Label]', 'font25_title', INK2, align='center', aligny='center')
        return (base + img(0, 0, 250, 64, 'pill.png', INK, visible(f)) +
                label(0, 0, 250, 64, '$INFO[ListItem.Label]', 'font25_title', DARK, visible(f), align='center', aligny='center') +
                label(0, 0, 250, 64, '$INFO[ListItem.Label]', 'font25_title', INK, visible('!' + f), align='center', aligny='center'))

    cols = 6
    cell_w = (1920 - LEFT - 60) // cols
    cell_h = p['cell_h'] + 50
    card = lambda focused: poster_card(focused, 500, caption=True)
    body = (
        backdrop('g.fanart', full=True) +
        label(LEFT, 60, 1400, 80, '$INFO[Window.Property(g.title)]', 'font52_title', INK) +
        '<control type="list" id="100"><left>%d</left><top>160</top><width>%d</width><height>64</height>'
        '<orientation>horizontal</orientation>%s<scrolltime tween="cubic">200</scrolltime>'
        '<itemlayout width="266" height="64">%s</itemlayout><focusedlayout width="266" height="64">%s</focusedlayout></control>'
        % (LEFT, 1920 - LEFT, nav(down=500, up=100), chip(False), chip(True)) +
        '<control type="panel" id="500"><left>%d</left><top>250</top><width>%d</width><height>830</height>'
        '<orientation>vertical</orientation>%s<scrolltime tween="cubic" easing="out">260</scrolltime>'
        '<preloaditems>2</preloaditems>'
        '<itemlayout width="%d" height="%d">%s</itemlayout><focusedlayout width="%d" height="%d">%s</focusedlayout></control>'
        % (LEFT - 14, cell_w * cols, nav(up=100), cell_w, cell_h, card(False), cell_w, cell_h, card(True)) +
        label(LEFT, 320, 1400, 60, '$INFO[Window.Property(status)]', 'font30_title', INK2))
    return window(body, 500)


# ------------------------------------------------------------------ dialogy

def nextup():
    body = (
        '<control type="group"><left>1160</left><top>640</top>'
        '<animation effect="slide" start="0,60" end="0,0" time="300" tween="cubic">WindowOpen</animation>'
        '<animation effect="fade" start="0" end="100" time="300">WindowOpen</animation>' +
        img(0, 0, 700, 370, 'rect.png', 'F2121216') +
        '<control type="image"><left>28</left><top>28</top><width>240</width><height>135</height>'
        '<texture diffuse="mask_wide.png">$INFO[Window.Property(n.thumb)]</texture><aspectratio>scale</aspectratio></control>' +
        label(292, 28, 380, 36, '$INFO[Window.Property(n.countdown)]', 'font25_title', ACCENT) +
        label(292, 66, 380, 36, '$INFO[Window.Property(n.code)]', 'font25_title', INK2) +
        label(292, 102, 380, 70, '$INFO[Window.Property(n.title)]', 'font30_title', INK, '<wrapmultiline>true</wrapmultiline>') +
        '<control type="grouplist"><left>24</left><top>262</top><width>660</width><height>84</height>'
        '<orientation>horizontal</orientation><itemgap>16</itemgap>%s%s</control></control>'
        % (pill_button(10, 'Přehrát', 'skip-forward', 300), pill_button(11, 'Zavřít', 'caret-left', 260)))
    return window(body, 10, '<zorder>2</zorder>')


def pair():
    body = (
        img(0, 0, 1920, 1080, 'white.png', 'E6050505') +
        '<control type="group"><left>360</left><top>190</top>' +
        img(0, 0, 1200, 700, 'rect.png', 'FF131317') +
        label(70, 60, 1060, 70, 'Přihlášení', 'font52_title', INK) +
        textbox(70, 150, 1060, 100, 'Na telefonu ve stejné Wi-Fi otevři adresu níže a vyplň účet. Heslo jde rovnou do televize, nikam jinam.',
                'font27', INK2) +
        img(70, 282, 56, 56, 'icons/device-mobile.png', ACCENT) +
        label(150, 270, 980, 80, '$INFO[Window.Property(p.url)]', 'font60', INK, aligny='center') +
        label(70, 380, 1060, 50, '$INFO[Window.Property(p.code),Kód z TV:  [B],[/B]]', 'font37', INK) +
        textbox(70, 450, 1060, 90, '$INFO[Window.Property(p.status)]', 'font27', ACCENT) +
        '<control type="grouplist"><left>64</left><top>580</top><width>1080</width><height>84</height>'
        '<orientation>horizontal</orientation><itemgap>18</itemgap>%s%s</control></control>'
        % (pill_button(10, 'Zadat ovladačem', 'sign-in', 420), pill_button(11, 'Zavřít', 'caret-left', 260)))
    return window(body, 11)


def main():
    os.makedirs(OUT, exist_ok=True)
    for name, fn in [('osctv-home.xml', home), ('osctv-detail.xml', detail), ('osctv-grid.xml', grid),
                     ('osctv-nextup.xml', nextup), ('osctv-pair.xml', pair)]:
        with open(os.path.join(OUT, name), 'w', encoding='utf-8') as f:
            f.write(fn())
    print('okna hotová:', OUT)


if __name__ == '__main__':
    main()
