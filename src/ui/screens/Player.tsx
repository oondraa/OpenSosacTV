import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { ReactNode } from 'react';
import { pause as pauseNav, resume as resumeNav, setFocus, useFocusable } from '@noriginmedia/norigin-spatial-navigation';
import { useEpisode, useMovie, usePlaybackSource, useRemoteKeys, useSerial, useServices, useVideoPlayer } from '../../app';
import { formatEpisodeCode, STREAM_QUALITY_HEIGHT } from '../../api';
import type { Episode, PlayableItem, StreamVariant } from '../../api';
import { Button } from '../components/Buttons';
import { FocusGroup, Pressable } from '../components/focus';
import {
  IconBack10,
  IconCheck,
  IconChevronLeft,
  IconForward10,
  IconFullscreen,
  IconMuted,
  IconNext,
  IconPause,
  IconPip,
  IconPlay,
  IconRetry,
  IconSettings,
  IconSubtitles,
  IconVolume,
} from '../components/PlayerIcons';
import { formatClock } from '../format';
import { isRestart, play, recallItem } from '../itemStore';
import { goBack, navigate } from '../router';
import { storage } from '../../lib/storage';
import { TV_APP } from '../input';

const HIDE_AFTER_MS = 3200;
const SEEK_STEP = 10;
const DOUBLE_TAP_MS = 280;
const RATES = [0.75, 1, 1.25, 1.5, 2];
const VOLUME_KEY = 'player-volume';

interface Props {
  kind: 'movie' | 'episode';
  id: number;
  serialId?: number;
}

/**
 * Vlastní přehrávač: přímé MP4 ze Streamuj. Bez připojeného účtu Streamuj
 * pustí Streamuj jen ukázku, přehrávač pak nabídne připojení účtu.
 */
export function Player(props: Props) {
  return <NativePlayer {...props} />;
}

type Flash = { id: number; icon: ReactNode; text?: string; side?: 'left' | 'right' };

