# Changelog

## 2.0.0 (versionCode 10)

### Features
- Android: **Snappier dots UI** — shared accent palette and spacing tokens; draw-phase loading wave, refresh ring (`DotRefreshIndicator` on pull-to-refresh), tab-flow and nav-spread dots, read-progress pop, and one-shot empty/first-load ripples; Feed/Saved/Settings fade-through (~200ms); density-aware chart reveal that skips only hard flings; Saved/Settings/Onboarding/World on the shared motion helpers with normal card ripples; cold-start cache-first paint with deferred ranking and no empty flash while loading clears.
- Android: **Two-tab feed (HN + GitHub, optional World)** — simplified top navigation to **HN** and **GitHub**, with **World** optional and off by default in Settings.
  - **HN** offers `Top`, `Rising`, `New`, and `Spikes` sorts; choosing `Spikes` reveals `Created within` (`≤6h / ≤12h / ≤24h`) and `Stories / Words` filters in the filter sheet.
  - **GitHub** merges Trending, Trendshift, and New repos into one deduplicated list (matched case-insensitively on `owner/name`), labelling each repo with its source(s), keeping every metric unit-honest, loading sources in parallel without jumping while scrolling, and letting you filter by Source, Period, Sort (`Best rank`, `Most stars`, `Newest`), and Language.
  - **Since last looked & stack advisories** — catch-up moves into the Feed's `Show` filter (`Since last looked · N`, anchored to your previous visit for the whole session), while unread security advisories for your tech stack appear as one dismissible card at the top of the feed (background notifications remain).
  - **One-time migration** — existing installs and older backups migrate cleanly to HN / GitHub while preserving saved stories, cross-source read/saved repo marks, mutes, interests, tech stack, and alert settings.
- Android: **Dot redesign** — detailed full-width coloured dot-matrix growth charts on both compact (32dp, 7 rows) and comfortable (56dp, 10 rows) cards with a cool-to-warm speed ramp (blue/teal → green/yellow → orange → red/pink) for real snapshots and muted gain-scaled `est.` curves for short history; one-time upgrade from Bars to Dots, `DotProgress` read bar, `DotSkeleton` loading cards, calm `DotLandscape` scenes, and a Reduce motion setting.
- Android: **Coloured dot Movers overview** — expanded Movers chart drawn as one 150dp coloured dot matrix (selected curve brightest with dotted fill underneath, tighter 3-dot legend rows, coloured dot strip when collapsed, open by default via one-time schema 4 migration, and hidden when no story has a meaningful real gain).
- Android: **Bottom navigation** (Feed, Saved, Settings) with a dot-row active indicator, tap-Feed-to-scroll-top, preserved tab scroll/state, and a side rail on screens 700dp and wider.
- Android: **Feed redesign** — compact story cards (with single-line repo descriptions, 3-line titles and site-first truncation at large font scales, and proper long-press over comments), filter sheet (holding provenance notes), card swipe actions, calm cached-offline banners with plain connection messages across all sources, and mute word or site right from the story long-press sheet.
- Android: **Saved reading list** — search, sort (newest saved, oldest saved, most points), All / Unread / HN / GitHub filters using cross-source read marks, swipe-to-remove with Undo, and header count.
- Android: **Settings & JSON Backup/Restore** — reorganized into Look, Feeds (tabs + GitHub sources), Alerts, Interests and mutes, Data, and About; manage muted words/sites with duplicate detection; back up and restore settings, interests, mutes, stack, saved stories, and read marks through the system file picker (validated, 10 MB cap, merges saved & read marks by id).
- Android: **World & Onboarding polish** — matching compact card style, `DotSkeleton` loading, `DotLandscape` empty/welcome art, and a short onboarding page introducing swipes and the 3-tab bottom bar (existing onboarded users skip onboarding).
- Android: **Forks on GitHub cards** — every repo card shows its total forks when the source reports them, and the GitHub filter sheet can hide repos under 5, 10, 25, 50, or 100 forks (off by default, remembered, and included in backups). Repos with no known fork count stay listed.
- Android / Rust: on-device score snapshots (SQLite) so Rising ranks by recent velocity (points/stars gained ~last hour) when history exists, falling back to lifetime heat; WatchWorker and feed refresh upsert samples (≈14-day prune).
- Android: plain-language “why it’s trending” line on unread story cards (from score, age, flags).
- Android: remember the active feed tab, time window, sort, and filters across app restarts.
- Android: story long-press sheet can add/remove a topic keyword to local interests (“More / less like this”).

