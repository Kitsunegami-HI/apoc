"""What a crow sounds like (design doc: apoc-mobs), made here from nothing: its calls, the rattle in its throat, its wings, its
bill on something hard, and a flock of them far off over an empty valley. Mono; random numbers from fixed seeds, as in supply.py.

A call is made the way the bird makes it. The syrinx gives a train of pulses, rich in harmonics; throat and bill let some
bands of it through, more of them the wider the bill opens; what is rough in it is the pulses coming uneven, every other one
weaker, and air rushing between them. Two kinds of crow, after what has been measured of them:

- the large-billed crow of the towns (Corvus macrorhynchos), a clear "kaa" whose harmonics stand apart: loudest at
  1.3 (+-0.17) kHz, nothing louder than a tenth of that above 6.1 (+-0.9) kHz;
- the carrion crow of the fields (Corvus corone), a hoarse "gaa": loudest at 1.7 (+-0.12) kHz, up to 10.4 (+-2.0) kHz.
  Both from Tsukahara et al. 2007, Japanese Journal of Ornithology 56: 163-169, table 1.

A carrion crow's single calls last 0.19 to 0.32 s, longer when nobody asks for them (Brecht et al. 2019, PLoS Biology 17(8)).
One crow answers another after 0.2 to 0.8 s (Kondo et al. 2010, Ornithological Science 9: 83). The more alarmed they are,
the shorter call and gap (KAKENHI 13660281). How high the pulses come is not in any of these: 470 to 590 a second for the clear
voice and 300 to 360 for the hoarse one are by ear.
"""

from __future__ import annotations

from dataclasses import dataclass, replace
from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall

QUALITY = 0.5
# As loud as each other by the loudest tenth of a second; the peaks then stay under this.
LOUD, PEAK = 0.2, 0.8


@dataclass(frozen=True)
class Bird:
    seed: int
    pitch: float                    # pulses a second in the middle of a call
    formants: tuple                 # (hertz, width, level) of what its throat and bill let through, bill wide open
    top: float                      # above this it is soon silent
    rough: float                    # how uneven the pulses are, 0 to 1
    air: float                      # the noise between them, against the voice
    arch: float = 0.06              # how much higher the middle is than both ends
    length: float = 0.38


def large(seed: int, pitch: float, size: float = 1.0, rough: float = 0.24, air: float = 0.2, arch: float = 0.07, length: float = 0.4) -> Bird:
    """A large-billed crow; {@code size} of its throat, 1 the usual, greater is lower."""
    bands = ((1330, 440, 1.0), (2450, 600, 0.34), (3600, 800, 0.23), (5200, 1100, 0.14))
    return Bird(seed, pitch, tuple((f / size, w, g) for f, w, g in bands), 6500 / size, rough, air, arch, length)


def carrion(seed: int, pitch: float, size: float = 1.0, length: float = 0.33) -> Bird:
    bands = ((1700, 700, 1.0), (2900, 900, 0.5), (4700, 1300, 0.3), (7400, 2200, 0.2))
    return Bird(seed, pitch, tuple((f / size, w, g) for f, w, g in bands), 10200 / size, 0.62, 0.45, 0.035, length)


BIRDS = (large(11, 520), large(12, 565, 0.94, arch=0.1, length=0.36), large(13, 478, 1.09, 0.36, 0.26, length=0.46),
         large(14, 545, 0.98, 0.17, 0.14, 0.12, 0.42), large(15, 500, 1.04, 0.46, 0.3, 0.05, 0.34), large(16, 588, 0.91, 0.27, 0.2, 0.09, 0.32),
         carrion(21, 335), carrion(22, 308, 1.05, 0.37))


def smooth(x: np.ndarray) -> np.ndarray:
    x = np.clip(x, 0, 1)
    return x * x * (3 - 2 * x)


def slow(rng: np.random.Generator, n: int, hertz: float) -> np.ndarray:
    """Noise that wanders no faster than {@code hertz}, a deviation of 1."""
    f = np.fft.rfftfreq(n, 1 / RATE)
    x = np.fft.irfft(np.exp(-(f / hertz) ** 2) * np.exp(1j * rng.uniform(0, TAU, len(f))) * (f > 0), n)
    return x / x.std()


