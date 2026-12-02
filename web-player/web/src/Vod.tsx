import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { api, ApiError, Episode, Movie, MovieCatalog, SeriesCatalog, Show, ShowDetails, TitleInfo, VodItem } from './api';
import {
  cleanEpisodeTitle, clockTime, continueWatching, isFinished, loadFavourites, loadProgress, onProgressChange, Progress, progressKey,
  removeProgress, runtime, saveFavourites, saveProgress,
} from './progress';
import { NextUp, VodPlayer } from './VodPlayer';

type Kind = 'movie' | 'series';
type Title = { id: string; title: string; poster: string | null; categoryId: string | null; rating: number | null; year: number | null; added: number | null };
type Sort = 'featured' | 'added' | 'az' | 'rating' | 'year';

const ALL = '__all__';
const FAV = '__fav__';
const PAGE = 120;

// Kept between tab switches: a provider's film list can be tens of thousands of titles.
let movieCatalog: MovieCatalog | null = null;
let seriesCatalog: SeriesCatalog | null = null;

type Playing = {
  item: VodItem;
  title: string;
  subtitle?: string;
  poster: string | null;
  startAt: number;
  duration: number | null;
  meta: Partial<Progress>;
  next?: NextUp | null;
};

/**
 * Movies or Series, as on DPTV-Player for Android: categories on the left (for films also Trending, New
 * releases, genres and decades from DPTV-Server), posters on the right with Continue watching above them, a
 * title's page with Play / Resume, and for a show its seasons and episodes.
 */
