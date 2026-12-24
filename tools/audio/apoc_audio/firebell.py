"""The iron bell of a fire watch tower (hansho; design doc: apoc-facility, the fire bell), made here from nothing. Mono; random numbers
from fixed seeds.

How it sounds goes by what was measured of an iron bell cast again after an old one (partials at 364.05, 992.55 and 1878.1 hertz, the second
the loudest as it is struck, the first the one that stays): the same three to one another, all of it higher, for a fire bell is only as high
as an arm is long. Iron keeps its tone for two or three seconds, not for a minute as a temple's bronze does. Every partial is two that lie a
little apart, because no casting is round: that is its slow beat. One strikes it from outside with a mallet of hard wood.

Each stroke is two files, played together: ``stroke``, as it is under it, and ``far``, what the air leaves of it over a valley, and
the hills give back. The game lets the first run out sooner.

A brigade's signals were counted in strokes: one after the other without end for a fire close by; three and three to turn out; one and then two when it was
out. What the tower does by itself, one stroke or two, is a piece of the last.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, settled

LOWEST = 655.0
# How high over the lowest, how loud, how long until it is a thousandth, how far its two halves lie apart in hertz.
PARTIALS = ((1.0, 0.36, 3.4, 1.3), (2.7264, 1.0, 2.2, 2.7), (5.1589, 0.74, 1.25, 4.4), (8.2, 0.36, 0.66, 7.0), (11.7, 0.13, 0.36, 9.0),
            (1.93, 0.10, 0.8, 1.9), (3.88, 0.17, 0.85, 3.1), (6.6, 0.12, 0.5, 5.0))
TAKES = 3
QUALITY = 0.5


def times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def bell(take: int, seconds: float) -> np.ndarray:
    """The iron alone. Each take is struck a little harder or softer, and a little beside the last."""
    rng = np.random.default_rng(1900 + take)
    t = times(seconds)
    hard = (1.0, 0.8, 1.2)[take]
    out = np.zeros_like(t)
    for ratio, loud, lasts, apart in PARTIALS:
        hertz = LOWEST * ratio
        loud *= hard ** np.log2(ratio) * rng.uniform(0.88, 1.12)
        # A hard blow stretches the lip: the first moment is a hair high.
        turn = TAU * np.cumsum(hertz * (1 + 0.0016 * hard * np.exp(-t / 0.05))) / RATE
        share = rng.uniform(0.55, 0.75)
        for part, off in ((share, -apart / 2), (1 - share, apart / 2)):
            out += loud * part * np.sin(turn + TAU * off * t + rng.uniform(0, 0.6)) * 10 ** (-3 * t / (lasts * (1 + 0.1 * off / apart)))
    # The wood stays on it for a moment, so that nothing begins at once; and one hears the wood.
    out *= 1 - np.exp(-t / 0.0006)
    knock = band(seconds, 500, 2600, rng, 3) * np.exp(-t / 0.006) + 0.8 * np.sin(TAU * 410 * t) * np.exp(-t / 0.012)
    return out + 0.55 * hard * knock * np.clip(t / 0.0004, 0, 1)


def back(x: np.ndarray, late: float, loud: float, dull: float) -> np.ndarray:
    """What comes back of it, so many seconds later, without its highs."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    y = np.fft.irfft(np.fft.rfft(x) / (1 + (f / dull) ** 2), len(x))
    n = int(late * RATE)
    return loud * np.concatenate([np.zeros(n), y[:len(y) - n]])


def stroke(take: int) -> np.ndarray:
    """Under the hat of tin, that rings with it a little."""
    seconds = 3.2
    x = bell(take, seconds)
    out = x + back(x, 0.0043, 0.30, 5200) + back(x, 0.0091, 0.16, 3600) + back(x, 0.079, 0.05, 1500)
    return settled(out, 0.58) * np.clip((seconds - times(seconds)) / 0.8, 0, 1)


def far(take: int) -> np.ndarray:
    """Over the valley: the air takes the highs, one hill after the other gives some of it back, and between them it hangs."""
    seconds = 5.2
    rng = np.random.default_rng(1950 + take)
    x = bell(take, seconds)
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    x = np.fft.irfft(np.fft.rfft(x) / (1 + (f / 2100) ** 2) ** 0.9 / np.sqrt(1 + (180 / np.maximum(f, 1)) ** 4), len(x))
    out = x + back(x, 0.031, 0.30, 1900)
    for late, loud, dull in ((0.43, 0.20, 1500), (0.71, 0.13, 1200), (1.18, 0.10, 1000), (1.62, 0.05, 900)):
        out += back(x, late + rng.uniform(-0.03, 0.03), loud, dull)
    t = times(seconds)
    hangs = band(seconds, 300, 1500, rng, 3) * np.clip(t / 0.3, 0, 1) * np.exp(-t / 0.75)
    n = 1 << int(np.ceil(np.log2(2 * len(x))))
    hangs = np.fft.irfft(np.fft.rfft(x, n) * np.fft.rfft(hangs, n), n)[:len(x)]
    out += 0.13 * np.abs(x).max() * hangs / np.abs(hangs).max()
    return settled(out, 0.42) * np.clip((seconds - t) / 1.2, 0, 1)


def sounds() -> dict[str, np.ndarray]:
    return {f"{name}_{n + 1}": make(n) for name, make in (("stroke", stroke), ("far", far)) for n in range(TAKES)}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/fire_bell; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_facility/sounds/fire_bell" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
