"""What a Geiger counter sounds like (design doc: apoc-medical, radiation), made here from nothing: each ray that goes through
its tube is a pulse into its small loudspeaker, and the rays come when they will. Mono; random numbers from a fixed seed, as
in supply.py.

The loudspeaker is measured from a recording of an old counter that the lead gave as the sound to have (2026-12-23): where it
rings, for how long and how loud. Nothing of the recording is in here or in the game.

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
# Vorbis quality: with less, a click is heard coming, a few thousandths of a second before it is there.
QUALITY = 0.7


# The loudspeaker: where it rings (hertz), for how long (seconds to a third), how loud, and from where in the wave. The high
# ones are the crack, gone in two thousandths of a second; the first is its box, the hollow "tock" that stays after it.
SPEAKER = ((420, 0.0146, 0.134, 2.78), (1408, 0.00037, 0.151, 2.96), (2653, 0.00012, 0.437, 1.01), (2911, 0.0008, 0.453, 0.26),
           (3262, 0.00099, 0.986, -0.12), (3961, 0.00009, 0.262, 2.24), (4767, 0.00131, 0.215, -1.51), (5538, 0.00016, 0.042, -2.18))
# How long a click is heard, and the closest two of them come, in seconds.
TAIL, APART = 0.07, 0.0025


def push(t: np.ndarray, off: float) -> np.ndarray:
    """What the loudspeaker does when its coil is pushed once, at 0."""
    since = np.maximum(t, 0)
    out = np.zeros(len(t))
    for hertz, by, level, phase in SPEAKER:
        out += level * np.exp(-since / by) * np.sin(TAU * hertz * (off if hertz > 1000 else 1) * since + phase)
    return out * np.clip(t / 0.0001, 0, 1)


def click(rng: np.random.Generator) -> np.ndarray:
    """A pulse of the tube: it pushes the coil, and lets it go again when it is over, half a thousandth of a second later or a
    little more. That is all that differs from click to click. Some push it a third time."""
    t = np.arange(int(TAIL * RATE)) / RATE
    off = rng.uniform(0.985, 1.015)
    wide = rng.uniform(0.00045, 0.00079)
    out = push(t, off) - rng.uniform(0.6, 2.1) * push(t - wide, off)
    if rng.random() < 0.25:
        out += rng.uniform(0.5, 0.9) * push(t - wide - rng.uniform(0.0003, 0.0006), off)
    # The rest of the case, hardly heard.
    out += 0.022 * band(TAIL, 700, 7000, rng) * np.exp(-t / 0.01) * np.clip(t / 0.0003, 0, 1)
    out *= np.clip((TAIL - t) / 0.01, 0, 1)
    return out / np.abs(out).max() * rng.uniform(0.85, 1.0)


def ticks(name: str, n: int) -> np.ndarray:
    """The {@code n}th file of {@code name}: its clicks are anywhere in the tick, one of each stretch of it, so that no two are at once."""
    clicks, files = FILES[name]
    rng = np.random.default_rng([1928, clicks, n])
    out = np.zeros(int((TICK + TAIL) * RATE) + 1)
    last = -1.0
    for i in range(clicks):
        # A single one goes through the tick from file to file.
        at = TICK * (n + rng.uniform(0, 1)) / files if clicks == 1 else TICK * (i + rng.uniform(0, 1)) / clicks
        at = last = max(at, last + APART)
        one = click(rng)
        start = int(at * RATE)
        out[start:start + len(one)] += one[:len(out) - start]
    return np.clip(out * PEAK, -0.98, 0.98)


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
