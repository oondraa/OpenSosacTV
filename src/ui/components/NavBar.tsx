import { FilmSlateIcon, HouseIcon, MagnifyingGlassIcon, StackIcon, TelevisionSimpleIcon } from '@phosphor-icons/react';
import type { ReactNode } from 'react';
import { useProfileInitial } from '../../app';
import { navigate } from '../router';
import type { Route } from '../router';
import { FocusGroup, Pressable } from './focus';
import { LogoMark } from './Logo';

type TabName = 'search' | 'home' | 'movies' | 'serials' | 'my' | 'profile';

const ITEMS: Array<{ name: TabName; label: string; icon: ReactNode }> = [
  { name: 'search', label: 'Hledat', icon: <MagnifyingGlassIcon /> },
  { name: 'home', label: 'Domů', icon: <HouseIcon /> },
  { name: 'movies', label: 'Filmy', icon: <FilmSlateIcon /> },
  { name: 'serials', label: 'Seriály', icon: <TelevisionSimpleIcon /> },
  { name: 'my', label: 'Můj seznam', icon: <StackIcon /> },
];

/** Ke které položce lišty patří obrazovka (detail patří k Domů). */
export function railTab(route: Route): TabName {
  return (['search', 'movies', 'serials', 'my', 'profile'] as const).find((n) => n === route.name) ?? 'home';
}

/**
 * Svislá lišta vlevo (jako TV aplikace a doplněk pro Kodi). Sbalená ukazuje
 * ikony, s fokusem nebo pod myší se rozbalí s názvy. Ovladačem se na ni
 * dostaneš šipkou doleva nebo tlačítkem Zpět, myší je vždy po ruce.
 */
export function NavBar({ route }: { route: Route }) {
  const initial = useProfileInitial();
  const active = railTab(route);
  // Mezi záložkami se historie nevrší (Zpět pak vede na Domů). Z detailu
  // se jde dopředu, aby se Zpět dalo vrátit na detail.
  const onTab = ITEMS.some((t) => t.name === route.name) || route.name === 'profile';
  const go = (name: TabName) => navigate({ name } as Route, { replace: onTab });

  return (
    <FocusGroup as="nav" focusKey="nav" className="rail" preferredChild={`nav-${active}`} trap={['up', 'down', 'left']}>
      <a className="rail__brand" href="#/" aria-label="OpenSosacTV, domů" tabIndex={-1}>
        <LogoMark size={40} />
        <span className="rail__label rail__wordmark">
          Open<b>Sosac</b>
        </span>
      </a>
      <div className="rail__items">
        {ITEMS.map((t) => (
          <Pressable
            key={t.name}
            className={`rail__item ${active === t.name ? 'is-active' : ''}`}
            focusKey={`nav-${t.name}`}
            ariaLabel={t.label}
            scroll="none"
            onPress={() => go(t.name)}
          >
            <span className="rail__icon">{t.icon}</span>
            <span className="rail__label">{t.label}</span>
          </Pressable>
        ))}
      </div>
      <Pressable
        className={`rail__item rail__item--profile ${active === 'profile' ? 'is-active' : ''}`}
        focusKey="nav-profile"
        ariaLabel="Profil"
        scroll="none"
        onPress={() => go('profile')}
      >
        <span className="rail__icon">
          <span className="rail__avatar">{initial}</span>
        </span>
        <span className="rail__label">Profil</span>
      </Pressable>
    </FocusGroup>
  );
}
