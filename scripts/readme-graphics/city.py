#!/usr/bin/env -S uv run --script
# /// script
# requires-python = ">=3.11"
# dependencies = ["numpy", "pillow"]
# ///
"""Draws city.gif and city.png (a still, for reduced motion) for the README.

A city at night, in dots. The skyline is a bar chart, and a line climbs over it.

Run: uv run scripts/readme-graphics/city.py [OUTDIR]    (needs gifski)
"""

import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parents[2] / "docs/images/readme"
C, R, S = 150, 70, 8  # columns, rows, pixels per dot
N, FPS = 90, 10
DRAW, FADE = 56, 80  # the line is complete at DRAW and starts to fade at FADE
SHORE = 56
BG = np.array([10, 13, 20.0])
rng = np.random.default_rng(7)

# Bars, 9 dots wide with a gap, taller towards the right.
TOPS = [47, 44, 46, 41, 42, 37, 39, 33, 30, 32, 25, 21, 16]
BARS = [(4 + i * 11, t) for i, t in enumerate(TOPS)]
WINDOWS = [
    (x + dx, y, int(rng.integers(0, N)), rng.random() < 0.22)
    for x, t in BARS
    for y in range(t + 3, SHORE - 2, 3)
    for dx in (2, 4, 6)
    if rng.random() < 0.55
]
STARS = [(int(rng.integers(0, C)), int(rng.integers(0, 40)), rng.random(), int(rng.integers(1, 4))) for _ in range(90)]

# The line: a smooth curve that stays above the roofs.
xs = np.arange(4, 143)
line = np.interp(xs, [x + 4 for x, _ in BARS], [t - 5 for t in TOPS])
line = np.convolve(np.pad(line, 6, mode="edge"), np.ones(13) / 13, "valid")
SPEED = [(53, 208, 224), (91, 200, 120), (240, 205, 70), (255, 150, 46), (255, 84, 74)]


def ramp(t):
    """The app's speed colors: cool for slow, warm for fast."""
    t = np.clip(t, 0, 1) * (len(SPEED) - 1)
    i = min(int(t), len(SPEED) - 2)
    return np.array(SPEED[i]) + (np.array(SPEED[i + 1], float) - SPEED[i]) * (t - i)


def frame(f):
    col = np.zeros((R, C, 3))
    size = np.zeros((R, C))

    def dot(x, y, c, r, a=1.0):
        if 0 <= x < C and 0 <= y < R:
            col[y, x] = BG + (np.array(c, float) - BG) * a
            size[y, x] = r

    for y in range(SHORE):
        for x in range(C):
            glow = (y / SHORE) ** 2
            dot(x, y, (40 + 34 * glow, 52 + 26 * glow, 84 + 20 * glow), 0.13 + 0.1 * glow, 0.9)
    for x, y, p, k in STARS:
        b = 0.5 + 0.5 * np.sin(2 * np.pi * (k * f / N + p))
        dot(x, y, (215, 225, 240), 0.16 + 0.16 * b, 0.35 + 0.65 * b)

    done = min(1.0, (f + 1) / DRAW)
    done = done * done * (3 - 2 * done)
    tip = int(done * (len(xs) - 1))
    alpha = 1 - max(0, f - FADE) / (N - FADE)
    for x0, t in BARS:
        lit = max(0.0, min(1.0, (xs[tip] - x0) / 10)) * alpha
        base = ramp((x0 - 4) / 132)
        for y in range(t, SHORE):
            for x in range(x0, x0 + 9):
                edge = y == t
                c = np.array([48, 60, 92]) * (1 - 0.55 * lit) + base * 0.55 * lit
                dot(x, y, c, 0.4 if edge else 0.31, 1.0 if edge else 0.42 + 0.14 * lit)
    for x, y, p, blink in WINDOWS:
        if not blink or (f + p) % N > 18:
            dot(x, y, (255, 205, 120), 0.36, 0.9)

    for i in range(tip + 1):
        x, y = int(xs[i]), int(round(line[i]))
        c = ramp(i / len(xs))
        near = max(0.0, 1 - (tip - i) / 16)
        dot(x, y, c + (255 - c) * 0.45 * near, 0.44, alpha)
        dot(x, y - 1, c, 0.2 + 0.1 * near, 0.5 * alpha)
    tx, ty = int(xs[tip]), int(round(line[tip]))
    pulse = 0.5 + 0.5 * np.sin(2 * np.pi * f / 10)
    reach = 2 + (2 * pulse if tip == len(xs) - 1 else 0.6)
    for dy in range(-5, 6):
        for dx in range(-5, 6):
            d = np.hypot(dx, dy)
            if d <= 1.2:
                dot(tx + dx, ty + dy, (255, 244, 222), 0.48, alpha)
            elif d <= reach + 1:
                dot(tx + dx, ty + dy, ramp(tip / len(xs)), 0.3, alpha * max(0.15, 1 - d / (reach + 1.5)))

    for y in range(SHORE, R):  # the water mirrors the city, with ripples
        depth = (y - SHORE) / (R - SHORE)
        src = max(0, SHORE - 1 - int((y - SHORE) * 2.6))
        for x in range(C):
            sway = int(round(1.4 * depth * np.sin(2 * np.pi * (2 * f / N + y / 4.5) + x / 9)))
            sx = min(C - 1, max(0, x + sway))
            wave = 0.5 + 0.5 * np.sin(2 * np.pi * (3 * f / N) + x / 5 + y * 1.9)
            dot(x, y, col[src, sx] * 0.75 + np.array([10, 18, 34]), 0.17 + 0.2 * wave * (1 - 0.5 * depth), 0.85 - 0.45 * depth)

    im = Image.new("RGB", (C * S * 2, R * S * 2), tuple(int(v) for v in BG))
    d = ImageDraw.Draw(im)
    for y in range(R):
        for x in range(C):
            r = size[y, x] * S * 2
            cx, cy = (x + 0.5) * S * 2, (y + 0.5) * S * 2
            d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=tuple(int(np.clip(v, 0, 255)) for v in col[y, x]))
    return im.resize((C * S, R * S), Image.LANCZOS)


OUT.mkdir(parents=True, exist_ok=True)
frame(DRAW + 8).save(OUT / "city.png", optimize=True)
with tempfile.TemporaryDirectory() as tmp:
    paths = []
    for f in range(N):
        paths.append(f"{tmp}/{f:03}.png")
        frame(f).save(paths[-1], compress_level=1)
    subprocess.run(["gifski", "--quiet", "--fps", str(FPS), "--quality", "70", "-o", str(OUT / "city.gif"), *paths], check=True)
print("city.gif", (OUT / "city.gif").stat().st_size // 1024, "KB")
