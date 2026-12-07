import { useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { ArrowCounterClockwiseIcon, ArrowLeftIcon, CaretLeftIcon, CheckCircleIcon, CheckIcon, CircleIcon, ListChecksIcon, PlayIcon, PlusIcon } from '@phosphor-icons/react';
import { useMovie, useMyQueueIds, useProfiles, useQueueIds, useSerial, useServices, useToggleQueue } from '../../app';
import { ownersOf } from '../../lib/profiles';
import { formatEpisodeCode } from '../../api';
import type { Episode, MediaItem, Movie, Season, Serial } from '../../api';
import { useStage } from '../components/Backdrop';
import { Button, Chip } from '../components/Buttons';
import { FadeImg } from '../components/Card';
import { FocusGroup, Pressable } from '../components/focus';
import { Row } from '../components/Row';
import { useChrome, useInitialFocus } from '../chrome';
import { formatDuration, languageLabel, plural, qualityLabel, remainingLabel } from '../format';
import { openDetail, play, playFromStart, recallItem } from '../itemStore';
import { goBack } from '../router';
import { useIsPhone } from '../useIsPhone';
import { useSimilar } from '../recommendations';
import { episodesUpTo, useFranchise, useSetWatched } from '../franchise';

/*
 * Detail titulu ve třech patrech:
 *  1. hlavička přes celou obrazovku: název, hodnocení, popis, akce,
 *  2. epizody (u seriálu) jako svislý seznam s náhledem, délkou a popisem,
 *  3. podobné tituly a "O titulu" se všemi údaji, které se do hlavičky nevešly.
 */

function useDetailChrome() {
  const { setTucked } = useChrome();
  useEffect(() => {
    setTucked(true);
    return () => setTucked(false);
  }, [setTucked]);
}

function QueueButton({ item }: { item: Movie | Serial }) {
  const { isLoggedIn } = useServices();
  const queued = useMyQueueIds(item.kind)?.has(item.id) ?? false;
  const { toggle } = useToggleQueue();
  if (!isLoggedIn) return null;
  return (
    <Button
      focusKey="detail-queue"
      label={queued ? 'V seznamu' : 'Chci vidět'}
      icon={queued ? <CheckIcon /> : <PlusIcon />}
      onPress={() => toggle(item, !queued)}
    />
  );
}

/** Ručně označit film jako zhlédnutý nebo to vrátit. */
function WatchedButton({ movie }: { movie: Movie }) {
  const { isLoggedIn } = useServices();
  const { mutate, isPending } = useSetWatched();
  if (!isLoggedIn) return null;
  const done = movie.watch.finished;
  return (
    <Button
      focusKey="detail-watched"
      label={done ? 'Zhlédnuto' : 'Označit zhlédnuté'}
      icon={done ? <CheckCircleIcon /> : <CircleIcon />}
      disabled={isPending}
      onPress={() => mutate({ items: [movie], watched: !done })}
    />
  );
}

/** Kdo z profilů titul chce vidět. Jen když je profilů víc. */
function QueueOwners({ item }: { item: Movie | Serial }) {
  const server = useQueueIds(item.kind).data;
  const { state, profiles } = useProfiles();
  if (profiles.length < 2 || !server?.has(item.id)) return null;
  const owners = ownersOf(state, item.kind, item.id);
  return <p className="detail__note">{owners.length ? `Chce vidět: ${owners.map((p) => p.name).join(', ')}` : 'Ve společném seznamu'}</p>;
}

/** Hodnocení jako barevný odznak: zelená nad 70 %, šedá pod 50 %. */
function Score({ item }: { item: MediaItem }) {
  const { csfd, imdb } = item.ratings;
  if (!csfd && !imdb) return null;
  const value = csfd ?? Math.round((imdb ?? 0) * 10);
  const tone = value >= 70 ? 'good' : value >= 50 ? 'mid' : 'low';
  return (
    <span className={`dscore dscore--${tone}`}>
      <b>{csfd ? `${csfd} %` : imdb!.toFixed(1)}</b>
      <small>{csfd ? 'ČSFD' : 'IMDb'}</small>
      {csfd && imdb ? <small className="dscore__alt">IMDb {imdb.toFixed(1)}</small> : null}
    </span>
  );
}

/** Rok · délka nebo série · přístupnost · kvalita · zvuk, vše na jednom řádku. */
function DetailMeta({ item, seasons }: { item: Movie | Serial; seasons?: Season[] }) {
  const parts: ReactNode[] = [];
  if (item.year) parts.push(item.year);
  if (item.kind === 'movie') {
    const d = formatDuration(item.duration);
    if (d) parts.push(d);
  } else {
    const n = item.seasonCount ?? (seasons?.length || undefined);
    if (n) parts.push(`${n} ${plural(n, 'série', 'série', 'sérií')}`);
    const eps = seasons?.reduce((a, s) => a + s.episodes.length, 0) || item.episodeCount;
    if (eps) parts.push(`${eps} ${plural(eps, 'epizoda', 'epizody', 'epizod')}`);
  }
  const q = qualityLabel(item.quality);
  return (
    <div className="dmeta">
      <Score item={item} />
      {parts.map((p, i) => (
        <span key={i}>{p}</span>
      ))}
      {item.ageRating !== undefined && <span className="tag tag--outline">{item.ageRating}+</span>}
      {q && <span className="tag">{q}</span>}
      {item.languages.slice(0, 2).map((l) => (
        <span key={l.raw} className="tag tag--outline">
          {languageLabel(l)}
        </span>
      ))}
    </div>
  );
}

/** Krátké "Hrají / Žánry" pod akcemi. Celý výpis je dole v "O titulu". */
function HeadFacts({ item }: { item: Movie | Serial }) {
  const rows: Array<[string, string[]]> = [
    ['Hrají', item.cast.slice(0, 3)],
    ['Žánry', item.genres.slice(0, 3)],
  ];
  const visible = rows.filter(([, v]) => v.length);
  if (!visible.length) return null;
  return (
    <p className="detail__facts">
      {visible.map(([k, v]) => (
        <span key={k}>
          <i>{k}:</i> {v.join(', ')}
        </span>
      ))}
    </p>
  );
}

/** Zpět: na počítači a TV plovoucí tlačítko, na telefonu kolečko přes obrázek. */
function BackButton({ phone }: { phone: boolean }) {
  if (phone) {
    return (
      <button type="button" className="mback" aria-label="Zpět" onClick={goBack}>
        <CaretLeftIcon />
      </button>
    );
  }
  return (
    <FocusGroup className="dback" focusKey="detail-back-group">
      <Button focusKey="detail-back" ariaLabel="Zpět" icon={<ArrowLeftIcon />} onPress={goBack} />
    </FocusGroup>
  );
}

/** Telefon: obrázek je součástí stránky (scrolluje s ní). */
function PhoneMedia({ src }: { src?: string }) {
  return (
    <div className="phero__media detail__media">
      <FadeImg src={src} />
      <div className="phero__shade" />
    </div>
  );
}

/* ============================ Epizody ============================ */

function EpisodeTools({ ep, seasons }: { ep: Episode; seasons: Season[] }) {
  const { isLoggedIn } = useServices();
  const { mutate } = useSetWatched();
  if (!isLoggedIn) return null;
  const done = ep.watch.finished;
  const upTo = episodesUpTo(seasons, ep).filter((e) => !e.watch.finished);
  return (
    <span className="ep__tools">
      <Pressable
        className={`ep__tool ${done ? 'is-on' : ''}`}
        focusKey={`ep-${ep.id}-seen`}
        scroll="none"
        ariaLabel={done ? 'Zrušit zhlédnuto' : 'Označit jako zhlédnuté'}
        onPress={() => mutate({ items: [ep], watched: !done })}
      >
        {done ? <CheckCircleIcon weight="fill" /> : <CircleIcon />}
        <span>{done ? 'Zhlédnuto' : 'Viděl jsem'}</span>
      </Pressable>
      <Pressable
        className="ep__tool"
        focusKey={`ep-${ep.id}-upto`}
        scroll="none"
        disabled={!upTo.length}
        ariaLabel="Viděl jsem všechno až sem"
        onPress={() => mutate({ items: upTo, watched: true })}
      >
        <ListChecksIcon />
        <span>Až sem</span>
      </Pressable>
    </span>
  );
}

function EpisodeItem({ ep, serial, seasons, isNext, onPlay }: { ep: Episode; serial: Serial; seasons: Season[]; isNext: boolean; onPlay: (ep: Episode) => void }) {
  const progress = ep.watch.finished ? 1 : ep.watch.progress;
  const left = remainingLabel(ep);
  // API u epizod často vrací popis celého seriálu. Ten tu nemá smysl opakovat.
  const description = ep.description && ep.description !== serial.description ? ep.description : undefined;
  return (
    <div className="ep-row">
    <Pressable
      className={`ep ${isNext ? 'ep--next' : ''} ${ep.watch.finished ? 'ep--done' : ''}`}
      focusKey={`ep-${ep.id}`}
      scroll="center"
      ariaLabel={`${ep.episode}. ${ep.episodeTitle}`}
      onPress={() => onPlay(ep)}
    >
      <span className="ep__num">{ep.episode}</span>
      <span className="ep__thumb">
        <FadeImg src={ep.thumbnail ?? serial.backdrop} />
        <span className="ep__play">
          <PlayIcon weight="fill" />
        </span>
        {progress > 0.01 && (
          <span className="ep__progress">
            <i style={{ width: `${Math.max(4, progress * 100)}%` }} />
          </span>
        )}
      </span>
      <span className="ep__body">
        <span className="ep__top">
          <b>{ep.episodeTitle}</b>
          <span className="ep__dur">{formatDuration(ep.duration) ?? ''}</span>
        </span>
        <span className="ep__status">
          {isNext && <span className="ep__badge">{ep.watch.position ? 'Pokračovat' : 'Další na řadě'}</span>}
          {ep.watch.finished && (
            <span className="ep__seen">
              <CheckIcon /> Zhlédnuto
            </span>
          )}
          {left && <span>{left}</span>}
          {ep.date && !ep.watch.finished && !left && <span>{formatDate(ep.date)}</span>}
        </span>
        {description && <span className="ep__desc">{description}</span>}
      </span>
    </Pressable>
    <EpisodeTools ep={ep} seasons={seasons} />
    </div>
  );
}

function formatDate(iso: string) {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? '' : d.toLocaleDateString('cs-CZ', { day: 'numeric', month: 'long', year: 'numeric' });
}

function Episodes({
  serial,
  seasons,
  active,
  onSeason,
  next,
  loading,
  onPlay,
}: {
  serial: Serial;
  seasons: Season[];
  active?: number;
  onSeason: (n: number) => void;
  next?: Episode;
  loading: boolean;
  onPlay: (ep: Episode) => void;
}) {
  const season = seasons.find((s) => s.number === active);
  const episodes = season?.episodes ?? [];
  return (
    <section className="dsection eps">
      <header className="dsection__head">
        <h2 className="dsection__title">Epizody</h2>
        {episodes.length > 0 && (
          <span className="dsection__aside">
            {seasons.length === 1 ? `${active}. série · ` : ''}
            {episodes.length} {plural(episodes.length, 'epizoda', 'epizody', 'epizod')}
          </span>
        )}
      </header>
      {seasons.length > 1 && (
        <FocusGroup className="seasons no-scrollbar" focusKey="seasons">
          {seasons.map((x) => (
            <Chip key={x.number} focusKey={`season-${x.number}`} label={`${x.number}. série`} selected={x.number === active} onPress={() => onSeason(x.number)} />
          ))}
        </FocusGroup>
      )}
      {loading && !episodes.length ? (
        <div className="eps__list">
          {Array.from({ length: 4 }, (_, i) => (
            <div key={i} className="ep ep--skeleton" aria-hidden>
              <span className="ep__num" />
              <span className="ep__thumb skeleton" />
              <span className="ep__body">
                <span className="skeleton skeleton--line" />
                <span className="skeleton skeleton--line skeleton--short" />
              </span>
            </div>
          ))}
        </div>
      ) : (
        <FocusGroup className="eps__list" focusKey={`episodes-${active}`} key={active}>
          {episodes.map((ep) => (
            <EpisodeItem key={ep.id} ep={ep} serial={serial} seasons={seasons} isNext={ep.id === next?.id} onPlay={onPlay} />
          ))}
        </FocusGroup>
      )}
    </section>
  );
}

/* ============================ Kolekce, podobné a O titulu ============================ */

/** Celá série nebo kolekce: Dexter se spin-offy, všechny Marvelovky… podle roku. */
function Franchise({ item }: { item: Movie | Serial }) {
  const { franchise, items } = useFranchise(item);
  if (!franchise || !items.length) return null;
  return (
    <div className="dsection dsection--row">
      <Row
        id="franchise"
        title={franchise.name}
        items={items}
        layout="poster"
        currentId={item.id}
        onPress={(it) => (it.id === item.id && it.kind === item.kind ? undefined : openDetail(it))}
        onRowFocus={(el) => el.scrollIntoView({ behavior: 'smooth', block: 'start' })}
      />
    </div>
  );
}

function Similar({ item }: { item: Movie | Serial }) {
  const similar = useSimilar(item);
  const items = useMemo(() => similar.map((r) => r.item), [similar]);
  if (!items.length) return null;
  return (
    <div className="dsection dsection--row">
      <Row
        id="similar"
        title="Podobné tituly"
        items={items}
        layout="poster"
        onPress={openDetail}
        onRowFocus={(el) => el.scrollIntoView({ behavior: 'smooth', block: 'start' })}
      />
    </div>
  );
}

function About({ item }: { item: Movie | Serial }) {
  const { csfd, csfdVotes, imdb, imdbVotes } = item.ratings;
  const votes = (n?: number) => (n ? ` (${n.toLocaleString('cs-CZ')} hlasů)` : '');
  const rows: Array<[string, string | undefined]> = [
    ['Originální název', item.originalTitle],
    ['Režie', item.directors.join(', ')],
    ['Scénář', item.writers.join(', ')],
    ['Hrají', item.cast.slice(0, 14).join(', ')],
    ['Žánry', item.genres.join(', ')],
    ['Země', item.countries.join(', ')],
    ['Zvuk a titulky', item.languages.map(languageLabel).join(', ')],
    ['Kvalita', [qualityLabel(item.quality), item.audioFormat].filter(Boolean).join(' · ')],
    ['ČSFD', csfd ? `${csfd} %${votes(csfdVotes)}` : undefined],
    ['IMDb', imdb ? `${imdb.toFixed(1)} / 10${votes(imdbVotes)}` : undefined],
    ['Přístupnost', item.ageRating !== undefined ? (item.ageRating === 0 ? 'Bez omezení' : `Od ${item.ageRating} let`) : undefined],
  ];
  const visible = rows.filter(([, v]) => v);
  if (!visible.length && !item.description) return null;
  return (
    <section className="dsection about">
      <header className="dsection__head">
        <h2 className="dsection__title">O titulu</h2>
      </header>
      <div className="about__grid">
        {item.poster && (
          <div className="about__poster">
            <FadeImg src={item.poster} alt="" />
          </div>
        )}
        <div className="about__text">
          {item.description && <p className="about__desc">{item.description}</p>}
          <dl className="about__facts">
            {visible.map(([k, v]) => (
              <div key={k}>
                <dt>{k}</dt>
                <dd>{v}</dd>
              </div>
            ))}
          </dl>
        </div>
      </div>
    </section>
  );
}

function Loading({ error }: { error?: unknown }) {
  return <div className="center">{error ? <p className="error">{(error as Error).message}</p> : <div className="spinner" />}</div>;
}

/* ============================ Film ============================ */

export function MovieDetail({ id }: { id: number }) {
  const initial = recallItem('movie', id);
  const { data: movie, error } = useMovie(id, initial);
  const phone = useIsPhone();
  useStage(phone ? undefined : movie?.backdrop ?? movie?.poster, 'full');
  useDetailChrome();
  useInitialFocus(['detail-play'], [id, !!movie]);

  if (!movie) return <Loading error={error} />;

  const resume = movie.watch.position && !movie.watch.finished && movie.watch.position > 10;
  return (
    <div className="screen no-scrollbar detail">
      <BackButton phone={phone} />
      {phone && <PhoneMedia src={movie.backdrop ?? movie.poster} />}
      <FocusGroup className="detail__head" focusKey="detail-head">
        <h1 className="display">{movie.title}</h1>
        {movie.originalTitle && <span className="detail__original">{movie.originalTitle}</span>}
        <DetailMeta item={movie} />
        {movie.description && <p className="lede detail__lede">{movie.description}</p>}
        <div className="detail__actions">
          <Button
            variant="primary"
            focusKey="detail-play"
            label={resume ? 'Pokračovat' : 'Přehrát'}
            icon={<PlayIcon weight="fill" />}
            progress={resume ? movie.watch.progress : undefined}
            onPress={() => play(movie)}
          />
          {resume ? <Button label="Od začátku" icon={<ArrowCounterClockwiseIcon />} onPress={() => playFromStart(movie)} /> : null}
          <QueueButton item={movie} />
          <WatchedButton movie={movie} />
        </div>
        {resume && <p className="detail__note">{remainingLabel(movie) ?? ''}</p>}
        <QueueOwners item={movie} />
        <HeadFacts item={movie} />
      </FocusGroup>
      <Franchise item={movie} />
      <Similar item={movie} />
      <About item={movie} />
    </div>
  );
}

/* ============================ Seriál ============================ */

export function SerialDetail({ id }: { id: number }) {
  const initial = recallItem('serial', id);
  const s = useSerial(id, initial);
  const serial = s.serial;
  const [season, setSeason] = useState<number>();
  const phone = useIsPhone();
  useStage(phone ? undefined : serial?.backdrop ?? serial?.poster, 'full');
  useDetailChrome();
  useInitialFocus(['detail-play'], [id, !!s.continueEpisode]);

  const activeSeason = season ?? s.continueEpisode?.season ?? s.seasons[0]?.number;

  if (!serial) return <Loading error={s.error} />;

  const next = s.continueEpisode;
  const started = next && ((next.watch.position ?? 0) > 0 || next.episode > 1 || next.season > (s.seasons[0]?.number ?? 1));
  const playEpisode = (item: MediaItem) => play({ ...(item as Episode), serialTitle: serial.title, serialId: serial.id });

  return (
    <div className="screen no-scrollbar detail">
      <BackButton phone={phone} />
      {phone && <PhoneMedia src={serial.backdrop ?? serial.poster} />}
      <FocusGroup className="detail__head" focusKey="detail-head">
        <h1 className="display">{serial.title}</h1>
        {serial.originalTitle && <span className="detail__original">{serial.originalTitle}</span>}
        <DetailMeta item={serial} seasons={s.seasons} />
        {serial.description && <p className="lede detail__lede">{serial.description}</p>}
        <div className="detail__actions">
          {next ? (
            <Button
              variant="primary"
              focusKey="detail-play"
              label={`${started ? 'Pokračovat' : 'Přehrát'} ${formatEpisodeCode(next.season, next.episode)}`}
              icon={<PlayIcon weight="fill" />}
              progress={next.watch.progress || undefined}
              onPress={() => playEpisode(next)}
            />
          ) : (
            <Button variant="primary" focusKey="detail-play" label={s.isLoading ? 'Načítám epizody…' : 'Žádné epizody'} onPress={() => {}} disabled />
          )}
          <QueueButton item={serial} />
        </div>
        {next && (
          <p className="detail__note">
            {formatEpisodeCode(next.season, next.episode)} · {next.episodeTitle}
            {remainingLabel(next) ? ` · ${remainingLabel(next)}` : next.duration ? ` · ${formatDuration(next.duration)}` : ''}
          </p>
        )}
        <QueueOwners item={serial} />
        <HeadFacts item={serial} />
      </FocusGroup>

      <Episodes
        serial={serial}
        seasons={s.seasons}
        active={activeSeason}
        onSeason={setSeason}
        next={next}
        loading={s.isLoading}
        onPlay={playEpisode}
      />
      <Franchise item={serial} />
      <Similar item={serial} />
      <About item={serial} />
    </div>
  );
}
