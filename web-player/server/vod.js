import { spawn } from 'node:child_process';
import { Readable } from 'node:stream';
import express from 'express';
import { config } from './config.js';
import { cache } from './routes.js';
import { XcError, playerApi } from './xc.js';

/**
 * Movies and TV series from DPTV-Server (Xtream VOD), for the page's Movies and Series tabs.
 *
 * - Catalogues: the playlist's categories and titles; for films also DPTV-Server's smart categories
 *   (Trending, New releases, genres, decades) and its "Title (year)" name with duplicate copies folded into
 *   one tile, as DPTV-Player on the TV shows them.
 * - Playback: the file relayed byte for byte with Range (seeking), so the browser plays .mp4 / .webm / most
 *   .mkv itself; or, when it can't (an .avi, Dolby/DTS audio Chrome can't decode, an unusual container),
 *   remuxed on the fly by ffmpeg into fragmented MP4 with the picture copied as is and the sound made AAC -
 *   no re-encoding of the video, so little CPU. Seeking then restarts ffmpeg at the new time.
 *
 * The login never reaches the browser: every URL with it in is built and fetched here, and never logged.
 */

const loginKey = (l) => `${l.server}|${l.username}`;
const ID = /^[A-Za-z0-9_-]{1,64}$/;
const EXT = /^[A-Za-z0-9]{2,5}$/;

export function vodFileUrl(login, kind, id, ext) {
  const path = kind === 'series' ? 'series' : 'movie';
  return `${login.server}/${path}/${encodeURIComponent(login.username)}/${encodeURIComponent(login.password)}/${encodeURIComponent(id)}.${ext}`;
}

const num = (v) => {
  const n = Number(v);
  return Number.isFinite(n) && n > 0 ? n : null;
};
const str = (v) => (v == null ? '' : String(v).trim());
/** "2023-05-12", "2023" → the year; null otherwise. */
export const yearOf = (v) => {
  const m = /((?:19|20)\d{2})/.exec(str(v));
  return m ? Number(m[1]) : null;
};
/** Seconds from "01:52:10", "112 min", 6730. */
export function seconds(v) {
  if (v == null || v === '') return null;
  if (typeof v === 'number') return v > 0 ? Math.round(v) : null;
  const s = String(v).trim();
  const hms = /^(\d+):(\d{1,2})(?::(\d{1,2}))?$/.exec(s);
  if (hms) return hms[3] != null ? (+hms[1] * 3600 + +hms[2] * 60 + +hms[3]) : (+hms[1] * 60 + +hms[2]);
  const min = /^(\d+)\s*m/i.exec(s);
  if (min) return +min[1] * 60;
  const n = Number(s);
  return Number.isFinite(n) && n > 0 ? Math.round(n) : null;
}
const list = (v) => (Array.isArray(v) ? v.filter((x) => typeof x === 'string' && x) : str(v) ? [str(v)] : []);
const youtube = (v) => {
  const s = str(v);
  if (!s) return null;
  if (/^[\w-]{11}$/.test(s)) return `https://www.youtube.com/watch?v=${s}`;
  return /^https?:\/\//.test(s) ? s : null;
};

/** The provider's `info` block (get_vod_info / get_series_info), in the page's words. */
export function mapInfo(info = {}) {
  if (!info || typeof info !== 'object') info = {};
  return {
    plot: str(info.plot || info.description || info.overview),
    genre: str(info.genre),
    cast: str(info.cast || info.actors),
    director: str(info.director),
    release: str(info.releasedate || info.releaseDate || info.release_date || info.air_date),
    rating: num(info.rating) ?? num(info.rating_5based && info.rating_5based * 2),
    duration: seconds(info.duration_secs) ?? seconds(info.duration) ?? seconds(info.episode_run_time && Number(info.episode_run_time) * 60),
    backdrop: list(info.backdrop_path)[0] || null,
    poster: str(info.movie_image || info.cover_big || info.cover || info.stream_icon) || null,
    trailer: youtube(info.youtube_trailer),
    image: str(info.movie_image) || null,
  };
}

