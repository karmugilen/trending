#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = ["pillow"]
# ///
"""Builds the README graphics in docs/images/readme/.

  specs       the numbers, in terminal boxes
  forks       animated explainer: hide repos with few forks
  engine      animated diagram of sources -> Rust core -> app
  tour.gif    animated tour made from the store screenshots
  tour.png    still of the tour, for readers who prefer reduced motion
  launch.gif, movers.gif, filter.gif   close-ups of real screen recordings

The first three are text, see textpics.py, each with a -dark and a -light SVG.
Made elsewhere: the city (city.py) and the title, hero-*.svg (banner.mjs).

Run: uv run scripts/readme-graphics/build.py [specs forks engine tour]
     uv run scripts/readme-graphics/build.py closeups DIR_WITH_RECORDINGS
The GIFs need gifski and ffmpeg, and JetBrains Mono Bold or README_FONT.
"""

import os
import random
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

from textpics import Grid, big, save

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/images/readme"
CAPTURES = ROOT / "fastlane/metadata/android/en-US/images/phoneScreenshots"
FONT = os.environ.get("README_FONT", "/usr/share/fonts/TTF/JetBrainsMonoNerdFont-Bold.ttf")


def specs(f):
    g = Grid(88, 27)

    def tile(x, y, w, t, art, l1, l2, off):
        g.box(x, y, w, 13, t)
        g.art(x + 3, y + 2, big(art), glint=f - off if f >= off else None)
        g.put(x + 3, y + 9, l1, "i")
        g.put(x + 3, y + 10, l2, "m")

    tile(0, 0, 40, "privacy", "0", "Ads, accounts or trackers.", "Your data stays on your phone.", 0)
    tile(42, 0, 46, "sources", "2", "Hacker News and GitHub.", "Side by side. World news is optional.", 8)
    tile(0, 14, 40, "movers", "5", "The five biggest, charted.", "Tap one to light up its curve.", 4)
    tile(42, 14, 46, "forks", "100", "Hide repos under 5, 10, 25, 50", "or 100 forks. New in 2.0.", 16)
    return g


def draw_specs():
    label = (
        "Zero ads, accounts or trackers. Two sources, Hacker News and GitHub. "
        "The five biggest movers, charted. Hide repos under 5 to 100 forks."
    )
    save(OUT, "specs", 88, 27, 64, 4.8, specs, label, 63)


# Made-up repos: name, forks, stars gained, how full the bar is.
REPOS = [
    ("aurora/engine", 2400, "+1.2k", 30),
    ("zip-zap/clone-42", 1, "+940", 25),
    ("maple/notes", 310, "+610", 18),
    ("quick/landing-page", 4, "+480", 14),
    ("harbor/queue", 86, "+350", 11),
    ("tiny/weekend-demo", 7, "+220", 7),
]