### Changes
- Android: removed the standalone Radar tab and separate Shift, New, and Spikes tabs; their unique sources and views live inside HN (`Spikes` sort), GitHub (merged sources), and Feed (`Since last looked` filter + top security advisory card).
- Android: Settings → Look controls Theme, Wallpaper colors, Accent color, Compact cards, Charts (`Dots / Bars / Line / Off`), Chart data (`Real + est. / Real only`), and Reduce motion.
- Version: app / Rust core / web viewer aligned at **2.0.0** (versionCode 10).

### Fixes
- Android: switching tabs no longer shows the other tab's rows for a moment (Hacker News points could read as stars under GitHub). A tab now opens with its own last list, or loading cards.

### Internal
- Core: tests that read back stored rows hold the store lock, so parallel `cargo test` runs no longer fail at random.
- README rewritten with animated graphics, drawn by `scripts/readme-graphics/`.
- Android: fast-start / light background (data agent) — cold start restores only the visible tab before the first frame; history import, prune, stack advisory, network, and prefetch wait until after that frame; ranking/merge runs on `Dispatchers.Default` and applies only derived fields via `StateFlow.update` (discard/re-run if inputs moved; bare `render()` keeps latest loading flags so it cannot revive a cleared spinner); idle tick only bumps `nowSec`; after ~2s idle the hidden tab's disk cache is warmed (skipped on low battery); discussion caches are bounded and cleared on trim-memory; HTTP client shares in-flight URLs without cancelling waiters and relies on OkHttp's disk cache for ETag; WatchWorker skips network when battery is low (not while charging) but still evaluates alerts from cached slots; history restore/save are serialised and the restored flag is set only after live export and import succeed (empty table OK; exportHistoryJson never turns DB errors into `{}`); hand-written `baseline-prof.txt` plus ProfileInstaller.
- Android: `logic/GitHubMerge.kt` merges and deduplicates Trending, Trendshift, and New repos on canonical `owner/name` with unit-honest ranking and cross-source read/saved matching; `logic/LaunchDestination.kt` maps notification and legacy Radar intents to Feed.
- Android: `MuteRules` prepares mute entries once per list and skips story normalization when no mutes are set.
- Android: ViewModel deepened — `TrendingViewModel` is a thin Compose adapter over `session/FeedSession`, `session/InterestEdits`, and `session/SeenMarks`.
- Android: Source seam in `logic/FeedCatalog.kt` holds `FeedId` (`HN`, `GITHUB`, `WORLD`), `FeedVisibility`, tab keys, and refresh paths.
- Android: growth-chart maths in `logic/Growth.kt` and cache slot keys in `logic/Slots.kt` with JUnit coverage.
- Core: Spikes ranking, Words board, and engagement GitHub momentum run in Rust (`core/src/spikes.rs`, `cargo test`).

## 1.5.2 (versionCode 9)

**Heads-up:** releases are now signed with a private release key instead of the public
`debug.keystore`. Android will refuse to update an install signed with the old key, so
existing users must uninstall and reinstall once (export saved stories first).

### Features
- Android: Spikes tab merges HN + Trending + New Repos, ranked by recent spike strength, with Stories/Words views and source/time filters.
- Android: home-screen Breakout widget for quick breakout glances.
- Android / Rust / web: richer growth sparklines (`spark` score samples) and per-tab memory for hours/mode/filters when switching feeds.

### Security
- Release builds read the signing key from env vars or a gitignored `keystore.properties`; with no key the APK is unsigned. The public debug key is never used for releases.
- Web viewer: block cross-site POST/PUT/DELETE (bookmark import CSRF), validate HN ids in `/api/discussions`, bind `127.0.0.1` in `__main__`, allowlist comment sanitizer, `textContent` in toasts.

### Fixes
- Rust core: non-ASCII GitHub timestamps no longer panic (which aborted the app).
- Web viewer: atomic `saved.json`/`settings.json` writes with a lock; a corrupt file is backed up instead of wiped.
- Web viewer: `/api/feed` returns a clear 502 when HN/GitHub is unreachable; stale cache entries are pruned.
- Web viewer: "Open on GitHub" now opens the repository instead of a 404.
- Android: bookmark writes moved off the UI thread; briefing errors are logged.

### Build and tooling
- `web/requirements.txt` (adds missing `python-multipart`) and `web/requirements-dev.txt`.
- `run_web.sh` / `domino_rally.sh` use a project `.venv` instead of a personal shell alias; `domino_rally.sh` reads the version from Gradle.
- Web tests use a temporary data folder and cover the new fixes.
- One version string across app, Rust core and web viewer; F-Droid metadata license corrected to MIT.
