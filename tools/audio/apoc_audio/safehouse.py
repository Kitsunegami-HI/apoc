"""What a safehouse's machines sound like (design doc: apoc-ark, safehouses), made here from nothing: the gate run up and
let down, the shock off a live fence, and the repeller's pulse. Mono; noise from a fixed seed, as in supply.py.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, metal, settled, tone


def gate(up: bool) -> np.ndarray:
    """A motor winding a barred gate up its rails, or paying it out; it stops against the lintel, or the ground."""
    seconds, runs = 1.0, 0.62
    rng = np.random.default_rng(11 if up else 12)
    t = np.arange(int(seconds * RATE)) / RATE
    going = np.clip(t / 0.05, 0, 1) * np.clip((runs - t) / 0.05, 0, 1)
    pace = (1 + 0.5 * np.clip(t / runs, 0, 1)) if up else (1.4 - 0.5 * np.clip(t / runs, 0, 1))
    out = 0.3 * (tone(92 * pace, seconds) + 0.6 * tone(184 * pace, seconds) + 0.35 * tone(371 * pace, seconds)) * going
    out += 0.16 * band(seconds, 700, 3600, rng, 3) * going
    at = 0.03                                     # the chain going over its wheel
    while at < runs:
        out += rng.uniform(0.12, 0.22) * metal(seconds, (1450 + rng.uniform(-90, 90), 2700, 4100), 0.05, at)
        at += 0.045 if up else 0.038
    level = 0.55 if up else 1.0
    out += level * (0.8 * metal(seconds, (172, 431, 868, 1490), 0.32, runs) + 0.5 * band(seconds, 120, 1500, rng, 4) * fall(seconds, 0.07, runs))
    if not up:
        out += 0.7 * tone(64 + 40 * np.exp(-np.maximum(t - runs, 0) * 35), seconds) * fall(seconds, 0.2, runs)
    return settled(out, 0.7)


def shock(seed: int) -> np.ndarray:
    """A snap, and the current's buzz breaking up after it."""
    seconds = 0.42
    rng = np.random.default_rng(seed)
    t = np.arange(int(seconds * RATE)) / RATE
    out = 1.1 * band(seconds, 1500, 12000, rng) * fall(seconds, 0.035)
    buzz = np.sign(np.sin(TAU * 100 * t)) * 0.4 + np.sin(TAU * 200 * t + 0.5) * 0.3
    arcs = np.clip(band(seconds, 12, 60, rng), 0, 2)
    out += (0.5 * buzz + 0.55 * band(seconds, 2200, 9000, rng, 2)) * arcs * fall(seconds, 0.36, 0.01)
    for _ in range(5):
        out += rng.uniform(0.3, 0.7) * band(seconds, 2500, 12000, rng) * fall(seconds, 0.012, rng.uniform(0.03, 0.26), 0.0005)
    return settled(out, 0.6)


def repel() -> np.ndarray:
    """The coils charge, a thump one feels more than hears, and a ringing that slides down out of hearing."""
    seconds, at = 2.0, 0.35
    rng = np.random.default_rng(1908)
    t = np.arange(int(seconds * RATE)) / RATE
    since = np.maximum(t - at, 0)
    rise = np.clip(t / at, 0, 1)
    out = 0.22 * tone(260 + 900 * rise ** 2, seconds) * rise ** 2 * (t < at)
    out += 1.2 * tone(34 + 70 * np.exp(-since * 16), seconds) * fall(seconds, 0.9, at)
    out += 0.35 * band(seconds, 60, 500, rng, 5) * fall(seconds, 0.35, at)
    ring = 2600 * np.exp(-since * 1.1)
    out += 0.16 * (tone(ring, seconds) + 0.6 * tone(ring * 1.007, seconds)) * fall(seconds, 1.5, at, 0.01)
    return settled(out, 0.8)


def sounds() -> dict[str, np.ndarray]:
    return {"gate_open": gate(True), "gate_close": gate(False), "shock_1": shock(1), "shock_2": shock(2), "shock_3": shock(3), "repel": repel()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/safehouse; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_facility/sounds/safehouse" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
