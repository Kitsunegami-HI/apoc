"""The last tram's sounds (design doc: the last tram), made here from nothing: its bell, struck twice; its doors; its motor
and wheels, a loop without a seam; and what the loudspeakers at its stop say, which nobody can make out. Mono; random
numbers from fixed seeds, as in supply.py. The voice is the one of the towns' loudspeakers (loudspeaker.py), further gone.
"""
from __future__ import annotations

from pathlib import Path

import numpy as np

from . import loudspeaker as speaker
from .supply import RATE, TAU, band, settled

QUALITY = 0.45
# Hung in the open under the driver's floor, and struck with the foot: clear, a little off between its two lowest.
BELL = ((1318, 1.0, 1.5), (1326, 0.55, 1.3), (2640, 0.5, 0.9), (3722, 0.42, 0.6), (5290, 0.22, 0.35), (7050, 0.12, 0.2))
APART = 0.42


def stroke(seconds: float, rng: np.random.Generator) -> np.ndarray:
    t = np.arange(int(seconds * RATE)) / RATE
    x = sum(g * np.exp(-5.2 * t / d) * np.sin(TAU * f * t) for f, g, d in BELL)
    tick = rng.normal(size=len(t)) * np.exp(-t * 900) * 0.5
    return (x + tick) * np.clip(t / 0.0008, 0, 1)


def bell() -> np.ndarray:
    rng = np.random.default_rng(6080)
    x = np.zeros(int(2.6 * RATE))
    for at, loud in ((0.02, 1.0), (0.02 + APART, 0.92)):
        one = stroke(2.1, rng)
        i = int(at * RATE)
        n = min(len(one), len(x) - i)
        x[i:i + n] += loud * one[:n]
    x *= np.clip((2.6 - np.arange(len(x)) / RATE) / 0.3, 0, 1)
    return x / np.abs(x).max() * 0.85


def doors() -> np.ndarray:
    """Air let out, the leaf along its rail, and home against the post."""
    seconds, rng = 1.05, np.random.default_rng(6081)
    t = np.arange(int(seconds * RATE)) / RATE
    hiss = band(seconds, 1800, 9000, rng, 3)
    hiss = hiss / hiss.std() * np.interp(t, (0, 0.02, 0.25, 0.5), (0, 1, 0.35, 0))
    roll = band(seconds, 120, 900, rng, 5)
    roll = roll / roll.std() * np.interp(t, (0.08, 0.2, 0.62, 0.7), (0, 0.55, 0.6, 0)) * (1 + 0.5 * np.sin(TAU * 27 * t))
    shut = np.where(t > 0.68, np.exp(-(t - 0.68) * 28), 0) * (np.sin(TAU * 92 * t) + 0.6 * np.sin(TAU * 171 * t))
    rattle = np.where(t > 0.68, np.exp(-(t - 0.68) * 16), 0) * band(seconds, 1500, 5200, rng, 2) * 0.6
    return settled(0.5 * hiss + 0.55 * roll + 2.4 * shut + rattle / rattle.std() * 0.12, 0.7) * np.clip((seconds - t) / 0.05, 0, 1)


def runs() -> np.ndarray:
    """The gears' growl, which is what one knows an old tram by, over the wheels; twice in the loop over a joint of the rails, both axles."""
    seconds, rng = 3.2, np.random.default_rng(6082)
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    whole = lambda f: round(f * seconds) / seconds                              # it comes round without a seam
    growl = sum(g * np.sin(TAU * whole(f) * t + p + 0.6 * np.sin(TAU * whole(w) * t)) for f, g, p, w in
                ((74, 0.8, 0, 2.2), (148, 1.0, 1, 1.5), (222, 0.55, 2, 2.8), (297, 0.5, 0.4, 1.9), (446, 0.25, 1.7, 3.1), (594, 0.16, 2.6, 2.2)))
    growl *= 1 + 0.25 * np.sin(TAU * whole(18.5) * t)
    wheels = band(seconds, 60, 1400, rng, 4)
    wheels = wheels / wheels.std() * (1 + 0.15 * np.sin(TAU * whole(1.25) * t))
    joints = np.zeros(n)
    for at in (0.3, 0.44, 1.9, 2.04):
        m = int(0.22 * RATE)
        k = np.arange(m) / RATE
        one = np.exp(-k * 34) * (np.sin(TAU * 88 * k) + 0.5 * np.sin(TAU * 196 * k)) + 0.35 * np.exp(-k * 120) * rng.normal(size=m)
        joints[int(at * RATE):int(at * RATE) + m] += one
    return settled(growl / growl.std() + 0.75 * wheels + 2.1 * joints, 0.62)


