# -*- coding: utf-8 -*-
"""Sestaví repozitář doplňků pro Kodi do složky, kterou servíruje GitHub Pages.

    python kodi/tools/build_repo.py dist/kodi https://oondraa.github.io/OpenSosacTV/kodi/

Výsledek:
    index.html                              návod + odkazy (Kodi umí procházet i jako zdroj)
    repository.opensosactv-<ver>.zip        to se instaluje ze zipu, jednou
    addons.xml, addons.xml.md5              seznam doplňků, podle něj Kodi hledá aktualizace
    <id>/<id>-<ver>.zip, icon.png, fanart   samotné doplňky

Kodi při každém startu (a pak průběžně) stáhne addons.xml.md5, a když se změnilo,
nainstaluje novější verze. Novou verzi doplňku tedy vydáš zvýšením `version`
v jeho addon.xml a pushnutím do main.
"""
import hashlib
import html
import os
import re
import shutil
import sys
import xml.dom.minidom
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))  # kodi/
ADDONS = ['plugin.video.opensosactv']
REPO_ID = 'repository.opensosactv'
REPO_VERSION = '1.0.0'
SKIP_DIRS = {'__pycache__', '.git'}
SKIP_EXT = ('.pyc', '.pyo')
# Pevné datum v zipech: stejný obsah = stejný soubor (žádné zbytečné aktualizace).
ZIP_DATE = (2024, 1, 1, 0, 0, 0)


def repo_addon_xml(base):
    return f'''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<addon id="{REPO_ID}" name="OpenSosacTV – repozitář" version="{REPO_VERSION}" provider-name="oondraa">
  <extension point="xbmc.addon.repository" name="OpenSosacTV">
    <dir>
      <info compressed="false">{base}addons.xml</info>
      <checksum>{base}addons.xml.md5</checksum>
      <datadir zip="true">{base}</datadir>
    </dir>
  </extension>
  <extension point="xbmc.addon.metadata">
    <summary lang="cs_CZ">Instalace a automatické aktualizace OpenSosacTV</summary>
    <summary lang="en_GB">Install and auto-update OpenSosacTV</summary>
    <description lang="cs_CZ">Repozitář s doplňkem OpenSosacTV. Kodi z něj samo stahuje nové verze.</description>
    <description lang="en_GB">Repository with the OpenSosacTV add-on. Kodi installs new versions from it automatically.</description>
    <platform>all</platform>
    <assets>
      <icon>icon.png</icon>
    </assets>
  </extension>
</addon>
'''


def read_version(addon_xml):
    doc = xml.dom.minidom.parseString(addon_xml)
    el = doc.documentElement
    return el.getAttribute('id'), el.getAttribute('version')


def zip_dir(src, addon_id, dest):
    """Zip se složkou <addon_id>/ uvnitř, jak ho Kodi čeká."""
    with zipfile.ZipFile(dest, 'w', zipfile.ZIP_DEFLATED) as z:
        for base, dirs, files in os.walk(src):
            dirs[:] = sorted(d for d in dirs if d not in SKIP_DIRS)
            for name in sorted(files):
                if name.endswith(SKIP_EXT):
                    continue
                path = os.path.join(base, name)
                arc = addon_id + '/' + os.path.relpath(path, src).replace(os.sep, '/')
                info = zipfile.ZipInfo(arc, ZIP_DATE)
                info.compress_type = zipfile.ZIP_DEFLATED
                info.external_attr = 0o644 << 16
                with open(path, 'rb') as f:
                    z.writestr(info, f.read())


def zip_files(files, addon_id, dest):
    with zipfile.ZipFile(dest, 'w', zipfile.ZIP_DEFLATED) as z:
        for arc, data in files:
            info = zipfile.ZipInfo(addon_id + '/' + arc, ZIP_DATE)
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            z.writestr(info, data)


def strip_decl(text):
    return re.sub(r'^\s*<\?xml[^>]*\?>\s*', '', text).strip()


