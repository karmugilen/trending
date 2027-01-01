<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/readme/hero-dark.svg" />
    <img src="docs/images/readme/hero-light.svg" alt="Trending. See it rise. Before everyone else." />
  </picture>
</p>

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/readme/city.png" />
    <img src="docs/images/readme/city.gif" width="100%" alt="A city at night drawn in dots. The skyline is a bar chart, and a glowing line climbs over it from cool blue to hot red." />
  </picture>
</p>

<p align="center">
  What is taking off on Hacker News and GitHub, in one calm Android app.<br>
  Free. Open source. No ads.
</p>

<p align="center">
  <a href="https://github.com/karmugilen/trending/releases/latest"><img src="https://raw.githubusercontent.com/Kunzisoft/Github-badge/main/get-it-on-github.png" height="60" alt="Get it on GitHub"></a>
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/karmugilen/trending"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" height="60" alt="Get it on Obtainium"></a>
</p>

<p align="center">
  <a href="https://github.com/karmugilen/trending/releases"><img src="https://img.shields.io/github/v/release/karmugilen/trending?style=flat-square&labelColor=181717&color=181717" alt="Latest release"></a>
  <a href="https://github.com/karmugilen/trending/releases"><img src="https://img.shields.io/github/downloads/karmugilen/trending/total?style=flat-square&labelColor=181717&color=181717" alt="Downloads"></a>
  <a href="https://github.com/karmugilen/trending/stargazers"><img src="https://img.shields.io/github/stars/karmugilen/trending?style=flat-square&labelColor=181717&color=181717" alt="GitHub stars"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-181717?style=flat-square&labelColor=181717" alt="License: MIT"></a>
</p>

<p align="center">
  <a href="#features">Features</a> ·
  <a href="#installation">Install</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#building-from-source">Build</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-reduced-motion: reduce)" srcset="docs/images/readme/tour.png" />
    <img src="docs/images/readme/tour.gif" width="100%" alt="Tour of the app: the Hacker News feed, the GitHub feed, filters, the story sheet, saved stories and settings" />
  </picture>
</p>
<p align="center"><sub>Real app screens with live data from 1 January 2027.</sub></p>

---

## Why Trending

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/readme/specs-dark.svg" />
    <img src="docs/images/readme/specs-light.svg" width="100%" alt="Zero ads, accounts or trackers. Two sources, Hacker News and GitHub. The five biggest movers, charted. Hide repos under 5 to 100 forks." />
  </picture>
</p>

- **See speed, not just size.** Every chart shows how fast a story or repo is growing, in dots that go from cool to hot.
- **Each repo once.** Trending, Trendshift and brand-new repos are merged into one list with no repeats.
- **Honest numbers.** When there is not enough history yet, the curve is softer and marked `est.`
- **Done in two minutes.** A row of dots shows how much of today's list you have read.

---

## Features

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/images/readme/launch.gif" width="100%" alt="Opening the app: dot loading cards turn into charts, then the list scrolls" /></td>
    <td width="33%" align="center"><img src="docs/images/readme/movers.gif" width="100%" alt="Tapping rows in the movers chart lights up their curves, then switching between Hacker News and GitHub" /></td>
    <td width="33%" align="center"><img src="docs/images/readme/filter.gif" width="100%" alt="Choosing Under 100 in the forks filter shortens the GitHub list" /></td>
  </tr>
  <tr>
    <td align="center" valign="top"><strong>Everything in dots.</strong><br><sub>Loading, charts and progress share one look.</sub></td>
    <td align="center" valign="top"><strong>The movers.</strong><br><sub>Tap a row to light up its curve.</sub></td>
    <td align="center" valign="top"><strong>Less noise.</strong><br><sub>Hide repos that few people have forked.</sub></td>
  </tr>
</table>

### New in 2.0: the forks filter

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/readme/forks-dark.svg" />
    <img src="docs/images/readme/forks-light.svg" width="100%" alt="Choosing under 10 forks removes the repos with 1, 4 and 7 forks from the list. The others stay and close up." />
  </picture>
</p>

Every GitHub card shows its fork count. In the filter sheet you can hide repos under 5, 10, 25, 50 or 100 forks. It is off until you turn it on, and repos whose fork count is unknown always stay.

Open a section for the full list.

<details>
<summary><strong>Hacker News</strong></summary>

- Sort by **Top**, **Rising**, **New** or **Spikes**, over the last 1, 6, 12 or 24 hours.
- **Spikes** finds stories that suddenly took off, or the words behind them.
- Filter by topic, by unread, or by what is new since you last looked.
- Stories that point to a GitHub repo are marked.

</details>

<details>
<summary><strong>GitHub</strong></summary>

