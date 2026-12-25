"""What the land sounds like (design doc: apoc-land), made here from nothing: the air over each sort of it, a loop that goes
round without a seam, and what is heard in it now and then: a drop from the branches, a trunk that creaks, a twig.

Wind is noise that something colours: long grass hisses, a cedar soughs low, bare branches whistle a little, ash runs over
the ground. All of a loop is made of waves that go a whole number of times into it, so its end is its beginning. Two sides:
the game plays these at the player's ears, not at a place. Random numbers from fixed seeds."""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall

SECONDS = 28.0
QUALITY = 0.3
N = int(SECONDS * RATE)
T = np.arange(N) / RATE


def gusts(rng: np.random.Generator, slowest: int, quickest: int, calm: float, sharp: float = 1.6) -> np.ndarray:
    """How hard it blows, {@code calm} to 1: some waves that go {@code slowest} to {@code quickest} times into the loop."""
    x = sum(rng.uniform(.5, 1) / np.sqrt(k) * np.sin(TAU * k * T / SECONDS + rng.uniform(0, TAU)) for k in range(slowest, quickest + 1))
    x = (x - x.min()) / (x.max() - x.min())
    return calm + (1 - calm) * x ** sharp


def later(x: np.ndarray, seconds: float) -> np.ndarray:
    return np.roll(x, int(seconds * RATE))


def sides(rng, low, high, slope, gust, apart=.35) -> np.ndarray:
    """Noise that a gust goes through from one ear to the other, some of it the same in both."""
    both = band(SECONDS, low, high, rng, slope)
    one, other = band(SECONDS, low, high, rng, slope), band(SECONDS, low, high, rng, slope)
    return np.stack([(.6 * both + .8 * one) * gust, (.6 * both + .8 * other) * later(gust, apart)], 1)


def whistle(rng, hertz: float, wander: float, width: float, gust: np.ndarray) -> np.ndarray:
    """Air over an edge: a narrow noise whose height goes up with the wind."""
    slow = sum(np.sin(TAU * k * T / SECONDS + rng.uniform(0, TAU)) / k for k in (2, 3, 5))
    bend = wander * (.7 * gust + .2 * slow)
    # The phase has to come round as well: a whole number of turns in all.
    turn = np.cumsum(hertz * (1 + bend)) / RATE
    turn *= np.round(turn[-1]) / turn[-1]
    lull = band(SECONDS, .5, width, rng)
    lull /= np.abs(lull).max()
    other = band(SECONDS, .5, width, rng)
    other /= np.abs(other).max()
    return (lull * np.sin(TAU * turn) + other * np.cos(TAU * turn)) * gust ** 2


def level(x: np.ndarray, rms: float) -> np.ndarray:
    x = x / np.sqrt((x ** 2).mean()) * 10 ** (rms / 20)
    return np.clip(x, -.95, .95)


def wild_grass() -> np.ndarray:
    rng = np.random.default_rng(4101)
    g = gusts(rng, 2, 9, .18)
    hiss = later(g, .5) * (.55 + .45 * gusts(rng, 30, 70, 0, 1))          # the stalks run a little behind, and flicker
    return level(sides(rng, 60, 420, -5, g) + .34 * sides(rng, 1800, 8500, -2, hiss ** 1.5), -30)


def mist_wood() -> np.ndarray:
    rng = np.random.default_rng(4102)
    g = gusts(rng, 1, 6, .3)
    leaves = later(g, .8) * (.6 + .4 * gusts(rng, 20, 50, 0, 1))
    return level(sides(rng, 50, 300, -6, g) + .22 * sides(rng, 900, 5200, -3, leaves ** 1.7), -33)


def cedar_hills() -> np.ndarray:
    rng = np.random.default_rng(4103)
    g = gusts(rng, 1, 5, .22, 1.9)
    return level(sides(rng, 45, 260, -5, g) + .8 * sides(rng, 260, 900, -4, later(g, .4) ** 1.3) + .12 * sides(rng, 1500, 4500, -3, later(g, .9) ** 2), -30)