def through(bird: Bird, f: np.ndarray, gape: np.ndarray | float) -> np.ndarray:
    """How much of {@code f} hertz comes out with the bill so far open."""
    out = np.zeros(np.broadcast(f, gape).shape)
    for hertz, width, level in bird.formants:
        out = out + level * (0.55 + 0.45 * gape) / np.sqrt(1 + ((f - hertz * (0.74 + 0.26 * gape)) / (width / 2)) ** 2)
    # The lowest notes stay in the throat; the top falls away.
    return out * np.clip(f / 900, 0, 1) ** 0.8 / (1 + (f / bird.top) ** 9)


def call(bird: Bird, rng: np.random.Generator, length: float = 1.0, pitch: float = 1.0, harsh: float = 0.0, strength: float = 1.0) -> np.ndarray:
    """One caw. {@code length} and {@code pitch} against the bird's own, {@code harsh} makes it hoarser, 0 to 1."""
    seconds = bird.length * length * rng.uniform(0.95, 1.05)
    lead, tail = 0.012, 0.05
    n = int((lead + seconds + tail) * RATE)
    t = np.arange(n) / RATE - lead
    x = np.clip(t / seconds, 0, 1)
    rough = min(1.0, bird.rough + harsh * 0.6)
    # The pitch: up within three hundredths of a second, an arch, and down as the breath ends.
    f0 = bird.pitch * pitch * (1 - 0.24 * np.exp(-np.maximum(t, 0) / 0.016)) * (1 + bird.arch * (1 - (2 * x - 0.9) ** 2)) * (1 - 0.2 * smooth((x - 0.72) / 0.28))
    f0 = f0 * (1 + (0.004 + 0.022 * rough) * slow(rng, n, 160) + 0.006 * slow(rng, n, 14))
    turn = TAU * np.cumsum(f0) / RATE
    gape = smooth((t + 0.006) / 0.042) * (1 - 0.6 * smooth((x - 0.66) / 0.34))
    voice = np.zeros(n)
    count = int(min(11500, bird.top * 1.5) / f0.max())
    for k in range(1, count + 1):
        voice += through(bird, k * f0, gape) * np.sin(k * turn + rng.uniform(0, TAU))
    # Every other pulse weaker, and all of them uneven: that is the roughness.
    # It grows as the breath runs out.
    rough = rough * (0.75 + 0.8 * x ** 2)
    voice *= 1 + 0.75 * rough * np.sin(turn / 2 + rng.uniform(0, TAU)) + 0.5 * rough * np.clip(slow(rng, n, 210), -1.6, 1.6)
    voice /= np.sqrt((voice ** 2).mean())
    f = np.fft.rfftfreq(n, 1 / RATE)
    air = np.fft.irfft(through(bird, f, 0.9) * (1 + f / 5000) * np.exp(1j * rng.uniform(0, TAU, len(f))), n)
    air *= (0.35 + 0.65 * (0.5 + 0.5 * np.cos(turn)) ** 2) / air.std()
    loud = np.clip(t / 0.016, 0, 1) ** 0.7 * (1 - 0.35 * x) * (1 - smooth((t - seconds * 0.8) / (seconds * 0.2 + tail * 0.8)))
    loud *= 1 + 0.08 * slow(rng, n, 25)
    out = (voice + (bird.air + 0.4 * harsh) * air) * loud
    # The "k": the throat opens with a little burst.
    burst = band((n + 1) / RATE, 900, 5200, rng, 3)[:n] * np.exp(-np.maximum(t + 0.006, 0) / 0.007) * np.clip((t + 0.008) / 0.002, 0, 1)
    out = out + 0.5 * burst
    # Loud enough to press the air: a trace of clipping, which ties voice and noise together.
    out = np.tanh(0.55 * out)
    # Nothing below what a crow can sing.
    out = np.fft.irfft(np.fft.rfft(out) * smooth((f - 90) / 120), n)
    return faded(out) * strength


def faded(x: np.ndarray, into: float = 0.003, away: float = 0.015) -> np.ndarray:
    a, b = int(into * RATE), int(away * RATE)
    x = x.copy()
    x[:a] *= np.sin(np.linspace(0, np.pi / 2, a)) ** 2
    x[-b:] *= np.cos(np.linspace(0, np.pi / 2, b)) ** 2
    return x


