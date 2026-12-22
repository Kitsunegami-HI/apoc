"""The supply drops' sounds (design doc: apoc-raid, supply drops), made here from nothing: a cargo plane's engines, a crate
of supplies hitting the ground, its lid prised open; and the ark's pod, coming down on its rockets, landing, letting its
cap up. Mono, as the game needs of a sound with a place in the world.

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


POD_FALLS = 6.3
"""How long a pod is in the air with the numbers in the config (PodRules.fallTicks), in seconds."""


def pod_fall() -> np.ndarray:
    """Rockets coming nearer: a far roar that swells, and harder for the last two seconds, as they brake; cut off as it is down."""
    seconds = POD_FALLS + 0.5
    rng = np.random.default_rng(2031)
    t = np.arange(int(seconds * RATE)) / RATE
    near = np.clip(t / POD_FALLS, 0, 1)
    brake = np.clip((t - (POD_FALLS - 2)) / 0.12, 0, 1)
    end = np.exp(-np.maximum(t - POD_FALLS, 0) * 14)
    crackle = 1 + 0.5 * np.clip(band(seconds, 8, 40, rng), -1.5, 1.5) * (0.4 + 0.6 * brake)
    roar = band(seconds, 45, 420, rng, 4) * (0.12 + 0.5 * near ** 2 + 0.55 * brake)
    hiss = band(seconds, 700, 5200, rng, 5) * (0.02 + 0.16 * near ** 3 + 0.3 * brake)
    whistle = 0.05 * tone(1500 - 700 * near, seconds) * near * (1 - brake)
    return settled((roar * crackle + hiss + whistle) * end * np.clip(t / 0.4, 0, 1), 0.9)


def metal(seconds: float, freqs, by: float, start: float = 0.0) -> np.ndarray:
    """A plate struck: its tones, the higher the sooner gone."""
    out = np.zeros(int(seconds * RATE))
    for i, freq in enumerate(freqs):
        out += (0.8 ** i) * tone(freq, seconds, i) * fall(seconds, by * (freqs[0] / freq) ** 0.5, start)
    return out


def pod_land() -> np.ndarray:
    """Four steel feet on the ground, the legs taking it up, the last of the rockets blown off as steam."""
    seconds = 1.7
    rng = np.random.default_rng(404)
    t = np.arange(int(seconds * RATE)) / RATE
    out = 1.0 * tone(52 + 40 * np.exp(-t * 30), seconds) * fall(seconds, 0.4)
    out += 0.6 * band(seconds, 60, 400, rng, 5) * fall(seconds, 0.25)
    for at, level in ((0.0, 0.5), (0.018, 0.35), (0.05, 0.25)):
        out += level * metal(seconds, (236 + 700 * at, 611, 1042, 1730, 2590), 0.5, at)
        out += 0.5 * level * band(seconds, 900, 5000, rng, 3) * fall(seconds, 0.04, at)
    out += 0.3 * metal(seconds, (148, 402, 730), 0.3, 0.16)
    out += 0.3 * band(seconds, 1800, 8500, rng, 3) * fall(seconds, 1.3, 0.12, 0.05)
    return settled(out, 0.85)


def pod_open() -> np.ndarray:
    """The lock turns, the air goes out, the cap swings up on its strut and stops."""
    seconds = 1.2
    rng = np.random.default_rng(808)
    t = np.arange(int(seconds * RATE)) / RATE
    out = np.zeros_like(t)
    for at in (0.0, 0.09):
        out += 0.6 * metal(seconds, (890, 1720, 3150), 0.09, at) + 0.4 * band(seconds, 1500, 7000, rng, 2) * fall(seconds, 0.03, at)
    out += 0.55 * band(seconds, 1600, 9000, rng, 3) * fall(seconds, 0.75, 0.13, 0.02)
    lift = np.clip((t - 0.2) / 0.5, 0, 1)
    out += 0.12 * tone(210 + 190 * lift, seconds) * np.where((t > 0.2) & (t < 0.75), np.sin(np.pi * np.clip((t - 0.2) / 0.55, 0, 1)), 0)
    out += 0.7 * metal(seconds, (265, 590, 1180), 0.22, 0.75) + 0.4 * band(seconds, 200, 1500, rng, 4) * fall(seconds, 0.06, 0.75)
    return settled(out, 0.65)


def sounds() -> dict[str, np.ndarray]:
    return {"plane": plane(), "land": land(), "open": opened(), "pod_fall": pod_fall(), "pod_land": pod_land(), "pod_open": pod_open()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-raid's sounds/supply; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_raid/sounds/supply" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
