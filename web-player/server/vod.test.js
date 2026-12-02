import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { after, before, test } from 'node:test';

process.env.DATA_DIR = path.join(os.tmpdir(), `dptv-web-vod-test-${process.pid}`);
const { createApp } = await import('./index.js');
const { buildMovies, buildSeries, buildShow, mapProbe, seconds, yearOf } = await import('./vod.js');

test('lengths and years as providers write them', () => {
  assert.equal(seconds('01:52:10'), 6730);
  assert.equal(seconds('48:05'), 2885);
  assert.equal(seconds('112 min'), 6720);
  assert.equal(seconds(5400), 5400);
  assert.equal(seconds(''), null);
  assert.equal(yearOf('2023-05-12'), 2023);
  assert.equal(yearOf('Heat (1995)'), 1995);
  assert.equal(yearOf('nothing'), null);
});

test('movies: one tile per film, smart categories, copies with their own name and type', () => {
  const cats = [{ category_id: 1, category_name: 'Action' }];
  const streams = [
    { stream_id: 10, name: 'TOP - Heat', stream_icon: 'h.jpg', category_id: 1, container_extension: 'mkv', added: '1700000000' },
    { stream_id: 11, name: '4K - Heat', category_id: 1, container_extension: 'mp4' },
    { stream_id: 12, name: 'Other (2001)', category_id: 1, container_extension: '../x' },
  ];
  const smart = {
    categories: [{ id: 'trending', name: 'Trending this week', kind: 'trending', streams: [10, 11, 99] }, { id: 'empty', name: 'Empty', streams: [99] }],
    films: { 10: ['1995-12-15', 8.3, 'Heat (1995)', [11]] },
  };
  const out = buildMovies(cats, streams, smart);
  assert.deepEqual(out.movies.map((m) => m.id), ['10', '12']);
  const heat = out.movies[0];
  assert.equal(heat.title, 'Heat (1995)');
  assert.equal(heat.year, 1995);
  assert.equal(heat.rating, 8.3);
  assert.equal(heat.ext, 'mkv');
  assert.equal(heat.added, 1_700_000_000_000);
  assert.deepEqual(heat.copies, [{ id: '11', name: '4K - Heat', ext: 'mp4' }]);
  assert.equal(out.movies[1].ext, 'mp4', 'an odd extension is never used in a URL');
  assert.equal(out.movies[1].year, 2001);
  assert.deepEqual(out.smart, [{ id: 'smart:trending', name: 'Trending this week', kind: 'trending', ids: ['10'] }]);
  // Without DPTV-Server's smart answer: every stream is its own film.
  assert.equal(buildMovies(cats, streams, null).movies.length, 3);
});

test('series and a show\'s seasons and episodes', () => {
  const s = buildSeries([{ category_id: 2, category_name: 'Drama' }], [{ series_id: 5, name: 'Lost', cover: 'c.jpg', category_id: 2, rating: '8.3', releaseDate: '2004-09-22' }]);
  assert.deepEqual(s.series[0], { id: '5', name: 'Lost', title: 'Lost', poster: 'c.jpg', categoryId: '2', rating: 8.3, year: 2004, plot: '', genre: '', added: null });
  const show = buildShow({
    info: { plot: 'Plane.', cast: 'A', backdrop_path: ['b.jpg'], youtube_trailer: 'dQw4w9WgXcQ', episode_run_time: '42' },
    seasons: [{ season_number: 1, name: 'Season One', overview: 'First' }],
    episodes: {
      2: [{ id: '3_21', episode_num: 1, title: 'Lost - S02E01 - Man of Science', container_extension: 'mkv', info: { duration: '00:43:10', plot: 'Hatch' } }],
      1: [{ id: '3_11', episode_num: 0, title: 'Pilot', container_extension: 'mp4', info: {} }, { id: 'bad id!', title: 'x' }],
      0: [{ id: '3_01', episode_num: 1, title: 'Special', container_extension: 'mp4' }],
    },
  });
  assert.equal(show.info.plot, 'Plane.');
  assert.equal(show.info.backdrop, 'b.jpg');
  assert.equal(show.info.trailer, 'https://www.youtube.com/watch?v=dQw4w9WgXcQ');
  assert.equal(show.info.duration, 42 * 60);
  assert.deepEqual(show.seasons.map((x) => [x.number, x.name]), [[1, 'Season One'], [2, 'Season 2'], [0, 'Specials']]);
  assert.deepEqual(show.seasons[0].episodes.map((e) => [e.id, e.number]), [['3_11', 1]], 'blank numbers take their place; bad ids are dropped');
  assert.equal(show.seasons[1].episodes[0].duration, 2590);
  assert.equal(show.seasons[1].episodes[0].ext, 'mkv');
});

test('probe: length, picture and sound tracks', () => {
  const p = mapProbe({
    format: { duration: '5400.4' },
    streams: [
      { codec_type: 'video', codec_name: 'mjpeg', disposition: { attached_pic: 1 } },
      { codec_type: 'video', codec_name: 'hevc', width: 3840, height: 2160 },
      { codec_type: 'audio', codec_name: 'eac3', channels: 6, tags: { language: 'eng' } },
      { codec_type: 'audio', codec_name: 'aac', channels: 2, tags: { language: 'ger', title: 'Stereo' } },
    ],
  });
  assert.deepEqual(p.video, { codec: 'hevc', width: 3840, height: 2160 });
  assert.equal(p.duration, 5400);
  assert.deepEqual(p.audio.map((a) => [a.index, a.codec, a.language]), [[0, 'eac3', 'eng'], [1, 'aac', 'ger']]);
});

