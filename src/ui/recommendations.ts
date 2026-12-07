import { useMemo } from 'react';
import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useProfiles, useServices } from '../app';
import type { Movie, Page, Serial } from '../api';
import { isQueuedFor } from '../lib/profiles';
import { buildTaste, recommend, topGenres } from '../lib/recommend';
import type { Recommendation, TasteSignal, Title } from '../lib/recommend';
import { genreSlug } from './format';

const items = <T,>(r: PromiseSettledResult<Page<T>>): T[] => (r.status === 'fulfilled' ? r.value.items : []);

/**
 * Co uživatel opravdu sledoval a co chce vidět. Fronta je jedna na účet,
 * do vkusu jde jen to, co patří aktivnímu profilu.
 */
function useHistory() {
  const { clients, ready, isLoggedIn } = useServices();
  return useQuery({
    queryKey: ['sosac', 'reco', 'history', isLoggedIn],
    enabled: ready,
    staleTime: 5 * 60_000,
    queryFn: async ({ signal }) => {
      if (!isLoggedIn) return { finished: [], unfinished: [], queue: [] as Title[] };
      const s = clients.sosac;
      const r = await Promise.allSettled([
        s.movieList('finished', 1, signal),
        s.serialList('finished', 1, signal),
        s.movieList('unfinished', 1, signal),
        s.serialList('unfinished', 1, signal),
        s.movieList('queue', 1, signal),
        s.serialList('queue', 1, signal),
      ]);
      return {
        finished: [...items<Title>(r[0] as never), ...items<Title>(r[1] as never)],
        unfinished: [...items<Title>(r[2] as never), ...items<Title>(r[3] as never)],
        queue: [...items<Title>(r[4] as never), ...items<Title>(r[5] as never)],
      };
    },
  });
}

/** Novinky, populární a nejlépe hodnocené, plus tituly z oblíbených žánrů. */
function useCandidates(genres: string[]) {
  const { clients, ready } = useServices();
  const slugs = genres.map(genreSlug).filter((g) => g !== undefined).slice(0, 3);
  return useQuery<Title[]>({
    queryKey: ['sosac', 'reco', 'candidates', slugs],
    enabled: ready,
    staleTime: 15 * 60_000,
    placeholderData: keepPreviousData,
    queryFn: async ({ signal }) => {
      const s = clients.sosac;
      const r = await Promise.allSettled<Page<Movie> | Page<Serial>>([
        s.movieList('news-top-rated', 1, signal),
        s.movieList('news-popular', 1, signal),
        s.movieList('news-with-dubbing', 1, signal),
        s.movieList('last-added', 1, signal),
        s.movieList('top-rated', 1, signal),
        s.serialList('news-top-rated', 1, signal),
        s.serialList('news-popular', 1, signal),
        s.serialList('top-rated', 1, signal),
        ...slugs.flatMap((genre) => [
          s.movieBrowse({ by: 'by-genre', genre }, 1, signal),
          s.serialBrowse({ by: 'by-genre', genre }, 1, signal),
        ]),
      ]);
      return r.flatMap((x) => items<Title>(x as never));
    },
  });
}

export interface Recommendations {
  /** "Pro tebe": podle vkusu, kvality a čerstvosti. */
  forYou: Recommendation[];
  /** "Nejlepší novinky": letošní a loňské podle hodnocení, vkus jen trochu. */
  bestNew: Recommendation[];
  personal: boolean;
  isLoading: boolean;
}

export function useRecommendations(): Recommendations {
  const history = useHistory();
  const { state } = useProfiles();

  const { signals, exclude } = useMemo(() => {
    const h = history.data;
    const signals: TasteSignal[] = [];
    const exclude = new Set<string>();
    if (!h) return { signals, exclude };
    for (const item of h.finished) signals.push({ item, weight: 1 });
    for (const item of h.unfinished) signals.push({ item, weight: 0.6 });
    for (const item of h.queue) if (isQueuedFor(state, state.activeId, item.kind, item.id)) signals.push({ item, weight: 0.8 });
    // Nedoporučovat nic, co už účet zná (ani cizí frontu).
    for (const item of [...h.finished, ...h.unfinished, ...h.queue]) exclude.add(`${item.kind}:${item.id}`);
    return { signals, exclude };
  }, [history.data, state]);

  const taste = useMemo(() => buildTaste(signals), [signals]);
  const genres = useMemo(() => topGenres(taste), [taste]);
  const candidates = useCandidates(history.isSuccess ? genres : []);

  return useMemo(() => {
    const pool = candidates.data ?? [];
    const now = new Date();
    const forYou = recommend(pool, taste, signals, { exclude, limit: 30, now });
    const shown = new Set(forYou.slice(0, 12).map((r) => `${r.item.kind}:${r.item.id}`));
    const recent = pool.filter((i) => i.year && i.year >= now.getFullYear() - 1);
    const bestNew = recommend(recent, buildTaste([]), [], {
      exclude: new Set([...exclude, ...shown]),
      limit: 30,
      now,
      minQuality: 0.62,
    });
    return { forYou, bestNew, personal: taste.size > 0, isLoading: history.isLoading || candidates.isLoading };
  }, [candidates.data, taste, signals, exclude, history.isLoading, candidates.isLoading]);
}

/** Podobné tituly k detailu: stejné žánry a lidé, seřazené stejně jako doporučení. */
export function useSimilar(item: Title | undefined): Recommendation[] {
  const { clients, ready } = useServices();
  const slug = item?.genres.map(genreSlug).find((g) => g !== undefined);
  const kind = item?.kind ?? 'movie';
  const q = useQuery({
    queryKey: ['sosac', 'reco', 'similar', kind, slug],
    enabled: ready && !!slug,
    staleTime: 15 * 60_000,
    queryFn: async ({ signal }) => {
      const s = clients.sosac;
      const filter = { by: 'by-genre', genre: slug! } as const;
      const r = await Promise.allSettled<Page<Title>>([
        kind === 'movie' ? s.movieBrowse(filter, 1, signal) : s.serialBrowse(filter, 1, signal),
        kind === 'movie' ? s.movieBrowse(filter, 2, signal) : s.serialBrowse(filter, 2, signal),
      ]);
      return r.flatMap((x) => items(x));
    },
  });
  return useMemo(() => {
    if (!item || !q.data) return [];
    const signals = [{ item, weight: 1 }];
    return recommend(q.data, buildTaste(signals), signals, { exclude: new Set([`${item.kind}:${item.id}`]), limit: 20, minQuality: 0.45 });
  }, [item, q.data]);
}