def forks(f):
    """The list, then a filter is typed, then small repos leave and the rest close up."""
    g = Grid(88, 15)
    g.box(0, 0, 88, 15, "hide repos with few forks")
    type_at, go = 22, 42
    cmd = "under 10"
    typed = cmd[: max(0, f - type_at) // 2]
    g.put(4, 2, "> ", "o")
    g.put(6, 2, typed or ("off" if f < type_at - 4 else ""), "i" if typed else "m")
    if f % 8 < 4:
        g.put(6 + len(typed or ("off" if f < type_at - 4 else "")), 2, "▌", "m")
    row = 5
    for name, n, gain, width in REPOS:
        few = n < 10
        if few and f >= go + 8:
            continue
        leaving = few and f >= go
        k = "d" if leaving else "i"
        if leaving:
            name = name[: max(0, len(name) - (f - go) * 3)]
            width = max(0, width - (f - go) * 4)
        g.put(4, row, name, k)
        g.put(27, row, f"{n:>5} forks", "d" if leaving else "o" if few and f >= type_at else "m")
        shown = min(width, (f + 1) * 2)
        g.put(43, row, "▓" * shown, "d" if leaving else "g")
        g.put(43 + shown + 1, row, "" if leaving else gain, "p")
        row += 1
    left = sum(n >= 10 for _, n, _, _ in REPOS) if f >= go + 8 else len(REPOS)
    g.put(4, 12, f"{left} repos", "p" if f >= go + 8 else "m")
    return g


def draw_forks():
    label = "Choosing under 10 forks removes the repos with 1, 4 and 7 forks from the list. The others stay and close up."
    save(OUT, "forks", 88, 15, 90, 9, forks, label, 80)


def engine(f):
    g = Grid(88, 21)

    def bx(x, y, w, t, ls, k="d", tk="o"):
        g.box(x, y, w, len(ls) + 2, t, k, tk)
        for i, l in enumerate(ls):
            g.put(x + (w - len(l)) // 2, y + 1 + i, l, "m" if k == "d" else "i")

    def flow(path, k, off=0):
        for i, (x, y, ch) in enumerate(path):
            on = (i - f + off) % 8 == 0
            g.put(x, y, "●" if on else ch, k if on else "d")

    bx(0, 1, 23, "hacker news", ["points, comments"])
    bx(0, 8, 23, "github", ["stars, forks"])
    bx(0, 15, 23, "trendshift", ["engagement"])
    bx(33, 5, 24, "rust core", ["", "parses and ranks", "", "measures speed", "", "drops spam repos", ""], "g", "p")
    bx(67, 1, 21, "app", ["Kotlin, Compose"])
    bx(67, 8, 21, "widget, alerts", ["breakouts"])
    bx(67, 15, 21, "on your phone", ["SQLite history"])
    flow([(x, 2, "─") for x in range(24, 28)] + [(28, 2, "╮")] + [(28, y, "│") for y in range(3, 7)] + [(28, 7, "╰")] + [(x, 7, "─") for x in range(29, 33)], "o")
    flow([(x, 9, "─") for x in range(24, 33)], "p", 3)
    flow([(x, 16, "─") for x in range(24, 28)] + [(28, 16, "╯")] + [(28, y, "│") for y in range(15, 11, -1)] + [(28, 11, "╭")] + [(x, 11, "─") for x in range(29, 33)], "o", 5)
    flow([(x, 7, "─") for x in range(57, 61)] + [(61, 7, "╯")] + [(61, y, "│") for y in range(6, 2, -1)] + [(61, 2, "╭")] + [(x, 2, "─") for x in range(62, 67)], "p")
    flow([(x, 9, "─") for x in range(57, 67)], "o", 3)
    flow([(x, 11, "─") for x in range(57, 61)] + [(61, 11, "╮")] + [(61, y, "│") for y in range(12, 16)] + [(61, 16, "╰")] + [(x, 16, "─") for x in range(62, 67)], "p", 5)
    return g


def draw_engine():
    label = (
        "Hacker News, GitHub and Trendshift feed the Rust core, which parses, ranks, measures speed and drops spam. "
        "It feeds the app, the widget and alerts, and history kept on your phone."
    )
    save(OUT, "engine", 88, 19, 8, 1.0, engine, label, 0)


# ----------------------------------------------------------------------- tour

SCENES = [  # capture, headline, detail
    ("1-hn", "See it rise.", "The top five on Hacker News, drawn in dots."),
    ("2-github", "Every hot repo. Once.", "Trending, Trendshift and new repos in one list."),
    ("3-filters", "Cut the noise.", "Hide repos with few forks. Pick a language."),
    ("4-story", "Hold for more.", "Save it, share it, or never see that site again."),
    ("5-saved", "Keep the good ones.", "A reading list that lives on your phone."),
    ("6-settings", "Make it yours.", "Themes, accents, and charts as dots, bars or lines."),
]

FPS = 20
ease = lambda t: t * t * (3 - 2 * t)


def write_gif(name, frames, quality):
    """frames: (image, how many ticks it stays). gifski merges the repeats."""
    with tempfile.TemporaryDirectory() as tmp:
        paths = []
        for im, ticks in frames:
            path = f"{tmp}/{len(paths):05}.png"
            im.save(path, compress_level=1)
            paths.append(path)
            for _ in range(ticks - 1):
                link = f"{tmp}/{len(paths):05}.png"
                os.link(path, link)
                paths.append(link)
        subprocess.run(["gifski", "--quiet", "--fps", str(FPS), "--quality", str(quality), "-o", str(OUT / name), *paths], check=True)
    print(f"{name}: {len(paths) / FPS:.1f} s, {(OUT / name).stat().st_size / 1024:.0f} KB")


# output, recording, the parts to keep in seconds, top of the 1080x1420 window
CLIPS = [
    ("launch", "r_launch", [(3.6, 9.6)], 150),
    ("movers", "r_move", [(1.4, 14.4)], 150),
    ("filter", "r_forks", [(4.2, 6.8), (14.2, 21.0)], 560),
]


def closeups(folder):
    """Rounded windows onto real screen recordings."""
    w, h, r = 400, 526, 26
    mask = Image.new("L", (w * 2, h * 2))
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, w * 2 - 1, h * 2 - 1), r * 2, fill=255)
    mask = mask.resize((w, h), Image.LANCZOS)
    for name, clip, parts, top in CLIPS:
        with tempfile.TemporaryDirectory() as tmp:
            keep = "+".join(f"between(t,{a},{b})" for a, b in parts)
            vf = f"fps={FPS},select='{keep}',setpts=N/{FPS}/TB,crop=1080:1420:0:{top},scale={w}:{h}:flags=lanczos"
            subprocess.run(["ffmpeg", "-v", "error", "-i", f"{folder}/{clip}.mp4", "-vf", vf, f"{tmp}/%05d.png"], check=True)
            frames = []
            for p in sorted(Path(tmp).glob("*.png")):
                f = Image.new("RGBA", (w, h))
                f.paste(Image.open(p).convert("RGB"), (0, 0), mask)
                ImageDraw.Draw(f).rounded_rectangle((0, 0, w - 1, h - 1), r, outline=(48, 54, 61, 255), width=2)
                frames.append((f, 1))
            frames[-1] = (frames[-1][0], 24)
            write_gif(f"{name}.gif", frames, 70)


