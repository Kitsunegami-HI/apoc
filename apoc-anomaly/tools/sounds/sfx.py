"""Makes apoc-anomaly's sounds out of nothing but sums: no samples, nothing downloaded.

Each sound is a function here, listed in SOUNDS under the name its file has (``crusher/hum`` -> ``sounds/crusher/hum.ogg``).
One that loops is LOOPS as well: it must go on from its end to its start without a break, which ``check`` looks at.

    python sfx.py render             into build/anomaly_sounds, to be listened to
    python sfx.py check              length, level and loops of those in the mod
    python sfx.py install [name..]   into the mod's assets (all, or those that start with a name)
"""

import argparse
from pathlib import Path

import numpy as np
import scipy.signal as sig
import soundfile as sf

MODULE = Path(__file__).resolve().parents[2]
ASSETS = MODULE / "src/main/resources/assets/apoc_anomaly/sounds"
OUTPUT = MODULE / "build/anomaly_sounds"
FS = 48000
TAU = 2 * np.pi


# ---- What sounds are made of.

def clock(seconds):
    return np.arange(int(FS * seconds)) / FS


def band(x, lo=0, hi=0, order=2):
    """What of x lies between lo and hi, in Hz; either may be 0 for no end."""
    spec, mode = ([lo, hi], "bandpass") if lo and hi else ((lo, "highpass") if lo else (hi, "lowpass"))
    return sig.sosfiltfilt(sig.butter(order, spec, mode, fs=FS, output="sos"), x)


def noise(rng, n, lo=0, hi=0):
    x = rng.standard_normal(n)
    if lo or hi:
        x = band(x, lo, hi)
    return x / np.sqrt(np.mean(x * x))


def loop_noise(rng, n, lo, hi):
    """Noise that goes round: made of whole waves only."""
    f = np.fft.rfftfreq(n, 1 / FS)
    within = 1 / (1 + (lo / np.maximum(f, 1)) ** 6) / (1 + (f / hi) ** 6)
    x = np.fft.irfft(within * np.exp(1j * rng.uniform(0, TAU, len(f))), n)
    return x / np.sqrt(np.mean(x * x))


def whole(hz, seconds):
    """The pitch nearest hz that has a whole number of waves in seconds: what loops must be made of."""
    return max(1, round(hz * seconds)) / seconds


def finish(x, loud, fade=0.02, loops=False):
    """Its highest point at loud (0-1), softly held under it, and no click at either end."""
    x = np.tanh(x / np.max(np.abs(x)) * 1.2)
    if not loops:
        n = int(FS * fade)
        x[:32] *= np.linspace(0, 1, 32)
        x[-n:] *= np.linspace(1, 0, n) ** 2
    return x / np.max(np.abs(x)) * loud


# ---- The death zone.

def crusher_hum():
    """Low beating, as of a great weight held up; stones grind on each other in it now and then."""
    rng, seconds = np.random.default_rng(41), 8
    t = clock(seconds)
    y = np.zeros_like(t)
    for hz, a in ((46, 1.0), (48.6, 0.9), (92.5, 0.55), (97, 0.5), (139, 0.3), (145.5, 0.26), (233, 0.09), (291, 0.06)):
        slow = 1 + 0.35 * np.sin(TAU * whole(rng.uniform(0.2, 0.9), seconds) * t + rng.uniform(0, TAU))
        y += a * slow * np.sin(TAU * whole(hz, seconds) * t + rng.uniform(0, TAU))
    y += 0.5 * loop_noise(rng, len(t), 60, 220) * (0.6 + 0.4 * np.sin(TAU * whole(0.5, seconds) * t))
    grind = loop_noise(rng, len(t), 500, 2600)
    when = np.clip(loop_noise(rng, len(t), 0.4, 3.5) - 0.9, 0, 2)
    y += 0.42 * grind * when * (0.5 + 0.5 * np.sign(loop_noise(rng, len(t), 18, 60)))
    return finish(y, 0.6, loops=True)


