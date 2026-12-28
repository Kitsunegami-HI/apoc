"""What the special infected sound like as they wind up to something and do it (design doc: apoc-mobs, M4a), made here from
nothing: a scream out of crystal pipes, acid in a throat, fire on the breath, a stone arm. Mono; noise from fixed seeds, as in
supply.py. Those that go off keep the creeper's hiss: everyone knows what it means.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled, tone

QUALITY = 0.4
# A screamer's pipes: a chord that is none, a little out of tune with itself.
PIPES = (523.0, 587.0, 698.5, 831.0, 988.0, 1175.0, 1397.0)


def time(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def swept(seconds: float, low: tuple, high: tuple, rng, slices: int = 24, slope: float = 3) -> np.ndarray:
    """Noise whose band moves from ``low`` to ``high`` (each a pair of frequencies)."""
    t, out = time(seconds), np.zeros(int(seconds * RATE))
    for i in range(slices):
        at = i / (slices - 1)
        near = np.clip(1 - np.abs(t / seconds * (slices - 1) - i), 0, 1)
        lo, hi = (a * (b / a) ** at for a, b in zip(low, high))
        out += band(seconds, lo, hi, rng, slope) * near
    return out


def pipe(freq, seconds: float, reed: float = 0.5) -> np.ndarray:
    """One organ pipe: a handful of harmonics, the odd ones stronger."""
    return sum(tone(freq * k, seconds) * reed ** (k - 1) * (1 if k % 2 else 0.6) for k in range(1, 6))


def draw_breath() -> np.ndarray:
    """Air sucked in through the pipes, which start to sing one after another, higher and higher, and break off."""
    seconds, rng = 1.75, np.random.default_rng(301)
    t = time(seconds)
    up = np.clip(t / 1.68, 0, 1)
    shut = np.clip((1.72 - t) / 0.03, 0, 1)
    out = 0.28 * swept(seconds, (300, 900), (1800, 6500), rng) * up ** 1.3 * shut
    for i, freq in enumerate(PIPES):
        starts = 0.12 + i * 0.2
        glide = freq * (0.55 + 0.45 * np.clip((t - starts) / 0.6, 0, 1))
        out += 0.26 * pipe(glide, seconds, 0.35) * np.clip((t - starts) / 0.25, 0, 1) * up * shut
    return settled(out, 0.7)


def scream() -> np.ndarray:
    """All the pipes at once, and a throat behind them: shrill, rough, falling away at the end as the breath runs out."""
    seconds, rng = 2.1, np.random.default_rng(302)
    t = time(seconds)
    gone = np.clip((t - 1.15) / 0.95, 0, 1)
    bend = (1 + 0.05 * np.clip(1 - t / 0.09, 0, 1) * -3) * (1 - 0.22 * gone ** 1.6)
    tremble = 1 + 0.012 * np.sin(TAU * 7.3 * t) + 0.02 * band(seconds, 3, 25, rng) * 0.4
    out = np.zeros_like(t)
    for i, freq in enumerate(PIPES):
        out += (0.55 + 0.45 * rng.random()) * pipe(freq * 1.5 * bend * tremble * (1 + rng.uniform(-0.008, 0.008)), seconds, 0.62)
    out *= 1 + 0.55 * np.sign(np.sin(TAU * 83 * t)) * np.clip(1 - gone, 0.3, 1)            # the throat rattles in it
    out = out / np.sqrt((out ** 2).mean()) + 0.3 * band(seconds, 1800, 9000, rng, 3) + 0.2 * band(seconds, 300, 1100, rng, 3)
    return settled(out * np.clip(t / 0.03, 0, 1) * (1 - gone) ** 1.4, 0.9)


def strike() -> np.ndarray:
    """The scream drawn together into one blow: a crack, a push of air one feels, a ring that slides off."""
    seconds, rng = 1.5, np.random.default_rng(303)
    t = time(seconds)
    out = 1.3 * tone(42 + 150 * np.exp(-t * 20), seconds) * fall(seconds, 0.6)
    out += 0.8 * band(seconds, 900, 11000, rng, 2) * fall(seconds, 0.06)
    out += 0.7 * swept(seconds, (1400, 6000), (90, 500), rng) * fall(seconds, 0.7, 0.01)
    ring = 2100 * np.exp(-t * 1.4)
    out += 0.3 * (tone(ring, seconds) + 0.8 * tone(ring * 1.013, seconds) + 0.5 * tone(ring * 1.5, seconds)) * fall(seconds, 1.3)
    return settled(out, 0.92)


def bubbles(seconds: float, rng, starts, low: float, high: float) -> np.ndarray:
    """Drops of air coming up through something thick: each a short tone that rises as it bursts."""
    t, out = time(seconds), np.zeros(int(seconds * RATE))
    for at in starts:
        freq, lasts = rng.uniform(low, high), rng.uniform(0.03, 0.09)
        since = np.maximum(t - at, 0)
        out += rng.uniform(0.4, 1) * tone(freq * (1 + since / lasts * 0.7), seconds) * fall(seconds, lasts, at, 0.004)
    return out


def gurgle() -> np.ndarray:
    """A throat filling: bubbles, closer and closer, over something wet being pulled up."""
    seconds, rng = 0.85, np.random.default_rng(304)
    t = time(seconds)
    out = bubbles(seconds, rng, np.sort(rng.random(26)) ** 0.7 * 0.74, 170, 620)
    out += 0.4 * swept(seconds, (120, 500), (350, 1500), rng) * np.clip(t / 0.8, 0, 1) * (0.6 + 0.4 * np.sin(TAU * 21 * t)) * np.clip((0.84 - t) / 0.03, 0, 1)
    return settled(out, 0.6)


def spit(seed: int) -> np.ndarray:
    """A cough with something in it."""
    seconds, rng = 0.42, np.random.default_rng(seed)
    out = 0.9 * swept(seconds, (500, 3200), (250, 1200), rng, 10) * fall(seconds, 0.2)
    out += 0.8 * tone(230 * np.exp(-time(seconds) * 5), seconds) * fall(seconds, 0.12)
    out += 0.4 * bubbles(seconds, rng, rng.uniform(0.02, 0.2, 5), 400, 1100)
    return settled(out, 0.65)


def splash(seed: int) -> np.ndarray:
    """It comes down, and at once begins to eat."""
    seconds, rng = 1.1, np.random.default_rng(seed)
    t = time(seconds)
    out = 1.0 * band(seconds, 250, 3500, rng, 4) * fall(seconds, 0.16)
    out += 0.6 * tone(120 + 90 * np.exp(-t * 30), seconds) * fall(seconds, 0.12)
    out += 0.5 * bubbles(seconds, rng, 0.04 + rng.random(14) * 0.5, 350, 1300)
    out += 0.28 * band(seconds, 3500, 11000, rng, 2) * np.clip(t / 0.1, 0, 1) * fall(seconds, 1.0) * (0.7 + 0.3 * band(seconds, 8, 40, rng).clip(-1, 1))
    return settled(out, 0.7)


def inhale() -> np.ndarray:
    """A furnace door opened: air rushing in, the coals beginning to crackle."""
    seconds, rng = 1.05, np.random.default_rng(309)
    t = time(seconds)
    up = np.clip(t / 0.98, 0, 1)
    out = 0.8 * swept(seconds, (90, 420), (500, 3000), rng) * up ** 1.5
    out += 0.4 * tone(62 + 30 * up, seconds) * up
    out += crackle(seconds, rng, 22, 0.5)
    return settled(out * np.clip((1.04 - t) / 0.03, 0, 1), 0.65)


def crackle(seconds: float, rng, count: int, level: float) -> np.ndarray:
    out = np.zeros(int(seconds * RATE))
    for at in rng.random(count) * (seconds - 0.05):
        out += level * rng.uniform(0.3, 1) * band(seconds, 1500, 9000, rng, 2) * fall(seconds, 0.012, at, 0.0005)
    return out


def breath() -> np.ndarray:
    """Fire on the breath, two seconds of it: a roar that flutters, and lets go."""
    seconds, rng = 2.25, np.random.default_rng(310)
    t = time(seconds)
    flutter = 0.75 + 0.25 * band(seconds, 6, 22, rng).clip(-2, 2) / 2
    out = (1.0 * band(seconds, 60, 700, rng, 4) + 0.5 * band(seconds, 700, 5200, rng, 4)) * flutter
    out += crackle(seconds, rng, 40, 0.6)
    return settled(out * np.clip(t / 0.06, 0, 1) * np.clip((2.2 - t) / 0.3, 0, 1), 0.85)


def heave() -> np.ndarray:
    """A lump of concrete going up on a dead man's arm: stone grinding on stone, higher as it rises."""
    seconds, rng = 1.05, np.random.default_rng(311)
    t = time(seconds)
    out, at = np.zeros_like(t), 0.02
    while at < 0.92:                                                       # it slips and catches
        freq = 150 + 150 * at + rng.uniform(-20, 20)
        out += rng.uniform(0.4, 0.9) * (tone(freq, seconds) + 0.6 * tone(freq * 2.3, seconds) + 0.8 * band(seconds, 200, 2200, rng, 4)) * fall(seconds, 0.05, at)
        at += 0.034 * rng.uniform(0.7, 1.3)
    out += 0.5 * band(seconds, 70, 420, rng, 5) * np.clip(t / 0.4, 0, 1) * np.clip((1.02 - t) / 0.08, 0, 1)
    return settled(out, 0.6)