export function Vod({ kind, user, onSignedOut }: { kind: Kind; user: string; onSignedOut: () => void }) {
  const [catalog, setCatalog] = useState<MovieCatalog | SeriesCatalog | null>(() => (kind === 'movie' ? movieCatalog : seriesCatalog));
  const [error, setError] = useState<string | null>(null);
  const [category, setCategory] = useState<string>(() => sessionGet(`dptv.${kind}.category`) || ALL);
  const [query, setQuery] = useState('');
  const [sort, setSort] = useState<Sort>('featured');
  const [panelOpen, setPanelOpen] = useState(() => window.innerWidth >= 1000);
  const [limit, setLimit] = useState(PAGE);
  const [open, setOpen] = useState<string | null>(null);
  const [playing, setPlaying] = useState<Playing | null>(null);
  const [progress, setProgress] = useState(() => loadProgress(user));
  const [favourites, setFavourites] = useState(() => loadFavourites(user, kind));
  const sentinel = useRef<HTMLDivElement>(null);
  const grid = useRef<HTMLDivElement>(null);

  useEffect(() => onProgressChange(() => setProgress(loadProgress(user))), [user]);
  useEffect(() => { sessionSet(`dptv.${kind}.category`, category); }, [kind, category]);

  useEffect(() => {
    if (catalog) return;
    const load = kind === 'movie' ? api.movies() : api.series();
    load
      .then((c) => {
        if (kind === 'movie') movieCatalog = c as MovieCatalog; else seriesCatalog = c as SeriesCatalog;
        setCatalog(c);
      })
      .catch((e) => { if (e instanceof ApiError && e.status === 401) onSignedOut(); else setError(e.message); });
  }, [kind, catalog, onSignedOut]);

  const titles: Title[] = useMemo(() => (catalog ? ('movies' in catalog ? catalog.movies : catalog.series) : []), [catalog]);
  const byId = useMemo(() => new Map(titles.map((t) => [t.id, t])), [titles]);
  const smart = catalog && 'smart' in catalog ? catalog.smart : [];

  const counts = useMemo(() => {
    const m = new Map<string, number>();
    for (const t of titles) if (t.categoryId) m.set(t.categoryId, (m.get(t.categoryId) || 0) + 1);
    return m;
  }, [titles]);

  const shown = useMemo(() => {
    const q = query.trim().toLowerCase();
    let list: Title[];
    if (q) list = titles.filter((t) => t.title.toLowerCase().includes(q) || ('name' in t && String((t as Movie).name).toLowerCase().includes(q)));
    else if (category === FAV) list = titles.filter((t) => favourites.has(t.id));
    else if (category.startsWith('smart:')) list = (smart.find((c) => c.id === category)?.ids || []).map((id) => byId.get(id)).filter(Boolean) as Title[];
    else if (category === ALL) list = titles;
    else list = titles.filter((t) => t.categoryId === category);
    const by = sort === 'featured' && !category.startsWith('smart:') ? 'added' : sort;
    if (by === 'az') list = [...list].sort((a, b) => a.title.localeCompare(b.title));
    else if (by === 'rating') list = [...list].sort((a, b) => (b.rating || 0) - (a.rating || 0));
    else if (by === 'year') list = [...list].sort((a, b) => (b.year || 0) - (a.year || 0));
    else if (by === 'added' && list.some((t) => t.added)) list = [...list].sort((a, b) => (b.added || 0) - (a.added || 0));
    return list;
  }, [titles, category, query, sort, favourites, smart, byId]);

  // Back to the top and the first page whenever the list changes.
  useEffect(() => {
    setLimit(PAGE);
    grid.current?.scrollTo({ top: 0 });
  }, [category, query, sort]);

  // More posters as the end comes into view.
  useEffect(() => {
    const el = sentinel.current;
    if (!el) return;
    const io = new IntersectionObserver((e) => { if (e[0].isIntersecting) setLimit((l) => l + PAGE); }, { root: grid.current, rootMargin: '800px' });
    io.observe(el);
    return () => io.disconnect();
  }, [shown, catalog]);

  const toggleFav = (id: string) => setFavourites((f) => {
    const next = new Set(f);
    if (next.has(id)) next.delete(id); else next.add(id);
    saveFavourites(user, kind, next);
    return next;
  });

  const onProgress = useCallback((p: Playing) => (pos: number, dur: number | null) => {
    saveProgress(user, {
      kind, id: p.item.id, ext: p.item.ext, pos, dur, at: Date.now(), title: p.title, poster: p.poster, ...p.meta,
    } as Progress);
  }, [user, kind]);

  const resumeList = continueWatching(progress, kind);
  const catName = query ? `Search: ${query}` : category === ALL ? (kind === 'movie' ? 'All movies' : 'All series')
    : category === FAV ? 'Favourites' : smart.find((c) => c.id === category)?.name || catalog?.categories.find((c) => c.id === category)?.name || '';

  /** Continue watching: a film resumes; a show opens on its page (the episode is one click from there). */
  function resume(p: Progress) {
    if (p.kind === 'movie') {
      setPlaying({ item: { kind: 'movie', id: p.id, ext: p.ext }, title: p.title, poster: p.poster, startAt: p.pos, duration: p.dur, meta: {} });
    } else if (p.showId) setOpen(p.showId);
  }

  return (
    <div className="vod">
      <div className="toolbar">
        <button className={panelOpen ? 'chip cat-toggle on' : 'chip cat-toggle'} onClick={() => setPanelOpen((o) => !o)} title="Categories">
          <span className="burger" aria-hidden="true">☰</span>
          <span className="cat-toggle-name">{catName}</span>
          <span className="count">{shown.length}</span>
        </button>
        <input className="search vod-search" type="search" placeholder={kind === 'movie' ? 'Search movies' : 'Search series'} value={query} onChange={(e) => setQuery(e.target.value)} />
        <div className="day-chips">
          {(['featured', 'az', 'rating', 'year'] as Sort[]).map((s) => (
            <button key={s} className={sort === s ? 'chip on' : 'chip'} onClick={() => setSort(s)}>
              {s === 'featured' ? (category.startsWith('smart:') ? 'Featured' : 'Newest') : s === 'az' ? 'A–Z' : s === 'rating' ? 'Rating' : 'Year'}
            </button>
          ))}
        </div>
      </div>
      {error && <div className="banner error">{error}</div>}
      <div className="guide-area">
        {panelOpen && (
          <aside className="categories">
            <Cat on={!query && category === ALL} name={kind === 'movie' ? 'All movies' : 'All series'} count={titles.length} onClick={() => setCategory(ALL)} />
            <Cat on={!query && category === FAV} name="★ Favourites" count={favourites.size} onClick={() => setCategory(FAV)} />
            {smart.length > 0 && <div className="cat-head">Discover</div>}
            {smart.map((c) => <Cat key={c.id} on={!query && category === c.id} name={c.name} count={c.ids.length} onClick={() => pick(c.id)} />)}
            {catalog && catalog.categories.length > 0 && <div className="cat-head">Categories</div>}
            {catalog?.categories.map((c) => <Cat key={c.id} on={!query && category === c.id} name={c.name} count={counts.get(c.id) || 0} onClick={() => pick(c.id)} />)}
          </aside>
        )}
        <div className="vod-scroll" ref={grid}>
          {!catalog && !error && <div className="vod-empty muted"><span className="spinner" /> Loading {kind === 'movie' ? 'movies' : 'series'}…</div>}
          {catalog && !query && category === ALL && resumeList.length > 0 && (
            <section className="vod-row">
              <h2>Continue watching</h2>
              <div className="vod-strip">
                {resumeList.map((p) => (
                  <div key={progressKey(p.kind, p.id)} className="resume-card">
                    <button className="resume-art" onClick={() => resume(p)} title={p.title}>
                      {p.poster ? <img src={p.poster} alt="" loading="lazy" /> : <span className="poster-blank">{p.showTitle || p.title}</span>}
                      <span className="resume-play">▶</span>
                      {p.dur ? <span className="poster-progress"><span style={{ width: `${Math.min(100, (p.pos / p.dur) * 100)}%` }} /></span> : null}
                    </button>
                    <div className="resume-text">
                      <div className="poster-title">{p.showTitle || p.title}</div>
                      <div className="muted small">
                        {p.showTitle ? `S${p.season} E${p.episode} · ` : ''}{p.dur ? `${runtime(p.dur - p.pos)} left` : clockTime(p.pos)}
                      </div>
                    </div>
                    <button className="resume-x" onClick={() => removeProgress(user, p.kind, p.id)} title="Remove from Continue watching" aria-label="Remove">✕</button>
                  </div>
                ))}
              </div>
            </section>
          )}
          {catalog && shown.length === 0 && <div className="vod-empty muted">{query ? 'Nothing matches that search.' : 'Nothing here.'}</div>}
          <div className="poster-grid">
            {shown.slice(0, limit).map((t) => {
              const p = kind === 'movie' ? progress[progressKey('movie', t.id)] : undefined;
              return (
                <button key={t.id} className="poster-card" onClick={() => setOpen(t.id)} title={t.title}>
                  <span className="poster-art">
                    {t.poster ? <img src={t.poster} alt="" loading="lazy" onError={(e) => { (e.target as HTMLImageElement).style.display = 'none'; }} /> : null}
                    <span className="poster-blank">{t.title}</span>
                    {t.rating ? <span className="poster-rating mono">★ {t.rating.toFixed(1)}</span> : null}
                    {favourites.has(t.id) && <span className="poster-fav">★</span>}
                    {p?.dur ? <span className="poster-progress"><span style={{ width: `${isFinished(p) ? 100 : Math.min(100, (p.pos / p.dur) * 100)}%` }} /></span> : null}
                  </span>
                  <span className="poster-title">{t.title}</span>
                  {t.year && !t.title.includes(String(t.year)) && <span className="poster-year muted mono">{t.year}</span>}
                </button>
              );
            })}
          </div>
          {shown.length > limit && <div ref={sentinel} className="vod-more muted">Loading more…</div>}
        </div>
      </div>

      {open && kind === 'movie' && byId.get(open) && (
        <MovieDetails
          movie={byId.get(open) as Movie}
          progress={progress}
          favourite={favourites.has(open)}
          onFavourite={() => toggleFav(open)}
          onClose={() => setOpen(null)}
          onPlay={(m, startAt, duration) => setPlaying({ item: { kind: 'movie', id: m.id, ext: m.ext }, title: (byId.get(open) as Movie).title, poster: (byId.get(open) as Movie).poster, startAt, duration, meta: {} })}
        />
      )}
      {open && kind === 'series' && byId.get(open) && (
        <ShowPage
          show={byId.get(open) as Show}
          progress={progress}
          favourite={favourites.has(open)}
          onFavourite={() => toggleFav(open)}
          onClose={() => setOpen(null)}
          onPlay={setPlaying}
        />
      )}
      {playing && (
        <VodPlayer
          key={`${playing.item.kind}:${playing.item.id}`}
          item={playing.item}
          title={playing.title}
          subtitle={playing.subtitle}
          startAt={playing.startAt}
          duration={playing.duration}
          onProgress={onProgress(playing)}
          onClose={() => setPlaying(null)}
          next={playing.next}
        />
      )}
    </div>
  );

  function pick(id: string) {
    setCategory(id);
    setQuery('');
    if (window.innerWidth < 1000) setPanelOpen(false);
  }
}

