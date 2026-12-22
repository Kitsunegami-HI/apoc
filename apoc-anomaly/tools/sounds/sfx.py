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


SOUNDS = {
    "crusher/hum": crusher_hum,
    "crusher/goes_off": crusher_goes_off,
    "crusher/returns": crusher_returns,
    "black_cloud/hum": black_cloud_hum,
    "black_cloud/goes_off": black_cloud_goes_off,
    "torn_cloud/hum": torn_cloud_hum,
    "torn_cloud/goes_off": torn_cloud_goes_off,
    "torn_cloud/returns": torn_cloud_returns,
    "torn_cloud/lets_go": torn_cloud_lets_go,
}
LOOPS = {"crusher/hum", "black_cloud/hum", "torn_cloud/hum"}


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
