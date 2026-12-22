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


SOUNDS = {
    "crusher/hum": crusher_hum,
    "crusher/goes_off": crusher_goes_off,
    "crusher/returns": crusher_returns,
    "inverted_column/hum": inverted_column_hum,
    "slow_bubble/hum": slow_bubble_hum,
}
LOOPS = {"crusher/hum", "inverted_column/hum", "slow_bubble/hum"}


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