// --- against a fake DPTV-Server -----------------------------------------------------------------------

const FILE = Buffer.alloc(5000, 7);
let fake;
let app;
let base;
let cookie;
let seen = {};

before(async () => {
  fake = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://fake');
    if (url.pathname === '/player_api.php') {
      res.setHeader('Content-Type', 'application/json');
      const a = url.searchParams.get('action');
      if (!a) return res.end(JSON.stringify({ user_info: { auth: 1, status: 'Active', username: 'damian' } }));
      if (a === 'get_vod_categories') return res.end(JSON.stringify([{ category_id: 1, category_name: 'Films' }]));
      if (a === 'get_vod_streams') return res.end(JSON.stringify([{ stream_id: 10, name: 'Heat', category_id: 1, container_extension: 'mp4' }]));
      if (a === 'get_series_categories') return res.end('[]');
      if (a === 'get_series') return res.end(JSON.stringify([{ series_id: 5, name: 'Lost', category_id: 2 }]));
      if (a === 'get_series_info') return res.end(JSON.stringify({ info: { plot: 'Plane.' }, episodes: { 1: [{ id: '3_11', episode_num: 1, title: 'Pilot', container_extension: 'mp4' }] } }));
      res.writeHead(400);
      return res.end('{"detail":"Unsupported action"}');
    }
    if (url.pathname === '/movie/damian/pw/10.mp4') { res.writeHead(302, { Location: '/p/10.mp4' }); return res.end(); }
    if (url.pathname === '/p/10.mp4') {
      seen.range = req.headers.range;
      seen.ua = req.headers['user-agent'];
      if (req.headers.range === 'bytes=100-199') {
        res.writeHead(206, { 'Content-Type': 'application/octet-stream', 'Content-Range': `bytes 100-199/${FILE.length}`, 'Content-Length': 100 });
        return res.end(FILE.subarray(100, 200));
      }
      res.writeHead(200, { 'Content-Length': FILE.length });
      return res.end(FILE);
    }
    res.writeHead(404);
    res.end();
  });
  await new Promise((r) => fake.listen(0, r));
  process.env.DPTV_SERVER_URL = '';
  app = createApp().listen(0);
  await new Promise((r) => app.once('listening', r));
  base = `http://127.0.0.1:${app.address().port}`;
  const r = await fetch(`${base}/api/login`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ server: `127.0.0.1:${fake.address().port}`, username: 'damian', password: 'pw' }),
  });
  cookie = r.headers.get('set-cookie').split(';')[0];
});

after(() => { fake.close(); app.close(); });

const get = (p, headers = {}) => fetch(`${base}${p}`, { headers: { cookie, ...headers } });

test('movies and series catalogues, a show, and no smart categories from a plain server', async () => {
  const movies = await (await get('/api/vod/movies')).json();
  assert.deepEqual(movies.movies.map((m) => m.title), ['Heat']);
  assert.deepEqual(movies.smart, []);
  // get_vod_info is optional: a server that refuses it gives empty details, not an error.
  const info = await get('/api/vod/movies/10/info');
  assert.equal(info.status, 200);
  assert.equal((await info.json()).plot, '');
  const series = await (await get('/api/vod/series')).json();
  assert.equal(series.series[0].id, '5');
  const show = await (await get('/api/vod/series/5')).json();
  assert.equal(show.info.plot, 'Plane.');
  assert.equal(show.seasons[0].episodes[0].id, '3_11');
});

test('a film is relayed through the redirect, with ranges, typed by its extension', async () => {
  const part = await get('/api/vod/file/movie/10.mp4', { Range: 'bytes=100-199' });
  assert.equal(part.status, 206);
  assert.equal(part.headers.get('content-range'), `bytes 100-199/${FILE.length}`);
  assert.equal(part.headers.get('content-type'), 'video/mp4');
  assert.equal((await part.arrayBuffer()).byteLength, 100);
  assert.equal(seen.range, 'bytes=100-199');
  assert.match(seen.ua, /VLC/);
  assert.equal((await get('/api/vod/file/movie/..%2F10.mp4')).status, 400);
  assert.equal((await get('/api/vod/file/live/10.mp4')).status, 400);
  assert.equal((await get('/api/vod/file/movie/77.mp4')).status, 404);
});

test('without a session the vod api says 401', async () => {
  assert.equal((await fetch(`${base}/api/vod/movies`)).status, 401);
});

const hasFfmpeg = spawnSync('ffmpeg', ['-version']).status === 0;
test('compatibility: a file ffmpeg can\'t read answers 502, not an empty 200', { skip: !hasFfmpeg && 'no ffmpeg here' }, async () => {
  const r = await get('/api/vod/remux/movie/10.mp4?t=5');
  assert.equal(r.status, 502);
  assert.match((await r.json()).error, /converted/);
  const p = await get('/api/vod/probe/movie/10.mp4');
  assert.equal(p.status, 502);
});
