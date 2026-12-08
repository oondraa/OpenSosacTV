import { storage } from '../lib/storage';
import type { ServiceSettings } from './discovery';
import { sosacPasswordHash, streamujPasswordHash } from './hash';
import { ApiError } from './http';
import { SosacClient } from './sosac';
import type { SosacCredentials, WriteMode } from './sosac';
import { DEFAULT_STREAM_PREFERENCES, StreamujClient } from './streamuj';
import type { StreamLocation, StreamPreferences, StreamujAccount, StreamujCredentials } from './streamuj';

/**
 * Vše, co si klient pamatuje o uživateli. Jen hash hesla, ne čisté heslo.
 * Hash katalogu je ale fakticky ekvivalent hesla (API ho bere přímo), takže
 * zařízení musí být důvěryhodné. Tohle chování má i Kodi plugin.
 */
export interface Session {
  sosac: SosacCredentials | null;
  /**
   * Volitelný účet Streamuj. Bez něj Streamuj vydá jen ukázku videa.
   */
  streamuj?: StreamujCredentials | null;
  /** Výsledek posledního check-user, jen pro zobrazení. */
  streamujAccount?: { userId: number; vip?: boolean; vipUntil?: string };
}

export interface ClientPreferences {
  location: StreamLocation;
  writeMode: WriteMode;
  stream: StreamPreferences;
  /** Automaticky zapínat titulky, když je audio cizí. */
  autoSubtitles: boolean;
}

const SESSION_KEY = 'session';
const PREFS_KEY = 'preferences';

export const DEFAULT_PREFERENCES: ClientPreferences = {
  location: 1,
  writeMode: 'json-as-text',
  stream: DEFAULT_STREAM_PREFERENCES,
  autoSubtitles: true,
};

export const EMPTY_SESSION: Session = { sosac: null };

export function loadSession(): Session {
  const stored = storage.get<Session>(SESSION_KEY);
  return stored?.sosac ? { sosac: stored.sosac, streamuj: stored.streamuj ?? null, streamujAccount: stored.streamujAccount } : EMPTY_SESSION;
}

export function saveSession(s: Session): void {
  storage.set(SESSION_KEY, s);
}

export function clearSession(): void {
  storage.remove(SESSION_KEY);
}

export function loadPreferences(): ClientPreferences {
  const stored = storage.get<Partial<ClientPreferences>>(PREFS_KEY) ?? {};
  return {
    ...DEFAULT_PREFERENCES,
    ...stored,
    stream: { ...DEFAULT_PREFERENCES.stream, ...stored.stream },
  };
}

export function savePreferences(p: ClientPreferences): void {
  storage.set(PREFS_KEY, p);
}

export interface Clients {
  sosac: SosacClient;
  streamuj: StreamujClient;
}

export function createClients(settings: ServiceSettings, session: Session, prefs: ClientPreferences): Clients {
  return {
    sosac: new SosacClient({
      domain: settings.sosacDomain,
      credentials: session.sosac,
      writeMode: prefs.writeMode,
    }),
    streamuj: new StreamujClient({
      provider: settings.streamingProvider,
      credentials: session.streamuj ?? null,
      location: prefs.location,
    }),
  };
}

export interface LoginInput {
  sosacUsername: string;
  sosacPassword: string;
}

/** Ověří účet Sosáč a vrátí session k uložení. Nic neukládá sama, to dělá volající. */
export async function login(input: LoginInput, settings: ServiceSettings, prefs: ClientPreferences): Promise<Session> {
  const sosac: SosacCredentials = {
    username: input.sosacUsername.trim(),
    passwordHash: sosacPasswordHash(input.sosacUsername.trim(), input.sosacPassword),
  };
  try {
    await createClients(settings, { sosac }, prefs).sosac.verifyCredentials();
  } catch (err) {
    throw new Error(err instanceof ApiError && err.kind === 'unauthorized' ? 'Špatné jméno nebo heslo k Sosáči' : `Sosáč: ${(err as Error).message}`);
  }
  return { sosac };
}

/** Ověří účet Streamuj. Vrací přihlašovací údaje a stav účtu, při neplatném účtu hází. */
export async function verifyStreamuj(
  username: string,
  password: string,
  settings: ServiceSettings,
  prefs: ClientPreferences,
): Promise<{ credentials: StreamujCredentials; account: StreamujAccount }> {
  const credentials: StreamujCredentials = { username: username.trim(), passwordHash: streamujPasswordHash(password) };
  const client = createClients(settings, { sosac: null, streamuj: credentials }, prefs).streamuj;
  let account: StreamujAccount;
  try {
    account = await client.checkUser();
  } catch (err) {
    throw new Error(`Streamuj: ${(err as Error).message}`);
  }
  if (!account.valid) throw new Error('Streamuj.tv tohle jméno a heslo nezná.');
  return { credentials, account };
}