function Cat({ on, name, count, onClick }: { on: boolean; name: string; count: number; onClick: () => void }) {
  return (
    <button className={on ? 'cat on' : 'cat'} onClick={onClick} title={name}>
      <span className="cat-name">{name}</span>
      <span className="count">{count}</span>
    </button>
  );
}

/** A film's page: poster, facts, synopsis, Play / Resume / Start over, trailer, the film's other copies. */
function MovieDetails({ movie, progress, favourite, onFavourite, onClose, onPlay }: {
  movie: Movie;
  progress: Record<string, Progress>;
  favourite: boolean;
  onFavourite: () => void;
  onClose: () => void;
  onPlay: (m: Movie, startAt: number, duration: number | null) => void;
}) {
  const [info, setInfo] = useState<TitleInfo | null>(null);
  useEffect(() => { api.movieInfo(movie.id).then(setInfo).catch(() => setInfo(null)); }, [movie.id]);
  useEscape(onClose);
  const p = progress[progressKey('movie', movie.id)];
  const canResume = p && !isFinished(p) && p.pos > 60;
  const duration = info?.duration || p?.dur || null;
  const copies = movie.copies;
  const facts = [movie.year, duration ? runtime(duration) : null, info?.genre || null].filter(Boolean).join(' · ');

  return (
    <div className="title-page">
      <div className="title-backdrop" style={{ backgroundImage: `url("${info?.backdrop || movie.poster || ''}")` }} />
      <div className="title-inner">
        <button className="btn ghost title-close" onClick={onClose}>← Back</button>
        <div className="title-layout">
          <div className="title-poster">{movie.poster ? <img src={movie.poster} alt="" /> : <span className="poster-blank">{movie.title}</span>}</div>
          <div className="title-body">
            <h1 className="title-name">{movie.title}</h1>
            <div className="title-facts mono">
              {movie.rating ? <span className="rating">★ {movie.rating.toFixed(1)}</span> : null}
              {facts && <span>{facts}</span>}
            </div>
            {info?.plot && <p className="title-plot">{info.plot}</p>}
            {info?.director && <p className="muted small"><b>Director</b> {info.director}</p>}
            {info?.cast && <p className="muted small"><b>Cast</b> {info.cast}</p>}
            {canResume && p.dur ? <div className="title-progress"><span style={{ width: `${(p.pos / p.dur) * 100}%` }} /></div> : null}
            <div className="actions">
              {canResume ? (
                <>
                  <button className="btn primary big" onClick={() => onPlay(movie, p.pos, duration)}>▶ Resume from {clockTime(p.pos)}</button>
                  <button className="btn" onClick={() => onPlay(movie, 0, duration)}>Start over</button>
                </>
              ) : <button className="btn primary big" onClick={() => onPlay(movie, 0, duration)}>▶ Play</button>}
              {info?.trailer && <a className="btn" href={info.trailer} target="_blank" rel="noreferrer">Trailer</a>}
              <button className={favourite ? 'btn ghost fav on' : 'btn ghost fav'} onClick={onFavourite} title={favourite ? 'Remove from favourites' : 'Add to favourites'}>{favourite ? '★' : '☆'}</button>
            </div>
            {copies.length > 0 && (
              <div className="copies">
                <div className="muted small">Other copies of this film</div>
                {copies.map((c) => (
                  <button key={c.id} className="chip" onClick={() => onPlay({ ...movie, id: c.id, ext: c.ext }, 0, duration)} title={c.name}>▶ {c.name}</button>
                ))}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}

/** A show's page: facts and synopsis, Continue / Play, the seasons and their episodes. */
function ShowPage({ show, progress, favourite, onFavourite, onClose, onPlay }: {
  show: Show;
  progress: Record<string, Progress>;
  favourite: boolean;
  onFavourite: () => void;
  onClose: () => void;
  onPlay: (p: Playing) => void;
}) {
  const [details, setDetails] = useState<ShowDetails | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [season, setSeason] = useState<number | null>(null);
  useEscape(onClose);
  useEffect(() => {
    api.show(show.id).then((d) => {
      setDetails(d);
      // Open on the season of the episode last watched, else the first.
      const last = Object.values(progress).filter((p) => p.showId === show.id).sort((a, b) => b.at - a.at)[0];
      setSeason(last?.season ?? d.seasons[0]?.number ?? null);
    }).catch((e) => setError(e.message));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [show.id]);

  const episodes = useMemo(() => (details ? details.seasons.flatMap((s) => s.episodes) : []), [details]);
  const info = details?.info;

  function play(ep: Episode, from?: number) {
    const i = episodes.findIndex((e) => e.id === ep.id);
    const after = episodes[i + 1];
    const p = progress[progressKey('series', ep.id)];
    onPlay({
      item: { kind: 'series', id: ep.id, ext: ep.ext },
      title: show.title,
      subtitle: `S${ep.season} E${ep.number}${ep.title ? ` · ${cleanEpisodeTitle(ep.title, show.title)}` : ''}`,
      poster: show.poster,
      startAt: from ?? (p && !isFinished(p) ? p.pos : 0),
      duration: ep.duration,
      meta: { showId: show.id, showTitle: show.title, season: ep.season, episode: ep.number, title: `${show.title} S${ep.season}E${ep.number}` },
      next: after ? { label: `S${after.season} E${after.number} · ${cleanEpisodeTitle(after.title, show.title)}`, play: () => play(after, 0) } : null,
    });
  }

  // Continue: the episode last watched, or the one after it when that one was finished.
  const last = Object.values(progress).filter((p) => p.showId === show.id).sort((a, b) => b.at - a.at)[0];
  let cont: Episode | undefined;
  if (last) {
    const i = episodes.findIndex((e) => e.id === last.id);
    cont = isFinished(last) ? episodes[i + 1] : episodes[i];
  }
  const current = details?.seasons.find((s) => s.number === season);
  const facts = [show.year || (info?.release ? info.release.slice(0, 4) : null), info?.genre || show.genre || null, details ? `${details.seasons.filter((s) => s.number > 0).length} seasons` : null].filter(Boolean).join(' · ');

  return (
    <div className="title-page">
      <div className="title-backdrop" style={{ backgroundImage: `url("${info?.backdrop || show.poster || ''}")` }} />
      <div className="title-inner">
        <button className="btn ghost title-close" onClick={onClose}>← Back</button>
        <div className="title-layout">
          <div className="title-poster">{show.poster ? <img src={show.poster} alt="" /> : <span className="poster-blank">{show.title}</span>}</div>
          <div className="title-body">
            <h1 className="title-name">{show.title}</h1>
            <div className="title-facts mono">
              {(show.rating || info?.rating) ? <span className="rating">★ {(show.rating || info?.rating || 0).toFixed(1)}</span> : null}
              {facts && <span>{facts}</span>}
            </div>
            {(info?.plot || show.plot) && <p className="title-plot">{info?.plot || show.plot}</p>}
            {info?.cast && <p className="muted small"><b>Cast</b> {info.cast}</p>}
            <div className="actions">
              {cont ? (
                <button className="btn primary big" onClick={() => play(cont!)}>▶ {last && last.id === cont.id ? 'Continue' : 'Play'} S{cont.season} E{cont.number}</button>
              ) : episodes[0] ? <button className="btn primary big" onClick={() => play(episodes[0], 0)}>▶ Play S{episodes[0].season} E{episodes[0].number}</button> : null}
              {info?.trailer && <a className="btn" href={info.trailer} target="_blank" rel="noreferrer">Trailer</a>}
              <button className={favourite ? 'btn ghost fav on' : 'btn ghost fav'} onClick={onFavourite} title={favourite ? 'Remove from favourites' : 'Add to favourites'}>{favourite ? '★' : '☆'}</button>
            </div>
          </div>
        </div>
        {error && <div className="banner error">{error}</div>}
        {!details && !error && <div className="vod-empty muted"><span className="spinner" /> Loading episodes…</div>}
        {details && (
          <>
            <div className="season-chips">
              {details.seasons.map((s) => (
                <button key={s.number} className={s.number === season ? 'chip on' : 'chip'} onClick={() => setSeason(s.number)}>
                  {s.name} <span className="count">{s.episodes.length}</span>
                </button>
              ))}
            </div>
            {current?.overview && <p className="muted season-overview">{current.overview}</p>}
            <div className="episodes">
              {current?.episodes.map((ep) => {
                const p = progress[progressKey('series', ep.id)];
                const done = isFinished(p);
                return (
                  <button key={ep.id} className="episode" onClick={() => play(ep)}>
                    <span className="episode-art">
                      {ep.image ? <img src={ep.image} alt="" loading="lazy" onError={(e) => { (e.target as HTMLImageElement).style.display = 'none'; }} /> : null}
                      <span className="episode-num mono">E{ep.number}</span>
                      <span className="resume-play">▶</span>
                      {p?.dur ? <span className="poster-progress"><span style={{ width: `${done ? 100 : Math.min(100, (p.pos / p.dur) * 100)}%` }} /></span> : null}
                    </span>
                    <span className="episode-text">
                      <span className="episode-title">{ep.number}. {cleanEpisodeTitle(ep.title, show.title) || `Episode ${ep.number}`}{done && <span className="tag outline green small-tag">WATCHED</span>}</span>
                      <span className="muted small mono">{[runtime(ep.duration), ep.release ? ep.release.slice(0, 10) : null, p && !done && p.pos > 60 ? `${clockTime(p.pos)} watched` : null].filter(Boolean).join(' · ')}</span>
                      {ep.plot && <span className="episode-plot">{ep.plot}</span>}
                    </span>
                  </button>
                );
              })}
            </div>
          </>
        )}
      </div>
    </div>
  );
}

function useEscape(fn: () => void) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' && !document.querySelector('.vod-player')) fn(); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [fn]);
}

function sessionGet(key: string): string | null {
  try { return sessionStorage.getItem(key); } catch { return null; }
}
function sessionSet(key: string, value: string) {
  try { sessionStorage.setItem(key, value); } catch { /* private window */ }
}
