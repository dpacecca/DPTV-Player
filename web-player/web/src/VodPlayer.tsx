import { useCallback, useEffect, useRef, useState } from 'react';
import { api, Probe, VodItem } from './api';
import { browserCodecs } from './codecs';
import { clockTime } from './progress';

export type NextUp = { label: string; play: () => void };

type Mode = 'direct' | 'remux';
/** Containers the browser's own player usually opens; anything else starts in compatibility mode. */
const DIRECT = new Set(['mp4', 'm4v', 'mov', 'webm', 'mkv']);

/**
 * A film or an episode, full window. It first plays the file as it is (relayed with seeking), which is
 * best when the browser can decode it. When it can't - an error, a picture with no sound (Dolby / DTS in
 * Chrome), or a container it doesn't open - it switches by itself to compatibility mode: ffmpeg in the
 * container sends the same picture with AAC sound as MP4, and seeking restarts it at the new time.
 */
export function VodPlayer({ item, title, subtitle, startAt, duration, onProgress, onClose, next }: {
  item: VodItem;
  title: string;
  subtitle?: string;
  startAt: number;
  /** The length the catalogue gives, used until the file says. */
  duration: number | null;
  onProgress: (pos: number, dur: number | null) => void;
  onClose: () => void;
  next?: NextUp | null;
}) {
  const box = useRef<HTMLDivElement>(null);
  const video = useRef<HTMLVideoElement>(null);
  const [mode, setMode] = useState<Mode>(() => (DIRECT.has(item.ext.toLowerCase()) ? 'direct' : 'remux'));
  const [offset, setOffset] = useState(startAt);
  const [audio, setAudio] = useState(0);
  const [probe, setProbe] = useState<Probe | null>(null);
  const [probed, setProbed] = useState(false);
  const [noFfmpeg, setNoFfmpeg] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [paused, setPaused] = useState(false);
  const [now, setNow] = useState(startAt);
  const [muted, setMuted] = useState(false);
  const [controls, setControls] = useState(true);
  const [countdown, setCountdown] = useState<number | null>(null);
  const [why, setWhy] = useState<string | null>(null);
  const hideTimer = useRef<number>();
  const directStart = useRef(startAt);

  const dur = (probe?.duration ?? null) || (mode === 'direct' && video.current && Number.isFinite(video.current.duration) ? video.current.duration : null) || duration;
  const position = useCallback(() => {
    const el = video.current;
    if (!el) return now;
    return mode === 'remux' ? offset + el.currentTime : el.currentTime;
  }, [mode, offset, now]);

  // Compatibility mode needs to know the length and the sound tracks.
  useEffect(() => {
    if (mode !== 'remux' || probed) return;
    api.probe(item)
      .then(setProbe)
      .catch((e) => { if (e.status === 501) setNoFfmpeg(true); })
      .finally(() => setProbed(true));
  }, [mode, item, probed]);
  const ffmpegMissing = noFfmpeg && mode === 'remux'
    ? 'This title can\'t be played in the browser, and compatibility playback needs ffmpeg in the DPTV Web container (update the image).'
    : null;

  const switchToRemux = useCallback((reason: string) => {
    const el = video.current;
    const at = el && Number.isFinite(el.currentTime) && el.currentTime > 0 ? el.currentTime : directStart.current;
    setWhy(reason);
    setOffset(at);
    setMode('remux');
  }, []);

  const hevc = probe?.video?.codec === 'hevc';
  // Compatibility mode starts once the probe has answered (or failed), so ffmpeg starts once, set up right.
  const src = mode === 'direct' ? api.vodFileUrl(item) : probed && !noFfmpeg ? api.vodRemuxUrl(item, offset, audio, hevc) : null;

  // Load / reload on every source change.
  useEffect(() => {
    const el = video.current;
    if (!el || !src) return;
    setError(null);
    setLoading(true);
    let checked = false;
    const timers: number[] = [];
    const onMeta = () => {
      if (mode === 'direct' && directStart.current > 0 && el.duration > directStart.current) el.currentTime = directStart.current;
    };
    const onPlaying = () => {
      setLoading(false);
      setPaused(false);
      if (checked) return;
      checked = true;
      // Three seconds in: is there a picture, and is there sound?
      timers.push(window.setTimeout(() => {
        const decodedAudio = (el as unknown as { webkitAudioDecodedByteCount?: number }).webkitAudioDecodedByteCount;
        if (el.videoWidth === 0) {
          if (mode === 'direct') switchToRemux('The picture wasn\'t shown');
          else setError(browserCodecs().hevc ? 'This title\'s picture can\'t be shown in this browser.' : 'This title is HEVC (H.265), which this browser can\'t decode. Chrome or Edge with HEVC hardware decoding, or Safari, can (see Settings).');
        } else if (mode === 'direct' && decodedAudio === 0 && !el.muted) {
          switchToRemux('No sound in this browser (likely Dolby or DTS)');
        }
      }, 3000));
    };
    const onError = () => {
      setLoading(false);
      if (mode === 'direct') switchToRemux('The browser couldn\'t open the file');
      else setError((e) => e || 'This title can\'t be played (the provider refused it, or it can\'t be converted).');
    };
    const onPause = () => setPaused(true);
    el.addEventListener('loadedmetadata', onMeta);
    el.addEventListener('playing', onPlaying);
    el.addEventListener('error', onError);
    el.addEventListener('pause', onPause);
    el.src = src;
    Promise.resolve(el.play()).catch(() => { setLoading(false); setPaused(true); });
    return () => {
      timers.forEach((t) => window.clearTimeout(t));
      el.removeEventListener('loadedmetadata', onMeta);
      el.removeEventListener('playing', onPlaying);
      el.removeEventListener('error', onError);
      el.removeEventListener('pause', onPause);
      el.pause();
      el.removeAttribute('src');
      el.load();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [src]);

  // Position for the clock, and saved every 5 s.
  useEffect(() => {
    const t = window.setInterval(() => {
      const el = video.current;
      if (!el || el.paused) return;
      const p = position();
      setNow(p);
      onProgress(p, dur);
    }, 1000);
    return () => window.clearInterval(t);
  }, [position, dur, onProgress]);

  // Save where it stopped when closed.
  const close = useCallback(() => {
    onProgress(position(), dur);
    if (document.fullscreenElement) document.exitFullscreen().catch(() => undefined);
    onClose();
  }, [onProgress, onClose, position, dur]);

  const seek = useCallback((to: number) => {
    const el = video.current;
    if (!el) return;
    const target = Math.max(0, dur ? Math.min(to, dur - 2) : to);
    setNow(target);
    if (mode === 'direct') el.currentTime = target;
    else setOffset(target);
  }, [mode, dur]);

  const toggle = useCallback(() => {
    const el = video.current;
    if (!el) return;
    if (el.paused) Promise.resolve(el.play()).catch(() => undefined); else el.pause();
  }, []);
  const fullscreen = useCallback(() => {
    if (document.fullscreenElement) document.exitFullscreen().catch(() => undefined);
    else box.current?.requestFullscreen?.().catch(() => undefined);
  }, []);

  // The end: the next episode in 8 s, unless stopped.
  useEffect(() => {
    const el = video.current;
    if (!el) return;
    const ended = () => {
      onProgress(dur || position(), dur);
      if (next) setCountdown(8); else close();
    };
    el.addEventListener('ended', ended);
    return () => el.removeEventListener('ended', ended);
  }, [next, dur, position, onProgress, close]);
  useEffect(() => {
    if (countdown == null) return;
    if (countdown <= 0) { next?.play(); return; }
    const t = window.setTimeout(() => setCountdown((c) => (c == null ? c : c - 1)), 1000);
    return () => window.clearTimeout(t);
  }, [countdown, next]);

  // Keys: Space pause, ←/→ 10 s, F full screen, M mute, Esc close.
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.target as HTMLElement)?.tagName === 'INPUT' && (e.target as HTMLInputElement).type !== 'range') return;
      if (e.key === ' ' || e.key === 'k') { e.preventDefault(); toggle(); } else if (e.key === 'ArrowLeft') { e.preventDefault(); seek(position() - 10); } else if (e.key === 'ArrowRight') { e.preventDefault(); seek(position() + 10); } else if (e.key === 'f') fullscreen();
      else if (e.key === 'm') { const el = video.current; if (el) { el.muted = !el.muted; setMuted(el.muted); } } else if (e.key === 'Escape' && !document.fullscreenElement) close();
      poke();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  });

  function poke() {
    setControls(true);
    window.clearTimeout(hideTimer.current);
    hideTimer.current = window.setTimeout(() => setControls(false), 3000);
  }

  const shownPos = Math.min(now, dur || now);
  return (
    <div className={controls || paused ? 'vod-player show' : 'vod-player'} ref={box} onMouseMove={poke} onClick={poke}>
      <video ref={video} playsInline autoPlay onClick={toggle} onDoubleClick={fullscreen} />
      <div className="vp-top">
        <button className="vp-btn" onClick={close} aria-label="Back">←</button>
        <div className="vp-titles">
          <div className="vp-title">{title}</div>
          {subtitle && <div className="vp-sub muted">{subtitle}</div>}
        </div>
        <button
          className={mode === 'remux' ? 'chip on' : 'chip'}
          title="Compatibility mode: the container converts the sound (and container) for the browser"
          onClick={() => (mode === 'remux' ? (directStart.current = position(), setMode('direct'), setWhy(null)) : switchToRemux('Chosen'))}
        >
          Compatibility
        </button>
      </div>
      {why && mode === 'remux' && controls && <div className="vp-note muted">Compatibility mode · {why}</div>}
      {loading && !error && !ffmpegMissing && <div className="player-note"><span className="spinner" /></div>}
      {(error || ffmpegMissing) && <div className="player-note error">{error || ffmpegMissing}</div>}
      {countdown != null && next && (
        <div className="vp-next">
          <div className="muted">Up next in {countdown}s</div>
          <div className="vp-next-title">{next.label}</div>
          <div className="row-actions">
            <button className="btn primary" onClick={() => next.play()}>▶ Play now</button>
            <button className="btn ghost" onClick={() => setCountdown(null)}>Cancel</button>
          </div>
        </div>
      )}
      <div className="vp-bottom">
        <input
          className="vp-seek"
          type="range"
          min={0}
          max={Math.max(1, Math.floor(dur || shownPos + 1))}
          step={1}
          value={Math.floor(shownPos)}
          onChange={(e) => setNow(Number(e.target.value))}
          onMouseUp={(e) => seek(Number((e.target as HTMLInputElement).value))}
          onTouchEnd={(e) => seek(Number((e.target as HTMLInputElement).value))}
          onKeyUp={(e) => seek(Number((e.target as HTMLInputElement).value))}
          aria-label="Position"
        />
        <div className="vp-row">
          <button className="vp-btn" onClick={toggle} aria-label={paused ? 'Play' : 'Pause'}>{paused ? '▶' : '❚❚'}</button>
          <button className="vp-btn" onClick={() => seek(position() - 10)} aria-label="Back 10 seconds">↺10</button>
          <button className="vp-btn" onClick={() => seek(position() + 30)} aria-label="Forward 30 seconds">30↻</button>
          <span className="mono vp-time">{clockTime(shownPos)}{dur ? ` / ${clockTime(dur)}` : ''}</span>
          <span className="vp-grow" />
          {probe && probe.audio.length > 1 && (
            <select
              className="vp-select"
              value={audio}
              onChange={(e) => { const a = Number(e.target.value); const at = position(); setAudio(a); if (mode === 'direct') switchToRemux('Sound track chosen'); else setOffset(at); }}
              aria-label="Sound"
            >
              {probe.audio.map((a) => (
                <option key={a.index} value={a.index}>{[a.language?.toUpperCase(), a.title, a.codec?.toUpperCase(), a.channels === 6 ? '5.1' : a.channels === 2 ? 'stereo' : null].filter(Boolean).join(' · ') || `Track ${a.index + 1}`}</option>
              ))}
            </select>
          )}
          {next && <button className="vp-btn wide" onClick={() => next.play()}>Next ⏭</button>}
          <button className="vp-btn" onClick={() => { const el = video.current; if (el) { el.muted = !el.muted; setMuted(el.muted); } }} aria-label={muted ? 'Unmute' : 'Mute'}>{muted ? '🔇' : '🔊'}</button>
          <button className="vp-btn" onClick={fullscreen} aria-label="Full screen">⛶</button>
        </div>
      </div>
    </div>
  );
}