def index_html(base, repo_zip, addons):
    # Kodi při procházení zdroje bere jen odkazy, jejichž text = cíl odkazu.
    rows = ''.join(f'<li><a href="{a}/">{a}/</a></li>' for a in addons)
    return f'''<!DOCTYPE html>
<html lang="cs">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>OpenSosacTV pro Kodi</title>
<style>
  body {{ font: 17px/1.55 system-ui, sans-serif; background: #0b0b0c; color: #e9e9ea; margin: 0; }}
  main {{ max-width: 44rem; margin: 0 auto; padding: 3rem 1.25rem; }}
  h1 {{ font-size: 2rem; margin: 0 0 .25rem; }}
  .sub {{ color: #9a9aa0; margin: 0 0 2rem; }}
  code, .url {{ background: #1b1b1e; border-radius: .4rem; padding: .1rem .4rem; font-family: ui-monospace, monospace; }}
  .url {{ display: block; padding: .8rem 1rem; font-size: 1.15rem; margin: .5rem 0 1rem; word-break: break-all; }}
  ol li {{ margin: .45rem 0; }}
  a {{ color: #ff6a3d; }}
  .btn {{ display: inline-block; background: #ff6a3d; color: #111; font-weight: 600; text-decoration: none; padding: .7rem 1.2rem; border-radius: .6rem; }}
  .files {{ color: #9a9aa0; font-size: .9rem; margin-top: 3rem; }}
</style>
</head>
<body>
<main>
<h1>OpenSosacTV pro Kodi</h1>
<p class="sub">Doplněk pro Kodi 19 a novější (vyzkoušeno v Kodi 21) (Android TV, Fire TV, Windows, LibreELEC). Aktualizace se stahují samy.</p>

<h2>Instalace na televizi</h2>
<ol>
  <li><b>Nastavení → Systém → Doplňky</b> → zapnout <b>Neznámé zdroje</b>.</li>
  <li><b>Nastavení → Správce souborů → Přidat zdroj</b> → do adresy napsat:
    <span class="url">{html.escape(base)}</span>
    a pojmenovat ho třeba <code>osctv</code>.</li>
  <li><b>Nastavení → Doplňky → Instalovat ze souboru zip</b> → <code>osctv</code> → <code>{repo_zip}</code>.</li>
  <li><b>Instalovat z repozitáře → OpenSosacTV → Video doplňky → OpenSosacTV → Instalovat.</b></li>
  <li>Spustit OpenSosacTV a přihlásit se z telefonu podle kódu na obrazovce.</li>
</ol>
<p>Na počítači stačí stáhnout repozitář a nainstalovat ho ze zipu:</p>
<p><a class="btn" href="{repo_zip}">Stáhnout {repo_zip}</a></p>

<div class="files">
<p>Soubory repozitáře:</p>
<ul>
  <li><a href="{repo_zip}">{repo_zip}</a></li>
  <li><a href="addons.xml">addons.xml</a></li>
  {rows}
</ul>
</div>
</main>
</body>
</html>
'''


def dir_index(addon_id, files):
    links = ''.join(f'<li><a href="{f}">{f}</a></li>' for f in files)
    return f'<!DOCTYPE html><html><head><meta charset="utf-8"><title>{addon_id}</title></head><body><ul><li><a href="../">../</a></li>{links}</ul></body></html>\n'


def build(out, base):
    if not base.endswith('/'):
        base += '/'
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    entries = []

    for addon in ADDONS:
        src = os.path.join(ROOT, addon)
        with open(os.path.join(src, 'addon.xml'), encoding='utf-8') as f:
            text = f.read()
        addon_id, version = read_version(text)
        assert addon_id == addon, (addon_id, addon)
        dest = os.path.join(out, addon_id)
        os.makedirs(dest)
        zip_name = f'{addon_id}-{version}.zip'
        zip_dir(src, addon_id, os.path.join(dest, zip_name))
        listed = [zip_name]
        for asset in ('icon.png', 'fanart.jpg'):
            if os.path.exists(os.path.join(src, asset)):
                shutil.copy(os.path.join(src, asset), dest)
                listed.append(asset)
        with open(os.path.join(dest, 'index.html'), 'w', encoding='utf-8') as f:
            f.write(dir_index(addon_id, listed))
        entries.append(strip_decl(text))

    # Repozitář sám je taky doplněk: patří do addons.xml (aby se uměl aktualizovat).
    repo_xml = repo_addon_xml(base)
    with open(os.path.join(ROOT, 'plugin.video.opensosactv', 'icon.png'), 'rb') as f:
        icon = f.read()
    repo_dir = os.path.join(out, REPO_ID)
    os.makedirs(repo_dir)
    repo_zip = f'{REPO_ID}-{REPO_VERSION}.zip'
    zip_files([('addon.xml', repo_xml.encode('utf-8')), ('icon.png', icon)], REPO_ID, os.path.join(repo_dir, repo_zip))
    shutil.copy(os.path.join(repo_dir, repo_zip), out)  # pro instalaci ze zipu přímo z kořene
    with open(os.path.join(repo_dir, 'icon.png'), 'wb') as f:
        f.write(icon)
    with open(os.path.join(repo_dir, 'index.html'), 'w', encoding='utf-8') as f:
        f.write(dir_index(REPO_ID, [repo_zip, 'icon.png']))
    entries.append(strip_decl(repo_xml))

    addons_xml = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>\n<addons>\n' + '\n'.join(entries) + '\n</addons>\n'
    xml.dom.minidom.parseString(addons_xml.encode('utf-8'))  # musí být platné XML
    data = addons_xml.encode('utf-8')
    with open(os.path.join(out, 'addons.xml'), 'wb') as f:
        f.write(data)
    with open(os.path.join(out, 'addons.xml.md5'), 'w', encoding='ascii') as f:
        f.write(hashlib.md5(data).hexdigest())
    with open(os.path.join(out, 'index.html'), 'w', encoding='utf-8') as f:
        f.write(index_html(base, repo_zip, ADDONS + [REPO_ID]))
    print(f'Kodi repozitář: {out} ({base})')


if __name__ == '__main__':
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    build(sys.argv[1], sys.argv[2])
