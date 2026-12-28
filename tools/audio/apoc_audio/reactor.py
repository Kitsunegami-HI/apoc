"""A ship's reactor that blows up (design doc: apoc-facility, radiation sources), made here from nothing: the bundle of fuel somebody pushes, her horns, the
blast near by and from afar, what one's ears do after it, and the reactor's lid coming down on the ice. Mono; random numbers from fixed seeds. The pipes that
knock before it are flare.py's.

The horn is a ship's typhon: a steel diaphragm that air blows open and shut, so all notes over its lowest are in it, strongest where the trumpet is as long as
they are; hers are three, not quite in tune, the lowest at some 104 hertz, as large ships have it.

Of a blast nearby one hears the front first, a crack that has no note, then the ground roll under it, the lower the longer. Air swallows high notes over a
distance: some hundred metres off only what is under two or three hundred hertz arrives, and more than once, from the ice and from the clouds.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .flare import dull, hull, pipe, times
from .supply import RATE, TAU, band, fall, settled, tone

QUALITY = 0.45


def clunk() -> np.ndarray:
    """It slides in its guide, steel on steel, and stops short; the water round it takes the edge off."""
    seconds = 1.8
    rng = np.random.default_rng(4100)
    t = times(seconds)
    scrape = band(seconds, 250, 2300, rng, 3) * (1 + 0.8 * np.clip(band(seconds, 18, 55, rng), -1, 1)) * np.clip(t / 0.05, 0, 1) * np.clip((0.34 - t) / 0.05, 0, 1)
    out = 0.30 * scrape
    for at, lowest, loud in ((0.34, 88, 1.0), (0.43, 97, 0.34), (0.50, 91, 0.16)):
        out += loud * (pipe(seconds, lowest, at, rng) + 0.9 * tone(46 + 40 * np.exp(-np.maximum(t - at, 0) / 0.03), seconds) * fall(seconds, 0.4, at, 0.002)
                       + 0.5 * band(seconds, 300, 2600, rng, 2) * fall(seconds, 0.03, at, 0.0005))
    out = dull(out, 2100)
    out += 0.6 * hull(out, 4101)
    return settled(out, 0.86) * np.clip((seconds - t) / 0.4, 0, 1)


def horn() -> np.ndarray:
    """One long blast of all three: they take a moment to come to their note, and sag as the air gives out."""
    seconds, held = 6.4, 5.0
    rng = np.random.default_rng(4110)
    t = times(seconds)
    blown = np.clip(t / 0.22, 0, 1) ** 0.7 * np.clip((held + 0.35 - t) / 0.35, 0, 1)
    out = np.zeros_like(t)
    for lowest, loud, late in ((104.0, 1.0, 0.0), (131.5, 0.8, 0.06), (156.2, 0.62, 0.11)):
        s = np.maximum(t - late, 0)
        note = lowest * (1 - 0.10 * np.exp(-s / 0.09) - 0.022 * np.clip((s - held + 0.6) / 0.9, 0, 1)) * (1 + 0.0022 * band(seconds, 0.7, 5, rng))
        turn = TAU * np.cumsum(note) / RATE
        for k in range(1, 26):
            high = k * lowest
            # The trumpet: strongest from three to nine hundred hertz.
            much = k ** -0.55 * np.exp(-((np.log(high / 520)) / 0.95) ** 2) + 0.35 * k ** -1.6
            out += loud * much * np.sin(k * turn + rng.uniform(0, TAU)) * np.clip(s / (0.10 + 0.012 * k), 0, 1)
    air = band(seconds, 500, 5200, rng, 3) * (1 + 0.3 * np.clip(band(seconds, 90, 120, rng), -2, 2))
    out = out / np.sqrt((out ** 2).mean()) + 0.10 * air
    out = np.tanh(0.8 * out * blown)
    # Over the ice, and back from her own house.
    after = band(2.4, 80, 1500, rng, 4) * np.exp(-6.9 * np.arange(int(2.4 * RATE)) / (2.4 * RATE))
    after /= np.sqrt((after ** 2).sum())
    size = len(out) + len(after)
    out += 0.55 * np.fft.irfft(np.fft.rfft(out, size) * np.fft.rfft(after, size), size)[:len(out)]
    return settled(dull(out, 3600), 0.88) * np.clip((seconds - t) / 0.5, 0, 1)


def blast() -> np.ndarray:
    seconds = 9.0
    rng = np.random.default_rng(4120)
    t = times(seconds)
    out = 2.2 * band(seconds, 60, 9000, rng, 2) * fall(seconds, 0.10, 0.0, 0.0004)
    out += 1.9 * tone(31 + 80 * np.exp(-t / 0.10), seconds) * fall(seconds, 2.6, 0.0, 0.004)
    out += 1.7 * band(seconds, 22, 120, rng, 3) * np.exp(-t / 1.5) * np.clip(t / 0.03, 0, 1)
    out += 2.1 * band(seconds, 110, 1300, rng, 2) * np.exp(-t / 0.95) * (1 + 0.5 * np.clip(band(seconds, 6, 22, rng), -2, 2))
    out += 0.9 * band(seconds, 900, 7000, rng, 2) * np.exp(-t / 0.55)
    # Her plates tear: low, slipping, for a second and a half.
    turn = TAU * np.cumsum((92 - 38 * np.clip((t - 0.35) / 1.5, 0, 1)) * (1 + 0.07 * band(seconds, 3, 14, rng))) / RATE
    tear = sum(k ** -0.6 * np.sin(k * turn + p) for k, p in ((1, 0), (2, 0.7), (3, 2.2), (5, 1.0), (8, 0.1), (13, 2.0), (17, 0.6)))
    out += 0.62 * tear * np.clip((t - 0.3) / 0.25, 0, 1) * np.exp(-np.maximum(t - 1.1, 0) / 0.5) * (1 + 0.6 * np.clip(band(seconds, 12, 40, rng), -1.6, 1.6))
    # What was thrown up comes down: on steel, on ice, in the water.
    at = 1.5
    while at < 6.5:
        loud = rng.uniform(0.10, 0.5) * np.exp(-(at - 1.5) / 3.2)
        out += loud * pipe(seconds, float(np.exp(rng.uniform(np.log(70), np.log(420)))), at, rng)
        out += 0.8 * loud * band(seconds, 200, 3200, rng, 2) * fall(seconds, 0.16, at, 0.002)
        at += rng.exponential(0.19 + 0.05 * at)
    out = np.tanh(0.75 * out)
    out += 0.45 * hull(out, 4121, 1.9)
    return settled(dull(out, 6500), 0.95) * np.clip((seconds - t) / 1.6, 0, 1)


def far() -> np.ndarray:
    """The same from hundreds of blocks off: no crack, a push of air, and it rolls."""
    seconds = 11.0
    rng = np.random.default_rng(4130)
    t = times(seconds)
    out = np.zeros_like(t)
    for at, loud, lasts, top in ((0.05, 1.0, 1.5, 330), (0.62, 0.45, 1.3, 260), (1.5, 0.5, 2.0, 220), (2.9, 0.36, 2.4, 180), (4.6, 0.24, 2.8, 150), (6.3, 0.13, 2.8, 130)):
        s = np.maximum(t - at, 0)
        swell = np.where(t >= at, np.clip(s / 0.09, 0, 1) * np.exp(-3 * s / lasts), 0)
        out += loud * swell * (1.4 * band(seconds, 60, top, rng, 2) + 0.6 * np.sin(TAU * np.cumsum(46 + 34 * np.exp(-s / 0.22)) / RATE))
    out = np.tanh(1.1 * out) + 0.05 * band(seconds, 120, 420, rng, 4) * np.exp(-t / 2.6) * np.clip(t / 0.4, 0, 1)
    return settled(dull(out, 420), 0.93) * np.clip((seconds - t) / 2.5, 0, 1)


def ringing() -> np.ndarray:
    """In one's own ears: one high note and a second near it, over what is left of all other sounds, as through wool."""
    seconds = 9.0
    rng = np.random.default_rng(4140)
    t = times(seconds)
    rings = (tone(4620, seconds) + 0.55 * tone(4633.5, seconds, 0.3) + 0.22 * tone(7010, seconds, 0.6)) * np.exp(-t / 3.1) * np.clip(t / 0.04, 0, 1)
    wool = band(seconds, 40, 210, rng, 4) * np.exp(-t / 1.6) * np.clip(t / 0.2, 0, 1)
    return settled(0.55 * rings + 0.40 * wool, 0.42) * np.clip((seconds - t) / 2.0, 0, 1)


