/**
 * Série a kolekce: Dexter se svými spin-offy, všechny Marvelovky, Harry Potter…
 *
 * Sosáč kolekce nezná, takže je skládáme sami:
 *  1. ručně popsané velké kolekce (MCU, Star Wars, Pán prstenů…), kde se díly
 *     jmenují různě,
 *  2. obecně podle "kořene" názvu: "Dexter: Original Sin", "Iron Man 3" nebo
 *     "Back to the Future Part II" mají kořen "dexter", "iron man", "back to the future".
 *
 * Kořen se počítá z originálního (anglického) názvu, když ho Sosáč zná, jinak
 * z českého. Členy kolekce pak dohledá hledání Sosáče (viz ui/franchise.ts).
 */

export interface Titled {
  kind: 'movie' | 'serial' | 'episode';
  id: number;
  title: string;
  originalTitle?: string;
  year?: number;
  genres: string[];
}

export interface Franchise {
  id: string;
  /** Nadpis řady na detailu. */
  name: string;
  /** Co hledat na Sosáči, aby se našly všechny díly. */
  queries: string[];
  match(t: Titled): boolean;
}

const NUMBER_WORDS = 'one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen';

/** Malá písmena, bez diakritiky, "&" jako "and", interpunkce pryč. */
export function normalize(s: string): string {
  return s
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/&/g, ' and ')
    .replace(/['’`]/g, '')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
}

/** Kořen názvu: "The Avengers: Age of Ultron" → "avengers", "Saw III" → "saw". */
export function rootOf(title: string): string {
  // Podtitul za dvojtečkou nebo pomlčkou nepatří ke kořeni.
  const head = title.split(/\s*[:–—]\s*|\s+-\s+/)[0] ?? title;
  let n = normalize(head).replace(/^(the|a|an) /, '');
  const tail = new RegExp(`\\s+(part|cast|dil|chapter|vol|volume|kapitola)?\\s*(\\d+|[ivx]+|${NUMBER_WORDS})$`);
  for (let i = 0; i < 3; i++) {
    const next = n.replace(tail, '').trim();
    if (next === n || !next) break;
    n = next;
  }
  return n;
}

/** Kořen titulu: z originálního názvu, když ho Sosáč zná. */
export function titleRoot(t: Pick<Titled, 'title' | 'originalTitle'>): string {
  return rootOf(t.originalTitle || t.title);
}

/* ------------------------------------------------------------------ ručně popsané kolekce */

const DOCUMENTARY = /dokument/i;

/** MCU: originální názvy s rokem. "The Avengers" z roku 1998 tak do MCU nespadne. */
const MCU: Array<[string, number]> = [
  ['Iron Man', 2008], ['The Incredible Hulk', 2008], ['Iron Man 2', 2010], ['Thor', 2011],
  ['Captain America: The First Avenger', 2011], ['The Avengers', 2012], ['Avengers Assemble', 2012],
  ['Iron Man 3', 2013], ['Iron Man Three', 2013], ['Thor: The Dark World', 2013],
  ['Captain America: The Winter Soldier', 2014], ['Guardians of the Galaxy', 2014],
  ['Avengers: Age of Ultron', 2015], ['Ant-Man', 2015], ['Captain America: Civil War', 2016],
  ['Doctor Strange', 2016], ['Guardians of the Galaxy Vol. 2', 2017], ['Spider-Man: Homecoming', 2017],
  ['Thor: Ragnarok', 2017], ['Black Panther', 2018], ['Avengers: Infinity War', 2018],
  ['Ant-Man and the Wasp', 2018], ['Captain Marvel', 2019], ['Avengers: Endgame', 2019],
  ['Spider-Man: Far from Home', 2019], ['Black Widow', 2021], ['Shang-Chi and the Legend of the Ten Rings', 2021],
  ['Eternals', 2021], ['Spider-Man: No Way Home', 2021], ['Doctor Strange in the Multiverse of Madness', 2022],
  ['Thor: Love and Thunder', 2022], ['Black Panther: Wakanda Forever', 2022],
  ['Ant-Man and the Wasp: Quantumania', 2023], ['Guardians of the Galaxy Vol. 3', 2023], ['The Marvels', 2023],
  ['Deadpool & Wolverine', 2024], ['Captain America: Brave New World', 2025], ['Thunderbolts*', 2025],
  ['The Fantastic Four: First Steps', 2025], ['Avengers: Doomsday', 2026], ['Spider-Man: Brand New Day', 2026],
];
const MCU_NAMES = new Map<string, number[]>();
for (const [name, year] of MCU) {
  const k = normalize(name);
  MCU_NAMES.set(k, [...(MCU_NAMES.get(k) ?? []), year]);
}

function isMcu(t: Titled): boolean {
  if (t.kind !== 'movie' || !t.year) return false;
  // Originál smí mít rok o jedna vedle (premiéra vs. vydání), český název jen přesně,
  // jinak by se přidal třeba animovaný "Iron Man" z roku 2007.
  const hit = (n: string | undefined, tolerance: number) =>
    !!n && !!MCU_NAMES.get(normalize(n))?.some((y) => Math.abs(y - t.year!) <= tolerance);
  return hit(t.originalTitle, 1) || hit(t.title, 0);
}

interface Curated {
  id: string;
  name: string;
  queries: string[];
  /** Začátky normalizovaného názvu (originálu nebo českého). */
  prefixes: string[];
}

const CURATED: Curated[] = [
  { id: 'hp', name: 'Harry Potter a Fantastická zvířata', queries: ['Harry Potter', 'Fantastická zvířata'], prefixes: ['harry potter and', 'harry potter a ', 'fantastic beasts', 'fantasticka zvirata'] },
  { id: 'sw', name: 'Star Wars', queries: ['Star Wars'], prefixes: ['star wars', 'rogue one', 'solo a star wars'] },
  { id: 'lotr', name: 'Pán prstenů a Hobit', queries: ['Pán prstenů', 'Hobit'], prefixes: ['the lord of the rings', 'lord of the rings', 'the hobbit', 'pan prstenu', 'hobit'] },
  { id: 'ff', name: 'Rychle a zběsile', queries: ['Rychle a zběsile', 'Fast'], prefixes: ['the fast and the furious', 'fast and furious', '2 fast 2 furious', 'fast five', 'fast x', 'furious 7', 'the fate of the furious', 'f9', 'rychle a zbesile'] },
  { id: 'mi', name: 'Mission: Impossible', queries: ['Mission: Impossible'], prefixes: ['mission impossible'] },
  { id: 'jurassic', name: 'Jurský park', queries: ['Jurský', 'Jurassic'], prefixes: ['jurassic', 'jursky'] },
  { id: 'potc', name: 'Piráti z Karibiku', queries: ['Piráti z Karibiku'], prefixes: ['pirates of the caribbean', 'pirati z karibiku'] },
  { id: 'xmen', name: 'X-Men', queries: ['X-Men', 'Wolverine', 'Deadpool', 'Logan'], prefixes: ['x men', 'x2', 'the wolverine', 'x men origins', 'logan', 'deadpool', 'the new mutants'] },
  { id: 'matrix', name: 'Matrix', queries: ['Matrix'], prefixes: ['the matrix', 'matrix'] },
  { id: 'shrek', name: 'Shrek', queries: ['Shrek'], prefixes: ['shrek'] },
  { id: 'twilight', name: 'Twilight sága', queries: ['Twilight'], prefixes: ['twilight', 'the twilight saga'] },
  { id: 'apes', name: 'Planeta opic', queries: ['Planeta opic'], prefixes: ['planet of the apes', 'rise of the planet', 'dawn of the planet', 'war for the planet', 'kingdom of the planet'] },
  { id: 'minions', name: 'Já, padouch a Mimoni', queries: ['Já, padouch', 'Mimoni'], prefixes: ['despicable me', 'minions'] },
  { id: 'alien', name: 'Vetřelec', queries: ['Vetřelec', 'Prometheus'], prefixes: ['alien', 'prometheus'] },
  { id: 'terminator', name: 'Terminátor', queries: ['Terminátor'], prefixes: ['terminator', 'the terminator'] },
  { id: 'rocky', name: 'Rocky a Creed', queries: ['Rocky', 'Creed'], prefixes: ['rocky', 'creed'] },
  { id: 'indy', name: 'Indiana Jones', queries: ['Indiana Jones'], prefixes: ['indiana jones', 'raiders of the lost ark'] },
  { id: 'diehard', name: 'Smrtonosná past', queries: ['Smrtonosná past'], prefixes: ['die hard', 'live free or die hard', 'a good day to die hard'] },
  { id: 'bourne', name: 'Bourne', queries: ['Bourne'], prefixes: ['the bourne', 'bourne', 'jason bourne'] },
  { id: 'transformers', name: 'Transformers', queries: ['Transformers', 'Bumblebee'], prefixes: ['transformers', 'bumblebee'] },
  { id: 'madmax', name: 'Šílený Max', queries: ['Šílený Max', 'Furiosa'], prefixes: ['mad max', 'furiosa'] },
  { id: 'batman-nolan', name: 'Temný rytíř', queries: ['Temný rytíř', 'Batman začíná'], prefixes: ['batman begins', 'the dark knight'] },
  { id: 'johnwick', name: 'John Wick', queries: ['John Wick', 'Ballerina'], prefixes: ['john wick', 'from the world of john wick'] },
];

function matchesPrefix(t: Titled, c: Curated): boolean {
  return [t.originalTitle, t.title].some((n) => {
    if (!n) return false;
    const norm = normalize(n);
    return c.prefixes.some((p) => norm === p.trim() || norm.startsWith(p.endsWith(' ') ? p : `${p} `) || norm === p);
  });
}

const MCU_FRANCHISE: Franchise = {
  id: 'mcu',
  name: 'Marvel Cinematic Universe',
  queries: ['Avengers', 'Iron Man', 'Thor', 'Captain America', 'Kapitán Amerika', 'Strážci Galaxie', 'Ant-Man', 'Black Panther',
    'Doctor Strange', 'Spider-Man', 'Black Widow', 'Captain Marvel', 'Shang-Chi', 'Eternals', 'Hulk', 'Deadpool', 'Thunderbolts',
    'Marvels', 'Fantastická čtyřka'],
  match: isMcu,
};

/** Do které kolekce titul patří. Epizody se počítají podle seriálu, ne samy. */
export function franchiseOf(t: Titled): Franchise | undefined {
  if (t.kind === 'episode' || DOCUMENTARY.test(t.genres.join(' '))) return undefined;
  if (isMcu(t)) return MCU_FRANCHISE;
  const c = t.kind === 'movie' ? CURATED.find((x) => matchesPrefix(t, x)) : undefined;
  if (c) {
    return { id: c.id, name: c.name, queries: c.queries, match: (x) => x.kind === 'movie' && !DOCUMENTARY.test(x.genres.join(' ')) && matchesPrefix(x, c) };
  }
  const root = titleRoot(t);
  // Krátké kořeny ("up", "it") by spojily nesouvisející tituly.
  if (root.length < 3) return undefined;
  const kind = t.kind;
  const display = rootOf(t.title);
  return {
    id: `${kind}:${root}`,
    name: `${capitalize(display)}: všechny díly`,
    queries: [...new Set([t.originalTitle ? rootOf(t.originalTitle) : '', display].filter((q) => q.length >= 3))],
    match: (x) => x.kind === kind && !DOCUMENTARY.test(x.genres.join(' ')) && titleRoot(x) === root,
  };
}

function capitalize(s: string) {
  return s.replace(/\b\p{L}/gu, (c) => c.toUpperCase());
}

/** Díly kolekce seřazené podle roku, bez duplicit. */
export function collect<T extends Titled>(f: Franchise, pool: T[]): T[] {
  const seen = new Set<string>();
  const out: T[] = [];
  for (const t of pool) {
    const k = `${t.kind}:${t.id}`;
    if (seen.has(k) || !f.match(t)) continue;
    seen.add(k);
    out.push(t);
  }
  return out.sort((a, b) => (a.year ?? 9999) - (b.year ?? 9999) || a.title.localeCompare(b.title, 'cs'));
}

/**
 * Seřadí řadu tak, aby díly stejné kolekce stály vedle sebe: zůstanou na místě
 * prvního z nich, ostatní se k němu přisunou (podle roku).
 */
export function clusterByFranchise<T extends Titled>(items: T[]): T[] {
  const groups = new Map<string, T[]>();
  const order: Array<string> = [];
  items.forEach((t, i) => {
    const id = franchiseOf(t)?.id ?? `solo:${i}`;
    if (!groups.has(id)) {
      groups.set(id, []);
      order.push(id);
    }
    groups.get(id)!.push(t);
  });
  return order.flatMap((id) => {
    const g = groups.get(id)!;
    if (g.length < 2) return g;
    const [first, ...rest] = g;
    return [first!, ...rest.sort((a, b) => (a.year ?? 9999) - (b.year ?? 9999))];
  });
}