def crusher_goes_off():
    """Air and stones rush in for 0.6 seconds (its 12 ticks), then all of it closes with a crunch."""
    rng = np.random.default_rng(7)
    t = clock(2.1)
    close = 0.6
    rush = np.clip(t / close, 0, 1) ** 3 * (t < close)
    y = 0.8 * noise(rng, len(t), 180, 1400) * rush
    y += 0.7 * noise(rng, len(t), 1400, 6000) * rush ** 2
    y += 0.9 * np.sin(TAU * np.cumsum(50 + 190 * np.clip(t / close, 0, 1) ** 4) / FS) * rush
    after = np.clip(t - close, 0, None)
    on = t >= close
    y += 2.6 * np.sin(TAU * (38 * after + 52 * 0.035 * (1 - np.exp(-after / 0.035)))) * np.exp(-after / 0.24) * on
    y += 1.5 * noise(rng, len(t), 90, 700) * np.exp(-after / 0.07) * on
    y += 1.1 * noise(rng, len(t), 1200, 7000) * np.exp(-after / 0.018) * on
    # What breaks: many small cracks, thick at first and then few.
    for _ in range(46):
        at = close + rng.exponential(0.11)
        i = int(at * FS)
        n = int(FS * rng.uniform(0.004, 0.022))
        if i + n >= len(t):
            continue
        ring = np.sin(TAU * rng.uniform(420, 2600) * np.arange(n) / FS + rng.uniform(0, TAU))
        y[i:i + n] += rng.uniform(0.3, 1.2) * (0.6 * ring + 0.7 * rng.standard_normal(n)) * np.exp(-np.arange(n) / n * 5)
    # And bits of it come down.
    y += 0.12 * noise(rng, len(t), 700, 4000) * np.exp(-np.clip(after - 0.25, 0, None) / 0.4) * (after > 0.25) * (rng.standard_normal(len(t)) > 0.6)
    return finish(y, 0.92, fade=0.25)


def crusher_returns():
    """A breath drawn slowly, the hum coming up under it."""
    rng = np.random.default_rng(12)
    t = clock(2.4)
    up = np.sin(np.pi / 2 * np.clip(t / 1.9, 0, 1)) ** 3 * np.clip((2.4 - t) / 0.5, 0, 1)
    y = 0.5 * noise(rng, len(t), 200, 900) * up ** 2
    for hz, a in ((46, 1), (48.6, 0.9), (92.5, 0.6), (139, 0.35)):
        y += a * np.sin(TAU * hz * t) * up
    return finish(y, 0.5, fade=0.3)


# ---- The inverted column.

def inverted_column_hum():
    """Air drawn upwards, and a chord under it that always rises and never gets any higher: each voice of it is an octave up
    after the eight seconds, where the next one was at first, and those at either end are not heard."""
    rng, seconds = np.random.default_rng(23), 8
    t = clock(seconds)
    y = np.zeros_like(t)
    for start, loud in ((41.0, 1.0), (61.6, 0.7)):
        phase = rng.uniform(0, TAU)
        for octave in range(6):
            hz = start * 2 ** (octave + t / seconds)
            y += loud * np.exp(-0.5 * ((np.log2(hz) - np.log2(230)) / 0.95) ** 2) * np.sin(phase + TAU * start * 2 ** octave * seconds / np.log(2) * (2 ** (t / seconds) - 1))
            # The next takes over from where this one ends.
            phase += TAU * start * 2 ** octave * seconds / np.log(2)
    bands = ((160, 320), (320, 640), (640, 1300), (1300, 2600), (2600, 5200))
    for i, (lo, hi) in enumerate(bands):
        swell = np.clip(np.cos(TAU * (2 * t / seconds - i / len(bands))), 0, 1) ** 1.5
        y += 0.62 * 0.72 ** i * loop_noise(rng, len(t), lo, hi) * (0.22 + swell)
    return finish(y, 0.5, loops=True)


# ---- The slow bubble.

def slow_bubble_hum():
    """Drops that fall on water, drawn out to a second or two each, over a drone that hardly moves."""
    rng, seconds = np.random.default_rng(58), 10
    t = clock(seconds)
    y = np.zeros_like(t)
    for hz, a in ((58, 1.0), (87.3, 0.55), (116.4, 0.5), (174.8, 0.2), (233.4, 0.12)):
        slow = 1 + 0.5 * np.sin(TAU * whole(rng.uniform(0.1, 0.3), seconds) * t + rng.uniform(0, TAU))
        y += 0.5 * a * slow * np.sin(TAU * whole(hz, seconds) * t + rng.uniform(0, TAU))
    y += 0.22 * loop_noise(rng, len(t), 90, 420) * (0.6 + 0.4 * np.sin(TAU * whole(0.2, seconds) * t))
    for i in range(9):
        n = int(FS * rng.uniform(1.6, 2.6))
        s = np.arange(n) / n
        hz = rng.uniform(250, 520) * (1 + 0.75 * s ** 2)
        drop = np.sin(TAU * np.cumsum(hz) / FS) + 0.3 * np.sin(TAU * np.cumsum(hz * 2.01) / FS)
        drop *= np.clip(s / 0.06, 0, 1) ** 2 * np.exp(-4.2 * s) * np.clip((1 - s) / 0.2, 0, 1)
        # Round the end and on from the start.
        at = (int((i + rng.uniform(0, 0.8)) / 9 * len(t)) + np.arange(n)) % len(t)
        y[at] += rng.uniform(0.7, 1.3) * drop
    return finish(y, 0.5, loops=True)
