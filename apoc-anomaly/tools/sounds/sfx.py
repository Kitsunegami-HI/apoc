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


SOUNDS = {
    "crusher/hum": crusher_hum,
    "crusher/goes_off": crusher_goes_off,
    "crusher/returns": crusher_returns,
    "calling_ring/toll": calling_ring_toll,
    "thunder_core/strike": thunder_core_strike,
    "thunder_core/shock": thunder_core_shock,
    "seeking_cone/chime": seeking_cone_chime,
    "sealing_case/open": sealing_case_open,
    "sealing_case/close": sealing_case_close,
}
LOOPS = {"crusher/hum"}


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