def loudest(x: np.ndarray, window: float = 0.1) -> float:
    w = min(int(window * RATE), len(x))
    power = np.convolve(x ** 2, np.ones(w) / w, "valid")
    return float(np.sqrt(power.max()))


def level(x: np.ndarray, loud: float = LOUD) -> np.ndarray:
    x = x * loud / loudest(x)
    over = np.abs(x).max()
    return x if over <= PEAK else x * PEAK / over


def laid(parts: list[tuple[float, np.ndarray]], tail: float = 0.0) -> np.ndarray:
    """Sounds at their times, in seconds, one over another."""
    out = np.zeros(max(int(at * RATE) + len(x) for at, x in parts) + int(tail * RATE))
    for at, x in parts:
        out[int(at * RATE):int(at * RATE) + len(x)] += x
    return out


def near(x: np.ndarray) -> np.ndarray:
    """The open air close by: only the ground gives something back, at once and weakly."""
    out = np.pad(x, (int(0.01 * RATE), int(0.05 * RATE)))
    for late, share in ((0.0062, 0.16), (0.0131, -0.08), (0.0227, 0.05)):
        k = int(late * RATE)
        out[k:] += share * np.pad(x, (int(0.01 * RATE), int(0.05 * RATE)))[:-k]
    return faded(out)


# --- The calls ---------------------------------------------------------------------------------------------------------

def caw(n: int) -> np.ndarray:
    rng = np.random.default_rng([2601, n])
    return level(near(call(BIRDS[n], rng)))


# How many calls, by which bird, how long each against its own (the longer the row the shorter the calls), how long from one's
# beginning to the next, in seconds.
SERIES = ((3, 0, 1.08, 0.80), (4, 3, 0.95, 0.72), (5, 1, 0.86, 0.60), (3, 6, 1.15, 0.74), (4, 2, 0.92, 0.77))


def starts(n: int) -> list[float]:
    """When the calls of a series begin: not a clock, a little slower towards the end."""
    count, _, _, every = SERIES[n]
    rng = np.random.default_rng([2611, n])
    at, out = 0.0, []
    for k in range(count):
        out.append(at)
        at += every * (1 + 0.05 * k) * rng.uniform(0.95, 1.06)
    return out


def series(n: int) -> np.ndarray:
    count, who, length, _ = SERIES[n]
    rng = np.random.default_rng([2612, n])
    parts = []
    for k, at in enumerate(starts(n)):
        last = k == count - 1
        parts.append((at, call(BIRDS[who], rng, length * (1.12 if last else 1), (1.02 - 0.012 * k) * (0.97 if last else 1), 0.05 * k,
                               (0.86 if k == 0 else 1) * (0.9 if last else 1))))
    return level(near(laid(parts)))


def alarm(n: int) -> np.ndarray:
    """It has seen you, and goes: short and hoarse, one on the heels of the other, then thinning out."""
    rng = np.random.default_rng([2620, n])
    bird = BIRDS[(5, 7, 4)[n]]
    parts, at = [], 0.0
    count = (7, 6, 8)[n]
    for k in range(count):
        length = rng.uniform(0.38, 0.5) * (1 + 0.35 * (k / count) ** 2) * 0.38 / bird.length
        one = call(bird, rng, length, rng.uniform(1.06, 1.16) * (1 - 0.08 * k / count), 0.75, 1 - 0.45 * (k / count) ** 1.5)
        parts.append((at, one))
        at += len(one) / RATE + rng.uniform(0.02, 0.075) * (1 + 1.6 * k / count)
    return level(near(laid(parts)))