function NativePlayer({ kind, id, serialId }: Props) {
  const { hasStreamuj } = useServices();
  const movie = useMovie(kind === 'movie' ? id : undefined, kind === 'movie' ? recallItem('movie', id) : undefined);
  const episode = useEpisode(kind === 'episode' ? id : undefined, kind === 'episode' ? recallItem('episode', id) : undefined);
  const item: PlayableItem | undefined = kind === 'movie' ? movie.data : episode.data;
  const sid = serialId ?? (item?.kind === 'episode' ? item.serialId : undefined);
  const serial = useSerial(sid, sid ? recallItem('serial', sid) : undefined);

  // Položku "zmrazíme" při prvním načtení: refetch detailu nesmí restartovat stream.
  const [frozen, setFrozen] = useState<PlayableItem>();
  useEffect(() => {
    if (item && (!frozen || frozen.id !== item.id || frozen.kind !== item.kind)) setFrozen(item);
  }, [item, frozen]);

  const prepared = usePlaybackSource(frozen);
  const restart = frozen ? isRestart(frozen.kind, frozen.id) : false;
  const source = useMemo(() => (prepared.data && restart ? { ...prepared.data, resumeAt: 0 } : prepared.data), [prepared.data, restart]);

  const rootRef = useRef<HTMLDivElement>(null);
  const videoRef = useRef<HTMLVideoElement>(null);
  const onPlayNext = useCallback(
    (ep: Episode) => {
      const s = serial.serial;
      play({ ...ep, serialId: ep.serialId ?? s?.id, serialTitle: ep.serialTitle ?? s?.title }, { replace: true });
    },
    [serial.serial],
  );
  const p = useVideoPlayer(videoRef, source, { serialDetail: serial.detail, onPlayNext, autoplayNext: true });

  /* ------------- Hlasitost a rychlost ------------- */
  const [volume, setVolume] = useState(() => storage.get<{ v: number; m: boolean }>(VOLUME_KEY) ?? { v: 1, m: false });
  const [rate, setRate] = useState(1);
  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    v.volume = volume.v;
    v.muted = volume.m;
    storage.set(VOLUME_KEY, volume);
  }, [volume]);
  useEffect(() => {
    const v = videoRef.current;
    if (!v) return;
    v.defaultPlaybackRate = rate;
    v.playbackRate = rate;
  }, [rate, p.source?.url]);

  /* ------------- Celá obrazovka a obraz v obraze ------------- */
  const [fullscreen, setFullscreen] = useState(() => !!document.fullscreenElement);
  useEffect(() => {
    const on = () => setFullscreen(!!document.fullscreenElement);
    document.addEventListener('fullscreenchange', on);
    return () => document.removeEventListener('fullscreenchange', on);
  }, []);
  const toggleFullscreen = useCallback(() => {
    if (document.fullscreenElement) {
      void document.exitFullscreen();
      return;
    }
    const root = rootRef.current;
    if (root?.requestFullscreen) void root.requestFullscreen().catch(() => {});
    else (videoRef.current as (HTMLVideoElement & { webkitEnterFullscreen?: () => void }) | null)?.webkitEnterFullscreen?.(); // iPhone
  }, []);
  const pipSupported = typeof document !== 'undefined' && 'pictureInPictureEnabled' in document && document.pictureInPictureEnabled;
  const togglePip = useCallback(() => {
    if (document.pictureInPictureElement) void document.exitPictureInPicture();
    else void videoRef.current?.requestPictureInPicture().catch(() => {});
  }, []);

  /* ------------- Viditelnost ovládání ------------- */
  const [visible, setVisible] = useState(true);
  const [sheet, setSheet] = useState<'settings' | 'subs' | null>(null);
  const [touchUI, setTouchUI] = useState(() => !TV_APP && matchMedia('(hover: none)').matches);
  const hideTimer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const overControls = useRef(false);

  const scheduleHide = useCallback(() => {
    clearTimeout(hideTimer.current);
    hideTimer.current = setTimeout(() => {
      if (!videoRef.current?.paused && !overControls.current) setVisible(false);
    }, HIDE_AFTER_MS);
  }, []);
  const poke = useCallback(() => {
    setVisible(true);
    scheduleHide();
  }, [scheduleHide]);

  useEffect(() => {
    if (sheet || !p.state.playing) {
      clearTimeout(hideTimer.current);
      setVisible(true);
    } else scheduleHide();
  }, [sheet, p.state.playing, scheduleHide]);

  // Když je ovládání schované, šipky ovládají přehrávání, ne fokus.
  useEffect(() => {
    if (visible) {
      resumeNav();
      if (!sheet) void setFocus('player-toggle');
    } else pauseNav();
    return () => resumeNav();
  }, [visible, sheet]);

  useEffect(() => () => clearTimeout(hideTimer.current), []);

  /* ------------- Odezva uprostřed (pauza, ±10 s, hlasitost) ------------- */
  const [flash, setFlash] = useState<Flash>();
  const flashTimer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const showFlash = useCallback((f: Omit<Flash, 'id'>) => {
    clearTimeout(flashTimer.current);
    setFlash({ ...f, id: Date.now() });
    flashTimer.current = setTimeout(() => setFlash(undefined), 650);
  }, []);
  useEffect(() => () => clearTimeout(flashTimer.current), []);

  const togglePlay = useCallback(() => {
    const v = videoRef.current;
    if (!v) return;
    showFlash({ icon: v.paused ? <IconPlay /> : <IconPause /> });
    p.controls.toggle();
  }, [p.controls, showFlash]);
  const seekBy = useCallback(
    (d: number) => {
      p.controls.seekBy(d);
      showFlash({ icon: d < 0 ? <IconBack10 /> : <IconForward10 />, side: d < 0 ? 'left' : 'right' });
    },
    [p.controls, showFlash],
  );
  const changeVolume = useCallback(
    (delta: number) => {
      setVolume((prev) => {
        const v = Math.round(Math.max(0, Math.min(1, prev.v + delta)) * 100) / 100;
        showFlash({ icon: v === 0 ? <IconMuted /> : <IconVolume level={v} />, text: `${Math.round(v * 100)} %` });
        return { v, m: v === 0 };
      });
    },
    [showFlash],
  );
  const toggleMute = useCallback(() => {
    setVolume((prev) => {
      const m = !prev.m;
      showFlash({ icon: m ? <IconMuted /> : <IconVolume level={prev.v} /> });
      return { v: m ? prev.v : prev.v || 0.5, m };
    });
  }, [showFlash]);

  /* ------------- Myš a dotyk na ploše videa ------------- */
  const lastTap = useRef<{ t: number; x: number }>({ t: 0, x: 0 });
  const tapTimer = useRef<ReturnType<typeof setTimeout>>(undefined);
  useEffect(() => () => clearTimeout(tapTimer.current), []);

  const onSurfaceUp = (e: React.PointerEvent<HTMLDivElement>) => {
    if (e.button !== 0) return;
    const isTouch = e.pointerType !== 'mouse';
    setTouchUI(isTouch);
    if (!isTouch) {
      // Myš: klik = pauza/přehrát, dvojklik = celá obrazovka (onDoubleClick).
      togglePlay();
      poke();
      return;
    }
    // Dotyk: ťuknutí ukáže/schová ovládání, dvojité ťuknutí po stranách přetáčí.
    const r = e.currentTarget.getBoundingClientRect();
    const rel = (e.clientX - r.left) / r.width;
    const now = performance.now();
    const side = rel < 0.35 ? -1 : rel > 0.65 ? 1 : 0;
    if (side && now - lastTap.current.t < DOUBLE_TAP_MS) {
      clearTimeout(tapTimer.current);
      seekBy(side * SEEK_STEP);
      lastTap.current = { t: now, x: e.clientX };
      return;
    }
    lastTap.current = { t: now, x: e.clientX };
    clearTimeout(tapTimer.current);
    tapTimer.current = setTimeout(
      () => {
        if (visible && videoRef.current && !videoRef.current.paused) {
          clearTimeout(hideTimer.current);
          setVisible(false);
        } else poke();
      },
      side ? DOUBLE_TAP_MS : 0,
    );
  };

  /* ------------- Klávesy ------------- */
  const showNext = p.showNextEpisode && p.nextEpisode;

  useRemoteKeys((key) => {
    if (key === 'back') {
      if (sheet) setSheet(null);
      else goBack();
      return true;
    }
    if (key === 'playPause' || key === 'play' || key === 'pause') {
      if (key === 'play') p.controls.play();
      else if (key === 'pause') p.controls.pause();
      else togglePlay();
      poke();
      return true;
    }
    if (key === 'rewind') return (seekBy(-SEEK_STEP * 3), poke(), true);
    if (key === 'fastForward') return (seekBy(SEEK_STEP * 3), poke(), true);
    if (visible) {
      poke();
      return false; // šipky a OK řeší spatial navigation
    }
    // Schované ovládání
    switch (key) {
      case 'left':
        seekBy(-SEEK_STEP);
        return true;
      case 'right':
        seekBy(SEEK_STEP);
        return true;
      case 'up':
        changeVolume(0.1);
        return true;
      case 'down':
        changeVolume(-0.1);
        return true;
      case 'select':
        if (showNext) p.controls.playNext();
        else poke();
        return true;
      default:
        poke();
        return true;
    }
  });

  // Zkratky jako na YouTube: K pauza, J/L ±10 s, F celá obrazovka, M ztlumit, C titulky, N další díl.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.ctrlKey || e.metaKey || e.altKey) return;
      const t = e.target;
      if (t instanceof HTMLInputElement || t instanceof HTMLTextAreaElement) return;
      switch (e.key.toLowerCase()) {
        case 'k':
          togglePlay();
          break;
        case 'j':
          seekBy(-SEEK_STEP);
          break;
        case 'l':
          seekBy(SEEK_STEP);
          break;
        case 'f':
          toggleFullscreen();
          break;
        case 'm':
          toggleMute();
          break;
        case 'c':
          if (!p.subtitles.length) return;
          p.controls.selectSubtitle(p.activeSubtitle ? undefined : p.subtitles[0]);
          showFlash({ icon: <IconSubtitles on={!p.activeSubtitle} />, text: p.activeSubtitle ? 'Titulky vypnuté' : p.subtitles[0]!.label });
          break;
        case 'n':
          if (!p.nextEpisode) return;
          p.controls.playNext();
          break;
        default:
          return;
      }
      e.preventDefault();
      poke();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [togglePlay, seekBy, toggleFullscreen, toggleMute, showFlash, poke, p.subtitles, p.activeSubtitle, p.nextEpisode, p.controls]);

  /* ------------- Popisky ------------- */
  const title = frozen?.kind === 'episode' ? frozen.serialTitle ?? serial.serial?.title ?? frozen.title : frozen?.title;
  const subtitle =
    frozen?.kind === 'episode' ? `${formatEpisodeCode(frozen.season, frozen.episode)} · ${frozen.episodeTitle}` : frozen?.year ? String(frozen.year) : undefined;

  const [toast, setToast] = useState<string>();
  useEffect(() => {
    if (!p.warning) return;
    setToast(p.warning);
    const t = setTimeout(() => setToast(undefined), 7000);
    return () => clearTimeout(t);
  }, [p.warning]);

  const error = (prepared.error as Error | null)?.message ?? p.state.error;
  const loading = !error && (!source || p.state.buffering);
  const muted = volume.m || volume.v === 0;

  return (
    <div
      ref={rootRef}
      className={`player ${visible ? '' : 'is-idle'} ${touchUI ? 'is-touch' : ''}`}
      onPointerMove={(e) => {
        // Na dotyku posílá prohlížeč po ťuknutí i myší události, ty ignorujeme.
        if (e.pointerType === 'mouse' && (e.movementX || e.movementY)) poke();
      }}
      onPointerLeave={(e) => {
        if (e.pointerType === 'mouse' && videoRef.current && !videoRef.current.paused && !sheet) {
          clearTimeout(hideTimer.current);
          setVisible(false);
        }
      }}
    >
      <video ref={videoRef} playsInline preload="auto">
        {p.subtitleUrl && <track key={p.subtitleUrl} kind="subtitles" src={p.subtitleUrl} default label={p.activeSubtitle?.label} />}
      </video>

      {!error && <div className="player__surface" onPointerUp={onSurfaceUp} onDoubleClick={(e) => e.nativeEvent instanceof MouseEvent && !touchUI && toggleFullscreen()} />}

      {loading && (
        <div className="player__center">
          <div className="spinner" />
        </div>
      )}

      {flash && (
        <div key={flash.id} className={`player__flash ${flash.side ? `player__flash--${flash.side}` : ''}`}>
          <span className="player__flash-icon">{flash.icon}</span>
          {flash.text && <span className="player__flash-text">{flash.text}</span>}
        </div>
      )}

      {error && (
        <div className="center" style={{ position: 'absolute', inset: 0 }}>
          <div style={{ display: 'grid', gap: '1.25rem', justifyItems: 'center', textAlign: 'center' }}>
            <h2 className="display display--md">Přehrávání selhalo</h2>
            <p className="lede">{error}</p>
            <FocusGroup focusKey="player-error" className="detail__actions">
              <Button variant="primary" focusKey="player-retry" label="Zkusit znovu" icon={<IconRetry />} onPress={() => void prepared.refetch()} />
              <Button label="Zpět" onPress={goBack} />
            </FocusGroup>
          </div>
        </div>
      )}

      {!error && (
        <div className={`player__chrome ${visible ? '' : 'is-hidden'}`}>
          <FocusGroup className="player__top" focusKey="player-top">
            <PBtn label="Zpět" onPress={goBack}>
              <IconChevronLeft />
            </PBtn>
            <div className="player__title">
              <b>{title}</b>
              {subtitle && <span>{subtitle}</span>}
            </div>
            <span className="player__spacer" />
            {!hasStreamuj && <Button label="Celé video: připojit Streamuj" onPress={() => navigate({ name: 'profile' })} />}
            {p.source && (
              <span className="player__badge">
                {p.source.variant.language} · {p.source.variant.quality}
              </span>
            )}
          </FocusGroup>

          {touchUI && !loading && (
            <div className="player__mid">
              <PBtn label="O 10 s zpět" onPress={() => (seekBy(-SEEK_STEP), poke())}>
                <IconBack10 />
              </PBtn>
              <PBtn big label={p.state.playing ? 'Pauza' : 'Přehrát'} onPress={() => (togglePlay(), poke())}>
                {p.state.playing ? <IconPause /> : <IconPlay />}
              </PBtn>
              <PBtn label="O 10 s vpřed" onPress={() => (seekBy(SEEK_STEP), poke())}>
                <IconForward10 />
              </PBtn>
            </div>
          )}

          <div className="player__dock" onPointerEnter={() => (overControls.current = true)} onPointerLeave={() => (overControls.current = false)}>
          <FocusGroup className="player__bottom" focusKey="player-bottom" preferredChild="player-toggle">
            <Scrubber position={p.state.position} duration={p.state.duration} buffered={p.state.bufferedAhead} onSeekBy={(d) => (seekBy(d), poke())} onSeek={(t) => (p.controls.seek(t), poke())} />
            <div className="player__controls">
              <PBtn focusKey="player-toggle" label={p.state.playing ? 'Pauza (K)' : 'Přehrát (K)'} onPress={togglePlay}>
                {p.state.playing ? <IconPause /> : <IconPlay />}
              </PBtn>
              <PBtn className="player__desk" label="O 10 s zpět (J)" onPress={() => seekBy(-SEEK_STEP)}>
                <IconBack10 />
              </PBtn>
              <PBtn className="player__desk" label="O 10 s vpřed (L)" onPress={() => seekBy(SEEK_STEP)}>
                <IconForward10 />
              </PBtn>
              <div className="volume player__desk">
                <PBtn label={muted ? 'Zapnout zvuk (M)' : 'Ztlumit (M)'} onPress={toggleMute}>
                  {muted ? <IconMuted /> : <IconVolume level={volume.v} />}
                </PBtn>
                <input
                  className="volume__slider"
                  type="range"
                  min={0}
                  max={1}
                  step={0.01}
                  value={muted ? 0 : volume.v}
                  aria-label="Hlasitost"
                  style={{ '--vol': `${(muted ? 0 : volume.v) * 100}%` } as React.CSSProperties}
                  onChange={(e) => {
                    const v = Number(e.target.value);
                    setVolume({ v, m: v === 0 });
                  }}
                />
              </div>
              <span className="player__time">
                {formatClock(p.state.position)} <i>/ {formatClock(p.state.duration)}</i>
              </span>
              <span className="player__spacer" />
              {p.subtitles.length > 0 && (
                <PBtn label="Titulky (C)" active={!!p.activeSubtitle} onPress={() => setSheet('subs')}>
                  <IconSubtitles on={!!p.activeSubtitle} />
                </PBtn>
              )}
              <PBtn label="Zvuk, kvalita a rychlost" onPress={() => setSheet('settings')}>
                <IconSettings />
              </PBtn>
              {p.nextEpisode && (
                <PBtn label="Další díl (N)" onPress={p.controls.playNext}>
                  <IconNext />
                </PBtn>
              )}
              {pipSupported && (
                <PBtn className="player__desk" label="Obraz v obraze" onPress={togglePip}>
                  <IconPip />
                </PBtn>
              )}
              <PBtn label={fullscreen ? 'Ukončit celou obrazovku (F)' : 'Celá obrazovka (F)'} onPress={toggleFullscreen}>
                <IconFullscreen exit={fullscreen} />
              </PBtn>
            </div>
          </FocusGroup>
          </div>
        </div>
      )}

      {showNext && p.nextEpisode && !sheet && (
        <NextEpisodeCard episode={p.nextEpisode} remaining={Math.max(0, p.state.duration - p.state.position)} onPlay={p.controls.playNext} />
      )}

      {sheet && (
        <>
          <div className="sheet__scrim" onClick={() => setSheet(null)} />
          <FocusGroup className="sheet no-scrollbar" focusKey="player-sheet" trap={['up', 'down', 'left', 'right']}>
            {sheet === 'settings' ? (
              <>
                <VariantList variants={p.variants} active={p.source?.variant} onPick={(v) => (void p.controls.selectVariant(v), setSheet(null))} />
                <h3>Rychlost</h3>
                {RATES.map((r) => (
                  <SheetRow key={r} label={r === 1 ? 'Normální' : `${String(r).replace('.', ',')}×`} active={rate === r} onPress={() => (setRate(r), setSheet(null))} />
                ))}
              </>
            ) : (
              <>
                <h3>Titulky</h3>
                <SheetRow focusKey="sheet-first" label="Vypnuté" active={!p.activeSubtitle} onPress={() => (p.controls.selectSubtitle(undefined), setSheet(null))} />
                {p.subtitles.map((s) => (
                  <SheetRow key={s.url} label={`${s.label}`} hint={s.language} active={p.activeSubtitle?.url === s.url} onPress={() => (p.controls.selectSubtitle(s), setSheet(null))} />
                ))}
              </>
            )}
          </FocusGroup>
        </>
      )}

      {toast && <div className="toast">{toast}</div>}
    </div>
  );
}

