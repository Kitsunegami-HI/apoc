"""The engine of the cabin boat (design doc: apoc-ark, the boat one walks about on), made here from nothing: a small old diesel of
two cylinders under the after deck, its exhaust let out wet at the stern. Caught, turning over, at work, run down. Mono; random
numbers from fixed seeds.

Every firing is the same few things: a thump low in the hull, a puff out of the pipe with water in it, the tick of the valves.
The two cylinders are not quite alike, so it limps a little, as such engines do. Low and plain: it is heard for hours on end."""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled

QUALITY = 0.4
# Firings a second: turning over, and at full speed (the game plays that one slower the slower she goes).
IDLE, WORK = 9.0, 27.0


def firing(seconds: float, rng: np.random.Generator, power: float) -> np.ndarray:
    t = np.arange(int(seconds * RATE)) / RATE
    pitch = rng.uniform(0.97, 1.03)
    thump = np.sin(TAU * (64 * pitch * t + 1.1 * (1 - np.exp(-t * 30)))) * fall(seconds, 0.16, attack=0.004) * (0.8 - 0.35 * power)
    knock = np.sin(TAU * 118 * pitch * t) * fall(seconds, 0.09) * 0.75
    puff = band(seconds, 130, 520, rng, 5) * fall(seconds, 0.12, 0.012, 0.01) * (0.3 + 0.25 * power)
    valves = band(seconds, 1500, 3600, rng, 5) * fall(seconds, 0.02) * 0.05
    return thump + knock + puff + valves


def running(rate: float, seconds: float, seed: int, power: float) -> np.ndarray:
    """Firings on and on, round without a seam: what one leaves over at the end is at the start."""
    rng = np.random.default_rng(seed)
    n, count = int(seconds * RATE), round(rate * seconds)
    out = np.zeros(n)
    for i in range(count):
        one = firing(min(0.35, seconds), rng, power) * (1 if i % 2 else 0.78) * rng.uniform(0.93, 1.07)
        at = int((i + rng.normal(0, 0.012)) / count * n)
        np.add.at(out, (at + np.arange(len(one))) % n, one)
    return out


def idle() -> np.ndarray:
    seconds = 4.0
    rng = np.random.default_rng(3101)
    t = np.arange(int(seconds * RATE)) / RATE
    gurgle = band(seconds, 220, 900, rng, 5) * (0.5 + 0.5 * np.sin(TAU * IDLE / 2 * t)) * 0.05
    return settled(running(IDLE, seconds, 31, 0.3) + gurgle, 0.62)


def work() -> np.ndarray:
    """At full speed: the firings run together to a drone, with the water along the hull over it."""
    seconds = 4.0
    rng = np.random.default_rng(3102)
    t = np.arange(int(seconds * RATE)) / RATE
    hum = sum(level * np.sin(TAU * WORK * k * t + k) for k, level in ((0.5, 0.08), (1, 0.14), (2, 0.26), (3, 0.3), (4, 0.24), (5, 0.16), (6, 0.1), (8, 0.05)))
    wash = band(seconds, 180, 1400, rng, 5) * (1 + 0.2 * np.sin(TAU * 0.75 * t) + 0.12 * np.sin(TAU * 1.25 * t + 2)) * 0.2
    return settled(running(WORK, seconds, 32, 1.0) * 0.6 + hum + wash, 0.5)


def spun(rates, seed: int, power: float, tail: float) -> np.ndarray:
    """Firings that come at so many a second, each rate held for one of them."""
    rng = np.random.default_rng(seed)
    out, at = np.zeros(int((sum(1 / r for r, _ in rates) + tail) * RATE)), 0.0
    for i, (rate, level) in enumerate(rates):
        one = firing(0.35, rng, power) * level * (1 if i % 2 else 0.8)
        k = int(at * RATE)
        one = one[:len(out) - k]
        out[k:k + len(one)] += one
        at += 1 / rate
    return out


def start() -> np.ndarray:
    """The starter turns it, it fires once, twice, and catches."""
    rates = [(6.5, 0.3)] * 5 + [(7, 0.8), (7, 0.35), (8, 0.9)] + [(r, 1.0) for r in np.linspace(11, 15, 7)] + [(r, 0.95) for r in np.linspace(14, IDLE, 6)]
    out = spun(rates, 33, 0.8, 0.35)
    rng = np.random.default_rng(3103)
    t = np.arange(len(out)) / RATE
    whine = np.sin(TAU * np.cumsum(230 + 18 * np.sin(TAU * 6.5 * t)) / RATE) * np.clip(t / 0.05, 0, 1) * np.clip((1.05 - t) / 0.08, 0, 1) * 0.11
    grind = band(len(out) / RATE, 700, 2200, rng, 6)[:len(out)] * np.clip(t / 0.05, 0, 1) * np.clip((1.05 - t) / 0.08, 0, 1) * 0.06
    return settled(out + whine + grind, 0.62) * np.clip((t[-1] - t) / 0.3, 0, 1)


def stop() -> np.ndarray:
    """Its fuel shut off it runs down, and rocks back once."""
    out = spun([(9, 0.9), (8, 0.7), (6.6, 0.55), (5.2, 0.45), (4, 0.32), (3, 0.2)], 34, 0.2, 0.4)
    t = np.arange(len(out)) / RATE
    return settled(out, 0.55) * np.clip((t[-1] - t) / 0.3, 0, 1)


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-ark's sounds/boat; {@code save(path, audio, rate)} writes one."""
    out = []
    for make in (start, idle, work, stop):
        path = resources / "assets/apoc_ark/sounds/boat" / f"{make.__name__}.ogg"
        save(path, make(), RATE)
        out.append(path)
    return out