def lid() -> np.ndarray:
    """Some forty tons of steel, flat on the ice: that gives, cracks run off, and the water comes up round it."""
    seconds = 5.0
    rng = np.random.default_rng(4150)
    t = times(seconds)
    out = 2.0 * tone(30 + 55 * np.exp(-t / 0.05), seconds) * fall(seconds, 1.4, 0.0, 0.002) + 1.3 * band(seconds, 40, 1900, rng, 2) * fall(seconds, 0.14, 0.0, 0.0006)
    out += 1.2 * pipe(seconds, 61, 0.003, rng) + 0.5 * pipe(seconds, 83, 0.17, rng)
    for note, loud, lasts in ((67, 0.5, 2.4), (109, 0.42, 2.0), (171, 0.34, 1.6), (263, 0.22, 1.2), (402, 0.12, 0.8)):
        out += loud * tone(note, seconds, rng.uniform(0, 0.5)) * fall(seconds, lasts, 0.002, 0.004)
    at = 0.05
    while at < 1.9:
        loud = 0.5 * np.exp(-at / 0.7) * rng.uniform(0.4, 1)
        # Ice cracks from high to low, very fast.
        s = np.maximum(t - at, 0)
        out += loud * np.sin(TAU * np.cumsum(420 + 2600 * np.exp(-s / 0.012)) / RATE) * fall(seconds, 0.07, at, 0.0004)
        out += 0.4 * loud * band(seconds, 1500, 7000, rng, 3) * fall(seconds, 0.02, at, 0.0003)
        at += rng.exponential(0.10)
    out += 0.55 * band(seconds, 250, 4200, rng, 3) * np.clip((t - 0.12) / 0.2, 0, 1) * np.exp(-np.maximum(t - 0.3, 0) / 0.8)
    out = np.tanh(0.9 * out)
    out += 0.3 * hull(out, 4151, 1.4)
    return settled(dull(out, 5600), 0.93) * np.clip((seconds - t) / 1.0, 0, 1)


def sounds() -> dict[str, np.ndarray]:
    return {"clunk": clunk(), "horn": horn(), "blast": blast(), "far": far(), "ringing": ringing(), "lid": lid()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/reactor; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_facility/sounds/reactor" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