/** Movies: playlist categories, smart categories and one entry per film (copies folded in). */
export function buildMovies(cats, streams, smart) {
  const films = smart?.films && typeof smart.films === 'object' ? smart.films : {};
  const hidden = new Set();
  for (const f of Object.values(films)) for (const o of (Array.isArray(f?.[3]) ? f[3] : [])) hidden.add(String(o));
  const byId = new Map((Array.isArray(streams) ? streams : []).map((s) => [String(s.stream_id), s]));
  const extOf = (s) => (EXT.test(str(s?.container_extension)) ? str(s.container_extension) : 'mp4');
  const movies = [];
  for (const s of Array.isArray(streams) ? streams : []) {
    const id = String(s.stream_id);
    if (hidden.has(id)) continue;
    const f = films[id];
    const release = (f && f[0]) || str(s.releasedate || s.release_date) || null;
    movies.push({
      id,
      name: str(s.name),
      title: (f && f[2]) || str(s.name),
      poster: str(s.stream_icon || s.cover) || null,
      categoryId: s.category_id != null ? String(s.category_id) : null,
      ext: extOf(s),
      rating: (f && num(f[1])) ?? num(s.rating) ?? null,
      year: yearOf(release) ?? yearOf(s.name),
      release,
      added: num(s.added) ? Number(s.added) * 1000 : null,
      // The same film listed again (another quality or language): each with its own name and file type.
      copies: (f && Array.isArray(f[3]) ? f[3] : []).map(String).filter((c) => byId.has(c))
        .map((c) => ({ id: c, name: str(byId.get(c).name), ext: extOf(byId.get(c)) })),
    });
  }
  const shown = new Set(movies.map((m) => m.id));
  return {
    categories: (Array.isArray(cats) ? cats : []).map((c) => ({ id: String(c.category_id), name: str(c.category_name) })),
    smart: (Array.isArray(smart?.categories) ? smart.categories : [])
      .map((c) => ({ id: `smart:${c.id}`, name: str(c.name), kind: str(c.kind), ids: (c.streams || []).map(String).filter((x) => shown.has(x)) }))
      .filter((c) => c.ids.length),
    movies,
  };
}

export function buildSeries(cats, list) {
  return {
    categories: (Array.isArray(cats) ? cats : []).map((c) => ({ id: String(c.category_id), name: str(c.category_name) })),
    series: (Array.isArray(list) ? list : []).map((s) => ({
      id: String(s.series_id),
      name: str(s.name),
      title: str(s.name),
      poster: str(s.cover || s.stream_icon) || null,
      categoryId: s.category_id != null ? String(s.category_id) : null,
      rating: num(s.rating) ?? num(s.rating_5based && s.rating_5based * 2),
      year: yearOf(s.releaseDate || s.release_date || s.year) ?? yearOf(s.name),
      plot: str(s.plot),
      genre: str(s.genre),
      added: num(s.last_modified) ? Number(s.last_modified) * 1000 : null,
    })),
  };
}

/** get_series_info → info, seasons and episodes in order. */
export function buildShow(data) {
  const info = mapInfo(data?.info);
  const seasonsMeta = new Map();
  for (const s of Array.isArray(data?.seasons) ? data.seasons : []) {
    const n = Number(s.season_number ?? s.season);
    if (Number.isFinite(n)) seasonsMeta.set(n, { name: str(s.name), overview: str(s.overview), cover: str(s.cover_big || s.cover) || null, airDate: str(s.air_date) });
  }
  const seasons = [];
  const episodes = data?.episodes && typeof data.episodes === 'object' ? data.episodes : {};
  for (const [key, eps] of Object.entries(episodes)) {
    if (!Array.isArray(eps)) continue;
    const number = Number(key);
    const meta = seasonsMeta.get(number) || {};
    seasons.push({
      number,
      name: meta.name || (number === 0 ? 'Specials' : `Season ${number}`),
      overview: meta.overview || '',
      cover: meta.cover || null,
      episodes: eps.map((e, i) => {
        const ei = mapInfo(e.info);
        return {
          id: str(e.id),
          number: Number(e.episode_num) > 0 ? Number(e.episode_num) : i + 1,
          season: number,
          title: str(e.title),
          ext: EXT.test(str(e.container_extension)) ? str(e.container_extension) : 'mp4',
          plot: ei.plot,
          duration: ei.duration,
          image: ei.image || ei.poster,
          rating: ei.rating,
          release: ei.release,
        };
      }).filter((e) => ID.test(e.id)),
    });
  }
  seasons.sort((a, b) => (a.number === 0) - (b.number === 0) || a.number - b.number);
  return { info, seasons };
}

/** ffprobe's answer, reduced to what the player needs. */
export function mapProbe(p) {
  const streams = Array.isArray(p?.streams) ? p.streams : [];
  const v = streams.find((s) => s.codec_type === 'video' && !(s.disposition && s.disposition.attached_pic));
  return {
    duration: Number(p?.format?.duration) > 0 ? Math.round(Number(p.format.duration)) : null,
    video: v ? { codec: v.codec_name, width: v.width || null, height: v.height || null } : null,
    audio: streams.filter((s) => s.codec_type === 'audio').map((s, i) => ({
      index: i,
      codec: s.codec_name,
      channels: s.channels || null,
      language: str(s.tags?.language) || null,
      title: str(s.tags?.title) || null,
    })),
  };
}

