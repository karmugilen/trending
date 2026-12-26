# Changelog

## Unreleased

### Features
- Android: **Dot redesign** — detailed full-width coloured dot-matrix growth charts on both compact (32dp, 7 rows) and comfortable (56dp, 10 rows) cards with a cool-to-warm speed ramp (blue/teal → green/yellow → orange → red/pink) for real snapshots and muted gain-scaled `est.` curves for short history; one-time upgrade from Bars to Dots, `DotRadar` header, `DotProgress` read bar, `DotSkeleton` loading cards, calm `DotLandscape` scenes, and a Reduce motion setting.
- Android: **Coloured dot Movers overview** — expanded Movers chart drawn as one 150dp coloured dot matrix (selected curve brightest with dotted fill underneath, tighter 3-dot legend rows, coloured dot strip when collapsed, open by default via one-time schema 4 migration, and hidden when no story has a meaningful real gain).
- Android: **Bottom navigation** (Feed, Radar, Saved, Settings) with a dot-row active indicator, unread count badge on Radar, tap-Feed-to-scroll-top, preserved tab scroll/state, and a side rail on screens 700dp and wider.
- Android: **Feed redesign** — compact story cards (with single-line repo descriptions on Trending/Shift, 3-line titles and site-first truncation at large font scales, and proper long-press over comments), filter sheet (holding provenance notes), card swipe actions, folded Movers chart (showing only real period gains for the active feed and hiding when no item has a meaningful real gain), calm cached-offline banners with plain connection messages across all sources, and mute word or site right from the story long-press sheet.
- Android: **Radar catch-up page** — short `DotRadar` header that animates only while loading, `DotProgress` read counter, tighter cards, calm all-caught-up dot scene, and automatic refresh when returning to stale data.
- Android: **Saved reading list** — search, sort (newest saved, oldest saved, most points), All / Unread / HN / GitHub filters using read marks, swipe-to-remove with Undo, and header count.
- Android: **Settings & JSON Backup/Restore** — reorganized into Look, Feeds, Alerts, Interests and mutes, Data, and About; manage muted words/sites with duplicate detection; back up and restore settings, interests, mutes, stack, saved stories, and read marks through the system file picker (validated, 10 MB cap, merges saved & read marks by id).
- Android: **World & Onboarding polish** — matching compact card style, `DotSkeleton` loading, `DotLandscape` empty/welcome art, and a short onboarding page introducing swipes and the bottom bar (existing onboarded users skip onboarding).
- Android: **Shift** top tab fetches Trendshift engagements (Daily `/`, Weekly `/weekly`,
  Monthly `/monthly`) with Today / This week / This month chips; parses the embedded list
  on device and shows repos in the normal story list (opens on GitHub). Default on.
- Android / Rust: **Engagement-only GitHub Trending** — stops fetching frozen
  github.com/trending HTML. The Trending tab uses rising Search (`pushed:>` day/week/month),
  always merges New Repos + HN→GitHub, and ranks by gained engagement (star velocity /
  stars-per-age, forks weighted — Trendshift-style, on device, no middleman). Soft notice
  when supplements are woven in. Traditional HTML order and the Settings toggle are removed.
- Android / Rust: on-device score snapshots (SQLite) so Rising ranks by recent velocity
  (points/stars gained ~last hour) when history exists, falling back to lifetime heat;
  WatchWorker and feed refresh upsert samples (≈14-day prune); growth charts keep preferring
  real snapshot sparks over estimates when ChartMethod allows.
- Android: World feed tab (first) shows Wikipedia “In the news” and “Most read” with view
  growth sparks, offline cache, pull-to-refresh, and CC BY-SA attribution. New installs land
  on World; returning users keep their last remembered tab.
- Android: first-run onboarding (welcome → interests → feeds); upgrades skip it.
- Android: Settings → Feed & Reading can hide World / HN / Trending / New / Spikes (at least one
  stays on). Defaults: HN + GitHub Trending on; World / New / Spikes off. Onboarding asks which
  feeds to keep with the same defaults.
- Android: plain-language “why it’s trending” line on unread story cards (from score, age, flags).
- Android: daily brief notification removed (Radar “since last looked” remains).
- Android: remember the top feed tab (HN / Trending / New / Spikes) across app restarts.
- Android: each tab's time window (1h / 6h / 12h / 24h, Today / This Week / This Month, Spikes
  ≤6h / ≤12h / ≤24h), list, filter, language and Spikes source/view are also remembered across restarts.
- Android: Radar stays a manual toolbar entry (no auto-open on launch). Radar screen still
  shows “Since … · N items” when you open it.
- Android: story long-press sheet can add/remove a topic keyword to local interests
  (“More / less like this”).

### Changes
- Android: new Settings → Charts section. Graph style picks Bars + line, Line, or Off; Chart data
  picks Real + estimated (default) or Real history only. Growth charts are taller (48dp) and kept
  on by default.
- Android: primary feed tabs are scrollable chips so World / HN / Trending / New / Spikes stay
  readable on narrow phones.
- Android: the feed starts right under the controls. The Language Breakdown card is now a
  "Language" dropdown chip (GitHub tabs), and the Trending topics card is a "Topics" chip that
  opens a chip row on demand. The "Full activity charts" setting and the unused hour-bar
  filter are removed.
- Android: Spikes strip keeps Created window chips; Source and Stories/Words move under a
  “More filters” overflow chip.
- Version: app / Rust core / web viewer aligned at **2.0.0** (versionCode 10).

### Internal
- Android: `MuteRules` prepares mute entries once per list and skips story normalization when no mutes are set.
- Core: `gh_momentum` always applies engagement ranking + New/HN supplements for
  `ui:gh:off:*` slots; `gh_url` kind 3 is rising Search; HTML trending fetch path retired
  (`cargo test` covers engagement merge and fingerprint).
- Android: ViewModel deepened — `TrendingViewModel` is a thin Compose adapter over
  `session/FeedSession` (download, cache, prefetch, tab memory, Source-seam render),
  `session/RadarSession` (briefing load, catch-up, last-looked clocks),
  `session/InterestEdits` (more/less like this), and `session/SeenMarks` (seen/unseen/clear).
  Unit tests cover the new module interfaces (`SeenMarksTest`, `InterestEditsTest`,
  `RadarSessionTest`, `TabMemoryTest`); ViewModel ~266 LOC (was ~1014).
- Android: Source seam deepened — `logic/FeedCatalog.kt` holds feed identity (`FeedId`),
  visibility (`FeedVisibility`), tab keys, and refresh paths so World / HN / Trending / New /
  Spikes are adapters at one module. ViewModel + Screen select by `FeedId` instead of
  `ui.world` / `ui.spikes` boolean overlays; a sixth feed is one new `FeedId` (+ adapter), not
  five new `show*` branches (`FeedCatalogTest`).
- Android: growth-chart maths moved out of the feed screen into `logic/Growth.kt`, and every
  cache slot key (`ui:*`, `watch:*`) now comes from `logic/Slots.kt`; both have JUnit tests
  (`GrowthTest`, `SlotsTest`, 21 tests).
- Android: Radar-home offer and interest-keyword helpers in `logic/BriefingHome.kt` and
  `logic/InterestKeyword.kt` with JUnit coverage.
- Core: Spikes merge, ranking, cross-source dedupe and Spikes Words now live in `core/src/spikes.rs`
  (covered by `cargo test`) instead of the ViewModel; the Breakout widget and New Repos name
  dedupe use the same core code. Spikes Words now ignore Hacker News author names and GitHub
  repo owners, and repo links are matched case-insensitively.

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