def says(take: int) -> np.ndarray:
    """0: it is coming. 1: it is about to leave. The same voice as in the towns, as if from under water."""
    seed = (6090, 6091)[take]
    rng = np.random.default_rng(seed)
    words = (("opens", "place", "it is", "please"), ("all", "please", "ends"))[take]
    voice = speaker.speech(speaker.reads(*words), seed, (221, 226)[take], 0.205, 0.3)
    voice = speaker.announced(voice, before=take == 0, after=False)
    x = speaker.aired(speaker.dropouts(speaker.played(voice, rng, wow=0.011, flutter=0.003), rng, 7, 0.3), seed, drive=2.3)
    near, far = speaker.in_town(x, seed, 0.75)
    n = min(len(near), len(far))
    x = near[:n] / speaker.loudness(near) + 0.8 * far[:n] / speaker.loudness(far)
    return 0.8 * np.tanh(x / np.abs(x).max() * 1.4) / np.tanh(1.4)


def wade(take: int) -> np.ndarray:
    """A foot goes through water over the ankles: set down, drawn on, and what it throws up comes down again."""
    seconds, rng = 0.5, np.random.default_rng(6100 + take)
    t = np.arange(int(seconds * RATE)) / RATE
    down = band(seconds, 180, 1100, rng, 4)
    down = down / down.std() * np.exp(-t * 26) * np.clip(t / 0.004, 0, 1)
    draws = band(seconds, 700, 4200 + 300 * take, rng, 3)
    at = 0.07 + 0.01 * take
    draws = draws / draws.std() * np.clip((t - 0.02) / at, 0, 1) * np.exp(-np.clip(t - at, 0, None) * 17)
    drops = np.zeros(len(t))
    for _ in range(9 + take):
        start, high = rng.uniform(0.1, 0.36), rng.uniform(900, 2600)
        k = np.clip(t - start, 0, None)
        drops += rng.uniform(0.25, 1) * np.where(t > start, np.exp(-k * 95) * np.sin(TAU * (high * k + 2600 * k * k)), 0)
    return settled(0.85 * down + 0.5 * draws + 1.1 * drops, 0.5) * np.clip((seconds - t) / 0.06, 0, 1)


def power() -> np.ndarray:
    """A box's switch thrown home, the contactor behind it, and the hum of what comes back on, tube after tube."""
    seconds, rng = 4.2, np.random.default_rng(6120)
    t = np.arange(int(seconds * RATE)) / RATE
    after = lambda at: np.clip(t - at, 0, None)
    knock = lambda at, f, fast: np.where(t > at, np.exp(-after(at) * fast), 0) * (np.sin(TAU * f * after(at)) + 0.5 * np.sin(TAU * f * 2.31 * after(at)))
    hit = lambda at, fast: np.where(t > at, np.exp(-after(at) * fast), 0) * rng.normal(size=len(t))
    x = 0.9 * knock(0.03, 310, 46) + 0.35 * hit(0.03, 130) + 1.5 * knock(0.34, 74, 17) + 0.5 * hit(0.34, 60)
    rises = np.clip((t - 0.42) / 0.9, 0, 1) * np.clip((seconds - t) / 1.6, 0, 1)
    hum = sum(g * np.sin(TAU * f * t + p) for f, g, p in ((50, 0.5, 0), (100, 1.0, 0.6), (150, 0.35, 1.9), (200, 0.4, 0.3), (300, 0.22, 2.2), (400, 0.12, 1.1)))
    x += 0.2 * hum * rises * (1 + 0.12 * np.sin(TAU * 3.1 * t))
    at = 0.6
    while at < 3.1:                                                         # the tubes catch, further and further off
        x += 0.3 * (1 - at / 4.2) * (hit(at, 300) + 0.6 * knock(at, rng.uniform(1900, 3400), 160)) + 0.14 * (1 - at / 4.2) * hit(at + 0.05, 300)
        at += rng.uniform(0.09, 0.3)
    return settled(x, 0.6) * np.clip((seconds - t) / 0.2, 0, 1)


def write(root: Path, save) -> list[Path]:
    """Their events, and how far each is heard, are in the two mods' sounds.json."""
    made = {"apoc-ark/src/main/resources/assets/apoc_ark/sounds/tram": {"bell": bell(), "doors": doors(), "run": runs()},
            "apoc-instance/src/main/resources/assets/apoc_instance/sounds/line": {"coming": says(0), "leaving": says(1), "power": power()},
            "apoc-instance/src/main/resources/assets/apoc_instance/sounds/shallows": {f"step_{take}": wade(take) for take in range(5)}}
    out = []
    for folder, sounds in made.items():
        for name, audio in sounds.items():
            path = root / folder / f"{name}.ogg"
            save(path, audio, RATE)
            out.append(path)
    return out
