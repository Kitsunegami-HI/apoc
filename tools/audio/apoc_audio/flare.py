"""A broken reactor that flares under a ship's deck (design doc: apoc-facility, radiation sources), made here from nothing: the pipes
that knock before it, the water that boils while it is bright, and how that dies down. Mono; random numbers from fixed seeds.

The knock is what one knows from an old radiator: water stopped short in a pipe (water hammer). A pipe between two hangers rings as a bar
with both ends free does, its notes 1, 2.76, 5.40 and 8.93 times the lowest; a steel one two inches wide, full of water, with a span of some
1.2 to 1.5 metres, has its lowest at 150 to 240 hertz. Water in it and lagging round it leave it no long tone: under half a second. What makes
it a ship's is the plate it hangs from: a thud, and a dull ring of the hull after it.

The boiling is bubbles as in spring.py (Minnaert: 3.26 metres a second over the radius), but large, from four millimetres to five centimetres,
and more than a hundred a second: a pit seven blocks wide, not a kettle.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled, tone

TAKES = 6
QUALITY = 0.45
# Of a bar with free ends: how high over its lowest note; how loud; how long until it is a thousandth.
MODES = ((1.0, 0.72, 0.50), (2.757, 1.0, 0.40), (5.404, 0.85, 0.27), (8.933, 0.55, 0.17), (13.34, 0.30, 0.10), (18.64, 0.14, 0.06))
BOILS, DIES = 6.0, 8.0


def times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def dull(x: np.ndarray, over: float) -> np.ndarray:
    """Without what is over so many hertz, softly."""
    n = len(x) + RATE // 4
    f = np.fft.rfftfreq(n, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x, n) / np.sqrt(1 + (f / over) ** 4), n)[:len(x)]


def hull(x: np.ndarray, seed: int, lasts: float = 1.3) -> np.ndarray:
    """What the ship makes of it: a few walls that give it back at once, and the plates that go on ringing, low."""
    rng = np.random.default_rng(seed)
    n = int(lasts * RATE)
    after = band(lasts, 85, 620, rng, 4) * np.exp(-6.9 * np.arange(n) / n) * np.clip(np.arange(n) / (0.02 * RATE), 0, 1)
    after /= np.sqrt((after ** 2).sum())
    for late, loud in ((0.013, 0.30), (0.029, 0.22), (0.047, 0.16), (0.078, 0.10)):
        after[int(late * RATE)] += loud
    size = len(x) + n
    return np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(after, size), size)[:len(x)]


def pipe(seconds: float, lowest: float, at: float, rng: np.random.Generator) -> np.ndarray:
    """One blow on a pipe, {@code at} seconds in."""
    out = np.zeros(int(seconds * RATE))
    for ratio, loud, lasts in MODES:
        # No pipe is round: each note is two, a hair apart.
        apart = rng.uniform(1.5, 5) * ratio ** 0.5
        for half in (-0.5, 0.5):
            out += 0.5 * loud * rng.uniform(0.8, 1.2) * tone(lowest * ratio + half * apart, seconds, rng.uniform(0, 0.5)) * fall(seconds, lasts, at, 0.0009)
    return out


def knock(take: int) -> np.ndarray:
    seconds = 1.7
    rng = np.random.default_rng(3300 + take)
    lowest = (196.0, 164.0, 222.0, 181.0, 237.0, 152.0)[take]
    out = pipe(seconds, lowest, 0.002, rng)
    # The water that stops, and the plate behind the hanger.
    t = times(seconds)
    out += 0.62 * tone(58 + 34 * np.exp(-t / 0.02), seconds) * fall(seconds, 0.28, 0.002, 0.002)
    out += 0.60 * band(seconds, 500, 4200, rng, 2) * fall(seconds, 0.022, 0.0015, 0.0005)
    # The hanger is loose: it shakes after it.
    at = 0.002
    for n in range(int(rng.integers(2, 5))):
        at += rng.uniform(0.022, 0.045)
        out += 0.16 * 0.72 ** n * (pipe(seconds, lowest * rng.uniform(3.6, 4.8), at, rng) + 0.5 * band(seconds, 900, 3800, rng, 3) * fall(seconds, 0.02, at, 0.0004))
    out = dull(out, 4600)
    out += 0.50 * hull(out, 3350 + take)
    return settled(out, 0.86) * np.clip((seconds - t) / 0.3, 0, 1)


def bubble(radius: float, rng: np.random.Generator) -> np.ndarray:
    """One comes up and bursts: its note rises as it nears the air."""
    hertz = 3.26 / radius
    lasts = float(np.clip(9 / hertz, 0.02, 0.13)) * rng.uniform(0.7, 1.3)
    s = times(lasts * 5)
    rise = 1 + rng.uniform(0.1, 0.45) * s / lasts
    return (radius / 0.03) ** 0.35 * rng.uniform(0.35, 1) * np.sin(TAU * hertz * np.cumsum(rise) / RATE) * np.clip(s / (0.35 / hertz + 0.001), 0, 1) * np.exp(-s / lasts)


def boil() -> np.ndarray:
    """Six seconds of it that go round without a seam: what runs over the end is laid on the beginning."""
    rng = np.random.default_rng(3371)
    n = int(BOILS * RATE)
    out = np.zeros(n)
    for _ in range(int(BOILS * 130)):
        one = bubble(float(np.exp(rng.uniform(np.log(0.004), np.log(0.05)))), rng)
        out[(int(rng.integers(0, n)) + np.arange(len(one))) % n] += one
    out /= np.sqrt((out ** 2).mean())
    heave = 1 + 0.35 * np.clip(band(BOILS, 0.5, 3, rng), -2, 2)
    under = band(BOILS, 60, 240, rng, 4) * heave
    wash = band(BOILS, 350, 3200, rng, 5) * (1 + 0.3 * np.clip(band(BOILS, 2, 9, rng), -2, 2))
    steam = band(BOILS, 2800, 8500, rng, 3)
    x = np.tanh(0.26 * (out + 0.34 * under + 0.40 * wash + 0.11 * steam))
    return x / np.abs(x).max() * 0.62


def fade() -> np.ndarray:
    """It dies down: the bubbles are fewer and fewer, the steam is let go, the hull groans as it cools, and three small knocks."""
    rng = np.random.default_rng(3372)
    t = times(DIES)
    out = np.zeros_like(t)
    at = 0.0
    while at < DIES - 1.5:
        one = bubble(float(np.exp(rng.uniform(np.log(0.005), np.log(0.045)))), rng) * np.exp(-at / 2.6)
        i = int(at * RATE)
        out[i:i + len(one)] += one[:len(t) - i]
        at += rng.exponential(1 / (3 + 120 * np.exp(-at / 0.9)))
    out *= 0.55
    # The steam goes: the highest of it first.
    gone = np.exp(-t / 1.5) * np.clip(t / 0.25, 0, 1)
    out += 0.42 * band(DIES, 200, 1100, rng, 4) * gone + 0.36 * band(DIES, 1100, 6000, rng, 3) * gone ** 1.5 + 0.28 * band(DIES, 50, 180, rng, 4) * np.exp(-t / 2.2) * np.clip(t / 0.1, 0, 1)
    # The plates draw together: they stick and slip, and what slips rings low, and lower.
    slow = np.clip((t - 1.3) / 0.9, 0, 1) * np.exp(-np.maximum(t - 2.4, 0) / 0.95)
    turn = TAU * np.cumsum((64 - 17 * np.clip((t - 1.3) / 3.4, 0, 1)) * (1 + 0.022 * band(DIES, 1.2, 6, rng))) / RATE
    groan = sum(loud * np.sin(k * turn + p) for k, loud, p in ((1, 0.8, 0), (2, 0.85, 0.8), (3, 0.7, 2.1), (4, 0.6, 0.3), (5, 0.5, 1.4), (7, 0.36, 2.6), (9, 0.26, 0.5), (12, 0.16, 1.9), (16, 0.09, 0.2)))
    out += 0.32 * groan * slow * (1 + 0.5 * np.clip(band(DIES, 7, 26, rng), -1.6, 1.6))
    for at, lowest, loud in ((4.35, 410, 0.55), (5.5, 355, 0.40), (6.55, 440, 0.27)):
        out += loud * pipe(DIES, lowest, at, rng) + 0.3 * loud * band(DIES, 700, 3000, rng, 3) * fall(DIES, 0.02, at, 0.0005)
    out = dull(out, 5200)
    out += 0.30 * hull(out, 3373, 1.6)
    return settled(out, 0.70) * np.clip((DIES - t) / 0.8, 0, 1)


def sounds() -> dict[str, np.ndarray]:
    return {**{f"knock_{n + 1}": knock(n) for n in range(TAKES)}, "boil": boil(), "fade": fade()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/flare; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_facility/sounds/flare" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