def rattle(n: int) -> np.ndarray:
    """In the throat with the bill nearly shut: clicks, some twenty a second, each ringing for a moment in the hollow of it."""
    rng = np.random.default_rng([2630, n])
    seconds, rate, bend = ((0.62, 23, 0.25), (0.95, 18, -0.3), (0.5, 27, 0.1))[n]
    size = int((seconds + 0.12) * RATE)
    out, at, k = np.zeros(size), 0.0, 0
    hollow = rng.uniform(0.94, 1.06)
    while at < seconds:
        x = at / seconds
        ring = np.arange(int(0.045 * RATE)) / RATE
        # The hollow opens a little on the way and closes again.
        tune = hollow * (0.9 + 0.22 * np.sin(np.pi * x)) * rng.uniform(0.985, 1.015)
        knock = np.zeros(len(ring))
        for hertz, by, loud in ((340, 0.012, 0.5), (980, 0.0065, 1), (1720, 0.0038, 0.7), (2850, 0.0022, 0.4), (4300, 0.0012, 0.2)):
            knock += loud * np.sin(TAU * hertz * tune * ring + rng.uniform(0, 0.6)) * np.exp(-ring / by)
        knock *= np.clip(ring / 0.0006, 0, 1)
        start = int(at * RATE)
        out[start:start + len(ring)] += knock[:size - start] * (0.55 + 0.45 * np.sin(np.pi * min(1, x + 0.2))) * rng.uniform(0.75, 1.1)
        at += 1 / (rate * (1 + bend * (x - 0.5) * 2)) * rng.uniform(0.94, 1.06)
        k += 1
    # A little voice under it.
    t = np.arange(size) / RATE
    hum = np.sin(TAU * np.cumsum(150 * (1 + 0.03 * slow(rng, size, 20))) / RATE)
    out += 0.07 * hum * np.sin(np.pi * np.clip(t / seconds, 0, 1)) ** 0.6
    out += 0.05 * band((size + 1) / RATE, 500, 3000, rng, 4)[:size] * np.sin(np.pi * np.clip(t / seconds, 0, 1))
    return level(near(out), LOUD * 0.62)


def wings(n: int) -> np.ndarray:
    """It takes off: big stiff feathers beat the air, the first strokes hard and close, then it is away."""
    rng = np.random.default_rng([2640, n])
    parts, at = [(0.0, np.zeros(8))], 0.0
    count = (6, 8, 5)[n]
    for k in range(count):
        s = 0.2
        t = np.arange(int(s * RATE)) / RATE
        hard = (1 - 0.72 * k / count) * rng.uniform(0.88, 1.08)
        # Down: a soft blow and the rush of air, whose top falls as the wing slows; the feathers' edges rustle in it.
        sweep = np.sin(np.pi * np.clip(t / 0.1, 0, 1)) ** 1.6
        flap = 1.0 * band(s, 90, 420, rng, 3) * sweep + 0.6 * band(s, 420, 1700, rng, 3) * sweep ** 1.5
        rustle = band(s, 1800, 7000, rng, 3) * np.sin(np.pi * np.clip((t - 0.018) / 0.07, 0, 1)) ** 2 * (1 + 0.8 * np.sin(TAU * rng.uniform(75, 110) * t))
        blow = np.sin(TAU * np.cumsum(62 + 55 * np.exp(-t / 0.02)) / RATE) * fall(s, 0.09, attack=0.006)
        parts.append((at, faded(hard * (flap + 0.34 * rustle + 1.1 * blow))))
        # Up again: only a flick.
        up = band(s, 700, 4200, rng, 4) * np.sin(np.pi * np.clip((t - 0.01) / 0.055, 0, 1)) ** 2
        parts.append((at + 0.105, faded(0.3 * hard * up)))
        at += (0.172 + 0.011 * k) * rng.uniform(0.96, 1.05)
    return level(faded(laid(parts), 0.004, 0.03), LOUD * 0.7)


def peck(n: int) -> np.ndarray:
    """The bill, horn on something hard: one knock or two or three."""
    rng = np.random.default_rng([2650, n])
    parts, at = [], 0.0
    for k in range((1, 2, 3, 2)[n]):
        s = 0.09
        body = rng.uniform(0.92, 1.08)
        x = sum(loud * np.sin(TAU * hertz * body * np.arange(int(s * RATE)) / RATE + rng.uniform(0, 1)) * fall(s, by, attack=0.0004)
                for hertz, by, loud in ((410, 0.05, 0.55), (1130, 0.032, 0.7), (2240, 0.02, 0.8), (3900, 0.011, 0.45)))
        x = x + 0.7 * band(s, 1500, 8000, rng, 2) * fall(s, 0.006, attack=0.0003)
        parts.append((at, faded(x * rng.uniform(0.7, 1), 0.0008)))
        at += rng.uniform(0.13, 0.24)
    return level(np.pad(laid(parts), (int(0.01 * RATE), int(0.02 * RATE))), LOUD * 0.4)