def tour():
    """The captures as a line of phones that glides past, one headline each."""
    w, h, pw, bezel, radius, top, spacing = 960, 760, 330, 10, 40, 196, 440

    phones = []
    for n, *_ in SCENES:
        shot = Image.open(CAPTURES / f"{n}.png").convert("RGB")
        ph = round(pw * shot.height / shot.width)
        fw, fh = (pw + 2 * bezel) * 2, (ph + 2 * bezel) * 2
        frame = Image.new("RGB", (fw, fh))
        d = ImageDraw.Draw(frame)
        # Brushed metal rim, dark bezel, then the screen.
        d.rounded_rectangle((0, 0, fw - 1, fh - 1), radius * 2, fill=(142, 142, 147))
        d.rounded_rectangle((3, 3, fw - 4, fh - 4), radius * 2 - 3, fill=(58, 58, 60))
        d.rounded_rectangle((7, 7, fw - 8, fh - 8), radius * 2 - 7, fill=(0, 0, 0))
        mask = Image.new("L", (pw * 2, ph * 2))
        ImageDraw.Draw(mask).rounded_rectangle((0, 0, pw * 2 - 1, ph * 2 - 1), (radius - bezel) * 2, fill=255)
        frame.paste(shot.resize((pw * 2, ph * 2), Image.LANCZOS), (bezel * 2, bezel * 2), mask)
        phones.append(frame.resize((fw // 2, fh // 2), Image.LANCZOS).crop((0, 0, fw // 2, h - top)))

    # A field of dots that swells behind the phone in front.
    bg, rnd = Image.new("RGB", (w * 2, h * 2), "#0d1117"), random.Random(3)
    d = ImageDraw.Draw(bg)
    for y in range(8, h, 14):
        for x in range(8, w, 14):
            v = max(0, 1 - (((x - w / 2) ** 2 + (y - 470) ** 2) / 380**2) ** 0.5)
            r = (1.0 + 3.4 * v * (0.6 + 0.4 * rnd.random())) * 2
            t = x / w  # orange on the left, cyan on the right
            hue = [255 + (53 - 255) * t, 159 + (208 - 159) * t, 46 + (224 - 46) * t]
            k = 0.12 + 0.5 * v
            fill = tuple(int(b + (c - b) * k) for b, c in zip((13, 17, 23), hue))
            d.ellipse((x * 2 - r, y * 2 - r, x * 2 + r, y * 2 + r), fill=fill)
    bg = bg.resize((w, h), Image.LANCZOS)
    ImageDraw.Draw(bg).rectangle((0, 0, w, 165), fill="#0d1117")
    outline = Image.new("L", (phones[0].width * 2, 1600))
    ImageDraw.Draw(outline).rounded_rectangle((0, 0, outline.width - 1, 1599), radius * 2, fill=255)
    outline = outline.resize((phones[0].width, 800), Image.LANCZOS).crop((0, 0, phones[0].width, phones[0].height))

    title, small = ImageFont.truetype(FONT, 50), ImageFont.truetype(FONT, 20)

    def view(pos, words, strength=1.0):
        f = bg.copy()
        for k in range(-1, len(SCENES) + 2):
            away = min(1.0, abs(k - pos))
            x = round(w / 2 + (k - pos) * spacing - phones[0].width / 2)
            if -phones[0].width < x < w:
                im = phones[k % len(SCENES)]
                f.paste(Image.blend(im, Image.new("RGB", im.size, "#0d1117"), 0.72 * away), (x, top), outline)
        d = ImageDraw.Draw(layer := Image.new("RGBA", (w, h)))
        shade = lambda c: (*c, round(255 * strength))
        d.text((w / 2, 88), SCENES[words][1], font=title, fill=shade((255, 159, 46)), anchor="ms")
        d.text((w / 2, 138), SCENES[words][2], font=small, fill=shade((139, 148, 158)), anchor="ms")
        f.paste(layer, (0, 0), layer)
        return f

    frames, steps = [], 15
    for s in range(len(SCENES)):
        frames.append((view(s, s), 46))
        for k in range(1, steps):
            t = k / steps
            words, strength = (s, max(0, 1 - t * 3)) if t < 0.5 else ((s + 1) % len(SCENES), max(0, t * 3 - 2))
            frames.append((view(s + ease(t), words, strength), 1))
    write_gif("tour.gif", frames, 60)
    view(0, 0).save(OUT / "tour.png", optimize=True)


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    jobs = {"specs": draw_specs, "forks": draw_forks, "engine": draw_engine, "tour": tour}
    if sys.argv[1:2] == ["closeups"]:
        closeups(sys.argv[2])
    else:
        for name in sys.argv[1:] or jobs:
            jobs[name]()