/* ------------------------------------------------------------------ */

/** Kulaté ikonové tlačítko přehrávače: průhledné, popisek při najetí myší. */
function PBtn({
  label,
  onPress,
  children,
  focusKey,
  big,
  active,
  className = '',
}: {
  label: string;
  onPress: () => void;
  children: ReactNode;
  focusKey?: string;
  big?: boolean;
  active?: boolean;
  className?: string;
}) {
  return (
    <span className={`pbtn-wrap ${className}`} data-tip={label}>
      <Pressable className={`pbtn ${big ? 'pbtn--big' : ''} ${active ? 'is-active' : ''}`} focusKey={focusKey} onPress={onPress} ariaLabel={label}>
        {children}
      </Pressable>
    </span>
  );
}

function Scrubber({ position, duration, buffered, onSeekBy, onSeek }: { position: number; duration: number; buffered: number; onSeekBy: (d: number) => void; onSeek: (t: number) => void }) {
  const { ref, focused, focusSelf } = useFocusable<object, HTMLDivElement>({
    focusKey: 'player-scrub',
    onArrowPress: (dir) => {
      if (dir === 'left') return (onSeekBy(-SEEK_STEP), false);
      if (dir === 'right') return (onSeekBy(SEEK_STEP), false);
      return true;
    },
  });
  /** Čas pod kurzorem (najetí) a při tažení. */
  const [hover, setHover] = useState<number>();
  const [drag, setDrag] = useState<number>();

  const timeAt = (clientX: number) => {
    const r = ref.current!.getBoundingClientRect();
    return Math.max(0, Math.min(1, (clientX - r.left) / r.width)) * duration;
  };

  const shown = drag ?? position;
  const pct = duration ? (shown / duration) * 100 : 0;
  const buf = duration ? ((position + buffered) / duration) * 100 : 0;
  const tip = drag ?? hover;

  return (
    <div
      ref={ref}
      className={`scrub ${focused ? 'is-focused' : ''} ${drag !== undefined ? 'is-dragging' : ''}`}
      onMouseEnter={() => focusSelf()}
      onPointerDown={(e) => {
        if (!duration) return;
        e.currentTarget.setPointerCapture(e.pointerId);
        setDrag(timeAt(e.clientX));
      }}
      onPointerMove={(e) => {
        if (!duration) return;
        const t = timeAt(e.clientX);
        if (drag !== undefined) setDrag(t);
        else if (e.pointerType === 'mouse') setHover(t);
      }}
      onPointerUp={(e) => {
        if (drag === undefined) return;
        onSeek(timeAt(e.clientX));
        setDrag(undefined);
      }}
      onPointerCancel={() => setDrag(undefined)}
      onPointerLeave={() => setHover(undefined)}
      role="slider"
      aria-valuemin={0}
      aria-valuemax={Math.round(duration)}
      aria-valuenow={Math.round(position)}
      aria-label="Pozice"
    >
      <div className="scrub__rail">
        <div className="scrub__buffer" style={{ width: `${Math.min(100, buf)}%` }} />
        {hover !== undefined && drag === undefined && <div className="scrub__hover" style={{ width: `${(hover / duration) * 100}%` }} />}
        <div className="scrub__fill" style={{ width: `${pct}%` }} />
      </div>
      <div className="scrub__knob" style={{ left: `${pct}%` }} />
      {tip !== undefined && duration > 0 && (
        <div className="scrub__tip" style={{ left: `clamp(2rem, ${(tip / duration) * 100}%, calc(100% - 2rem))` }}>
          {formatClock(tip)}
        </div>
      )}
    </div>
  );
}

