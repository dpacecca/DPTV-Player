<p align="center">
  <picture>
    <source media="(prefers-color-scheme: light)" srcset="docs/brand/dptv-logo-light.png">
    <img src="docs/brand/dptv-logo.png" alt="DPTV-Player" width="360">
  </picture>
</p>

<p align="center">
  <b>Live TV and sports for Android TV</b><br>
  <sub>ESPN fixtures, scores and standings — matched against your own channels, one tap to play</sub>
</p>

<p align="center">
  <img alt="Platform" src="https://img.shields.io/badge/platform-Android%20TV-3DDC84?logo=android&logoColor=white">
  <img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-2.4.20-7F52FF?logo=kotlin&logoColor=white">
  <img alt="Compose for TV" src="https://img.shields.io/badge/Jetpack%20Compose-for%20TV-4285F4?logo=jetpackcompose&logoColor=white">
  <img alt="Player" src="https://img.shields.io/badge/engines-libmpv%20%2B%20ExoPlayer-FB8C00">
  <img alt="License" src="https://img.shields.io/badge/license-GPLv3-blue">
  <a href="https://hosted.weblate.org/engage/owntv/">
    <img alt="Translation status" src="https://hosted.weblate.org/widget/owntv/svg-badge.svg">
  </a>
</p>

<p align="center">
  <a href="https://github.com/dpacecca/DPTV-Player/actions/workflows/android.yml">
    <img alt="Android CI" src="https://github.com/dpacecca/DPTV-Player/actions/workflows/android.yml/badge.svg">
  </a>
</p>

---
DPTV-Player is a native **Android TV** app for **live TV and sports**, built with Kotlin and Jetpack Compose for TV. It provides a complete entertainment platform with **live TV streaming**, an **ESPN-powered Sports Hub** showing fixtures, scores and standings for 100+ leagues, **TV guide with catch-up**, and **DRM support** (Widevine). Features include **real-time fixture-to-channel matching** between events and your channels, **movie and series browsing** via TMDB and Jellyfin integration, and **recording scheduling**. It runs **two playback engines** — libmpv (FFmpeg) for maximum codec/HDR support and ExoPlayer (Media3) for instant-start Live TV — and is a *player-only app*: you bring your own **Xtream**, **M3U** playlist (URL or local file), or **Stalker/Ministra** portal.

> ⚠️ DPTV-Player ships **no** channels, playlists, subscriptions or streams. You are responsible for the sources you add.

Open source, GPLv3. **Android TV only** — leanback launcher, D-pad optimized.

---

## ✨ Features

### 📺 Live TV
- **Two playback engines** — libmpv (FFmpeg) for compatibility, ExoPlayer (Media3) for instant start with automatic fallback
- **4K HDR** direct rendering, auto frame rate, surround with stereo safety net, 150% volume boost
- **TV Guide (XMLTV)** with live Now marker, catch-up up to 7 days, live rewind
- **Protected (DRM) channels** — Widevine and ClearKey support
- **Recording scheduling** — pick day, start and end times, with stop recording from channel menu
- **Stream interruption recovery** — automatic reconnection while catching up
- **Subtitles & captions** — with OpenSubtitles search and download
- **Resume & mini-player** — continue where you left off, audio-only mode
- **Custom DNS, latency settings** — per-playlist player configuration
- **Error log** — exportable for troubleshooting streams

### 🏟️ Sports Hub
- **100+ ESPN leagues** with an Add-leagues picker and Tribe API integration
- **Live / Upcoming / Past tabs** and Favourites rail (active leagues, followed teams and athletes)
- **Fixture → channel matching** across channel names and guide text with language filter
- **Team lists from Tribe** on match pages (v2.13+)
- **Single-sport views** for tennis, Formula 1, and more
- **Manage sports** from a phone (QR companion page over Wi-Fi)

### 🏠 Home & Discovery
- **Recommended movies and shows** based on watch history
- **Trending banner** with cover art and title art
- **New content rows** for latest releases
- **Favourite movies and series** rows for quick access
- **Continue watching** from VOD, Jellyfin, and playlists
- **Progress bars** on film and series posters
- **Trakt integration** for watchlist and watched history sync with Jellyfin
- **Search functionality** for TV programs by title
- **Customizable rows** — show, hide, and reorder home sections

### 🎬 Movies & Series
- **Metadata from TMDB** with trailers
- **Jellyfin integration** for personal media
- **Progress tracking** and watched indicators
- **Cover art display** with responsive layouts
- **Multi-language support** with RTL awareness

### 🎨 Appearance & Settings
- **Dark and Light themes** with System preference detection
- **DPTV-Player green theme** with custom accent color options
- **Interface and popup font sizing** for accessibility
- **Glass effect UI** with visual polish
- **25+ interface languages**, RTL-aware, chosen on fresh-install

### 👤 Profiles & Organization
- **Multiple profiles** with PIN locks for parental control
- **Per-profile startup** preferences and favorites
- **Watch history** and resume tracking per profile
- **Customizable categories** in player and home sections
- **Manage favorites** across live TV, movies, and series

### 💾 Backup, Restore & Sync
- **Backup & Restore** to a single `.own` file, optionally encrypted
- **Local or Wi-Fi restore** with security options
- **Restored playlists** download immediately
- **In-app updates** without leaving the app
- **Auto-reconnect** and offline detection throughout

> The full feature reference lives in [docs/](docs/INDEX.md); end-user docs are in
> [extras/USER_GUIDE.md](extras/USER_GUIDE.md).

---