def struck(t, partials, rng):
    """What rings after a blow: (Hz, how loud, how long it lasts in s) each, all of them setting off together."""
    y = np.zeros_like(t)
    for hz, a, lasts in partials:
        y += a * np.sin(TAU * hz * t + rng.uniform(0, 0.6)) * np.exp(-t / lasts)
    return y * np.clip(t / 0.0015, 0, 1)


def calling_ring_toll():
    """A bead against a bronze ring. A ring's tones are no bell's: 1, 2.8, 5.4 and 8.8 times the lowest; each is two a little apart, so it wavers as it dies away."""
    rng = np.random.default_rng(21)
    t = clock(3.6)
    low, each = 294, []
    for times, a, lasts in ((1, 1, 1.5), (2.83, 0.75, 0.95), (5.42, 0.4, 0.45), (8.77, 0.22, 0.2)):
        each += [(low * times, a, lasts), (low * times * 1.0045 + 0.7, 0.7 * a, lasts * 0.9)]
    y = struck(t, each, rng)
    y += 0.5 * noise(rng, len(t), 1800, 7000) * np.exp(-t / 0.006)
    return finish(y * np.clip((3.6 - t) / 0.8, 0, 1), 0.85, fade=0.01)


def arc(rng, t, rate, lasts):
    """An electric arc: a crackle that comes and goes `rate` times a second, dying away over `lasts`."""
    phase = np.cumsum(rate * (1 + 0.25 * band(rng.standard_normal(len(t)), 0, 18) * 40)) / FS
    teeth = np.clip(1 - (phase % 1) * 3.2, 0, 1)
    return (0.8 * noise(rng, len(t), 900, 9000) + 0.5 * noise(rng, len(t), 250, 1200)) * teeth * np.exp(-t / lasts)