# --- The flock ---------------------------------------------------------------------------------------------------------

FLOCK = ((8.5, 15), (10.5, 20), (7.5, 11), (11.5, 24), (9.5, 17), (12.0, 21))      # seconds, birds


def valley(rng: np.random.Generator) -> np.ndarray:
    """What an empty town between hills gives back of a clap: a few walls and slopes, each soft and dull, then a long fading."""
    n = int(2.6 * RATE)
    t = np.arange(n) / RATE
    out = 0.05 * rng.standard_normal(n) * np.exp(-6.9 * t / 2.2) * smooth((t - 0.05) / 0.25)
    for late, share in ((0.19, 0.4), (0.34, 0.3), (0.61, 0.34), (0.97, 0.2), (1.42, 0.12)):
        late *= rng.uniform(0.9, 1.12)
        spread = 0.006 + 0.02 * late        # the farther the slope, the more its echo is smeared
        out += share * rng.standard_normal(n) * np.exp(-((t - late) / spread) ** 2) * (0.03 / np.sqrt(spread))
    f = np.fft.rfftfreq(n, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(out) / (1 + (f / 1700) ** 2), n)


def far_off(x: np.ndarray, metres: float) -> np.ndarray:
    """What is left of a call so far away: weaker, and the air has taken its top (some 8 dB a hundred metres at 4 kHz)."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    lost = 0.08 * metres * (f / 4000) ** 1.6
    return np.fft.irfft(np.fft.rfft(x) * 10 ** (-lost / 20), len(x)) * 100 / metres


def flock(n: int) -> np.ndarray:
    """Many at once, high up and far: two or three rows of calls run through it, others answer them or call when they like."""
    rng = np.random.default_rng([2670, n])
    seconds, birds = FLOCK[n]
    size = int(seconds * RATE)
    dry = np.zeros(size)
    ends = seconds - 2.3
    for b in range(birds):
        like = BIRDS[rng.integers(len(BIRDS))]
        bird = replace(like, pitch=like.pitch * rng.uniform(0.92, 1.1), length=like.length * rng.uniform(0.85, 1.15))
        metres = rng.uniform(110, 290)
        at = rng.uniform(0.0, ends - 0.4)
        count = rng.choice([1, 2, 3, 4, 5], p=[0.22, 0.2, 0.3, 0.18, 0.1])
        every = rng.uniform(0.55, 0.95)
        harsh = rng.choice([0, 0.15, 0.6], p=[0.6, 0.25, 0.15])
        for k in range(count):
            if at > ends:
                break
            one = far_off(call(bird, rng, 1.05 - 0.05 * count, 1 - 0.01 * k, harsh), metres)
            start = int(at * RATE)
            dry[start:start + len(one)] += one[:size - start]
            at += every * rng.uniform(0.92, 1.1)
    room = valley(rng)
    m = size + len(room)
    wet = np.fft.irfft(np.fft.rfft(dry, m) * np.fft.rfft(room, m), m)[:size]
    out = dry + wet * np.sqrt((dry ** 2).mean() / (wet ** 2).mean())
    t = np.arange(size) / RATE
    # It comes and goes softly, so that one can run into the next.
    out *= smooth(t / 0.7) * (1 - smooth((t - (seconds - 1.6)) / 1.55))
    f = np.fft.rfftfreq(size, 1 / RATE)
    out = np.fft.irfft(np.fft.rfft(out) * (f > 180), size)
    out *= LOUD * 0.42 / np.sqrt((out[int(RATE):-int(2 * RATE)] ** 2).mean())
    over = np.abs(out).max()
    return faded(np.tanh(out / 0.7) * 0.7 if over > 0.5 else out, 0.02, 0.05)


KINDS = {"caw": (caw, 8), "series": (series, len(SERIES)), "rattle": (rattle, 3), "alarm": (alarm, 3), "wings": (wings, 3), "peck": (peck, 4), "flock": (flock, len(FLOCK))}


def sounds() -> dict[str, np.ndarray]:
    return {f"{name}_{n + 1}": make(n) for name, (make, files) in KINDS.items() for n in range(files)}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-mobs' sounds/crow; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_mobs/sounds/crow" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