def dead_wood() -> np.ndarray:
    rng = np.random.default_rng(4104)
    g = gusts(rng, 2, 7, .12, 1.8)
    thin = whistle(rng, 610, .22, 26, g) + .6 * whistle(rng, 905, .18, 34, later(g, .7))
    bed = sides(rng, 60, 700, -5, g)
    bed /= np.sqrt((bed ** 2).mean())
    thin /= np.sqrt((thin ** 2).mean())
    return level(bed + .38 * np.stack([thin, later(thin, .31)], 1), -31)


def cracked_flats() -> np.ndarray:
    rng = np.random.default_rng(4105)
    g = gusts(rng, 1, 4, .35)
    return level(sides(rng, 40, 240, -6, g, .6) + .1 * sides(rng, 700, 2600, -5, g), -35)


def ash_waste() -> np.ndarray:
    rng = np.random.default_rng(4106)
    g = gusts(rng, 2, 8, .2, 2)
    deep = sides(rng, 32, 150, -3, .5 + .5 * g, .8)
    sand = later(g, .3) ** 2 * (.5 + .5 * gusts(rng, 40, 90, 0, 1))
    return level(deep + .55 * sides(rng, 180, 620, -5, g) + .2 * sides(rng, 3000, 9500, -1, sand), -30)


def drop(n: int) -> np.ndarray:
    """From a branch into wet leaves: a small round note, then a tap."""
    rng = np.random.default_rng([4110, n])
    s = .32
    t = np.arange(int(s * RATE)) / RATE
    hertz = rng.uniform(900, 1700)
    note = np.sin(TAU * np.cumsum(hertz * (1 + .35 * np.exp(-t / .012))) / RATE) * fall(s, rng.uniform(.06, .12), attack=.001)
    tap = band(s, 500, 5000, rng, -3) * fall(s, .04, attack=.0006)
    x = .8 * note + .5 * tap / np.abs(tap).max()
    return x / np.abs(x).max() * .5


def creak(n: int) -> np.ndarray:
    """A trunk rubs on another: the wood sticks and gives, slowly, then quicker, over what rings in it."""
    rng = np.random.default_rng([4120, n])
    s = rng.uniform(1.1, 1.9)
    size = int(s * RATE)
    t = np.arange(size) / RATE
    rate = rng.uniform(16, 26) * (1 + rng.uniform(.4, 1.1) * np.sin(np.pi * t / s) ** 2)
    turns = np.cumsum(rate) / RATE
    x = np.zeros(size)
    for k in range(1, int(turns[-1])):
        at = int(np.searchsorted(turns, k + rng.uniform(-.12, .12)))
        ring = np.arange(min(size - at, int(.05 * RATE))) / RATE
        for hertz, by, loud in ((230, .02, 1), (410, .012, .8), (780, .007, .5), (1350, .004, .25)):
            x[at:at + len(ring)] += loud * rng.uniform(.7, 1.2) * np.sin(TAU * hertz * rng.uniform(.97, 1.03) * ring) * np.exp(-ring / by)
    x *= np.sin(np.pi * np.clip(t / s, 0, 1)) ** .7
    return x / np.abs(x).max() * .4


def snap(n: int) -> np.ndarray:
    """A dry twig, somewhere."""
    rng = np.random.default_rng([4130, n])
    s = .22
    x = np.zeros(int(s * RATE))
    for k in range(rng.integers(1, 4)):
        start = k * rng.uniform(.012, .05)
        x += rng.uniform(.5, 1) * band(s, 900, 7500, rng, -2) * fall(s, rng.uniform(.012, .03), start=start, attack=.0004)
    return x / np.abs(x).max() * .42


def snow_field() -> np.ndarray:
    """Hardly a wind: a low breath over a great way, and the dry grains it drives along the crust."""
    rng = np.random.default_rng(4107)
    g = gusts(rng, 1, 4, .16, 2.1)
    grains = later(g, .4) ** 2 * (.5 + .5 * gusts(rng, 40, 90, 0, 1))
    return level(sides(rng, 40, 210, -5, g, .7) + .1 * sides(rng, 3800, 9800, -1, grains), -35)


