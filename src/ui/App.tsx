import { useEffect, useMemo, useRef, useState } from 'react';
import { getCurrentFocusKey, init as initSpatialNavigation, setFocus } from '@noriginmedia/norigin-spatial-navigation';
import { useRemoteKeys, useServices } from '../app';
import { storage } from '../lib/storage';
import { StageProvider } from './components/Backdrop';
import { FocusGroup } from './components/focus';
import { NavBar } from './components/NavBar';
import { TabBar } from './components/TabBar';
import { useIsPhone } from './useIsPhone';
import { ChromeContext } from './chrome';
import { initInputModeTracking } from './input';
import { hideSplash } from './splash';
import { WhatsNew, useWhatsNew } from './components/WhatsNew';
import { goBack, installBackGuard, navigate, useRoute } from './router';
import type { Route } from './router';
import { Browse } from './screens/Browse';
import { MovieDetail, SerialDetail } from './screens/Detail';
import { Home } from './screens/Home';
import { MyList } from './screens/MyList';
import { Player } from './screens/Player';
import { ONBOARDED_KEY, Profile } from './screens/Profile';
import { Search } from './screens/Search';

initInputModeTracking();

initSpatialNavigation({
  // DOM fokus kvůli klávesnici na TV u textových polí; scroll řídíme sami.
  shouldFocusDOMNode: true,
  domNodeFocusOptions: { preventScroll: true },
  // Držení šipky na ovladači: plynulý pohyb, ne 30 skoků za sekundu.
  throttle: 110,
  throttleKeypresses: true,
});

export function App() {
  return (
    <StageProvider>
      <Shell />
      <div className="grain" aria-hidden />
    </StageProvider>
  );
}

function Shell() {
  const route = useRoute();
  const { ready, isLoggedIn } = useServices();
  // Lišta vlevo se neschovává; obrazovky to dál můžou chtít, je to bez efektu.
  const [, setTucked] = useState(false);
  const phone = useIsPhone();
  const chrome = useMemo(() => ({ setTucked }), []);
  // Kdo už aplikaci dřív otevřel, dostane po aktualizaci přehled novinek.
  const whatsNew = useWhatsNew(isLoggedIn || !!storage.get(ONBOARDED_KEY));

  // První spuštění bez účtu: nabídnout přihlášení (jde i přeskočit).
  useEffect(() => {
    if (ready && !isLoggedIn && !storage.get(ONBOARDED_KEY) && route.name === 'home') {
      navigate({ name: 'profile' }, { replace: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [ready]);

  /*
   * Zpět vždy jedním stiskem tam, kam člověk čeká:
   *  - detail → předchozí obrazovka,
   *  - Filmy, Seriály, Můj seznam, Hledat, Profil → Domů,
   *  - Domů → lišta vlevo (odtud kamkoliv), na telefonu nahoru.
   * Stejně se chová Escape/Backspace, Zpět ovladače, myši i prohlížeče.
   */
  const routeRef = useRef<Route>(route);
  routeRef.current = route;
  const back = useRef(() => {});
  back.current = () => {
    const r = routeRef.current;
    if (r.name === 'movie' || r.name === 'serial' || r.name === 'play') {
      goBack();
      return;
    }
    if (r.name !== 'home') {
      navigate({ name: 'home' }, { replace: true });
      return;
    }
    document.querySelector('.screen')?.scrollTo({ top: 0, behavior: 'smooth' });
    const onNav = getCurrentFocusKey()?.startsWith('nav');
    // Aplikace pro Android TV: Zpět na liště na Domů aplikaci zavře, jako u Netflixu.
    const android = (window as { OsctvAndroid?: { exit(): void } }).OsctvAndroid;
    if (onNav && android) {
      android.exit();
      return;
    }
    if (!phone && !onNav) void setFocus('nav-home');
  };

  useEffect(() => installBackGuard(() => back.current()), []);

  // Po myši nic nemá fokus a šipky by nic nedělaly. První šipka nebo OK
  // vybere první viditelný prvek obrazovky (ne lištu), další už se pohybují.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (!['ArrowUp', 'ArrowDown', 'ArrowLeft', 'ArrowRight', 'Enter'].includes(e.key)) return;
      if (e.target instanceof HTMLInputElement) return;
      const current = getCurrentFocusKey();
      const el = current ? document.querySelector(`[data-fk="${CSS.escape(current)}"]`) : null;
      // Fokus je vidět, šipka se zpracuje normálně. Když je mimo obraz
      // (odscrollováno myší), začneme od toho, co člověk vidí.
      if (el) {
        const r = el.getBoundingClientRect();
        if (r.bottom > 0 && r.top < innerHeight) return;
      }
      const first = [...document.querySelectorAll<HTMLElement>('main [data-fk]')].find((el) => {
        const r = el.getBoundingClientRect();
        return r.width > 0 && r.bottom > 0 && r.top < innerHeight && r.right > 0 && r.left < innerWidth && !(el as HTMLButtonElement).disabled;
      });
      if (!first) return;
      e.preventDefault();
      e.stopImmediatePropagation();
      void setFocus(first.dataset.fk!);
    };
    window.addEventListener('keydown', onKey, { capture: true });
    return () => window.removeEventListener('keydown', onKey, { capture: true });
  }, []);

  useRemoteKeys((key, e) => {
    if (key !== 'back' || e.defaultPrevented) return;
    back.current();
    return true;
  }, route.name !== 'play' && !whatsNew.show);

  useEffect(() => {
    if (ready) hideSplash();
  }, [ready]);

  if (!ready) return null;
  if (whatsNew.show) return <WhatsNew onClose={whatsNew.dismiss} />;

  const isPlayer = route.name === 'play';
  return (
    <ChromeContext.Provider value={chrome}>
      {!isPlayer && !phone && <NavBar route={route} />}
      {!isPlayer && phone && <TabBar route={route} />}
      {/* Obsah je jedna skupina: nahoru a dolů z ní fokus neuteče do lišty, tam jen doleva. */}
      <FocusGroup focusKey="content" trap={['up', 'down']} remember={false}>
      <main key={route.name === 'play' ? 'play' : `${route.name}-${'id' in route ? route.id : ''}`}>
        {route.name === 'home' && <Home />}
        {route.name === 'movies' && <Browse kind="movie" />}
        {route.name === 'serials' && <Browse kind="serial" />}
        {route.name === 'my' && <MyList />}
        {route.name === 'search' && <Search />}
        {route.name === 'profile' && <Profile />}
        {route.name === 'movie' && <MovieDetail id={route.id} />}
        {route.name === 'serial' && <SerialDetail id={route.id} />}
        {route.name === 'play' && <Player kind={route.kind} id={route.id} serialId={route.serialId} />}
      </main>
      </FocusGroup>
    </ChromeContext.Provider>
  );
}
