import { describe, expect, it } from 'vitest';
import type { Movie } from '../src/api';
import { buildTaste, freshnessScore, qualityScore, recommend, topGenres } from '../src/lib/recommend';

const NOW = new Date('2026-12-07');

function movie(id: number, over: Partial<Movie> = {}): Movie {
  return {
    id,
    kind: 'movie',
    title: `Film ${id}`,
    names: {},
    languages: [],
    genres: [],
    countries: [],
    ratings: {},
    watch: { position: null, progress: 0, finished: false },
    directors: [],
    writers: [],
    cast: [],
    ...over,
  };
}

describe('doporučování', () => {
  it('vkus vychází ze žánrů zhlédnutých titulů', () => {
    const taste = buildTaste([
      { item: movie(1, { genres: ['Krimi', 'Drama'] }), weight: 1 },
      { item: movie(2, { genres: ['Krimi'] }), weight: 1 },
      { item: movie(3, { genres: ['Komedie'] }), weight: 0.6 },
    ]);
    expect(topGenres(taste, 1)).toEqual(['krimi']);
    expect(taste.size).toBe(3);
  });

  it('málo hlasů neudělá z průměrného filmu hit', () => {
    const few = qualityScore(movie(1, { ratings: { csfd: 95, csfdVotes: 12 } }));
    const many = qualityScore(movie(2, { ratings: { csfd: 85, csfdVotes: 20000 } }));
    expect(many).toBeGreaterThan(few);
  });

  it('novější titul je čerstvější', () => {
    expect(freshnessScore(movie(1, { year: 2026 }), NOW)).toBeGreaterThan(freshnessScore(movie(2, { year: 2015 }), NOW));
  });

  it('podle vkusu vyhraje oblíbený žánr nad stejně hodnoceným jiným', () => {
    const signals = [{ item: movie(1, { genres: ['Krimi', 'Thriller'], title: 'Trýzeň' }), weight: 1 }];
    const taste = buildTaste(signals);
    const ratings = { csfd: 75, csfdVotes: 5000 };
    const out = recommend(
      [movie(10, { genres: ['Komedie'], year: 2026, ratings }), movie(11, { genres: ['Krimi', 'Thriller'], year: 2026, ratings })],
      taste,
      signals,
      { now: NOW },
    );
    expect(out[0]!.item.id).toBe(11);
    expect(out[0]!.reason).toContain('jako Trýzeň');
  });

  it('nedoporučí, co už člověk viděl, ani slabé tituly', () => {
    const out = recommend(
      [movie(1, { ratings: { csfd: 80, csfdVotes: 9000 } }), movie(2, { ratings: { csfd: 20, csfdVotes: 9000 } }), movie(3, { ratings: { csfd: 70 } })],
      buildTaste([]),
      [],
      { exclude: new Set(['movie:1']), now: NOW },
    );
    expect(out.map((r) => r.item.id)).toEqual([3]);
  });

  it('bez historie řadí podle hodnocení a čerstvosti', () => {
    const out = recommend(
      [movie(1, { year: 2010, ratings: { csfd: 70, csfdVotes: 5000 } }), movie(2, { year: 2026, ratings: { csfd: 82, csfdVotes: 5000 } })],
      buildTaste([]),
      [],
      { now: NOW },
    );
    expect(out[0]!.item.id).toBe(2);
    expect(out[0]!.reason).toBe('Vysoce hodnocená novinka');
  });
});
