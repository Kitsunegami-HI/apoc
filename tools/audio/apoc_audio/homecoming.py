"""What is heard as a story ends (design doc: apoc-ark, the homecoming), made here from nothing. Mono; random numbers from fixed seeds.

``presents``: a great drum, struck as the mark comes and again, harder, at the last word; and after each a handful of little bells,
the kind a shrine has on a rope. ``flyby``: the ferry from behind, over one's shoulder and away, its tone falling as it passes.
``title``: the drum once more, far off, and over it a chord of strings in no hurry, D minor with its ninth, and three notes of glass.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, settled

QUALITY = 0.5


def times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def since(t: np.ndarray, start: float) -> np.ndarray:
    return np.maximum(t - start, 0)


def drum(t: np.ndarray, at: float, hard: float, rng: np.random.Generator) -> np.ndarray:
    """A skin as wide as a man is high: it is struck high and falls at once to its tone, the body under it stays longer. Driven a
    little, so that something of it is left on a speaker that has no lows."""
    s = since(t, at)
    on = (t >= at) * (1 - np.exp(-s / 0.0012))
    turn = TAU * np.cumsum(66 + 58 * hard * np.exp(-s / 0.035) + 7 * np.exp(-s / 0.4)) / RATE
    skin = np.sin(turn) * np.exp(-s / 0.95) + 0.55 * np.sin(1.593 * turn + 0.4) * np.exp(-s / 0.40) + 0.36 * np.sin(2.295 * turn) * np.exp(-s / 0.26) + 0.22 * np.sin(3.6 * turn) * np.exp(-s / 0.14)
    seconds = len(t) / RATE
    slap = band(seconds, 180, 2400, rng, 4) * np.exp(-s / 0.022) * 1.2 + band(seconds, 90, 620, rng, 3) * np.exp(-s / 0.13) * 0.6
    return hard * on * np.tanh(2.1 * (skin + slap)) * (0.35 + 0.65 * np.exp(-s / 0.9))


def bells(t: np.ndarray, at: float, much: float, rng: np.random.Generator) -> np.ndarray:
    out = np.zeros_like(t)
    for _ in range(26):
        start = at + rng.gamma(1.5, 0.11)
        s = since(t, start)
        hertz = rng.uniform(2900, 6200)
        ring = sum(loud * np.sin(TAU * hertz * ratio * s + rng.uniform(0, 6)) * np.exp(-s / lasts) for ratio, loud, lasts in ((1, 1, 0.32), (1.47, 0.5, 0.2), (2.09, 0.3, 0.12)))
        out += (t >= start) * ring * rng.uniform(0.3, 1) * (1 - np.exp(-s / 0.0008))
    return much * out / 9


def hall(x: np.ndarray, seconds: float, much: float, dull: float, seed: int) -> np.ndarray:
    """The room it stands in: a great one, that gives it back as a haze."""
    rng = np.random.default_rng(seed)
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    tail = rng.standard_normal(n) * np.exp(-6.9 * t / seconds) * (1 - np.exp(-t / 0.02))
    size = len(x) + n
    f = np.fft.rfftfreq(size, 1 / RATE)
    wet = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(tail, size) / (1 + (f / dull) ** 2), size)[:len(x)]
    return x + much * wet / (np.abs(wet).max() + 1e-9) * np.abs(x).max()


def out_of(x: np.ndarray, seconds: float) -> np.ndarray:
    """Ends in silence."""
    return x * np.clip((len(x) / RATE - np.arange(len(x)) / RATE) / seconds, 0, 1) ** 1.5


def presents() -> np.ndarray:
    t = times(7.0)
    rng = np.random.default_rng(803)
    x = drum(t, 0.08, 0.62, rng) + drum(t, 1.78, 1.0, rng) + bells(t, 0.42, 0.75, rng) + bells(t, 2.12, 1.1, rng)
    low = 0.06 * np.sin(TAU * 66 * t) * np.clip(t / 2, 0, 1) * np.exp(-since(t, 2.5) / 1.6)
    return out_of(settled(hall(x + low, 4.2, 0.34, 2600, 11), 0.82), 1.6)


def flyby() -> np.ndarray:
    seconds, pass_at = 9.0, 2.2
    t = times(seconds)
    rng = np.random.default_rng(804)
    # blocks a second, how near it comes; what reaches the ear is as loud as it is near, and lower once it goes away
    far = np.sqrt(1 + (np.where(t < pass_at, 1.9, 1.15) * (t - pass_at)) ** 2)
    turned = np.tanh(3.2 * (pass_at - t))
    pitch = 1 + 0.10 * turned
    near = 1 / far ** 1.15
    turn = TAU * np.cumsum(pitch) / RATE
    hum = sum(loud * np.sin(hertz * turn + phase) for hertz, loud, phase in ((58, 1, 0), (58.9, 0.8, 1), (116.5, 0.5, 2), (174.2, 0.34, 3), (233.7, 0.2, 4), (349, 0.1, 5)))
    hum *= 1 + 0.22 * np.sin(9.5 * turn)
    f = np.fft.rfftfreq(len(t), 1 / RATE)
    noise = np.fft.rfft(rng.standard_normal(len(t)))
    roar = np.fft.irfft(noise * np.exp(-f / 260) * (f > 30), len(t))
    rush = np.fft.irfft(noise * np.exp(-((np.log(np.maximum(f, 1)) - np.log(1700)) / 0.9) ** 2), len(t))
    roar, rush = roar / roar.std(), rush / rush.std()
    crystal = 0.05 * np.sin(742 * turn) * (1 + np.sin(5.1 * turn)) + 0.03 * np.sin(1117 * turn)
    x = near * (0.30 * hum + 0.34 * roar) + near ** 2.4 * 0.42 * rush + near ** 0.8 * crystal
    x *= np.clip(t / 0.7, 0, 1) ** 2
    return out_of(settled(hall(x, 2.6, 0.16, 1500, 12), 0.70), 3.5)


def strings(t: np.ndarray, hertz: float, at: float, rise: float, falls: float, rng: np.random.Generator) -> np.ndarray:
    s = since(t, at)
    shape = np.clip(s / rise, 0, 1) ** 1.6 * np.exp(-since(t, at + rise + 1.6) / falls)
    out = np.zeros_like(t)
    for off in (-0.0042, -0.0017, 0.0013, 0.0038):
        sway = 1 + off + 0.0016 * np.sin(TAU * rng.uniform(4.6, 5.4) * t + rng.uniform(0, 6)) * np.clip(s / 1.5, 0, 1)
        turn = TAU * hertz * np.cumsum(sway) / RATE + rng.uniform(0, 6)
        # the bow presses harder as it swells: more of the upper ones
        for n in range(1, 11):
            if hertz * n < 5200:
                out += np.sin(n * turn) / n ** (1.9 - 0.45 * shape)
    return out * shape / 4


def title() -> np.ndarray:
    t = times(11.0)
    rng = np.random.default_rng(805)
    x = 0.62 * drum(t, 0.24, 0.9, rng)
    for hertz, loud, at, rise in ((73.42, 0.24, 0.1, 1.6), (110.0, 0.26, 0.1, 1.8), (146.83, 0.36, 0.3, 2.0), (174.61, 0.34, 0.6, 2.2), (220.0, 0.34, 0.9, 2.3),
                                  (329.63, 0.30, 1.6, 2.4), (440.0, 0.20, 2.2, 2.6)):
        x += loud * strings(t, hertz, at, rise, 2.3, rng)
    for hertz, at, loud in ((880.0, 1.5, 0.20), (1318.5, 2.15, 0.18), (1174.7, 2.95, 0.22)):
        s = since(t, at)
        x += loud * (t >= at) * (1 - np.exp(-s / 0.002)) * (np.sin(TAU * hertz * s) * np.exp(-s / 1.5) + 0.35 * np.sin(TAU * 2.756 * hertz * s) * np.exp(-s / 0.4) + 0.12 * np.sin(TAU * 5.4 * hertz * s) * np.exp(-s / 0.12))
    return out_of(settled(hall(x, 5.0, 0.42, 3000, 13), 0.80), 3.0)


def sounds() -> dict[str, np.ndarray]:
    return {"presents": presents(), "flyby": flyby(), "title": title()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-ark's sounds/homecoming; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_ark/sounds/homecoming" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
