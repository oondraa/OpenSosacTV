import { useMemo } from 'react';
import { useMutation, useQueries, useQueryClient } from '@tanstack/react-query';
import { qk, useServices } from '../app';
import type { Episode, Movie, Page, Serial, SerialDetail } from '../api';
import { collect, franchiseOf } from '../lib/franchise';

/**
 * Díly stejné kolekce jako `item` (Dexter + spin-offy, Marvelovky…),
 * seřazené podle roku. Prázdné, když titul do žádné kolekce nepatří.
 */
export function useFranchise(item: Movie | Serial | undefined) {
  const { clients, ready } = useServices();
  const franchise = useMemo(() => (item ? franchiseOf(item) : undefined), [item]);
  const kind = item?.kind ?? 'movie';
  const results = useQueries({
    queries: (franchise?.queries ?? []).map((q) => ({
      // Stejný klíč jako hledání, výsledky se sdílí.
      queryKey: qk.search(kind, q),
      queryFn: ({ signal }: { signal: AbortSignal }) =>
        (kind === 'movie' ? clients.sosac.movieSearch(q, 1, signal) : clients.sosac.serialSearch(q, 1, signal)) as Promise<Page<Movie | Serial>>,
      enabled: ready,
      staleTime: 6 * 60 * 60 * 1000,
    })),
  });
  const stamp = results.map((r) => r.dataUpdatedAt).join();
  const items = useMemo(() => {
    if (!franchise || !item) return [];
    const pool = [item, ...results.flatMap((r) => r.data?.items ?? [])];
    const list = collect(franchise, pool);
    return list.length >= 2 ? list : [];
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [franchise, item, stamp]);
  return { franchise, items };
}

/* ------------------------------------------------------------------ zhlédnuto */

type Watchable = Movie | Episode;

function watchedState(it: Watchable, watched: boolean): Watchable['watch'] {
  const duration = it.duration ?? it.watch.duration;
  return watched
    ? { position: duration ?? 1, duration, progress: 1, finished: true }
    : { position: 0, duration, progress: 0, finished: false };
}

/**
 * Označí filmy nebo epizody jako zhlédnuté (pozice = celá délka) nebo to zruší
 * (pozice 0). Obrazovka se změní hned, na Sosáč jdou zápisy po třech naráz.
 */
export function useSetWatched() {
  const { clients } = useServices();
  const qc = useQueryClient();
  return useMutation({
    mutationFn: async ({ items, watched }: { items: Watchable[]; watched: boolean }) => {
      const queue = [...items];
      const worker = async () => {
        for (let it = queue.shift(); it; it = queue.shift()) {
          // Bez známé délky stačí velké číslo: Sosáč pozici ořízne na konec.
          const seconds = watched ? it.duration ?? it.watch.duration ?? 4 * 3600 : 0;
          await clients.sosac.saveWatchingTime(it.kind, it.id, seconds);
        }
      };
      await Promise.all([worker(), worker(), worker()]);
    },
    onMutate: ({ items, watched }) => {
      const ids = new Map(items.map((it) => [`${it.kind}:${it.id}`, it]));
      // Detail seriálu: přepsat stav dotčených epizod.
      qc.setQueriesData<{ serial: Serial; detail: SerialDetail }>({ queryKey: ['sosac', 'serial'] }, (old) => {
        if (!old?.detail) return old;
        let changed = false;
        const seasons = old.detail.seasons.map((s) => ({
          ...s,
          episodes: s.episodes.map((ep) => {
            if (!ids.has(`episode:${ep.id}`)) return ep;
            changed = true;
            return { ...ep, watch: watchedState(ep, watched) };
          }),
        }));
        return changed ? { ...old, detail: { ...old.detail, seasons } } : old;
      });
      for (const it of items) {
        if (it.kind === 'movie') qc.setQueryData<Movie>(qk.movie(it.id), (old) => (old ? { ...old, watch: watchedState(old, watched) } : old));
      }
    },
    onSettled: () => {
      // Rozkoukané, dokoukané a doporučení se přepočítají.
      void qc.invalidateQueries({ queryKey: ['sosac', 'list'] });
    },
  });
}

/** Epizody do (a včetně) `ep`: všechny dřívější série a díly této série až po něj. */
export function episodesUpTo(seasons: Array<{ number: number; episodes: Episode[] }>, ep: Episode): Episode[] {
  return seasons.flatMap((s) =>
    s.number < ep.season ? s.episodes : s.number === ep.season ? s.episodes.filter((e) => e.episode <= ep.episode) : [],
  );
}
