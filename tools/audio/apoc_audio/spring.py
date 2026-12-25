"""A hot spring (design doc: apoc-facility, hot springs), made here from nothing: a few bubbles that come up together, now and then,
and the water that closes over them. Mono; random numbers from fixed seeds.

A bubble under water rings: the larger, the lower (Minnaert: 3.26 metres a second over its radius), dies away within some
hundredths of a second, and goes up a little as it comes near the surface. Large ones here, from three to twelve millimetres,
few at a time: a pool that seeps, not a pot that boils."""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, settled

TAKES = 5
SECONDS = 1.6
QUALITY = 0.4


def bubbles(take: int) -> np.ndarray:
    rng = np.random.default_rng(2600 + take)
    t = np.arange(int(SECONDS * RATE)) / RATE
    out = np.zeros_like(t)
    when = 0.02
    for _ in range(int(rng.integers(4, 9))):
        radius = rng.uniform(0.003, 0.012)
        hertz, lasts = 3.26 / radius, rng.uniform(0.025, 0.06) * (radius / 0.006) ** 0.6
        s = np.maximum(t - when, 0)
        rise = 1 + rng.uniform(0.15, 0.6) * s / 0.08
        out += np.where(t >= when, 1, 0) * (radius / 0.012) ** 0.8 * rng.uniform(0.5, 1) * np.sin(TAU * hertz * np.cumsum(np.where(t >= when, rise, 0)) / RATE) * np.clip(s / 0.002, 0, 1) * np.exp(-s / lasts)
        when += rng.exponential(0.11) + 0.015
        if when > SECONDS - 0.5:
            break
    # What closes over them: a soft wash, and hardly any of it.
    out += 0.05 * band(SECONDS, 300, 1800, rng, 4) * np.clip(t / 0.15, 0, 1) * np.exp(-t / 0.5)
    return settled(out, 0.42) * np.clip((SECONDS - t) / 0.4, 0, 1)


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/spring; {@code save(path, audio, rate)} writes one."""
    out = []
    for n in range(TAKES):
        path = resources / "assets/apoc_facility/sounds/spring" / f"bubble_{n + 1}.ogg"
        save(path, bubbles(n), RATE)
        out.append(path)
    return out
