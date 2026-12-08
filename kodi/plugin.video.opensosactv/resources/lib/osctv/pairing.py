# -*- coding: utf-8 -*-
"""Přihlášení z telefonu: TV na chvíli spustí webový server v domácí síti.

Na TV se ukáže adresa (http://192.168.x.y:8765) a čtyřmístný kód. Telefon
otevře formulář, pošle jméno a heslo k Sosáči (a volitelně Streamuj) a TV
uloží jen otisky hesel, stejně jako web. Žádný náš server, nic mimo síť.
Server běží jen, dokud je otevřený dialog.
"""
import html
import random
import socket
import threading
import traceback
import urllib.parse
from http.server import BaseHTTPRequestHandler, HTTPServer
from socketserver import ThreadingMixIn

import xbmc
import xbmcgui

from . import api
from .kodi import addon_path, clear_cache, log, set_setting

PORTS = (8765, 8766, 8767, 48765)

PAGE = u'''<!DOCTYPE html><html lang="cs"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>OpenSosacTV · přihlášení</title>
<style>
body{margin:0;background:#050505;color:#f5f5f7;font:17px/1.5 system-ui,-apple-system,Segoe UI,sans-serif}
main{max-width:440px;margin:0 auto;padding:32px 20px}
h1{font-size:28px;margin:0 0 6px}p{color:rgba(235,235,245,.64);margin:0 0 22px}
label{display:block;font-size:14px;color:rgba(235,235,245,.64);margin:16px 0 6px}
input{width:100%;box-sizing:border-box;height:52px;border-radius:14px;border:0;padding:0 16px;font-size:17px;
background:#1a1a1f;color:#f5f5f7;box-shadow:inset 0 0 0 1px rgba(255,255,255,.12)}
input:focus{outline:2px solid #ff5a36}
fieldset{border:0;padding:0;margin:26px 0 0}legend{font-weight:600;font-size:19px}
button{margin-top:28px;width:100%;height:56px;border:0;border-radius:999px;background:#f5f5f7;color:#0a0a0a;font-size:18px;font-weight:650}
.msg{margin-top:18px;padding:14px 16px;border-radius:14px;background:rgba(255,90,54,.14);color:#ffb4a3}
.ok{background:rgba(48,209,88,.14);color:#9ff0b4}
</style></head><body><main>
<h1>OpenSosacTV</h1><p>Přihlášení pro televizi. Heslo se pošle jen do TV ve tvé síti.</p>
%(msg)s
<form method="post" action="/">
<label for="code">Kód z televize</label><input id="code" name="code" inputmode="numeric" autocomplete="one-time-code" required>
<fieldset><legend>Sosáč</legend>
<label for="su">Jméno</label><input id="su" name="su" autocomplete="username" required>
<label for="sp">Heslo</label><input id="sp" name="sp" type="password" autocomplete="current-password" required></fieldset>
<fieldset><legend>Streamuj.tv <small style="font-weight:400;color:rgba(235,235,245,.5)">(pro přehrávání)</small></legend>
<label for="tu">Jméno</label><input id="tu" name="tu" autocomplete="off">
<label for="tp">Heslo</label><input id="tp" name="tp" type="password" autocomplete="off"></fieldset>
<button type="submit">Přihlásit televizi</button></form></main></body></html>'''


def local_ip():
    ip = xbmc.getIPAddress()
    if ip and not ip.startswith('127.'):
        return ip
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(('10.255.255.255', 1))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except OSError:
        return '127.0.0.1'


class _Server(ThreadingMixIn, HTTPServer):
    daemon_threads = True
    allow_reuse_address = True


def save_login(sosac_user, sosac_pass, stream_user='', stream_pass=''):
    """Ověří účty a uloží jen otisky hesel. Vrací (ok, zpráva)."""
    from .kodi import clients
    sosac_hash = api.sosac_password_hash(sosac_user, sosac_pass)
    sosac, streamuj, _ = clients()
    try:
        api.SosacClient(sosac.domain, sosac_user, sosac_hash).verify()
    except api.ApiError as e:
        return False, 'Sosáč: %s' % e
    msg = 'Přihlášeno k Sosáči.'
    if stream_user and stream_pass:
        s_hash = api.streamuj_password_hash(stream_pass)
        try:
            acc = api.StreamujClient(streamuj.provider, stream_user, s_hash).check_user()
        except api.ApiError as e:
            return False, 'Streamuj: %s' % e
        if not acc['valid']:
            return False, 'Streamuj: špatné jméno nebo heslo.'
        set_setting('streamuj_user', stream_user)
        set_setting('streamuj_hash', s_hash)
        msg += ' Streamuj %s.' % ('s VIP' if acc['vip'] else 'bez VIP (jen ukázky)')
    set_setting('sosac_user', sosac_user)
    set_setting('sosac_hash', sosac_hash)
    clear_cache()
    return True, msg