def snow_wood() -> np.ndarray:
    """What the snow leaves of it: no hiss of needles, a soft sough high up that comes and goes."""
    rng = np.random.default_rng(4108)
    g = gusts(rng, 1, 3, .12, 2.2)
    return level(sides(rng, 45, 230, -5, g) + .5 * sides(rng, 230, 620, -5, later(g, .5) ** 1.5), -38)


def high_snow() -> np.ndarray:
    """On the heights it is all there: deep and hard, with a howl round the rocks."""
    rng = np.random.default_rng(4109)
    g = gusts(rng, 2, 9, .3, 1.5)
    howl = whistle(rng, 330, .3, 22, g) + .5 * whistle(rng, 540, .26, 30, later(g, .6))
    howl /= np.sqrt((howl ** 2).mean())
    bed = sides(rng, 40, 520, -4, g)
    bed /= np.sqrt((bed ** 2).mean())
    return level(bed + .3 * np.stack([howl, later(howl, .27)], 1) + .2 * sides(rng, 2600, 8800, -1, later(g, .3) ** 2), -28)


def slip(n: int) -> np.ndarray:
    """A branch lets go of its snow: it slides, a soft rush, and falls into the deep with hardly a thud; a few crumbs after it."""
    rng = np.random.default_rng([4140, n])
    s = rng.uniform(1.0, 1.5)
    t = np.arange(int(s * RATE)) / RATE
    rush = band(s, 350, 3600, rng, -4) * np.interp(t, [0, .12, .42, .6, s], [0, .35, 1, .12, 0])
    thud = band(s, 45, 260, rng, -4) * fall(s, .11, start=.44, attack=.02)
    crumbs = sum(rng.uniform(.2, .6) * band(s, 500, 2600, rng, -3) * fall(s, .03, start=rng.uniform(.6, s - .15), attack=.004) for _ in range(4))
    unit = lambda x: x / np.abs(x).max()
    x = unit(rush) * .6 + unit(thud) * .8 + unit(crumbs) * .16
    return x / np.abs(x).max() * .4


def ice(n: int) -> np.ndarray:
    """Far off the ice gives: a crack that runs away under it, its high notes ahead of its low ones, as a plate lets them through."""
    rng = np.random.default_rng([4150, n])
    s = rng.uniform(1.3, 1.9)
    t = np.arange(int(s * RATE)) / RATE
    x = np.zeros(len(t))
    for k in range(rng.integers(1, 4)):
        start, low, high = k * rng.uniform(.08, .3), rng.uniform(170, 260), rng.uniform(2400, 3600)
        u = np.clip(t - start, 0, None)
        sweep = low + (high - low) * np.exp(-u / rng.uniform(.035, .07))
        x += rng.uniform(.5, 1) * np.sin(TAU * np.cumsum(sweep) / RATE) * np.where(t >= start, np.exp(-u / rng.uniform(.14, .3)), 0) * np.clip(u / .002, 0, 1)
    x += .25 * sum(np.roll(x, int(d * RATE)) * g * (t > d) for d, g in ((.11, .5), (.23, .32), (.41, .18)))
    return x / np.abs(x).max() * .32


LOOPS = {f.__name__: f for f in (wild_grass, mist_wood, cedar_hills, dead_wood, cracked_flats, ash_waste, snow_field, snow_wood, high_snow)}
NOW_AND_THEN = {"drop": (drop, 5), "creak": (creak, 5), "snap": (snap, 4), "slip": (slip, 5), "ice": (ice, 4)}


def sounds() -> dict[str, np.ndarray]:
    out = {f"air/{name}": make() for name, make in LOOPS.items()}
    # A breath of silence round each: the encoder smears what is right at the edge into a click.
    for name, (make, files) in NOW_AND_THEN.items(): out |= {f"{name}{i + 1}": np.pad(make(i), int(.01 * RATE)) for i in range(files)}
    return out


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-land's sounds; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_land/sounds" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