function SheetRow({ label, hint, active, onPress, focusKey }: { label: string; hint?: string; active?: boolean; onPress: () => void; focusKey?: string }) {
  return (
    <Pressable className={`setting ${active ? 'is-active' : ''}`} focusKey={focusKey ?? (active ? 'sheet-active' : undefined)} onPress={onPress} scroll="center">
      <span>{label}</span>
      <span>
        {hint}
        {active && <IconCheck />}
      </span>
    </Pressable>
  );
}

function VariantList({ variants, active, onPick }: { variants: StreamVariant[]; active?: StreamVariant; onPick: (v: StreamVariant) => void }) {
  const byLang = useMemo(() => {
    const m = new Map<string, StreamVariant[]>();
    for (const v of variants) m.set(v.language, [...(m.get(v.language) ?? []), v]);
    for (const list of m.values()) list.sort((a, b) => (b.height ?? 0) - (a.height ?? 0));
    return [...m.entries()];
  }, [variants]);

  useEffect(() => {
    void setFocus('sheet-active');
  }, []);

  return (
    <>
      {byLang.map(([lang, list]) => (
        <div key={lang} style={{ display: 'contents' }}>
          <h3>{lang}</h3>
          {list.map((v) => {
            const isActive = v.language === active?.language && v.quality === active?.quality;
            return (
              <SheetRow
                key={v.resolveUrl}
                label={qualityName(v.quality)}
                hint={STREAM_QUALITY_HEIGHT[v.quality as keyof typeof STREAM_QUALITY_HEIGHT] ? `${STREAM_QUALITY_HEIGHT[v.quality as keyof typeof STREAM_QUALITY_HEIGHT]}p` : undefined}
                active={isActive}
                onPress={() => onPick(v)}
              />
            );
          })}
        </div>
      ))}
    </>
  );
}

function qualityName(q: string) {
  return ({ UHD: '4K Ultra HD', FHD: 'Full HD', HD: 'HD', SD: 'SD' } as Record<string, string>)[q] ?? q;
}

function NextEpisodeCard({ episode, remaining, onPlay }: { episode: Episode; remaining: number; onPlay: () => void }) {
  const lead = 20;
  const pct = Math.min(100, Math.max(0, ((lead - remaining) / lead) * 100));
  return (
    <div className="next-card bezel">
      <div className="bezel__core">
        <span className="eyebrow">Další díl</span>
        <div className="next-card__thumb">
          {episode.thumbnail && <img src={episode.thumbnail} alt="" />}
          <div className="next-card__ring">
            <i style={{ width: `${pct}%` }} />
          </div>
        </div>
        <div>
          <div className="card__kicker">{formatEpisodeCode(episode.season, episode.episode)}</div>
          <div className="card__name">{episode.episodeTitle}</div>
        </div>
        <FocusGroup focusKey="next-card">
          <Button variant="primary" focusKey="next-play" label="Přehrát hned" icon={<IconPlay />} onPress={onPlay} />
        </FocusGroup>
      </div>
    </div>
  );
}
