import { describe, expect, it } from 'vitest';
import { clusterByFranchise, collect, franchiseOf, rootOf } from '../src/lib/franchise';
import type { Titled } from '../src/lib/franchise';

let nextId = 1;
const m = (title: string, year: number, originalTitle?: string, genres: string[] = []): Titled => ({ kind: 'movie', id: nextId++, title, originalTitle, year, genres });
const s = (title: string, year: number, originalTitle?: string): Titled => ({ kind: 'serial', id: nextId++, title, originalTitle, year, genres: [] });

describe('rootOf', () => {
  it('odřízne podtitul, člen a číslo dílu', () => {
    expect(rootOf('Dexter: Original Sin')).toBe('dexter');
    expect(rootOf('The Avengers')).toBe('avengers');
    expect(rootOf('Iron Man 3')).toBe('iron man');
    expect(rootOf('Iron Man Three')).toBe('iron man');
    expect(rootOf('Back to the Future Part II')).toBe('back to the future');
    expect(rootOf('Kill Bill: Vol. 2')).toBe('kill bill');
    expect(rootOf('Toy Story 4')).toBe('toy story');
  });
});

describe('franchiseOf', () => {
  it('Dexter se spin-offy (data ze Sosáče)', () => {
    const dexter = s('Dexter', 2006);
    const pool = [dexter, s('Dexter: Original Sin', 2024), s('Dexter: Vzkříšení', 2025, 'Dexter: Resurrection'), s('Dextrova laboratoř', 1996, "Dexter's Laboratory")];
    const f = franchiseOf(dexter)!;
    expect(collect(f, pool).map((x) => x.year)).toEqual([2006, 2024, 2025]);
  });

  it('Marvelovky dohromady, Avengers z roku 1998 ne', () => {
    const endgame = m('Avengers: Endgame', 2019, 'Avengers: Infinity War - Part II');
    const pool = [
      endgame,
      m('The Avengers', 2012, 'Avengers Assemble'),
      m('Mstitelé', 1998, 'The Avengers'),
      m('Iron Man', 2008),
      m('Iron Man', 2007, 'The Invincible Iron Man'),
      m('Strážci Galaxie', 2014, 'Guardians of the Galaxy'),
      m('Lego Marvel Avengers: Rudý poplach', 2023, 'Lego Marvel Avengers: Code Red'),
    ];
    const f = franchiseOf(endgame)!;
    expect(f.id).toBe('mcu');
    expect(collect(f, pool).map((x) => x.title)).toEqual(['Iron Man', 'The Avengers', 'Strážci Galaxie', 'Avengers: Endgame']);
  });

  it('Harry Potter bez dokumentů', () => {
    const hp = m('Harry Potter a Kámen mudrců', 2001, "Harry Potter and the Sorcerer's Stone");
    const pool = [
      hp,
      m('Harry Potter a Tajemná komnata', 2002, 'Harry Potter and the Chamber of Secrets'),
      m('Harry Potter: A History of Magic', 2017, undefined, ['Dokumentární']),
      m('Fantastická zvířata a kde je najít', 2016, 'Fantastic Beasts and Where to Find Them'),
    ];
    expect(collect(franchiseOf(hp)!, pool).map((x) => x.year)).toEqual([2001, 2002, 2016]);
  });

  it('stejné české jméno, jiný originál = jiný titul', () => {
    const a = m('Strážci', 2012);
    const b = m('Strážci', 2024, 'The Watchers');
    expect(franchiseOf(a)!.match(b)).toBe(false);
  });
});

describe('clusterByFranchise', () => {
  it('přisune díly k prvnímu výskytu', () => {
    const items = [m('Iron Man 2', 2010), m('Pulp Fiction', 1994), m('Thor', 2011), m('Matrix', 1999, 'The Matrix'), m('Iron Man', 2008)];
    expect(clusterByFranchise(items).map((x) => x.title)).toEqual(['Iron Man 2', 'Iron Man', 'Thor', 'Pulp Fiction', 'Matrix']);
  });
});
