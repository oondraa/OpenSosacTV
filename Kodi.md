# OpenSosacTV pro Kodi

Plán, jak dostat do Kodi totéž, co umí web: domovskou obrazovku s velkým náhledem a řadami, detail s epizodami, doporučování a stejný vzhled. Cíl je, aby se na televizi nastavila za pár minut a nemusel se ladit skin.

## Krátká odpověď

**Jde to a bez přestavby celého Kodi.** Doplněk si může přibalit **vlastní obrazovky v XML** (`xbmcgui.WindowXML`). Kodi je vykreslí stejně v jakémkoliv skinu, i ve výchozím Estuary. Uživatel tedy nemění skin ani nic nenastavuje: nainstaluje doplněk, otevře ho a vidí „OpenSosacTV“, ne seznamy Kodi.

Co tímhle způsobem **nejde** a potřebovalo by vlastní skin:
- **Písmo:** okna doplňku berou písma z aktivního skinu. Místo Geistu bude písmo Estuary, tedy Noto Sans, a to je hodně podobné.
- **Ovládání přehrávače:** lišta při přehrávání (OSD) patří skinu. Vlastní můžeme mít jen dialogy kolem ní, třeba „Další díl za 10 s“.

Obojí je kosmetika. Vlastní skin je volitelný krok na konec, až pro krabičku jen se Sosáčem (LibreELEC, viz níže).

## Jak funguje původní plugin Sosáč