- One list from three sources: fast-rising repos, [Trendshift](https://trendshift.io) and newly created repos. Turn any of them off in Settings.
- Today, this week or this month; sorted by best rank, most stars or newest.
- Filter by language, source and number of forks.
- Likely spam repos are hidden. You can turn that off.

</details>

<details>
<summary><strong>Reading and saving</strong></summary>

- Swipe a card to save it or mark it read.
- Hold a card to share it, copy its link, see more like it, or mute its site or topic.
- **Saved** is a reading list with search, sorting and filters.
- Links open inside the app or in your browser.

</details>

<details>
<summary><strong>Alerts and widget</strong></summary>

- Optional background alerts for stories rising fast and for security news.
- Add your tech stack to get a card when an advisory mentions one of your packages.
- A home screen widget for breakouts.

</details>

<details>
<summary><strong>Look and feel</strong></summary>

- Auto, light, dark and black themes, with Material You colors or your own accent.
- Charts as dots, bars, lines or off.
- Compact cards, a side rail on wide screens, and a Reduce motion switch.
- An optional World tab with news from Wikipedia.

</details>

<details>
<summary><strong>Backup</strong></summary>

- Save settings, interests, mutes, saved stories and read marks to a file, and restore them on any phone.

</details>

---

## Installation

| Get it from | Good to know |
| --- | --- |
| [GitHub](https://github.com/karmugilen/trending/releases/latest) | Newest version first. |
| [Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/karmugilen/trending) | Automatic updates from GitHub. |

Requires Android 8.0 or newer.

**Which APK?** Most phones need `arm64-v8a`. If unsure, take `universal`.

| File | For |
| --- | --- |
| `trending-<version>-arm64-v8a-release.apk` | Almost every phone from the last years |
| `trending-<version>-universal-release.apk` | Any device, a bigger download |
| `trending-<version>-armeabi-v7a-release.apk` | Older 32-bit phones |
| `trending-<version>-x86_64-release.apk` | 64-bit emulators and Chromebooks |
| `trending-<version>-x86-release.apk` | 32-bit emulators |

Checksums are in `SHA256SUMS.txt`. Version 1.5.2 updates in place. Versions 1.5.1 and older used another signing key, so uninstall those first.

---

## How it works

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/readme/engine-dark.svg" />
    <img src="docs/images/readme/engine-light.svg" width="100%" alt="Hacker News, GitHub and Trendshift feed the Rust core, which parses, ranks, measures speed and drops spam. It feeds the app, the widget and alerts, and history kept on your phone." />
  </picture>
</p>

The phone talks to the sources directly. There is no server in between. A Rust core parses and ranks the feeds, and Kotlin with Jetpack Compose draws them. Scores are saved on the phone over time, so *Rising* can measure real speed.

```
app/       Android app (Kotlin, Jetpack Compose)
core/      feed engine (Rust, called over JNI)
web/       optional desktop viewer (FastAPI)
scripts/   the pictures in this README
```

---

## Privacy

No accounts, no ads, no analytics. Saved stories and settings stay on your phone. Like any web request, the sources see your IP address. Details are in [PRIVACY.md](PRIVACY.md).

---

## Building from source

You need JDK 17+, the Android SDK and NDK, and Rust with the Android targets:

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
echo "sdk.dir=/path/to/your/Android/Sdk" > local.properties
```

```bash
./fast-build.sh                              # build, install and open on the connected device
./gradlew :app:assembleRelease               # release APK for arm64-v8a
./gradlew :app:assembleRelease -PallAbis     # release APKs for every device type
```

APKs are written to `app/build/outputs/apk/release/`.

<details>
<summary><strong>Tests</strong></summary>

```bash
cargo test --manifest-path core/Cargo.toml
./gradlew :app:testDebugUnitTest
python3 -m venv .venv && .venv/bin/pip install -r web/requirements-dev.txt
(cd web && ../.venv/bin/python -m pytest -q)
```

</details>

<details>
<summary><strong>Signing a release</strong></summary>

Releases are signed only with your own key. Set `TRENDING_KEYSTORE`, `TRENDING_STORE_PASSWORD`, `TRENDING_KEY_ALIAS` and `TRENDING_KEY_PASSWORD`, or copy `keystore.properties.example` to `keystore.properties` (ignored by git). Without a key the APK is unsigned. The `debug.keystore` in this repo is public and only signs debug builds.

</details>

<details>
<summary><strong>Desktop viewer</strong></summary>

`./run_web.sh` starts a local viewer at `http://127.0.0.1:8080` (Python 3.10+).

</details>

<details>
<summary><strong>README pictures</strong></summary>

`scripts/readme-graphics/` draws them: `city.py` for the night city, `build.py` for the rest, `banner.mjs` for the title. Block letters are from [ascii.rest](https://github.com/bas3line/ascii) (MIT).

</details>

---

## License

[MIT](LICENSE). Trending is not affiliated with Hacker News, Y Combinator, GitHub, Trendshift or Wikipedia.