class PairDialog(xbmcgui.WindowXMLDialog):
    def onInit(self):
        self.done = False
        self.code = '%04d' % random.randint(0, 9999)
        self.server = None
        for port in PORTS:
            try:
                self.server = _Server(('0.0.0.0', port), self._handler())
                break
            except OSError:
                continue
        if not self.server:
            self.setProperty('p.status', 'Nepodařilo se spustit přihlášení přes síť. Použij ovladač.')
            return
        self.setProperty('p.url', 'http://%s:%d' % (local_ip(), self.server.server_address[1]))
        self.setProperty('p.code', self.code)
        t = threading.Thread(target=self.server.serve_forever)
        t.daemon = True
        t.start()

    def _handler(self):
        dialog = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *a):
                pass

            def _page(self, msg='', ok=False):
                block = '<div class="msg%s">%s</div>' % (' ok' if ok else '', html.escape(msg)) if msg else ''
                # Ne PAGE % ...: CSS obsahuje '100%', formátování by spadlo.
                body = PAGE.replace('%(msg)s', block).encode('utf-8')
                self.send_response(200)
                self.send_header('Content-Type', 'text/html; charset=utf-8')
                self.send_header('Content-Length', str(len(body)))
                self.end_headers()
                self.wfile.write(body)

            def do_GET(self):
                try:
                    self._page()
                except Exception:
                    log('přihlášení přes síť, GET: %s' % traceback.format_exc(), xbmc.LOGERROR)
                    raise

            def do_POST(self):
                try:
                    self._post()
                except Exception:
                    log('přihlášení přes síť, POST: %s' % traceback.format_exc(), xbmc.LOGERROR)
                    raise

            def _post(self):
                n = int(self.headers.get('Content-Length') or 0)
                form = dict((k, v[0]) for k, v in urllib.parse.parse_qs(self.rfile.read(min(n, 8192)).decode('utf-8')).items())
                if form.get('code', '').strip() != dialog.code:
                    return self._page('Kód nesedí. Opiš ho z televize.')
                dialog.setProperty('p.status', 'Ověřuji účet…')
                ok, msg = save_login(form.get('su', '').strip(), form.get('sp', ''), form.get('tu', '').strip(), form.get('tp', ''))
                dialog.setProperty('p.status', msg)
                self._page(msg + (' Můžeš zavřít tuhle stránku.' if ok else ''), ok)
                if ok:
                    dialog.done = True
                    threading.Timer(1.5, dialog.close).start()

        return Handler

    def onClick(self, cid):
        if cid == 10:
            self.close()
            self.done = keyboard_login()
        elif cid == 11:
            self.close()

    def onAction(self, action):
        if action.getId() in (9, 10, 92, 216, 247, 257, 275):
            self.close()

    def stop(self):
        if self.server:
            self.server.shutdown()
            self.server.server_close()


def keyboard_login():
    d = xbmcgui.Dialog()
    user = d.input('Sosáč: jméno')
    if not user:
        return False
    pw = d.input('Sosáč: heslo', option=xbmcgui.ALPHANUM_HIDE_INPUT)
    if not pw:
        return False
    s_user = d.input('Streamuj.tv: jméno (pro přehrávání, jde přeskočit)')
    s_pw = d.input('Streamuj.tv: heslo', option=xbmcgui.ALPHANUM_HIDE_INPUT) if s_user else ''
    ok, msg = save_login(user, pw, s_user, s_pw)
    d.ok('OpenSosacTV', msg)
    return ok


def pair():
    dlg = PairDialog('osctv-pair.xml', addon_path(), 'Default', '1080i')
    dlg.done = False
    dlg.server = None
    try:
        dlg.doModal()
    finally:
        dlg.stop()
    done = dlg.done
    del dlg
    return done
