import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanEpisodeTitle, clockTime, continueWatching, isFinished, runtime } from './progress.ts';
import type { Progress } from './progress.ts';

const p = (over: Partial<Progress>): Progress => ({ kind: 'movie', id: '1', ext: 'mp4', pos: 600, dur: 6000, at: 1, title: 'T', poster: null, ...over });

test('a title is finished from 95 % or its last 3 minutes', () => {
  assert.equal(isFinished(p({ pos: 600 })), false);
  assert.equal(isFinished(p({ pos: 5700 })), true);
  assert.equal(isFinished(p({ pos: 5830 })), true);
  assert.equal(isFinished(p({ dur: null })), false);
});

test('continue watching: newest first, finished left out, a show once at its latest episode', () => {
  const all = {
    a: p({ id: 'a', at: 10 }),
    b: p({ id: 'b', at: 30, pos: 5990 }),
    c: p({ id: 'c', at: 20 }),
    e1: p({ kind: 'series', id: 'e1', showId: 's', at: 5 }),
    e2: p({ kind: 'series', id: 'e2', showId: 's', at: 40 }),
  };
  assert.deepEqual(continueWatching(all, 'movie').map((x) => x.id), ['c', 'a']);
  assert.deepEqual(continueWatching(all, 'series').map((x) => x.id), ['e2']);
  // The latest episode finished: the show is not listed (its page offers the next one).
  assert.deepEqual(continueWatching({ ...all, e2: p({ kind: 'series', id: 'e2', showId: 's', at: 40, pos: 5990 }) }, 'series').map((x) => x.id), []);
});

test('clock and runtime', () => {
  assert.equal(clockTime(65), '1:05');
  assert.equal(clockTime(3725), '1:02:05');
  assert.equal(runtime(6720), '1h 52m');
  assert.equal(runtime(3600), '1h');
  assert.equal(runtime(2880), '48m');
  assert.equal(runtime(null), '');
});

test('episode titles lose the show name and SxxEyy', () => {
  assert.equal(cleanEpisodeTitle('Show 0 - S01E02 - Pattern 2', 'Show 0'), 'Pattern 2');
  assert.equal(cleanEpisodeTitle('The Bear S02E10', 'The Bear'), '');
  assert.equal(cleanEpisodeTitle('Pilot', 'Lost'), 'Pilot');
  assert.equal(cleanEpisodeTitle('Lost - Pilot', 'Lost'), 'Pilot');
});
