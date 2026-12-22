"""What a Geiger counter sounds like (design doc: apoc-medical, radiation), made here from nothing: each ray that goes through
its tube is a click of its small loudspeaker, and the rays come when they will. Mono; noise from a fixed seed, as in supply.py.

A file is what one tick of the game (a twentieth of a second) may hold: one click somewhere in it, or a few, or a great
many. The game draws how many there are in each tick and plays files to that number, so that no rhythm is heard.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled

TICK = 0.05
# Clicks in a file, and how many files there are of each: client/GeigerClicks counts on the clicks.
FILES = {"click": (1, 12), "crackle": (4, 10), "roar": (10, 10)}
# As loud as each other: one click, however many there are.
PEAK = 0.62


def click(rng: np.random.Generator) -> np.ndarray:
    """The pulse, and the little cone ringing after it: over within six thousandths of a second."""
    seconds = 0.012
    t = np.arange(int(seconds * RATE)) / RATE
    off = rng.uniform(0.95, 1.05)
    out = np.zeros(len(t))
    for hertz, level, by in ((1150, 0.45, 0.0075), (2300, 1.0, 0.0055), (3900, 0.8, 0.004), (6400, 0.45, 0.0025)):
        out += level * np.sin(TAU * hertz * off * t + rng.uniform(0, 0.4)) * fall(seconds, by, 0, 0.00005)
    out += 0.55 * band(seconds, 2500, 14000, rng) * fall(seconds, 0.0018, 0, 0.00002)
    return out / np.abs(out).max() * rng.uniform(0.72, 1.0)


def ticks(name: str, n: int) -> np.ndarray:
    """The {@code n}th file of {@code name}: its clicks are anywhere in the tick, one of each stretch of it, so that no two are at once."""
    clicks, files = FILES[name]
    rng = np.random.default_rng([1928, clicks, n])
    out = np.zeros(int((TICK + 0.012) * RATE) + 1)
    for i in range(clicks):
        # A single one goes through the tick from file to file.
        at = TICK * (n + rng.uniform(0, 1)) / files if clicks == 1 else TICK * (i + rng.uniform(0, 1)) / clicks
        one = click(rng)
        start = int(at * RATE)
        out[start:start + len(one)] += one[:len(out) - start]
    return np.clip(out, -1, 1) * PEAK


def switch(on: bool) -> np.ndarray:
    """A bakelite knob turned over one notch: two parts of it knock, and the case with them."""
    seconds = 0.16
    rng = np.random.default_rng(7 if on else 8)
    t = np.arange(int(seconds * RATE)) / RATE
    out = np.zeros(len(t))
    for at, level in ((0.004, 0.5), (0.034 if on else 0.026, 1.0)):
        since = np.maximum(t - at, 0)
        for hertz, part, by in ((310 if on else 260, 0.9, 0.05), (870, 0.6, 0.03), (2050, 0.5, 0.014), (4300, 0.3, 0.008)):
            out += level * part * np.sin(TAU * hertz * since) * fall(seconds, by, at, 0.0002)
        out += level * 0.5 * band(seconds, 1200, 9000, rng) * fall(seconds, 0.008, at, 0.0001)
    return settled(out, 0.6)


def sounds() -> dict[str, np.ndarray]:
    out = {f"{name}_{n + 1}": ticks(name, n) for name, (_, files) in FILES.items() for n in range(files)}
    return out | {"switch_on": switch(True), "switch_off": switch(False)}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-medical's sounds/geiger; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_medical/sounds/geiger" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
