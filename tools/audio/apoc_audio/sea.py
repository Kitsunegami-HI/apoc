"""What thousands of the infected sound like from where one can see them (design doc: apoc-mobs, the sea of the dead), made here
from nothing: no voice to be made out, only the throats of all of them together, rising and sinking, and the ground under
their feet. Mono; random numbers from fixed seeds, as in supply.py.

Each of the voices is a groan: a train of pulses at 55 to 150 a second, sagging, rough, through a throat held open. A few
hundred of them lie over each other at every distance; the further off, the less of what is high in them is left.
"""
from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, settled

QUALITY = 0.4
SECONDS = 11.0
FADE = 2.5
TAKES = 3


def groan(rng: np.random.Generator) -> np.ndarray:
    """One throat: how high, how long and how far off by chance."""
    length = rng.uniform(0.9, 2.8)
    t = np.arange(int(length * RATE)) / RATE
    pitch = rng.uniform(55, 150) * (1 + 0.12 * np.sin(np.pi * t / length) - rng.uniform(0.05, 0.3) * t / length)
    pitch *= 1 + 0.03 * np.interp(t, np.linspace(0, length, 24), rng.normal(size=24))
    phase = TAU * np.cumsum(pitch) / RATE
    far = rng.uniform(0, 1)
    bands = ((rng.uniform(380, 620), 170, 1.0), (rng.uniform(850, 1300), 260, 0.5), (rng.uniform(2100, 2900), 500, 0.18))
    out = np.zeros_like(t)
    for k in range(1, 30):
        f = pitch.mean() * k
        if f > 3600:
            break
        loud = sum(g * np.exp(-((f - c) / w) ** 2) for c, w, g in bands) + 0.1 / k
        out += loud * np.exp(-f / 2600 * (1 + 3 * far)) * np.sin(k * phase + rng.uniform(0, TAU))
    rough = 1 + 0.5 * np.sign(np.sin(phase / 2)) * rng.uniform(0.2, 1)        # every other pulse weaker: it rattles
    swell = np.sin(np.pi * np.clip(t / length, 0, 1)) ** rng.uniform(0.6, 1.6)
    return out * rough * swell * (1 - 0.7 * far)


def roar(take: int) -> np.ndarray:
    rng = np.random.default_rng(7100 + take)
    n = int(SECONDS * RATE)
    voices = np.zeros(n)
    for _ in range(320):
        one = groan(rng)
        at = rng.integers(-len(one) // 2, n)
        a, b = max(0, at), min(n, at + len(one))
        voices[a:b] += one[a - at:b - at]
    steps = np.zeros(n)                                                        # feet: no two together, more than can be told apart
    for at in rng.integers(0, n - RATE // 4, 2600):
        m = rng.integers(RATE // 30, RATE // 12)
        t = np.arange(m) / RATE
        steps[at:at + m] += rng.uniform(0.3, 1) * np.sin(TAU * rng.uniform(45, 95) * t) * np.exp(-t * 60)
    air = band(SECONDS, 90, 700, rng, 4)
    x = voices / voices.std() + 0.55 * steps / steps.std() + 0.3 * air / air.std()
    t = np.arange(n) / RATE
    x *= 1 + 0.22 * np.sin(TAU * t / rng.uniform(3.5, 5) + rng.uniform(0, TAU))   # it comes in waves
    edge = np.clip(np.minimum(t, SECONDS - t) / FADE, 0, 1)
    return settled(x, 0.8) * np.sin(edge * np.pi / 2)


def write(resources: Path, save) -> list[Path]:
    folder, out = resources / "assets/apoc_mobs/sounds/sea", []
    for i in range(TAKES):
        path = folder / f"roar_{i + 1}.ogg"
        save(path, roar(i), RATE)
        out.append(path)
    return out