let ffmpegChecked = null;
function haveFfmpeg() {
  if (ffmpegChecked) return ffmpegChecked;
  ffmpegChecked = new Promise((resolve) => {
    const p = spawn('ffmpeg', ['-version'], { stdio: 'ignore' });
    p.on('error', () => resolve(false));
    p.on('exit', (code) => resolve(code === 0));
  });
  return ffmpegChecked;
}

export function vodRouter(sessions) {
  const router = express.Router();
  const catalogCache = cache(config.channelsCacheMs);
  const showCache = cache(10 * 60_000);
  const infoCache = cache(30 * 60_000);
  const probeCache = cache(60 * 60_000);

  const wrap = (fn) => (req, res) => fn(req, res).catch((err) => {
    const status = err instanceof XcError ? err.status : 500;
    if (!(err instanceof XcError)) console.error('[vod]', err.message);
    if (!res.headersSent) res.status(status).json({ error: err instanceof XcError ? err.message : 'Something went wrong' });
    else res.end();
  });
  const target = (req) => {
    const { kind, id, ext } = req.params;
    if (!['movie', 'series'].includes(kind) || !ID.test(id) || !EXT.test(ext)) throw new XcError(400, 'Unknown title');
    return { kind, id, ext, url: vodFileUrl(req.login, kind, id, ext) };
  };

  router.use(sessions.required);

  router.get('/movies', wrap(async (req, res) => {
    res.json(await catalogCache(`m|${loginKey(req.login)}`, async () => {
      const [cats, streams, smart] = await Promise.all([
        playerApi(req.login, { action: 'get_vod_categories' }, { timeoutMs: 60_000 }),
        playerApi(req.login, { action: 'get_vod_streams' }, { timeoutMs: 120_000 }),
        // Only DPTV-Server has these; any other server (or an older one) simply has none.
        playerApi(req.login, { action: 'dptv_smart_categories' }, { timeoutMs: 60_000 }).catch(() => null),
      ]);
      return buildMovies(cats, streams, smart);
    }));
  }));

  /** A film's details from the provider, when the server passes get_vod_info on (DPTV-Server does not yet). */
  router.get('/movies/:id/info', wrap(async (req, res) => {
    if (!ID.test(req.params.id)) throw new XcError(400, 'Unknown title');
    res.json(await infoCache(`i|${loginKey(req.login)}|${req.params.id}`, async () => {
      const data = await playerApi(req.login, { action: 'get_vod_info', vod_id: req.params.id }).catch(() => null);
      return data && typeof data === 'object' ? mapInfo(data.info) : mapInfo({});
    }));
  }));

  router.get('/series', wrap(async (req, res) => {
    res.json(await catalogCache(`s|${loginKey(req.login)}`, async () => {
      const [cats, list] = await Promise.all([
        playerApi(req.login, { action: 'get_series_categories' }, { timeoutMs: 60_000 }),
        playerApi(req.login, { action: 'get_series' }, { timeoutMs: 120_000 }),
      ]);
      return buildSeries(cats, list);
    }));
  }));

  router.get('/series/:id', wrap(async (req, res) => {
    if (!ID.test(req.params.id)) throw new XcError(400, 'Unknown show');
    res.json(await showCache(`e|${loginKey(req.login)}|${req.params.id}`, async () =>
      buildShow(await playerApi(req.login, { action: 'get_series_info', series_id: req.params.id }, { timeoutMs: 60_000 }))));
  }));

  /** The file itself, relayed with Range so the browser's player can seek. */
  router.get('/file/:kind/:id.:ext', wrap(async (req, res) => {
    const t = target(req);
    const controller = new AbortController();
    req.on('close', () => controller.abort());
    let upstream;
    try {
      upstream = await fetch(t.url, {
        headers: { 'User-Agent': config.userAgent, ...(req.headers.range ? { Range: req.headers.range } : {}) },
        redirect: 'follow',
        signal: controller.signal,
      });
    } catch (err) {
      if (controller.signal.aborted) return;
      throw new XcError(502, `The title can't be opened (${err.name})`);
    }
    if (!upstream.ok && upstream.status !== 206) {
      upstream.body?.cancel().catch(() => undefined);
      throw new XcError(upstream.status === 416 ? 416 : upstream.status >= 500 ? 502 : upstream.status, `The provider answered ${upstream.status}`);
    }
    res.status(upstream.status);
    for (const h of ['content-length', 'content-range', 'accept-ranges', 'last-modified', 'etag']) {
      const v = upstream.headers.get(h);
      if (v) res.setHeader(h, v);
    }
    // Providers often label everything video/mp2t or octet-stream; the extension says what it is.
    const types = { mp4: 'video/mp4', m4v: 'video/mp4', mov: 'video/mp4', webm: 'video/webm', mkv: 'video/x-matroska', ts: 'video/mp2t', avi: 'video/x-msvideo' };
    res.setHeader('Content-Type', types[t.ext.toLowerCase()] || upstream.headers.get('content-type') || 'application/octet-stream');
    if (!upstream.headers.get('accept-ranges')) res.setHeader('Accept-Ranges', 'bytes');
    res.setHeader('Cache-Control', 'no-store');
    if (!upstream.body) return res.end();
    const body = Readable.fromWeb(upstream.body);
    body.on('error', () => res.end());
    req.on('close', () => body.destroy());
    body.pipe(res);
  }));

  /** What's inside the file (length, codecs, audio tracks), for the compatibility player. */
  router.get('/probe/:kind/:id.:ext', wrap(async (req, res) => {
    const t = target(req);
    if (!(await haveFfmpeg())) throw new XcError(501, 'Compatibility playback needs ffmpeg in the container');
    res.json(await probeCache(`p|${loginKey(req.login)}|${t.kind}|${t.id}`, () => new Promise((resolve, reject) => {
      const p = spawn('ffprobe', ['-v', 'error', '-user_agent', config.userAgent, '-print_format', 'json', '-show_format', '-show_streams', t.url], { stdio: ['ignore', 'pipe', 'pipe'] });
      let out = '';
      p.stdout.on('data', (d) => { out += d; });
      const timer = setTimeout(() => p.kill('SIGKILL'), 30_000);
      p.on('error', () => { clearTimeout(timer); reject(new XcError(501, 'ffprobe is not available')); });
      p.on('exit', (code) => {
        clearTimeout(timer);
        if (code !== 0) return reject(new XcError(502, 'The title can\'t be read (the provider refused it or it is not a video)'));
        try { resolve(mapProbe(JSON.parse(out))); } catch { reject(new XcError(502, 'The title can\'t be read')); }
      });
    })));
  }));

  /**
   * The title as fragmented MP4 from [t] seconds: the picture copied, the sound (the [a]th track) as stereo
   * AAC. For files the browser can't play itself. ffmpeg stops when the page closes the request.
   */
  router.get('/remux/:kind/:id.:ext', wrap(async (req, res) => {
    const t = target(req);
    if (!(await haveFfmpeg())) throw new XcError(501, 'Compatibility playback needs ffmpeg in the container');
    const start = Math.max(0, Math.floor(Number(req.query.t) || 0));
    const audio = Math.max(0, Math.floor(Number(req.query.a) || 0));
    const args = [
      '-hide_banner', '-loglevel', 'error', '-nostdin',
      '-user_agent', config.userAgent,
      '-reconnect', '1', '-reconnect_streamed', '1', '-reconnect_delay_max', '5',
      ...(start ? ['-ss', String(start)] : []),
      '-i', t.url,
      '-map', '0:v:0', '-map', `0:a:${audio}?`,
      '-c:v', 'copy',
      ...(req.query.hevc === '1' ? ['-tag:v', 'hvc1'] : []),
      '-c:a', 'aac', '-ac', '2', '-b:a', '192k',
      '-sn', '-dn',
      '-f', 'mp4', '-movflags', 'frag_keyframe+empty_moov+default_base_moof', '-frag_duration', '2000000',
      'pipe:1',
    ];
    const ff = spawn('ffmpeg', args, { stdio: ['ignore', 'pipe', 'pipe'] });
    ff.stderr.resume();
    let started = false;
    // Headers go out with the first bytes, so a failure before any picture can still answer 502.
    ff.stdout.once('data', () => {
      started = true;
      res.status(200);
      res.setHeader('Content-Type', 'video/mp4');
      res.setHeader('Cache-Control', 'no-store');
    });
    ff.stdout.pipe(res, { end: false });
    ff.on('error', () => { if (!res.headersSent) res.status(501).json({ error: 'ffmpeg is not available' }); });
    ff.on('close', (code) => {
      if (!started && !res.headersSent) {
        // Never log ffmpeg's own text: it names the URL, which carries the login.
        console.warn(`[vod] remux of ${t.kind} ${t.id} failed (${code})`);
        res.status(502).json({ error: 'The title can\'t be converted for the browser' });
      } else {
        res.end();
      }
    });
    req.on('close', () => ff.kill('SIGKILL'));
  }));

  return router;
}
