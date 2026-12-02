/**
 * Where you stopped in each film and episode, and your favourite films and shows, kept in this browser
 * (per DPTV login). Drives Resume, Continue watching and the progress bar on posters.
 */
export type Progress = {
  kind: 'movie' | 'series';
  /** The film's stream id, or the episode's id. */
  id: string;
  ext: string;
  pos: number;
  dur: number | null;
  at: number;
  title: string;
  poster: string | null;
  /** For an episode: the show, and where the episode sits in it. */
  showId?: string;
  showTitle?: string;
  season?: number;
  episode?: number;
};

const EVENT = 'dptv:progress';
const MAX = 400;
const keyOf = (user: string) => `dptv.progress.${user}`;

function read(user: string): Record<string, Progress> {
  try { return JSON.parse(localStorage.getItem(keyOf(user)) || '{}') || {}; } catch { return {}; }
}

export const progressKey = (kind: 'movie' | 'series', id: string) => `${kind}:${id}`;

export function loadProgress(user: string): Record<string, Progress> {
  return read(user);
}

/** A title counts as watched from 95 % (or the last 3 minutes) on. */
export function isFinished(p: Progress | undefined): boolean {
  if (!p || !p.dur) return false;
  return p.pos >= p.dur * 0.95 || p.dur - p.pos < 180;
}

export function saveProgress(user: string, p: Progress) {
  const all = read(user);
  // Under a minute in is not worth resuming, unless it was already being followed.
  if (p.pos < 60 && !all[progressKey(p.kind, p.id)]) return;
  all[progressKey(p.kind, p.id)] = p;
  const entries = Object.entries(all).sort((a, b) => b[1].at - a[1].at).slice(0, MAX);
  try { localStorage.setItem(keyOf(user), JSON.stringify(Object.fromEntries(entries))); } catch { /* full or private window */ }
  window.dispatchEvent(new CustomEvent(EVENT));
}

export function removeProgress(user: string, kind: 'movie' | 'series', id: string) {
  const all = read(user);
  delete all[progressKey(kind, id)];
  try { localStorage.setItem(keyOf(user), JSON.stringify(all)); } catch { /* ignore */ }
  window.dispatchEvent(new CustomEvent(EVENT));
}

/** Continue watching: started, not finished, newest first; a show appears once, at its latest episode. */
export function continueWatching(all: Record<string, Progress>, kind: 'movie' | 'series'): Progress[] {
  const seen = new Set<string>();
  const out: Progress[] = [];
  for (const p of Object.values(all).sort((a, b) => b.at - a.at)) {
    if (p.kind !== kind) continue;
    const group = p.showId ? `show:${p.showId}` : p.id;
    if (seen.has(group)) continue;
    seen.add(group);
    if (!isFinished(p)) out.push(p);
  }
  return out.slice(0, 30);
}

export function onProgressChange(fn: () => void): () => void {
  window.addEventListener(EVENT, fn);
  return () => window.removeEventListener(EVENT, fn);
}

// --- favourites ---------------------------------------------------------------------------------

const favKey = (user: string, kind: string) => `dptv.fav.${kind}.${user}`;

export function loadFavourites(user: string, kind: 'movie' | 'series'): Set<string> {
  try { return new Set(JSON.parse(localStorage.getItem(favKey(user, kind)) || '[]') as string[]); } catch { return new Set(); }
}

export function saveFavourites(user: string, kind: 'movie' | 'series', ids: Set<string>) {
  try { localStorage.setItem(favKey(user, kind), JSON.stringify([...ids])); } catch { /* ignore */ }
}

/** "1:02:03" / "4:05". */
export function clockTime(sec: number): string {
  const s = Math.max(0, Math.floor(sec));
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(r).padStart(2, '0')}` : `${m}:${String(r).padStart(2, '0')}`;
}

/** "1h 52m", "48m". */
export function runtime(sec: number | null | undefined): string {
  if (!sec) return '';
  const m = Math.round(sec / 60);
  return m >= 60 ? `${Math.floor(m / 60)}h ${m % 60 ? `${m % 60}m` : ''}`.trim() : `${m}m`;
}

/** Providers name episodes "Show - S01E02 - Title": keep just the title when it's there. */
export function cleanEpisodeTitle(raw: string, show: string): string {
  let t = raw.trim();
  const m = /S\d{1,2}\s*E\d{1,3}\s*[-–:.]?\s*(.*)$/i.exec(t);
  if (m) t = m[1].trim();
  if (show && t.toLowerCase().startsWith(show.toLowerCase())) t = t.slice(show.length).replace(/^[\s\-–:.]+/, '');
  return t;
}
