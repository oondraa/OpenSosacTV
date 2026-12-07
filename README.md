<p align="center"><img src="public/icon.svg" width="88" alt="OpenSosacTV"></p>

# OpenSosacTV

Neoficiální klient pro [Sosáč](https://tv.sosac.tv) a [Streamuj.tv](https://www.streamuj.tv). Tři verze se stejnými funkcemi, všechny bez vlastního serveru:

- **Web:** https://oondraa.github.io/OpenSosacTV/ (telefon, tablet, prohlížeč)
- **Windows:** [stáhnout OpenSosacTV.exe](https://github.com/oondraa/OpenSosacTV/releases/latest/download/OpenSosacTV.exe), program v Rustu
- **Kodi (televize):** https://oondraa.github.io/OpenSosacTV/kodi/ doplněk pro ovladač, Android TV, Fire TV i LibreELEC

## Instalace

- **Windows:** stáhni `OpenSosacTV.exe` a spusť ho, instalace není potřeba. Nové verze si stáhne sám (Profil → Aktualizace).
- **iPhone:** Safari → Sdílet → Přidat na plochu
- **Android:** Chrome → ⋮ → Nainstalovat aplikaci
- **Kodi:** přidat zdroj `https://oondraa.github.io/OpenSosacTV/kodi/`, nainstalovat ze zipu `repository.opensosactv-1.0.0.zip`, pak z repozitáře OpenSosacTV. Nové verze si Kodi stáhne samo. Podrobně v [Kodi.md](Kodi.md).

## Přihlášení

Stačí účet Sosáč. Videa přehrává přehrávač Streamuj, ve kterém se stačí jednou přihlásit. Heslo se neukládá, v zařízení zůstává jen jeho otisk.

## Profily

Jeden účet může mít víc profilů bez hesel (Profil → Kdo se dívá). Každý má vlastní „Chci vidět“ a v Mém seznamu je vidět, co chtějí ostatní. Profily žijí jen v zařízení. Rozkoukané a dokoukané vede Sosáč na celý účet, ty jsou společné.

## Vývoj

### Web (`/`)

```bash
npm install
npm run dev     # http://localhost:5173
npm test
npm run build
```

Push do `main` se automaticky nasadí na GitHub Pages, včetně repozitáře pro Kodi (`/kodi/`, sestaví `kodi/tools/build_repo.py`).

### Windows (`desktop/`)

Rust a [egui](https://github.com/emilk/egui), titulková lišta jako v [OZBEAT](https://github.com/oondraa/OZBEAT). Přehrávač Streamuj běží ve WebView2, které je ve Windows 10 a 11 předinstalované.

```bash
cd desktop
cargo run             # vývoj
cargo test
cargo build --release # target/release/OpenSosacTV.exe
```

Vydání: zvednout verzi v `desktop/Cargo.toml`, přidat novinky do `desktop/src/ui/changelog.rs` a pushnout tag `v<verze>`. GitHub Actions sestaví exe a zveřejní ho ve Vydáních.

## Licence

GPL-2.0. Vychází z [plugin.video.sosac.unofficial](https://github.com/kodi-czsk/plugin.video.sosac.unofficial). Projekt není spojen se Sosáčem ani se Streamuj.tv.