## 🧱 Tech stack

| Area | Choice |
|------|--------|
| Language | Kotlin 2.4.20 (no `kotlin-android` plugin) |
| Build | AGP 9.4.0 / Gradle 9.7.1, KSP2 2.3.11 |
| UI | Jetpack Compose for TV (`androidx.tv:tv-material` 1.1.0), Compose BOM 2026.08.00 |
| Media | **libmpv** (FFmpeg) · **ExoPlayer/Media3** 1.11.1 |
| Database | Room 2.8.5 + Paging 3.5.1 + FTS4 |
| DI · Network · Images | Koin 4.2.2 · OkHttp 5 · Coil 3.6.0 |

`minSdk 26`, `targetSdk 36`, `compileSdk 37`, `applicationId tv.dptv.player`.

### Project layout

This repository is the **Android TV app**. Everything underneath it — database, sync, parsers, EPG,
backup, settings storage, the playback engines and every translated string — is the core
library in [`core-lib/`](core-lib/) (`tv.own.owntv:core` / `:player-core`), built together with the
app as a Gradle composite build.

```
DPTV-Player/  (this repo)
├── app/         the Android TV app
├── core-lib/    core + player-core libraries
app/src/main/java/tv/own/owntv/
├── player/      the TV player HUD, surfaces and mini-player
├── ui/          theme + reusable components
├── features/    setup, shell, live, sport, epg, profiles, settings
└── di/          Koin modules
```

## 📥 Installing (Fire TV / Android TV)

Grab the signed APK from the [**latest stable release**](https://github.com/dpacecca/DPTV-Player/releases) (v2.13.3)
and sideload it with *Send files to TV*, a USB drive, or `adb install DPTV-Player-vX.Y.Z.apk`.

> Install only from this repository's Releases. Each release ships one APK, named with its version:
> `DPTV-Player-vX.Y.Z.apk` (arm — every real TV box).

## 🛠️ Building & running

> Only if you want to build from source — otherwise just install the APK.

The core library builds from `core-lib/` alongside the app; only the mpv engine is downloaded, from
upstream OwnTV's public Maven repository — **no account or token needed**.

1. **Get the code** — `git clone https://github.com/dpacecca/DPTV-Player.git` (or download the ZIP).
2. **Open it** in [Android Studio](https://developer.android.com/studio) and let Gradle sync.
3. **Pick the build variant** — `standard` for real devices and arm emulators, `x86_64` for x86_64
   emulators. This matters: the native player only loads on a matching ABI.
4. **Run** ▶. Minimum **Android 8.0 / API 26**.

Command line: `./gradlew assembleDebug` (`gradlew.bat` on Windows). The APK lands in
`app/build/outputs/apk/`.

## 🤝 Contributing

Bug reports and ideas are welcome — open an issue or a pull request. Please keep the project's
live-TV-and-sports positioning and match the existing code style. Agent rules live in
[AGENTS.md](AGENTS.md); the docs map is at [docs/INDEX.md](docs/INDEX.md).

<!-- i18n-contribution:start -->
## Help translate DPTV-Player

If your language is already available, contribute interface translations on [Hosted Weblate](https://hosted.weblate.org/engage/owntv/). If it is not listed, please open an issue to request a new language. Translations help make DPTV-Player accessible to more users worldwide.
<!-- i18n-contribution:end -->

## 🙏 Credits & Acknowledgments

<img src="extras/partner-logos/Weblate_logo.svg" alt="Weblate" width="200">

DPTV-Player speaks 25 languages through translations made on
[**Weblate**](https://weblate.org/), which hosts the project free of charge for libre software.
Thank you to Weblate and to every translator.

<img src="extras/partner-logos/tmdb_logo.svg" alt="TMDB" width="200">

Metadata and trailers are provided by [TMDB](https://www.themoviedb.org/).
**This product uses the TMDB API but is not endorsed or certified by TMDB.**

<img src="extras/partner-logos/opensubtitles_logo.svg" alt="OpenSubtitles" width="200">

Subtitle search & download is powered by [OpenSubtitles.com](https://www.opensubtitles.com/).
**This product uses the OpenSubtitles API but is not endorsed or certified by OpenSubtitles.** You sign
in with your own OpenSubtitles account and are subject to their terms and download quotas.

**Tribe Sports API** provides on-demand sports replay data for 15+ sports globally.

**DPTV-Player** is built on the foundation of **[OwnTV](https://github.com/ahXN00/OwnTV)** — thanks for the shoulders. The core database, player engines, and many features originate from that project. DPTV-Player extends this foundation with dedicated Sports Replays functionality and an independent feature roadmap.

### ▶️ Playback engines

- **[mpv](https://mpv.io/)** (via [libmpv](https://github.com/mpv-android/mpv-android), built on
  [FFmpeg](https://ffmpeg.org/)) — the default engine, for the widest IPTV/codec, audio and HDR support.
- **[Media3 / ExoPlayer](https://github.com/androidx/media)** — the fast-start engine for Live TV
  preview and HLS.

## ⚖️ Legal

DPTV-Player is a media **player and browser** only. It ships with no channels, playlists, subscriptions, replay content, or streams. The app does not endorse or facilitate access to unauthorized content. Users are solely responsible for ensuring all sources they add are legal in their jurisdiction and for complying with applicable copyright and licensing laws.

## 📄 License

Released under the **GNU General Public License v3.0 (GPLv3)** — see [LICENSE](LICENSE).

---

<sub>DPTV-Player — live TV and sports for Android TV. Open source, GPLv3.</sub>