def smash() -> np.ndarray:
    """And down: the ground takes it, and bits of both fly."""
    seconds, rng = 1.3, np.random.default_rng(312)
    t = time(seconds)
    out = 1.4 * tone(36 + 70 * np.exp(-t * 24), seconds) * fall(seconds, 0.6)
    out += 1.0 * band(seconds, 60, 900, rng, 4) * fall(seconds, 0.22) + 0.7 * band(seconds, 900, 6000, rng, 3) * fall(seconds, 0.07)
    for at in 0.05 + rng.random(16) ** 1.5 * 0.7:
        freq = rng.uniform(500, 2400)
        out += rng.uniform(0.08, 0.3) * (tone(freq, seconds) + band(seconds, 800, 5000, rng, 3)) * fall(seconds, 0.035, at)
    return settled(out, 0.92)


def sounds() -> dict[str, np.ndarray]:
    return {'draw_breath': draw_breath(), 'scream': scream(), 'strike': strike(), 'gurgle': gurgle(), 'spit_1': spit(305), 'spit_2': spit(306),
            'splash_1': splash(307), 'splash_2': splash(308), 'inhale': inhale(), 'breath': breath(), 'heave': heave(), 'smash': smash()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-mobs' sounds/infected; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / 'assets/apoc_mobs/sounds/infected' / f'{name}.ogg'
        save(path, audio, RATE)
        out.append(path)
    return out
