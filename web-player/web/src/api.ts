export type Category = { id: string; name: string };
export type Channel = { id: string; num: number | null; name: string; logo: string | null; categoryId: string | null; epgId: string | null; catchup: boolean };
export type Programme = { start: number; stop: number; title: string; desc: string };
export type Guide = { from: number; to: number; channels: Record<string, Programme[]> };

/** The recorder's word for a recording. */
export type RecordingStatus = 'scheduled' | 'recording' | 'completed' | 'failed' | 'cancelled';
export type Recording = {
  id: number;
  channelId: string;
  channelName: string;
  title: string;
  start: number;
  stop: number;
  recStart: number;
  recEnd: number;
  status: RecordingStatus;
  kind: 'live' | 'catchup';
  error: string | null;
  filename: string | null;
};
export type RecorderConfig = { configured: boolean; source: 'user' | 'server' | 'dptv' | null; url: string };
export type Playback = { url: string; type: 'ts' | 'mkv' | 'mp4'; growing: boolean };

export type VodCategory = { id: string; name: string };
export type SmartCategory = { id: string; name: string; kind: string; ids: string[] };
export type Movie = {
  id: string; name: string; title: string; poster: string | null; categoryId: string | null; ext: string;
  rating: number | null; year: number | null; release: string | null; added: number | null;
  copies: { id: string; name: string; ext: string }[];
};
export type MovieCatalog = { categories: VodCategory[]; smart: SmartCategory[]; movies: Movie[] };
export type Show = {
  id: string; name: string; title: string; poster: string | null; categoryId: string | null;
  rating: number | null; year: number | null; plot: string; genre: string; added: number | null;
};
export type SeriesCatalog = { categories: VodCategory[]; series: Show[] };
export type TitleInfo = {
  plot: string; genre: string; cast: string; director: string; release: string; rating: number | null;
  duration: number | null; backdrop: string | null; poster: string | null; trailer: string | null; image: string | null;
};
export type Episode = {
  id: string; number: number; season: number; title: string; ext: string; plot: string;
  duration: number | null; image: string | null; rating: number | null; release: string;
};
export type Season = { number: number; name: string; overview: string; cover: string | null; episodes: Episode[] };
export type ShowDetails = { info: TitleInfo; seasons: Season[] };
export type Probe = {
  duration: number | null;
  video: { codec: string; width: number | null; height: number | null } | null;
  audio: { index: number; codec: string; channels: number | null; language: string | null; title: string | null }[];
};
/** A film or an episode, as the player opens it. */
export type VodItem = { kind: 'movie' | 'series'; id: string; ext: string };

export class ApiError extends Error {
  constructor(public status: number, message: string) { super(message); }
}

async function call<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(`/api${path}`, { credentials: 'same-origin', ...init });
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new ApiError(res.status, (body as { error?: string }).error || `Error ${res.status}`);
  return body as T;
}

const json = (method: string, body: unknown): RequestInit => ({
  method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body),
});

/** An absolute URL: mpegts.js loads in a Web Worker, where a path like "/api/…" can't be resolved. */
export const absolute = (path: string) => new URL(path, window.location.href).toString();

export const api = {
  config: () => call<{ serverFixed: boolean; version: string; sso: { label: string; only: boolean } | null }>('/config'),
  me: () => call<{ username: string; server: string | null; sso: { name: string } | null }>('/me'),
  ssoPending: () => call<{ name: string } | null>('/auth/pending'),
  ssoLink: (server: string, username: string, password: string) =>
    call<{ username: string }>('/auth/link', json('POST', { server, username, password })),
  ssoUnlink: () => call<{ ok: boolean }>('/auth/unlink', { method: 'POST' }),
  login: (server: string, username: string, password: string) =>
    call<{ username: string }>('/login', json('POST', { server, username, password })),
  logout: () => call<{ ok: boolean }>('/logout', { method: 'POST' }),
  categories: () => call<Category[]>('/live/categories'),
  channels: () => call<Channel[]>('/live/channels'),
  guide: (from: number, to: number, ids: string[]) => call<Guide>('/guide', json('POST', { from, to, ids })),
  /** EPG ids with a programme titled like [q] in [from, to). */
  guideSearch: (q: string, from: number, to: number) =>
    call<{ ids: string[] }>(`/guide/search?q=${encodeURIComponent(q)}&from=${from}&to=${to}`),
  streamUrl: (id: string) => absolute(`/api/live/${encodeURIComponent(id)}/stream`),

  dvrConfig: () => call<RecorderConfig>('/dvr/config'),
  dvrSetConfig: (url: string, apiKey: string) => call<RecorderConfig & { recordings: number }>('/dvr/config', json('PUT', { url, apiKey })),
  dvrClearConfig: () => call<RecorderConfig>('/dvr/config', { method: 'DELETE' }),
  recordings: () => call<Recording[]>('/dvr/recordings'),
  record: (c: Channel, p: Programme) =>
    call<Recording>('/dvr/recordings', json('POST', { channelId: c.id, channelName: c.name, title: p.title, start: p.start, stop: p.stop })),
  /** Cancels a scheduled/running recording, or deletes a finished one with its file. */
  removeRecording: (r: Recording) =>
    call<{ ok: boolean }>(`/dvr/recordings/${r.id}${['completed', 'failed', 'cancelled'].includes(r.status) ? `?status=${r.status}` : ''}`, { method: 'DELETE' }),
  playback: (id: number) => call<Playback>(`/dvr/recordings/${id}/play`),

  movies: () => call<MovieCatalog>('/vod/movies'),
  movieInfo: (id: string) => call<TitleInfo>(`/vod/movies/${encodeURIComponent(id)}/info`),
  series: () => call<SeriesCatalog>('/vod/series'),
  show: (id: string) => call<ShowDetails>(`/vod/series/${encodeURIComponent(id)}`),
  probe: (v: VodItem) => call<Probe>(`/vod/probe/${v.kind}/${encodeURIComponent(v.id)}.${v.ext}`),
  vodFileUrl: (v: VodItem) => absolute(`/api/vod/file/${v.kind}/${encodeURIComponent(v.id)}.${v.ext}`),
  vodRemuxUrl: (v: VodItem, t: number, audio = 0, hevc = false) =>
    absolute(`/api/vod/remux/${v.kind}/${encodeURIComponent(v.id)}.${v.ext}?t=${Math.floor(t)}&a=${audio}${hevc ? '&hevc=1' : ''}`),
};
