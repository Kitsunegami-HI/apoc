"""What the special infected of the water sound like (design doc: apoc-mobs, those of the water), made here from nothing: a
life jacket filling, a lamp going out, a call under water, an anchor on its chain. Mono; noise from fixed seeds, as in supply.py.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .infected import bubbles, swept, time
from .supply import RATE, TAU, band, fall, settled, tone

QUALITY = 0.4


def link(freq: float, seconds: float, at: float, rng, lasts: float = 0.05) -> np.ndarray:
    """One link of a rusty chain knocking against the next: short, no two overtones of it in tune."""
    out = sum(a * tone(freq * k, seconds) for k, a in ((1, 1), (2.76, 0.6), (4.1, 0.4), (5.4, 0.25)))
    return (out + 0.7 * band(seconds, 1500, 7000, rng, 3)) * fall(seconds, lasts, at, 0.0008)


def links(seconds: float, rng, starts, loud, low: float = 520, high: float = 1500) -> np.ndarray:
    return sum(loud(at) * rng.uniform(0.4, 1) * link(rng.uniform(low, high), seconds, at, rng, rng.uniform(0.025, 0.07)) for at in starts)


def jacket_fills() -> np.ndarray:
    """Air forced into rubber that is full already: a hiss, higher and higher, and the rubber creaks."""
    seconds, rng = 0.72, np.random.default_rng(701)
    t = time(seconds)
    up = np.clip(t / 0.66, 0, 1)
    out = 0.5 * swept(seconds, (500, 2200), (1600, 6500), rng, 12) * (0.35 + 0.65 * up)
    at = 0.03
    while at < 0.66:                                                       # it slips and catches, the faster the tighter
        freq = 240 + 520 * at + rng.uniform(-30, 30)
        out += rng.uniform(0.5, 1) * sum(tone(freq * k, seconds) / k for k in range(1, 6)) * fall(seconds, 0.03, at, 0.002)
        at += 0.05 * (1 - 0.65 * at / 0.66) * rng.uniform(0.7, 1.3)
    out += 0.4 * tone(70 + 60 * up, seconds) * up
    return settled(out * np.clip((0.71 - t) / 0.02, 0, 1), 0.75)


def lamp_out() -> np.ndarray:
    """A big bulb's hum breaks off with a click, and its glass ticks as it cools."""
    seconds, rng = 0.7, np.random.default_rng(702)
    t = time(seconds)
    hum = sum(tone(100 * k, seconds) / k for k in (1, 2, 3, 5))
    out = 0.35 * hum * np.clip((0.09 - t) / 0.02, 0, 1) * np.clip(t / 0.01, 0, 1)
    out += 0.9 * band(seconds, 700, 5000, rng, 3) * fall(seconds, 0.018, 0.09, 0.0005) + 0.8 * tone(190 * np.exp(-3 * t), seconds) * fall(seconds, 0.09, 0.09)
    for at, freq in ((0.24, 3100), (0.37, 3550), (0.56, 2900)):
        out += 0.22 * tone(freq, seconds) * fall(seconds, 0.03, at, 0.0005)
    return settled(out, 0.6)


def call() -> np.ndarray:
    """A voice through water: no highs, a long bend up and down, and it comes back from the bed."""
    seconds, rng = 3.0, np.random.default_rng(703)
    t = time(seconds)
    bend = np.interp(t, (0, 0.35, 0.9, 1.7, 3.0), (92, 168, 205, 118, 80)) * (1 + 0.012 * np.sin(TAU * 5.1 * t))
    voice = sum(a * tone(bend * k, seconds) for k, a in ((1, 1), (2, 0.7), (3, 0.42), (4.02, 0.25), (6.03, 0.1)))
    voice += 0.3 * sum(tone(f * (1 + 0.004 * np.sin(TAU * 3 * t + i)), seconds) for i, f in enumerate((523, 587, 698.5))) * np.clip((t - 0.25) / 0.4, 0, 1)
    voice += 0.35 * band(seconds, 90, 600, rng, 4)
    voice *= np.interp(t, (0, 0.12, 0.9, 1.75, 1.95), (0, 1, 0.9, 0.35, 0))
    out = voice.copy()
    for late, left in ((0.31, 0.4), (0.62, 0.22), (0.98, 0.12)):
        n = int(late * RATE)
        out[n:] += left * voice[:-n]
    out += 0.12 * bubbles(seconds, rng, 0.1 + rng.random(22) * 1.6, 200, 700)
    return settled(out * np.clip((2.95 - t) / 0.3, 0, 1), 0.85)


def chain_rattle() -> np.ndarray:
    """Swung round three times, faster and louder: the links run after one another, and the water is pushed aside."""
    seconds, rng = 1.6, np.random.default_rng(704)
    t = time(seconds)
    turn = 0.5 - 0.5 * np.cos(TAU * 2 * t)
    out = 0.5 * band(seconds, 80, 700, rng, 4) * turn * np.clip(t / 1.4, 0.2, 1)
    starts = np.sort(rng.random(74) ** 0.8) * 1.45
    out += 0.6 * links(seconds, rng, starts, lambda at: (0.35 + 0.65 * at / 1.45) * (0.5 + 0.5 * np.sin(TAU * 2 * at) ** 2))
    return settled(out * np.clip((1.58 - t) / 0.08, 0, 1), 0.7)


def chain_throw() -> np.ndarray:
    """A heave, and the chain runs out after it."""
    seconds, rng = 0.95, np.random.default_rng(705)
    out = 1.0 * swept(seconds, (90, 500), (300, 1900), rng, 10) * fall(seconds, 0.4, 0, 0.05)
    out += 0.7 * tone(70 + 60 * np.exp(-time(seconds) * 8), seconds) * fall(seconds, 0.25)
    out += 0.55 * links(seconds, rng, 0.06 + np.arange(24) * 0.029 + rng.uniform(-0.006, 0.006, 24), lambda at: 1 - 0.7 * at, 700, 1700)
    return settled(out, 0.8)


def chain_taut() -> np.ndarray:
    """All of it pulled straight at once: a clank, and iron hums under the load."""
    seconds, rng = 1.3, np.random.default_rng(706)
    t = time(seconds)
    out = 1.2 * tone(58 + 70 * np.exp(-t * 30), seconds) * fall(seconds, 0.22)
    out += links(seconds, rng, (0.0, 0.012, 0.03, 0.055), lambda at: 1.2, 380, 900)
    strain = 142 * (1 + 0.05 * np.exp(-t * 5))
    out += 0.4 * sum(a * tone(strain * k, seconds) for k, a in ((1, 1), (2.01, 0.6), (3.4, 0.35), (5.2, 0.15))) * fall(seconds, 0.8, 0.01, 0.02)
    out += 0.35 * links(seconds, rng, 0.25 + rng.random(5) * 0.6, lambda at: 0.5)
    return settled(out, 0.85)


def sounds() -> dict[str, np.ndarray]:
    return {f.__name__: f() for f in (jacket_fills, lamp_out, call, chain_rattle, chain_throw, chain_taut)}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-mobs' sounds/infected_water; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / 'assets/apoc_mobs/sounds/infected_water' / f'{name}.ogg'
        save(path, audio, RATE)
        out.append(path)
    return out
