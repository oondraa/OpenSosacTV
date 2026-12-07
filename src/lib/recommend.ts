import type { Movie, Serial } from '../api';

/**
 * Doporučování bez serveru. Vkus se skládá z toho, co uživatel opravdu
 * sledoval (dokoukané, rozkoukané) a co chce vidět. Kandidáti (novinky,
 * populární, nejlépe hodnocené, tituly z oblíbených žánrů) se seřadí podle:
 *
 *   shoda s vkusem (žánry, režie, herci, země)
 *   + hodnocení (ČSFD/IMDb vyrovnané počtem hlasů, aby 95 % z 12 hlasů nevyhrálo)
 *   + čerstvost (novější rok, nedávno přidané)
 *
 * Co už člověk viděl, rozkoukal nebo má ve frontě, se nedoporučuje.
 */

export type Title = Movie | Serial;

export interface TasteSignal {
  item: Title;
  /** Jak silně titul vypovídá o vkusu: dokoukané 1, fronta 0.8, rozkoukané 0.6. */
  weight: number;
}

export interface Taste {
  genres: Map<string, number>;
  people: Map<string, number>;
  countries: Map<string, number>;
  /** Kolik titulů vkus tvoří. 0 = nic nevíme, řadí se jen podle kvality. */
  size: number;
}

export interface Recommendation {
  item: Title;
  score: number;
  /** Krátký důvod pro UI: "Krimi a Drama, jako Trýzeň". */
  reason: string;
}

const key = (s: string) => s.trim().toLowerCase();

function bump(map: Map<string, number>, k: string, w: number) {
  map.set(k, (map.get(k) ?? 0) + w);
}

/** Normalizuje mapu tak, aby nejsilnější položka měla 1. */
function normalize(map: Map<string, number>) {
  const max = Math.max(0, ...map.values());
  if (max > 0) for (const [k, v] of map) map.set(k, v / max);
}

export function buildTaste(signals: TasteSignal[]): Taste {
  const taste: Taste = { genres: new Map(), people: new Map(), countries: new Map(), size: 0 };
  const seen = new Set<string>();
  for (const { item, weight } of signals) {
    const id = `${item.kind}:${item.id}`;
    if (seen.has(id)) continue;
    seen.add(id);
    taste.size++;
    // Titul s osmi žánry nesmí převážit titul s jedním.
    const g = item.genres.length ? weight / Math.sqrt(item.genres.length) : 0;
    for (const genre of item.genres) bump(taste.genres, key(genre), g);
    for (const p of [...item.directors, ...item.cast.slice(0, 5)]) bump(taste.people, key(p), weight);
    for (const c of item.countries) bump(taste.countries, key(c), weight * 0.5);
  }
  normalize(taste.genres);
  normalize(taste.people);
  normalize(taste.countries);
  return taste;
}

/**
 * Hodnocení 0–1 vyrovnané počtem hlasů (bayesovský průměr). Titul bez hodnocení
 * dostane průměr katalogu, aby novinky bez hlasů úplně nezmizely.
 */
export function qualityScore(item: Title): number {
  const PRIOR = 0.6;
  const M = 400;
  const { csfd, csfdVotes, imdb, imdbVotes } = item.ratings;
  const parts: Array<[number, number]> = [];
  if (csfd) parts.push([csfd / 100, csfdVotes ?? M]);
  if (imdb) parts.push([imdb / 10, imdbVotes ?? M]);
  if (!parts.length) return PRIOR;
  const scores = parts.map(([r, v]) => (v * r + M * PRIOR) / (v + M));
  return scores.reduce((a, b) => a + b, 0) / scores.length;
}

/** 1 = letošní / přidané teď, klesá s věkem (po 3 letech na polovinu). */
export function freshnessScore(item: Title, now = new Date()): number {
  const year = now.getFullYear();
  let age = item.year ? Math.max(0, year - item.year) : 6;
  if (item.date) {
    const added = Date.parse(item.date);
    if (Number.isFinite(added)) age = Math.min(age, Math.max(0, (now.getTime() - added) / (365 * 864e5)));
  }
  return 1 / (1 + age / 3);
}