def thunder_core_strike():
    """A crack like a whip's, the arc buzzing after it and a low thump under both."""
    rng = np.random.default_rng(31)
    t = clock(0.95)
    y = 2.2 * noise(rng, len(t), 1200, 12000) * np.exp(-t / 0.012) + 1.1 * arc(rng, t, 96, 0.16)
    y += 1.3 * np.sin(TAU * np.cumsum(48 + 90 * np.exp(-t / 0.04)) / FS) * np.exp(-t / 0.13)
    # It leaps over once more.
    late = np.clip(t - 0.21, 0, None)
    y += 0.8 * noise(rng, len(t), 1600, 10000) * np.exp(-late / 0.01) * (t > 0.21)
    # A breath before it: the ogg smears so hard a start a little forwards, and that is not to be cut off.
    return finish(np.concatenate([np.zeros(FS // 50), y]), 0.9, fade=0.004)


def thunder_core_shock():
    """The same core getting at its own holder: no crack, only a wet, short buzz."""
    rng = np.random.default_rng(32)
    t = clock(0.55)
    y = arc(rng, t, 118, 0.14) + 0.45 * noise(rng, len(t), 900, 6000) * np.exp(-t / 0.01)
    y += 0.35 * sig.square(TAU * 100 * t, 0.3) * np.exp(-t / 0.12)
    return finish(np.concatenate([np.zeros(FS // 50), band(y, 120, 9000)]), 0.7, fade=0.004)


def seeking_cone_chime():
    """Glass touched twice, high and clear, the second a fourth above the first."""
    rng = np.random.default_rng(41)
    t = clock(1.9)
    y = np.zeros_like(t)
    for at, hz, a in ((0, 1180, 0.8), (0.17, 1573, 1)):
        after = np.clip(t - at, 0, None)
        y += a * (t >= at) * struck(after, ((hz, 1, 0.5), (hz * 1.004, 0.6, 0.45), (hz * 2.76, 0.3, 0.16), (hz * 5.4, 0.12, 0.05)), rng)
    return finish(y * np.clip((1.9 - t) / 0.5, 0, 1), 0.7, fade=0.005)


def latch(rng, t, at, low):
    """A steel latch falling to."""
    after = np.clip(t - at, 0, None)
    ring = struck(after, ((low, 0.8, 0.03), (low * 2.3, 0.5, 0.02), (low * 4.1, 0.3, 0.012)), rng)
    return (t >= at) * (ring + 0.5 * noise(rng, len(t), 1500, 8000) * np.exp(-after / 0.004))


def sealing_case_open():
    """Two latches, and air let in."""
    rng = np.random.default_rng(51)
    t = clock(0.75)
    y = latch(rng, t, 0.005, 620) + 0.8 * latch(rng, t, 0.075, 700)
    late = np.clip(t - 0.1, 0, None)
    y += 0.22 * noise(rng, len(t), 1200, 6500) * (t > 0.1) * np.clip(late / 0.03, 0, 1) * np.exp(-late / 0.14)
    return finish(y, 0.55, fade=0.004)


def sealing_case_close():
    """The lid down on its lining, then the latches."""
    rng = np.random.default_rng(52)
    t = clock(0.6)
    y = 1.4 * np.sin(TAU * np.cumsum(95 + 70 * np.exp(-t / 0.02)) / FS) * np.exp(-t / 0.05) * np.clip(t / 0.002, 0, 1)
    y += 0.4 * noise(rng, len(t), 200, 1500) * np.exp(-t / 0.02) + latch(rng, t, 0.12, 560) + 0.8 * latch(rng, t, 0.19, 640)
    return finish(y, 0.6, fade=0.004)
# ---- The black clouds: one is a breath, the other a torn wire.

def black_cloud_hum():
    """Air going round, slowly and evenly, over two soft notes a fifth apart: hardly there."""
    rng, seconds = np.random.default_rng(83), 8
    t = clock(seconds)
    turn = 0.5 + 0.5 * np.sin(TAU * whole(0.25, seconds) * t)
    y = 0.55 * loop_noise(rng, len(t), 140, 420) * (0.55 + 0.45 * turn)
    y += 0.22 * loop_noise(rng, len(t), 500, 1300) * (0.3 + 0.7 * turn) ** 2
    for hz, a in ((73, 0.5), (73.4, 0.42), (110, 0.34), (110.5, 0.28), (220, 0.07)):
        y += a * np.sin(TAU * whole(hz, seconds) * t + rng.uniform(0, TAU))
    return finish(y, 0.34, loops=True)


def black_cloud_goes_off():
    """A long breath in, a soft stop, and the same breath let out further off."""
    rng = np.random.default_rng(29)
    t = clock(1.5)
    shut = 0.42
    into = np.clip(t / shut, 0, 1) ** 2.4 * (t < shut)
    after = np.clip(t - shut, 0, None)
    out = np.exp(-after / 0.3) * (1 - np.exp(-after / 0.03)) * (t >= shut)
    y = 0.8 * noise(rng, len(t), 160, 800) * into + 0.35 * noise(rng, len(t), 800, 2600) * into ** 2
    y += 0.7 * np.sin(TAU * np.cumsum(150 - 80 * np.clip(t / shut, 0, 1)) / FS) * into
    y += 1.3 * np.sin(TAU * (52 * after + 1.6 * (1 - np.exp(-after / 0.04)))) * np.exp(-after / 0.16) * (t >= shut)
    y += 0.45 * noise(rng, len(t), 120, 520) * out
    return finish(y, 0.6, fade=0.3)


def scraps(rng, t, times, into, lo=900, hi=5200, longest=0.03, loops=False):
    """Adds short torn bits of noise to ``into`` at ``times``, each at a pitch of its own."""
    for at in times:
        n = int(FS * rng.uniform(0.003, longest))
        i = int(at * FS)
        if not loops and i + n >= len(t):
            continue
        k = np.arange(n) / FS
        bit = (0.55 * np.sign(np.sin(TAU * rng.uniform(70, 420) * k)) * rng.standard_normal(n) + 0.28 * np.sin(TAU * rng.uniform(lo, hi) * k)) * np.sin(np.pi * np.arange(n) / n) ** 0.5
        into[(i + np.arange(n)) % len(t)] += rng.uniform(0.3, 1.1) * bit


def torn_cloud_hum():
    """A buzz that will not hold: it breaks off, comes back at another pitch, and spits."""
    rng, seconds = np.random.default_rng(66), 7
    t = clock(seconds)
    y = np.zeros_like(t)
    wander = np.cumsum(loop_noise(rng, len(t), 0.3, 2.2))
    wander -= np.linspace(0, wander[-1], len(t))
    wander /= np.max(np.abs(wander))
    for hz, a in ((58, 0.8), (87, 0.6), (131, 0.42), (197, 0.25)):
        phase = TAU * whole(hz, seconds) * t + 9 * wander
        y += a * np.tanh(3 * np.sin(phase))
    broken = np.clip(1.5 * loop_noise(rng, len(t), 1.2, 9) + 0.55, 0, 1)
    y *= 0.12 + 0.88 * broken
    y += 0.85 * loop_noise(rng, len(t), 1500, 6500) * np.clip(loop_noise(rng, len(t), 2, 14) - 0.7, 0, 2)
    y += 0.4 * loop_noise(rng, len(t), 90, 500)
    scraps(rng, t, rng.uniform(0, seconds, 150), y, loops=True)
    return finish(band(np.tile(y, 3), 45, 9000)[len(t):2 * len(t)], 0.55, loops=True)


def torn_cloud_goes_off():
    """It tears from end to end, and what is left of it goes in all directions."""
    rng = np.random.default_rng(19)
    t = clock(1.7)
    rip = np.clip(t / 0.28, 0, 1) ** 1.5 * np.exp(-np.clip(t - 0.28, 0, None) / 0.11)
    grain = 0.35 + 0.65 * (np.sin(TAU * np.cumsum(38 + 260 * np.clip(t / 0.3, 0, 1) ** 2) / FS) > 0.1)
    y = 1.5 * noise(rng, len(t), 500, 7500) * rip * grain
    y += 0.9 * noise(rng, len(t), 120, 700) * rip
    after = np.clip(t - 0.3, 0, None)
    y += 1.6 * np.sin(TAU * (44 * after + 2.4 * (1 - np.exp(-after / 0.05)))) * np.exp(-after / 0.2) * (t >= 0.3)
    scraps(rng, t, 0.3 + rng.exponential(0.3, 90), y, longest=0.05)
    return finish(y, 0.88, fade=0.3)


def torn_cloud_returns():
    """Scraps, few and then many, and the buzz takes hold under them."""
    rng = np.random.default_rng(54)
    t = clock(2.6)
    up = np.sin(np.pi / 2 * np.clip(t / 2.2, 0, 1)) ** 3 * np.clip((2.6 - t) / 0.35, 0, 1)
    y = np.zeros_like(t)
    for hz, a in ((58, 0.8), (87, 0.55), (131, 0.35)):
        y += a * np.tanh(3 * np.sin(TAU * hz * t)) * up
    y *= np.clip(noise(rng, len(t), 1.5, 10) * 1.2 + 0.7, 0, 1)
    y += 0.4 * noise(rng, len(t), 700, 5000) * up ** 2
    scraps(rng, t, 2.3 * np.sqrt(rng.uniform(0, 1, 80)), y, longest=0.04)
    return finish(y, 0.5, fade=0.3)


def torn_cloud_lets_go():
    """Spat out: a dull clap, and shreds that fizzle."""
    rng = np.random.default_rng(37)
    t = clock(1.2)
    y = 1.6 * np.sin(TAU * (64 * t + 2.2 * (1 - np.exp(-t / 0.03)))) * np.exp(-t / 0.12)
    y += 1.0 * noise(rng, len(t), 200, 2400) * np.exp(-t / 0.05)
    y += 0.4 * noise(rng, len(t), 1500, 6000) * np.exp(-t / 0.22) * (0.4 + 0.6 * (noise(rng, len(t), 20, 90) > 0.2))
    scraps(rng, t, 0.05 + rng.exponential(0.22, 40), y)
    return finish(y * (1 - np.exp(-t / 0.004)), 0.7, fade=0.25)
# ---- Ball lightning.

def snaps(rng, x, when, loud, low=1500, high=9000):
    """Adds to x a small electric snap at each of the times in when, in seconds, as loud as loud says; round its end if it runs over."""
    for at, a in zip(when, loud):
        n = int(FS * rng.uniform(0.002, 0.014))
        t = np.arange(n) / FS
        snap = rng.standard_normal(n) * np.exp(-t / (n / FS) * 6) + 0.6 * np.sin(TAU * rng.uniform(low, high) * t) * np.exp(-t / 0.0015)
        i = np.arange(int(at * FS), int(at * FS) + n) % len(x)
        x[i] += a * snap


def ball_lightning_hum():
    """The hum of a mains transformer, uneven, and snaps over it: singly, and now and then a run of them."""
    rng, seconds = np.random.default_rng(63), 7
    t = clock(seconds)
    y = np.zeros_like(t)
    uneven = 1 + 0.45 * loop_noise(rng, len(t), 0.5, 6)
    for k, a in ((1, 0.5), (2, 1.0), (3, 0.35), (4, 0.6), (6, 0.34), (8, 0.22), (10, 0.15), (14, 0.09)):
        y += 0.2 * a * uneven * np.sin(TAU * whole(50.4, seconds) * k * t + rng.uniform(0, TAU))
    # What air sounds like with too much in it: a hiss that comes and goes with the hum.
    y += 0.09 * loop_noise(rng, len(t), 2600, 9500) * (0.55 + 0.45 * np.sin(TAU * whole(50.4, seconds) * 2 * t)) * np.clip(uneven, 0, 2)
    crackle = np.zeros_like(t)
    singly = np.cumsum(rng.exponential(0.055, 400))
    singly = singly[singly < seconds]
    snaps(rng, crackle, singly, rng.uniform(0.15, 1, len(singly)) ** 2)
    for start in (0.7, 2.2, 3.1, 4.9, 6.2):
        run = start + np.cumsum(rng.exponential(0.011, rng.integers(9, 26)))
        snaps(rng, crackle, run, rng.uniform(0.4, 1.3, len(run)))
    y += 0.5 * crackle
    return finish(y, 0.6, loops=True)


def ball_lightning_goes_off():
    """The crack of a bolt right there, torn a little, and its thunder going off round the walls."""
    rng = np.random.default_rng(17)
    t = clock(3.0)
    y = np.zeros_like(t)
    # Not one crack but a few hard on each other, as each length of the bolt is as far off as it is.
    for at, a, long in ((0.0, 1.0, 0.012), (0.017, 0.7, 0.02), (0.048, 0.85, 0.016), (0.081, 0.5, 0.03), (0.13, 0.35, 0.03)):
        on = t >= at
        y += 3.2 * a * noise(rng, len(t), 500, 14000) * np.exp(-np.clip(t - at, 0, None) / long) * on
        y += 2.4 * a * np.sin(TAU * (70 * (t - at) + 5 * (1 - np.exp(-np.clip(t - at, 0, None) / 0.03)))) * np.exp(-np.clip(t - at, 0, None) / 0.09) * on
    tear = np.exp(-t / 0.16) * (0.5 + 0.5 * np.sign(noise(rng, len(t), 30, 160)))
    y += 1.2 * noise(rng, len(t), 900, 7000) * tear
    rolls = np.exp(-t / 0.75) * (0.6 + 0.4 * np.clip(noise(rng, len(t), 1.5, 7), -1.4, 2)) * np.clip(t / 0.05, 0, 1)
    y += 1.3 * noise(rng, len(t), 35, 190) * rolls
    y += 0.4 * noise(rng, len(t), 190, 900) * rolls * np.exp(-t / 0.5)
    late = np.sort(rng.exponential(0.35, 70))
    late = late[(late > 0.05) & (late < 2)]
    fizz = np.zeros_like(t)
    snaps(rng, fizz, late, 0.9 * np.exp(-late / 0.6))
    return finish(y + fizz, 0.95, fade=0.5)


def ball_lightning_returns():
    """Snaps, few and then many, running together into the hum."""
    rng = np.random.default_rng(29)
    t = clock(2.6)
    y = np.zeros_like(t)
    up = np.clip(t / 2.0, 0, 1) ** 2 * np.clip((2.6 - t) / 0.55, 0, 1)
    # As many by any time as its square.
    when = np.sqrt(np.sort(rng.uniform(0, 1, 230))) * 2.15
    snaps(rng, y, when, 0.25 + 0.75 * (when / 2.15) ** 2 * rng.uniform(0.3, 1, len(when)))
    for k, a in ((1, 0.4), (2, 1.0), (4, 0.6), (6, 0.35), (8, 0.2)):
        y += 0.35 * a * up * np.sin(TAU * k * np.cumsum(34 + 16.4 * np.clip(t / 2.0, 0, 1)) / FS)
    y += 0.12 * noise(rng, len(t), 2600, 9500) * up
    return finish(y, 0.6, fade=0.3)


# ---- The echo.

def echo_again():
    """A breath in a great hall and a soft knock at the end of it: something is heard again. What it was is played beside it."""
    rng = np.random.default_rng(5)
    t = clock(2.2)
    at = 0.12
    swell = np.where(t < at, (t / at) ** 2, np.exp(-np.clip(t - at, 0, None) / 0.38))
    y = 0.6 * noise(rng, len(t), 160, 620) * swell
    y += 0.16 * noise(rng, len(t), 620, 1900) * swell ** 2
    after = np.clip(t - at, 0, None)
    y += 1.4 * np.sin(TAU * (62 * after + 1.6 * (1 - np.exp(-after / 0.04)))) * np.exp(-after / 0.16) * (t >= at)
    # The hall: the same again and again from its walls, duller each time.
    wet = np.zeros_like(y)
    for i, back in enumerate((0.083, 0.131, 0.197, 0.283, 0.389, 0.521, 0.68)):
        n = int(back * FS)
        wet[n:] += 0.62 ** i * band(y, hi=900 - 90 * i)[:-n]
    return finish(y + 0.8 * wet, 0.5, fade=0.5)


SOUNDS = {
    "crusher/hum": crusher_hum,
    "crusher/goes_off": crusher_goes_off,
    "crusher/returns": crusher_returns,
    "inverted_column/hum": inverted_column_hum,
    "slow_bubble/hum": slow_bubble_hum,
}
LOOPS = {"crusher/hum", "inverted_column/hum", "slow_bubble/hum"}
    "calling_ring/toll": calling_ring_toll,
    "thunder_core/strike": thunder_core_strike,
    "thunder_core/shock": thunder_core_shock,
    "seeking_cone/chime": seeking_cone_chime,
    "sealing_case/open": sealing_case_open,
    "sealing_case/close": sealing_case_close,
    "black_cloud/hum": black_cloud_hum,
    "black_cloud/goes_off": black_cloud_goes_off,
    "torn_cloud/hum": torn_cloud_hum,
    "torn_cloud/goes_off": torn_cloud_goes_off,
    "torn_cloud/returns": torn_cloud_returns,
    "torn_cloud/lets_go": torn_cloud_lets_go,
}
LOOPS = {"crusher/hum", "black_cloud/hum", "torn_cloud/hum"}
    "ball_lightning/hum": ball_lightning_hum,
    "ball_lightning/goes_off": ball_lightning_goes_off,
    "ball_lightning/returns": ball_lightning_returns,
    "echo/again": echo_again,
}
LOOPS = {"crusher/hum", "ball_lightning/hum"}


def write(directory, names):
    for name in names:
        path = directory / f"{name}.ogg"
        path.parent.mkdir(parents=True, exist_ok=True)
        sf.write(path, SOUNDS[name](), FS, subtype="VORBIS", compression_level=0.7)
        print(path)


def check():
    for name in SOUNDS:
        x, fs = sf.read(ASSETS / f"{name}.ogg")
        # Mono, or the game does not place it.
        assert fs == FS and x.ndim == 1, name
        assert 0.2 < np.max(np.abs(x)) <= 1, (name, np.max(np.abs(x)))
        if name in LOOPS:
            step, usual = abs(x[0] - x[-1]), np.max(np.abs(np.diff(x)))
            assert step <= 2 * usual, (name, "does not go round", step, usual)
        else:
            assert max(abs(x[0]), abs(x[-1])) < 0.02, (name, "ends in a click")
        print(f"{name}: {len(x) / fs:.2f} s, peak {np.max(np.abs(x)):.2f}, rms {np.sqrt(np.mean(x * x)):.3f}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("what", choices=("render", "check", "install"))
    parser.add_argument("names", nargs="*")
    args = parser.parse_args()
    chosen = [n for n in SOUNDS if not args.names or n.startswith(tuple(args.names))]
    if args.what == "check":
        check()
    else:
        write(OUTPUT if args.what == "render" else ASSETS, chosen)
