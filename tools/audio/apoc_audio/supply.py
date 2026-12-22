"""The supply drops' sounds (design doc: apoc-raid, supply drops), made here from nothing: a cargo plane's engines, a crate
of supplies hitting the ground, its lid prised open. Mono, as the game needs of a sound with a place in the world.

Noise is drawn from a fixed seed, so the same code writes the same bytes.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

RATE = 44100
TAU = 2 * np.pi


def tone(freq: np.ndarray | float, seconds: float, phase: float = 0.0) -> np.ndarray:
    """A sine at {@code freq} hertz, which may change over time."""
    n = int(seconds * RATE)
    f = np.broadcast_to(freq, n)
    return np.sin(TAU * np.cumsum(f) / RATE + phase)


def band(seconds: float, low: float, high: float, rng: np.random.Generator, slope: float = 0.0) -> np.ndarray:
    """Noise between two frequencies, level (or falling {@code slope} dB an octave), and the same at its end as at its start."""
    n = int(seconds * RATE)
    f = np.fft.rfftfreq(n, 1 / RATE)
    shape = np.where((f >= low) & (f <= high), 1.0, 0.0) * (np.maximum(f, 1) / max(low, 1)) ** (-slope / 6.02)
    # Soft edges: half an octave each way.
    shape += np.where((f < low) & (f > low * 0.7), (f / low - 0.7) / 0.3, 0) + np.where((f > high) & (f < high * 1.4), (1.4 - f / high) / 0.4, 0) \
        * (high / max(low, 1)) ** (-slope / 6.02)
    x = np.fft.irfft(shape * np.exp(1j * rng.uniform(0, TAU, len(f))), n)
    return x / np.sqrt((x ** 2).mean())


def fall(seconds: float, by: float, start: float = 0.0, attack: float = 0.002) -> np.ndarray:
    """An envelope: up at {@code start} within {@code attack} seconds, then down to a thousandth in {@code by} seconds."""
    t = np.arange(int(seconds * RATE)) / RATE - start
    return np.where(t < 0, 0, np.clip(t / attack, 0, 1) * np.exp(-6.9 * np.maximum(t, 0) / by))


def settled(x: np.ndarray, peak: float) -> np.ndarray:
    x = np.tanh(1.2 * x / np.abs(x).max())
    return x / np.abs(x).max() * peak


def plane() -> np.ndarray:
    """Four big propellers a little out of step, over the roar of the air: four seconds that go round without a seam (every
    tone goes a whole number of times into them)."""
    seconds = 4.0
    rng = np.random.default_rng(1946)
    out = np.zeros(int(seconds * RATE))
    for blades, level in ((68.0, 1.0), (68.5, 0.9), (69.25, 0.95), (70.0, 0.85)):
        for harmonic in range(1, 15):
            strength = level * harmonic ** -1.05 * (1.25 if harmonic in (2, 3) else 1)
            out += strength * tone(blades * harmonic, seconds, rng.uniform(0, TAU))
        # The engine under each: half its propeller's pace, rough.
        out += 0.5 * level * tone(blades / 2, seconds, rng.uniform(0, TAU))
    out /= np.sqrt((out ** 2).mean())
    t = np.arange(len(out)) / RATE
    throb = 1 + 0.12 * np.sin(TAU * 0.5 * t) + 0.08 * np.sin(TAU * 1.25 * t + 1)
    air = band(seconds, 90, 900, rng, 4) * (1 + 0.25 * np.sin(TAU * 68 * t))
    hiss = band(seconds, 900, 4200, rng, 6)
    return settled(out * throb + 0.55 * air + 0.16 * hiss, 0.85)


def land() -> np.ndarray:
    """A heavy wooden crate comes down: the thud in the ground, boards taking it, what is in it thrown about, dust."""
    seconds = 1.9
    rng = np.random.default_rng(77)
    t = np.arange(int(seconds * RATE)) / RATE
    thud = tone(38 + 46 * np.exp(-t * 22), seconds) * fall(seconds, 0.75)
    ground = band(seconds, 40, 260, rng, 5) * fall(seconds, 0.4)
    boards = np.zeros_like(t)
    for at, freq, level in ((0.0, 310, 1.0), (0.004, 470, 0.7), (0.011, 215, 0.9), (0.10, 350, 0.42), (0.115, 540, 0.25), (0.21, 265, 0.2)):
        boards += level * (tone(freq, seconds) + 0.6 * tone(freq * 1.63, seconds) + 0.4 * tone(freq * 2.41, seconds)) * fall(seconds, 0.13, at)
        boards += 0.9 * level * band(seconds, 500, 3800, rng, 3) * fall(seconds, 0.06, at)
    rattle = np.zeros_like(t)
    for at in (0.03, 0.055, 0.09, 0.14, 0.17, 0.24, 0.31):
        rattle += rng.uniform(0.1, 0.3) * (tone(rng.uniform(1700, 3300), seconds) + band(seconds, 2000, 6000, rng)) * fall(seconds, 0.05, at)
    dust = band(seconds, 700, 5200, rng, 5) * fall(seconds, 1.5, 0.03, 0.12)
    return settled(1.2 * thud + 0.9 * ground + 0.85 * boards + 0.5 * rattle + 0.24 * dust, 0.92)


def opened() -> np.ndarray:
    """The straps let go, the nails creak out, and the lid falls back against the crate."""
    seconds = 1.25
    rng = np.random.default_rng(31)
    t = np.arange(int(seconds * RATE)) / RATE
    out = np.zeros_like(t)
    for at in (0.0, 0.12):
        out += 0.5 * (tone(2350, seconds) + 0.6 * tone(3620, seconds) + 0.8 * band(seconds, 1800, 6500, rng)) * fall(seconds, 0.05, at)
    # A creak: slips, closer and closer together, each ringing in the wood.
    at = 0.24
    gap = 0.021
    while at < 0.72:
        freq = 420 + 260 * (at - 0.24) + rng.uniform(-25, 25)
        out += rng.uniform(0.25, 0.45) * (tone(freq, seconds) + 0.7 * tone(freq * 2.18, seconds) + 0.4 * tone(freq * 3.4, seconds)) * fall(seconds, 0.03, at)
        at += gap * rng.uniform(0.8, 1.2)
        gap *= 0.975
    out += 1.1 * (tone(120 + 90 * np.exp(-np.maximum(t - 0.8, 0) * 40), seconds) + 0.7 * tone(290, seconds)) * fall(seconds, 0.16, 0.8)
    out += 0.7 * band(seconds, 250, 2600, rng, 4) * fall(seconds, 0.09, 0.8)
    out += 0.25 * band(seconds, 250, 2600, rng, 4) * fall(seconds, 0.06, 0.9)
    return settled(out, 0.7)


def sounds() -> dict[str, np.ndarray]:
    return {"plane": plane(), "land": land(), "open": opened()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-raid's sounds/supply; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_raid/sounds/supply" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