function affinity(item: Title, taste: Taste) {
  const genreHits = item.genres.map((g) => [g, taste.genres.get(key(g)) ?? 0] as const).sort((a, b) => b[1] - a[1]);
  // Průměr dvou nejsilnějších žánrů: jeden sdílený okrajový žánr nestačí.
  const top = genreHits.slice(0, 2);
  const genre = top.length ? top.reduce((a, [, v]) => a + v, 0) / Math.max(2, top.length) : 0;
  const people = [...item.directors, ...item.cast.slice(0, 8)].reduce((a, p) => Math.max(a, taste.people.get(key(p)) ?? 0), 0);
  const country = item.countries.reduce((a, c) => Math.max(a, taste.countries.get(key(c)) ?? 0), 0);
  return { value: Math.min(1, genre * 0.75 + people * 0.2 + country * 0.05), genres: genreHits.filter(([, v]) => v >= 0.35).map(([g]) => g), people };
}

export interface RecommendOptions {
  /** ID, která už uživatel zná ("movie:156"). */
  exclude?: Set<string>;
  /** Tituly, ze kterých vkus vznikl: pro text důvodu. */
  limit?: number;
  now?: Date;
  /** Pod tohle hodnocení (0–1) se nedoporučuje, ani když sedí žánr. */
  minQuality?: number;
}

export function recommend(candidates: Title[], taste: Taste, signals: TasteSignal[], opts: RecommendOptions = {}): Recommendation[] {
  const { exclude = new Set(), limit = 30, now = new Date(), minQuality = 0.5 } = opts;
  const personal = taste.size > 0;
  // S rostoucím počtem zhlédnutých titulů víc věříme vkusu.
  const trust = personal ? Math.min(1, 0.4 + taste.size / 20) : 0;
  const w = { taste: 0.55 * trust, quality: 0.3 + 0.35 * (1 - trust), fresh: 0.15 + 0.2 * (1 - trust) };

  const out = new Map<string, Recommendation>();
  for (const item of candidates) {
    const id = `${item.kind}:${item.id}`;
    if (exclude.has(id) || out.has(id)) continue;
    const quality = qualityScore(item);
    if (quality < minQuality) continue;
    const fresh = freshnessScore(item, now);
    const aff = personal ? affinity(item, taste) : { value: 0, genres: [], people: 0 };
    const score = w.taste * aff.value + w.quality * quality + w.fresh * fresh;
    out.set(id, { item, score, reason: reasonFor(item, aff, quality, fresh, signals) });
  }
  return diversify([...out.values()].sort((a, b) => b.score - a.score), limit);
}

/**
 * Ať řada není deset krimi seriálů za sebou: každý další titul se stejným
 * hlavním žánrem jde o kousek níž.
 */
function diversify(sorted: Recommendation[], limit: number): Recommendation[] {
  const used = new Map<string, number>();
  const adjusted = sorted.map((r) => {
    const g = key(r.item.genres[0] ?? '');
    const n = used.get(g) ?? 0;
    used.set(g, n + 1);
    return { r, s: r.score * Math.pow(0.94, n) };
  });
  return adjusted.sort((a, b) => b.s - a.s).slice(0, limit).map((x) => x.r);
}

function reasonFor(item: Title, aff: ReturnType<typeof affinity>, quality: number, fresh: number, signals: TasteSignal[]): string {
  if (aff.people >= 0.5) {
    const person = [...item.directors, ...item.cast].find((p) => signals.some((s) => s.item.directors.includes(p) || s.item.cast.includes(p)));
    if (person) return item.directors.includes(person) ? `Režie: ${person}` : `Hraje ${person}`;
  }
  if (aff.genres.length) {
    const like = signals
      .filter((s) => s.item.id !== item.id && s.item.genres.some((g) => aff.genres.includes(g)))
      .sort((a, b) => b.weight - a.weight)[0];
    const genres = aff.genres.slice(0, 2).join(' a ');
    return like ? `${genres}, jako ${like.item.title}` : genres;
  }
  if (fresh > 0.7 && quality > 0.7) return 'Vysoce hodnocená novinka';
  if (quality > 0.78) return 'Vysoké hodnocení';
  if (fresh > 0.7) return 'Novinka';
  return item.genres.slice(0, 2).join(', ');
}

/** Žánry, které má uživatel nejradši, sestupně (pro dotažení kandidátů). */
export function topGenres(taste: Taste, n = 3): string[] {
  return [...taste.genres.entries()].sort((a, b) => b[1] - a[1]).slice(0, n).map(([g]) => g);
}
