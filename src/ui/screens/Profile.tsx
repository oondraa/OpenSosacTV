import { useState } from 'react';
import { ArrowRightIcon, CaretRightIcon, SignOutIcon } from '@phosphor-icons/react';
import { setFocus } from '@noriginmedia/norigin-spatial-navigation';
import { useProfiles, useServices } from '../../app';
import { STREAM_QUALITIES } from '../../api';
import type { StreamQuality } from '../../api';
import { useStage } from '../components/Backdrop';
import { Button, Chip } from '../components/Buttons';
import { FocusGroup, Pressable } from '../components/focus';
import { FocusInput } from '../components/FocusInput';
import { Logo } from '../components/Logo';
import { useInitialFocus } from '../chrome';
import { storage } from '../../lib/storage';
import { navigate } from '../router';

export const ONBOARDED_KEY = 'onboarded';

export function Profile() {
  const { isLoggedIn, hasStreamuj } = useServices();
  useStage(undefined, 'dim');
  return isLoggedIn || hasStreamuj ? <Settings /> : <Login />;
}

/* ============================ Login ============================ */

function Login() {
  const { login, connectStreamuj } = useServices();
  const [form, setForm] = useState({ su: '', sp: '' });
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  useInitialFocus(['login-su']);

  const set = (k: keyof typeof form) => (e: React.ChangeEvent<HTMLInputElement>) => setForm((f) => ({ ...f, [k]: e.target.value }));

  async function submit() {
    if (busy) return;
    if (!form.su || !form.sp) {
      setError('Vyplň jméno a heslo.');
      return;
    }
    setBusy(true);
    setError(undefined);
    try {
      // Sosáč a Streamuj mají propojené účty: stejné jméno a heslo zkusíme na oba.
      // Streamuj (VIP) pouští filmy, Sosáč drží seznam a rozkoukané. Stačí jeden.
      let sosacError: Error | undefined;
      try {
        await login({ sosacUsername: form.su, sosacPassword: form.sp });
      } catch (e) {
        sosacError = e as Error;
      }
      try {
        await connectStreamuj(form.su, form.sp);
      } catch (e) {
        if (sosacError) throw e;
      }
      storage.set(ONBOARDED_KEY, true);
      navigate({ name: 'home' }, { replace: true });
    } catch (e) {
      setError((e as Error).message);
      void setFocus('login-su');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="center">
      <div className="login bezel">
        <div className="bezel__core">
          <Logo size={40} className="login__logo" />
          <h1 className="display display--md" style={{ marginTop: '1.5rem' }}>
            Filmy a seriály ze Sosáče. Konečně v pořádném kabátě.
          </h1>
          <FocusGroup focusKey="login-form" style={{ margin: '2rem 0 0.5rem', maxWidth: '26rem' }}>
            <div className="group-title">
              Účet Streamuj.tv <small>platí i pro Sosáč</small>
            </div>
            <div className="field" style={{ gap: '0.75rem' }}>
              <FocusInput focusKey="login-su" placeholder="Uživatelské jméno" value={form.su} onChange={set('su')} autoComplete="username" />
              <FocusInput
                focusKey="login-sp"
                placeholder="Heslo"
                type="password"
                value={form.sp}
                onChange={set('sp')}
                autoComplete="current-password"
                onSubmit={() => void submit()}
              />
            </div>
          </FocusGroup>
          <p className="error" role="alert">{error}</p>
          <FocusGroup className="detail__actions" focusKey="login-actions">
            <Button variant="primary" focusKey="login-submit" label={busy ? 'Ověřuji…' : 'Přihlásit'} icon={<ArrowRightIcon />} onPress={() => void submit()} disabled={busy} />
            <Button
              label="Bez účtu"
              onPress={() => {
                storage.set(ONBOARDED_KEY, true);
                navigate({ name: 'home' }, { replace: true });
              }}
            />
          </FocusGroup>
          <p className="note" style={{ marginTop: '1.5rem' }}>
            Filmy se přehrávají ze Streamuj.tv, celé je pustí účet s VIP. Heslo se neukládá, v zařízení zůstává jen
            jeho otisk.
          </p>
        </div>
      </div>
    </div>
  );
}

/* ============================ Nastavení ============================ */

const LANGUAGE_PRESETS: Array<{ label: string; value: string[] }> = [
  { label: 'Čeština, pak slovenština', value: ['CZ', 'SK', 'EN'] },
  { label: 'Slovenština, pak čeština', value: ['SK', 'CZ', 'EN'] },
  { label: 'Původní znění (EN)', value: ['EN', 'CZ', 'SK'] },
];

const QUALITY_LABEL: Record<StreamQuality, string> = { UHD: '4K', FHD: 'Full HD', HD: 'HD', SD: 'SD (úspora dat)' };

function cycle<T>(list: readonly T[], current: T): T {
  const i = list.indexOf(current);
  return list[(i + 1) % list.length]!;
}

function Settings() {
  const { session, preferences, updatePreferences, logout, settings, hasStreamuj, disconnectStreamuj } = useServices();
  const { active } = useProfiles();
  const [connecting, setConnecting] = useState(false);
  useInitialFocus([`profile-${active.id}`]);

  const langIdx = Math.max(0, LANGUAGE_PRESETS.findIndex((p) => p.value.join() === preferences.stream.languages.join()));
  const vip = session.streamujAccount?.vipUntil ? new Date(session.streamujAccount.vipUntil) : undefined;
  const vipActive = vip ? vip > new Date() : !!session.streamujAccount?.vip;

  return (
    <div className="center">
      <div className="settings">
        <div style={{ display: 'grid', gap: '1rem' }}>
          <span className="eyebrow">Profil</span>
          <h1 className="display display--md">{active.name}</h1>
          <div className="meta">
            <span>Účet: {session.streamuj?.username ?? session.sosac?.username}</span>
            {hasStreamuj && (
              <span className="tag" style={vipActive ? { background: 'rgba(48,209,88,0.18)' } : undefined}>
                {vipActive ? (vip ? `VIP do ${vip.toLocaleDateString('cs')}` : 'VIP aktivní') : 'Bez VIP, přehraje se jen ukázka'}
              </span>
            )}
          </div>
        </div>

        <Profiles />

        {(connecting || !hasStreamuj) && <ConnectStreamuj open={connecting} onOpen={() => setConnecting(true)} onDone={() => setConnecting(false)} />}

        <div className="bezel">
          <FocusGroup className="bezel__core" focusKey="settings-list" style={{ padding: '0.75rem', display: 'grid', gap: '0.25rem' }}>
            {hasStreamuj && (
              <>
                <SettingRow
                  label="Kvalita"
                  value={QUALITY_LABEL[preferences.stream.quality]}
                  onPress={() => updatePreferences({ stream: { ...preferences.stream, quality: cycle(STREAM_QUALITIES, preferences.stream.quality) } })}
                />
                <SettingRow
                  label="Jazyk"
                  value={LANGUAGE_PRESETS[langIdx]!.label}
                  onPress={() => updatePreferences({ stream: { ...preferences.stream, languages: LANGUAGE_PRESETS[(langIdx + 1) % LANGUAGE_PRESETS.length]!.value } })}
                />
                <SettingRow
                  label="Titulky u cizího zvuku"
                  value={preferences.autoSubtitles ? 'Zapnout automaticky' : 'Vypnuté'}
                  onPress={() => updatePreferences({ autoSubtitles: !preferences.autoSubtitles })}
                />
                <SettingRow label="Server Streamuj" value={`Lokace ${preferences.location}`} onPress={() => updatePreferences({ location: preferences.location === 1 ? 2 : 1 })} />
              </>
            )}
            <SettingRow label="Diagnostika připojení" value="Otevřít" onPress={() => window.open(`${import.meta.env.BASE_URL}diagnostics.html`, '_blank')} />
          </FocusGroup>
        </div>

        <FocusGroup className="detail__actions" focusKey="settings-actions">
          {hasStreamuj && !connecting && <Button label="Změnit účet Streamuj" onPress={() => setConnecting(true)} />}
          {hasStreamuj && !connecting && <Button label="Odpojit Streamuj" onPress={disconnectStreamuj} />}
          <Button label="Odhlásit" icon={<SignOutIcon />} onPress={logout} />
        </FocusGroup>
        <p className="note">
          API {settings.sosacDomain} · stream {settings.streamingProvider}. OpenSosacTV je neoficiální klient, nijak nespojený se Sosáčem ani Streamuj.tv.
        </p>
      </div>
    </div>
  );
}

/**
 * Profily bez hesel v rámci jednoho účtu. Každý má vlastní "Chci vidět",
 * rozkoukané a dokoukané jsou společné (Sosáč je vede jen na účet).
 */
function Profiles() {
  const { profiles, active, switchTo, add, rename, remove } = useProfiles();
  /** Otevřený formulář: nový profil, nebo přejmenování aktivního. */
  const [editing, setEditing] = useState<'add' | 'rename'>();
  const [name, setName] = useState('');

  function open(mode: 'add' | 'rename') {
    setEditing(mode);
    setName(mode === 'rename' ? active.name : '');
    setTimeout(() => void setFocus('profile-name'), 50);
  }

  function submit() {
    const n = name.trim();
    if (!n) return;
    if (editing === 'add') add(n);
    else rename(active.id, n);
    setEditing(undefined);
    setTimeout(() => void setFocus('profile-chips'), 50);
  }

  return (
    <div className="bezel">
      <FocusGroup className="bezel__core" focusKey="profiles" style={{ padding: '1.75rem', display: 'grid', gap: '1rem' }}>
        <div className="group-title" style={{ margin: 0 }}>
          Kdo se dívá <small>každý profil má vlastní Chci vidět</small>
        </div>
        <FocusGroup className="seasons no-scrollbar" focusKey="profile-chips" style={{ margin: 0, padding: 0 }}>
          {profiles.map((p) => (
            <Chip key={p.id} focusKey={`profile-${p.id}`} label={p.name} selected={p.id === active.id} onPress={() => switchTo(p.id)} />
          ))}
          <Chip focusKey="profile-add" label="+ Přidat profil" onPress={() => open('add')} />
        </FocusGroup>
        {editing ? (
          <>
            <FocusInput
              focusKey="profile-name"
              placeholder={editing === 'add' ? 'Jméno nového profilu' : 'Nové jméno'}
              value={name}
              onChange={(e) => setName(e.target.value)}
              autoComplete="off"
              onSubmit={submit}
            />
            <div className="detail__actions" style={{ marginTop: 0 }}>
              <Button variant="primary" label={editing === 'add' ? 'Přidat' : 'Uložit'} icon={<ArrowRightIcon />} onPress={submit} disabled={!name.trim()} />
              <Button label="Zrušit" onPress={() => setEditing(undefined)} />
            </div>
          </>
        ) : (
          <div className="detail__actions" style={{ marginTop: 0 }}>
            <Button label="Přejmenovat" onPress={() => open('rename')} />
            {profiles.length > 1 && <Button label={`Smazat profil ${active.name}`} onPress={() => remove(active.id)} />}
          </div>
        )}
        <p className="note" style={{ margin: 0 }}>
          Profily nemají hesla a žijí jen v tomto zařízení. Rozkoukané a dokoukané vede Sosáč na celý účet, takže jsou
          společné. Co přidáš na webu sosac.tv, uvidí všichni jako společné.
        </p>
      </FocusGroup>
    </div>
  );
}

function SettingRow({ label, value, onPress, focusKey }: { label: string; value: string; onPress: () => void; focusKey?: string }) {
  return (
    <Pressable className="setting" focusKey={focusKey} onPress={onPress}>
      <span>{label}</span>
      <span>
        {value}
        <CaretRightIcon />
      </span>
    </Pressable>
  );
}

/** Připojení účtu Streamuj k existující session: celá videa místo ukázky. */
function ConnectStreamuj({ open, onOpen, onDone }: { open: boolean; onOpen: () => void; onDone: () => void }) {
  const { connectStreamuj } = useServices();
  const [user, setUser] = useState('');
  const [pass, setPass] = useState('');
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);

  async function submit() {
    if (busy || !user || !pass) return;
    setBusy(true);
    setError(undefined);
    try {
      await connectStreamuj(user, pass);
      onDone();
    } catch (e) {
      setError((e as Error).message);
      void setFocus('connect-tu');
    } finally {
      setBusy(false);
    }
  }

  return (
    <div className="bezel">
      <FocusGroup className="bezel__core" focusKey="connect-streamuj" style={{ padding: '1.75rem', display: 'grid', gap: '1rem' }}>
        <div className="group-title" style={{ margin: 0 }}>
          Streamuj.tv <small>bez něj se přehraje jen ukázka</small>
        </div>
        {open ? (
          <>
            <div className="connect__fields">
              <FocusInput focusKey="connect-tu" placeholder="Jméno na Streamuj" value={user} onChange={(e) => setUser(e.target.value)} autoComplete="off" />
              <FocusInput focusKey="connect-tp" placeholder="Heslo" type="password" value={pass} onChange={(e) => setPass(e.target.value)} autoComplete="off" onSubmit={() => void submit()} />
            </div>
            <p className="error" role="alert" style={{ margin: 0 }}>{error}</p>
            <div className="detail__actions" style={{ marginTop: 0 }}>
              <Button variant="primary" label={busy ? 'Ověřuji…' : 'Připojit'} icon={<ArrowRightIcon />} onPress={() => void submit()} disabled={busy} />
              <Button label="Zrušit" onPress={onDone} />
            </div>
          </>
        ) : (
          <div className="detail__actions" style={{ marginTop: 0 }}>
            <Button
              focusKey="connect-open"
              label="Připojit Streamuj"
              icon={<ArrowRightIcon />}
              onPress={() => {
                onOpen();
                setTimeout(() => void setFocus('connect-tu'), 50);
              }}
            />
          </div>
        )}
        <p className="note" style={{ margin: 0 }}>
          Celé filmy pustí jen účet s VIP. Heslo se neukládá, zůstává jen jeho otisk a jde jen na Streamuj.
        </p>
      </FocusGroup>
    </div>
  );
}