[kodi-czsk/plugin.video.sosac.unofficial](https://github.com/kodi-czsk/plugin.video.sosac.unofficial), verze 1.0.3, GPL-2.0. Doplněk je ve složce `plugin.video.sosac.unofficial/`, větev `main`.

| | Jak to dělá |
|---|---|
| Typ | `xbmc.python.pluginsource` (video) a `xbmc.service` (běží na pozadí, každou hodinu obnoví domény) |
| Kodi | 19 Matrix a novější, `xbmc.python 3.0.0` |
| Závislosti | `script.module.requests`, `script.common.plugin.cache` |
| API | stejné jako náš web: `kodi-api.sosac.to` (hash hesla se solí, `d=19`) |
| Navigace | klasické seznamy Kodi (`xbmcplugin.addDirectoryItem`), směrování přes parametry `?list=sosac://…`, `?play=sosac://play/<typ>/<id>/<link>`, `?search=`, `?action=into-queue / off-queue / reset-progress / mark-watched` |
| Metadata | `title, plot, year, genre, rating, director, cast, duration, mpaa, originaltitle…`; obrázky jen `poster`/`thumb` (stejný plakát) a `fanart`; `setContent` movies / tvshows / episodes |
| Vzhled | **žádný vlastní**. Žádná vlastní okna ani nastavené zobrazení. Vypadá tak, jak ho vykreslí skin, a podle changelogu jde dobře jen se standardním. |
| Přehrávání | Streamuj API `get_video_links`, výběr kvality a dabingu (automaticky, nebo dialog), titulky, vlastní `SosacPlayer` (ne `setResolvedUrl`), pozice se posílá na Sosáč |
| Přihlášení | Sosáč a **Streamuj** (jméno a heslo v nastavení doplňku, čitelně v `settings.xml`) |
| Pozor | zrušené automatické přehrání dalšího dílu, mrtvý kód kolem captchy, pár chyb z Pythonu 2 v nepoužívaných cestách |

Pro nás z toho plyne:
1. **Logiku nemusíme vymýšlet.** Endpointy, hash, Streamuj, ukládání pozice i fronta jsou ověřené. My je máme v TypeScriptu (`src/api/`) a v Rustu (`desktop/src/api/`), v Pythonu je přepíšeme podle obou.
2. **Vzhled je potřeba udělat celý.** Původní plugin žádný nemá, a proto v Kodi vypadá jako souborový manažer.
3. **Streamuj účet je v Kodi nutný.** Kodi nemá prohlížeč, takže vložený přehrávač z webu nepůjde. Bez VIP pustí Streamuj jen ukázku.

## Možnosti vzhledu

| | Co to je | Nastavení na TV | Práce | Vzhled jako web |
|---|---|---|---|---|
| **A. Jen seznamy (jako dnes)** | plugin, vzhled dělá skin | žádné | malá | ne |
| **B. Hotový skin (Arctic Fuse 3) + widgety** | Netflixový skin od jurialmunkey, řady plní náš plugin | ruční nastavení widgetů na každé TV, změna skinu celého Kodi | malá | podobný, ale cizí |
| **C. Vlastní obrazovky v doplňku** ⭐ | `WindowXML` v doplňku, vykreslí se v každém skinu | **žádné**, jen instalace | střední | **ano**, kromě písma a lišty přehrávače |
| **D. Vlastní skin** | fork Estuary, celé Kodi v našem stylu | změna skinu | velká, údržba s každou verzí Kodi | úplně |

**Doporučení: C.** Je to jediná cesta, kde platí „nainstaluj a hotovo“ a zároveň to vypadá jako web. Skin (D) přidat až s vlastní krabičkou na LibreELEC, kde se nastaví jednou v obrazu a uživatel ho nikdy neuvidí.

Arctic Fuse 2 a Arctic Horizon 2 jsou archivované, aktivně se vyvíjí jen Arctic Fuse 3 (větev `piers` pro Kodi 22). B by tedy navíc stálo na cizím skinu, který se mění pod rukama.

## Varianta C podrobně

### Jak to Kodi umí (ověřeno ve zdrojích Kodi, `xbmc/interfaces/legacy/WindowXML.h` a `.cpp`)
- `xbmcgui.WindowXML(xmlFilename, scriptPath, defaultSkin='Default', defaultRes='720p', isMedia=False)`, dialogy přes `WindowXMLDialog`.
- Kodi hledá XML nejdřív v aktivním skinu. Pak v doplňku ve složce `resources/skins/<id skinu>/` a nakonec v `resources/skins/Default/<rozlišení>/`. Naše `Default/1080i` se tedy použije v jakémkoliv skinu.
- Složka `media/` doplňku se přidá mezi cesty k texturám, takže vlastní ikony, přechody a logo fungují.
- Ovladač, fokus, animace, podmíněná viditelnost a seznamy (`list`, `fixedlist`, `wraplist`, `panel`) jsou běžné prvky skinu. Do seznamů se z Pythonu posílají `ListItem` s obrázky a vlastnostmi.

### Struktura doplňku `plugin.video.opensosactv`

```
plugin.video.opensosactv/
  addon.xml                 pluginsource (seznamy, widgety, hledání) + service (start, obnova domén)
  default.py                vstup: bez parametrů otevře naše okno, s parametry vrací seznamy
  resources/
    settings.xml            účty, kvalita, dabing, titulky, spouštět po startu
    lib/
      api/                  sosac.py, streamuj.py, normalize.py, models.py (podle src/api)
      recommend.py          stejný algoritmus jako src/lib/recommend.ts (+ stejné testy)
      ui/                   home.py, detail.py, browse.py, search.py, mylist.py, nextup.py
      player.py             přehrání, pozice na Sosáč, další díl
    skins/Default/
      1080i/                script-osctv-home.xml, -detail.xml, -browse.xml, -search.xml,
                            -mylist.xml, -nextup.xml, -login.xml, includes.xml
      media/                ikony Phosphor Fill jako PNG, přechody, logo, zaoblené masky
```

### Obrazovky (stejné jako web)
- **Domů:** nahoře velký náhled (fanart, název, hodnocení, popis). Mění se podle karty ve fokusu, vyřeší to samo XML přes `Container(id).ListItem.Art(fanart)`, bez Pythonu. Pod ním řady: Pokračovat, Pro tebe, Nejlépe hodnocené novinky, Novinky s dabingem, Populární… Každá řada je vodorovný `list` v svislé skupině.
- **Detail:** fanart přes celou obrazovku, název, hodnocení barevně, tlačítka Přehrát / Chci vidět, výběr série, seznam epizod pod sebou s náhledem, délkou a průběhem. Pod tím Podobné tituly a O titulu.
- **Filmy / Seriály:** žánry nahoře, mřížka plakátů (`panel`).
- **Hledání:** klávesnice Kodi a výsledky v mřížce. Hledání po písmenech přes ovladač je pomalé, proto přidat i hlasové hledání z Androidu, pokud ho TV posílá jako text.
- **Můj seznam:** Chci vidět (po profilech), rozkoukané, dokoukané.
- **Přehrávač:** Kodi a lišta skinu. Náš je jen dialog „Další díl“ s odpočtem.

### Sdílení s webem
- **Barvy:** proměnné z `app.css` (`--bg`, `--ink`, `--accent`…) jako `colors` v `includes.xml`, převáděné skriptem, aby se nerozjely.
- **Ikony:** Kodi nekreslí SVG. Skript v `tools/` převede použité ikony Phosphor Fill na PNG (64 a 128 px).
- **Doporučování:** `recommend.py` je přepis `src/lib/recommend.ts`. Testy (`tests/recommend.test.ts`) převést na pytest se stejnými případy, aby oba dávaly stejné pořadí.
- **Rozkoukané a dokoukané:** vede je Sosáč na účtu, takže Kodi, web i Windows uvidí totéž.

### Výkon na slabých krabičkách (Fire TV, levné Android boxy, Raspberry Pi)
- Řady načítat postupně: první dvě hned, další až při posunu. Na řadu stačí 20 položek.
- Obrázky z API v co nejmenší velikosti. Kodi si je uloží do cache (`Textures13.db`).
- Málo vrstev přes sebe a žádné rozmazání (blur) v reálném čase. Přechody dělat hotovými PNG.

## Rychlé nastavení na televizi

Cíl: **do 5 minut od čisté instalace Kodi**, bez ladění.

1. **Repozitář** `repository.opensosactv` na GitHub Pages: https://oondraa.github.io/OpenSosacTV/kodi/ (stránka s návodem). Sestaví ho `kodi/tools/build_repo.py` v workflow, který nasazuje web. Novou verzi doplňku vydáš zvýšením `version` v jeho `addon.xml` a pushnutím do `main`, Kodi si ji stáhne samo.
2. Postup na TV:
   - Nastavení → Systém → Doplňky → zapnout Neznámé zdroje,
   - Nastavení → Správce souborů → Přidat zdroj → `https://oondraa.github.io/OpenSosacTV/kodi/`,
   - Doplňky → Instalovat ze souboru zip → ten zdroj → `repository.opensosactv-1.0.0.zip`,
   - Instalovat z repozitáře → OpenSosacTV → Video doplňky → OpenSosacTV.
   - Doplněk potřebuje jen standardní knihovnu Pythonu, nic dalšího se nestahuje.
3. **Přihlášení bez psaní na ovladači:** při prvním spuštění ukáže TV QR kód. Služba doplňku na chvíli spustí malý webový server v domácí síti (`http://<ip-tv>:<port>`). Na telefonu se otevře formulář na jméno a heslo k Sosáči a Streamuj a pošle je rovnou do TV. Nepotřebuje žádný náš server. Psaní přes ovladač zůstane jako záloha.
4. **Spouštět po startu Kodi:** volba v nastavení. Služba po startu zavolá `RunAddon(plugin.video.opensosactv)`, takže TV naběhne rovnou do OpenSosacTV.
5. **Android TV / Fire TV:** Kodi je v Google Play (na Fire TV přes Downloader), doplněk se instaluje stejně jako výše. Root není potřeba.

## Stav

Doplněk je ve složce `kodi/plugin.video.opensosactv`, okna generuje `kodi/tools/make_windows.py`.

| Hotovo | |
|---|---|
| API v Pythonu | Sosáč, Streamuj, normalizace stejná jako `src/api`, testy v `kodi/tests` |
| Doporučování | přepis `src/lib/recommend.ts`, řady „Pro tebe“ a „Nejlépe hodnocené novinky“ |
| Domů | lišta vlevo, velký náhled, jedna aktivní řada na pevném místě, pod ní kus další |
| Detail | tlačítka, série, epizody pod sebou, podobné tituly; obsah vyjede nahoru za fokusem |
| Filmy, Seriály, Můj seznam, Hledání | filtry nahoře, mřížka plakátů, další stránky se načítají samy |
| Přehrávání | Streamuj, pokračování od pozice, ukládání pozice na Sosáč, Další díl s odpočtem |
| Přihlášení | z telefonu přes domácí síť s kódem z TV, nebo ovladačem; ukládají se jen otisky hesel |
| Ovladač | každá šipka má pevný cíl, Zpět: obsah → lišta → konec, na detailu nejdřív na Přehrát |

Ověřeno v Kodi 21 (Estuary) průchodem ovladačem se snímky: v profilu doplňku založ soubor
`selftest.run` a spusť Kodi, snímky se uloží do `addon_data/plugin.video.opensosactv/selftest/`.

Instalace a aktualizace: repozitář na GitHub Pages (viz výše).

Zbývá: přehrávání ověřit s účtem Streamuj.

## Později: krabička jen se Sosáčem (LibreELEC)

Až bude doplněk hotový, jde z něj udělat „zařízení“. LibreELEC je Linux, který nabootuje rovnou do Kodi. Do obrazu se přibalí:
- náš doplněk a k němu **vlastní skin** (fork Estuary s Geistem, naší lištou přehrávače a domovskou obrazovkou jen z doplňku),
- přednastavené `guisettings.xml` (čeština, skin, autostart),
- osekané nepotřebné doplňky a služby.

Staví se ze zdrojů [LibreELEC.tv](https://github.com/LibreELEC/LibreELEC.tv) (`PROJECT=RPi DEVICE=RPi5 ARCH=aarch64 make image`). Fork nesmí nést jméno a logo LibreELEC. Zdrojáky obrazu musí být kvůli GPL dostupné.

| Hardware | Pro | Proti |
|---|---|---|
| Raspberry Pi 5 / 4 | levné, nejlepší podpora LibreELEC, ovládání ovladačem TV přes HDMI (CEC) | Pi 5 nemá hardwarové dekódování H.264 (1080p zvládne procesor) |
| Mini PC (Intel N100) | výkon, HEVC/AV1, 4K | dražší |
| Android TV / Fire TV | nic se nestaví, stačí varianta C | není to LibreELEC |

## Rizika

- **Účet Streamuj je v Kodi nutný.** Bez VIP jen ukázky. Kdyby to byl problém, zbývá kiosk s prohlížečem a webem OpenSosacTV (mini PC), ten ale není Kodi.
- **Neoficiální API:** co rozbije web, rozbije i Kodi. Doplněk proto hned po startu ověří domény přes `/settings` jako web.
- **Písmo a lišta přehrávače** jsou ve variantě C ze skinu (viz nahoře).
- **Hesla v Kodi:** původní plugin je drží čitelně v nastavení. My ukládat stejně jako web: k Sosáči jen otisk hesla, Streamuj heslo musí zůstat (API ho chce), ale ne v `settings.xml` viditelném v nastavení.
- **Kodi 22:** Arctic Fuse 3 už míří na Kodi 22 „Piers“. Cílit na Kodi 21 Omega (stabilní na TV a v obchodech) a otestovat i 22.
- **Neověřeno:** dokumentace kodi.wiki byla při průzkumu nedostupná (403). Chování `WindowXML` je ověřené přímo ve zdrojácích Kodi, ostatní detaily (fonty v oknech doplňku, `RunAddon` ze služby, chování QR přihlášení na Fire TV) ověří prototyp v kroku 1.
