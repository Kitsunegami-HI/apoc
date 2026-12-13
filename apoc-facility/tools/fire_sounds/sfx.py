"""Synthesize and check the two apoc_facility fire events without external samples."""

import argparse
import json
from pathlib import Path
import numpy as np
import soundfile as sf
import scipy.signal as s

MODULE = Path(__file__).resolve().parents[2]
ASSETS = MODULE / "src/main/resources/assets/apoc_facility"
OUTPUT = MODULE / "build/fire_sounds"
RATES = {"machine_gun": 8, "aa_turret": 10}
fs = 48000


def db(x):
    return 20 * np.log10(max(1.0e-10, x))


def rms(x):
    return np.mean(x * x) ** 0.5


def peak(x):
    return abs(x).max()


def filt(x, lo=0, hi=0, N=2):
    spec, mode = (
        ([lo, hi], "bandpass")
        if lo and hi
        else ((lo, "highpass") if lo else (hi, "lowpass"))
    )
    return s.sosfilt(s.butter(N, spec, mode, fs=fs, output="sos"), x)


def shift(x, ms):
    i = int(ms * fs * 0.001)
    return np.pad(x, (i, 0))[: len(x)]


def render(aa: bool, k: int):
    """Render one variation. Durations use seconds except for shift/scatter (ms)."""
    r = np.random.default_rng(20381 + k + 20 * aa)
    u = r.uniform

    def pick(a, b):
        return b if aa else a

    t = np.arange(int(fs * pick(0.71, 0.86))) / fs
    pi2 = 2 * np.pi

    def env(dt, rise=0.0001):
        return (1 - np.exp(-t / rise)) * np.exp(-t / dt)

    def noise(lo, hi):
        x = filt(r.standard_normal(len(t)), lo, hi)
        return x / rms(x)

    def scatter(ms, spread=0.06):
        return ms * u(1 - spread, 1 + spread)

    def body(hz, bend, glide, dt, phase=0):
        return np.sin(
            pi2 * (hz * t + bend * glide * (1 - np.exp(-t / glide))) + phase
        ) * env(dt, 0.00032)

    # Front edge and short compression wave
    speed = u(0.95, 1.06)
    x = t / (pick(0.00041, 0.00073) * speed)
    hit = (1 - x) * np.exp(-x) * 3.6
    hit += noise(pick(1750, 1100), pick(11200, 8500)) * env(0.0019) * 0.57
    hit += noise(480, 5000) * env(0.0048) * 0.50
    hit += noise(260, 2300) * env(0.009) * 0.46
    hit += shift(-hit, scatter(1.65 if aa else 0.96, 0.22)) * 0.43
    # Dense, short, irregular midrange
    bark = (
        noise(*pick((320, 1390), (195, 1020))) * env(pick(0.014, 0.023), 0.0007) * 0.46
    )
    bark += (
        noise(*pick((124, 514), (87, 368))) * env(pick(0.023, 0.029), 0.00055) * 0.52
    )
    bark += noise(730, 7200) * env(pick(0.016, 0.02), 0.0004) * pick(0.165, 0.115)
    bark += noise(2000, 10500) * env(0.006) * 0.125
    # Pressure and low harmonics
    weight = body(
        pick(87, 51) * speed, pick(123, 89), pick(0.006, 0.009), pick(0.026, 0.034)
    ) * pick(1.21, 1.54)
    weight += (
        body(pick(159, 101) * u(0.95, 1.04), 184, 0.0048, pick(0.019, 0.029), 0.5)
        * 0.67
    )
    weight += body(pick(280, 187) * u(0.94, 1.06), 306, 0.0028, 0.014, 0.8) * 0.4
    weight += noise(*pick((75, 145), (38, 94))) * env(pick(0.028, 0.038), 0.004) * 0.37

    # Enclosure impacts with a few lightly ringing modes
    def steel(freqs, duration):
        x = noise(800, 10400) * env(0.0014) * 0.9 + noise(400, 4000) * env(0.003) * 0.53
        for n, h in enumerate(freqs):
            x += (
                np.sin(t * pi2 * h * u(0.994, 1.007) + u(-1, 1))
                * env(duration * u(0.6, 1.45), 0.00019)
                * 0.36
                / (1 + n * 0.2)
            )
        return x

    if aa:
        iron = steel([247, 414, 794, 1042, 1681, 2893, 3445], 0.044)
        metal = shift(iron, scatter(6, 0.18)) * 0.44
        metal += shift(steel([314, 549, 921, 1629, 2466], 0.021), scatter(38)) * 0.32
        metal += shift(steel([417, 611, 1914, 3009], 0.016), scatter(67)) * 0.155
    else:
        iron = steel([512, 974, 1545, 2394, 4115, 5764], 0.016)
        metal = shift(iron, scatter(3.8, 0.12)) * 0.43
        metal += shift(steel([358, 705, 1314, 2941, 4193], 0.011), scatter(23)) * 0.32
        metal += shift(steel([627, 1102, 2310, 3713], 0.014), scatter(52, 0.09)) * 0.26
        metal += shift(-iron, scatter(57)) * 0.09
    weight *= pick(0.94, 1.38)
    rip = noise(670, 6800) * env(0.018, 0.0003) * pick(0.38, 0.26)
    rip += noise(267, 3100) * env(0.029, 0.001) * pick(0.36, 0.32)
    rip += noise(135, 821) * env(0.036, 0.002) * pick(0.24, 0.33)
    grit = noise(1240, 10200) * env(0.005) * 0.34 + noise(515, 3570) * env(0.011) * 0.49
    rip += shift(grit, scatter(pick(8.7, 11), 0.12)) * 0.85
    if aa:
        bark += shift(noise(79, 394) * env(0.021, 0.002) * 0.76, 7)
        bark += shift(noise(155, 1210) * env(0.012, 0.0004) * 0.64, 16)
        rip = filt(rip, 0, 4070)
        metal += shift(steel([198, 255, 476, 872, 1582], 0.042), 17) * 0.39
    else:
        metal += (
            shift(steel([469, 922, 1267, 2640, 4462], 0.009), scatter(63, 0.07)) * 0.205
        )
    dry = (
        hit * pick(1.41, 1.06)
        + bark * 1.25
        + weight * 0.96
        + metal * pick(1.15, 0.83)
        + rip
    )
    # Discrete close reflections, then a soft outdoor wash
    source = filt(hit + bark + 0.37 * weight + rip, 125, 6100)
    refl = np.zeros_like(t)
    for ms, g in pick(
        [
            (4.1, -0.29),
            (9.3, 0.31),
            (13.5, -0.19),
            (19.7, 0.164),
            (31.1, -0.11),
            (46, 0.078),
            (77, 0.054),
            (144, -0.047),
            (197, 0.022),
        ],
        [
            (3.3, -0.21),
            (7.7, 0.29),
            (11.3, 0.25),
            (18.9, -0.23),
            (28, 0.16),
            (38, -0.11),
            (64, 0.079),
            (112, 0.058),
            (165, -0.053),
            (233, 0.04),
        ],
    ):
        refl += shift(source, scatter(ms, 0.04)) * g
    diffuse = np.zeros_like(t)
    for lo, hi, dur, amp in [
        (90, 490, 0.134, 0.78),
        (440, 2100, 0.128, 0.88),
        (2100, 5700, 0.089, 0.51),
    ]:
        ir = (
            noise(lo, hi)
            * env(dur * pick(0.9, 1.18), 0.013)
            * (0.67 + 0.33 * np.sin(pi2 * 12 * t + 0.3) ** 2)
        )
        tail = s.fftconvolve(ir, source)[: len(t)]
        diffuse += tail / rms(tail[:4800]) * amp
    diffuse = shift(diffuse, 9) * pick(0.052, 0.068)
    # Soft limiting, restrained upper mids, leave quiet decay intact
    direct = dry + refl
    gain = 0.66 / rms(direct[:950])
    air = (
        shift(filt(source, 310, 4200), scatter(pick(101, 138), 0.05)) * 0.076
        + shift(filt(source, 180, 2300), scatter(pick(153, 213), 0.06)) * 0.042
    )
    y = np.tanh(direct * gain * 1.05) + diffuse * 0.91 + air * 0.91
    y = filt(y, 32, 13700)
    y -= filt(y, 2380, 5150, 1) * 0.21
    y = np.tanh(y * 1.12)
    y *= np.clip((t[-1] - t) / 0.076, 0, 1) ** 2 * np.clip(t / 0.00009, 0, 1)
    y *= 1.0 - pick(0.09, 0.19) * np.clip((t - 0.029) / 0.028, 0, 1)
    y = shift(y, 0.5)
    y *= pick(0.605, 0.554) / peak(s.resample_poly(y, 3, 1))
    return y


def resources(key):
    return [f"{key}/fire_{i}" for i in range(1, 6)]


def generate(directory):
    for key in RATES:
        (directory / key).mkdir(exist_ok=True, parents=True)
        for k, name in enumerate(resources(key)):
            y = render(key == "aa_turret", k)
            sf.write(
                directory / f"{name}.ogg",
                y,
                fs,
                subtype="VORBIS",
                compression_level=0.82,
            )


def load_samples(key, directory):
    config = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    event = config[key + ".fire"]
    names = resources(key)
    if (
        event["sounds"] != ["apoc_facility:" + name for name in names]
        or event["subtitle"] != "subtitles.apoc_facility." + key + ".fire"
    ):
        raise ValueError(f"Unexpected event definition for {key}")
    samples = []
    for name in names:
        path = directory / f"{name}.ogg"
        with sf.SoundFile(path) as audio:
            if (audio.samplerate, audio.channels, audio.format, audio.subtype) != (
                fs,
                1,
                "OGG",
                "VORBIS",
            ):
                raise ValueError(f"Expected mono 48 kHz Vorbis: {path}")
            y = audio.read()
        if (
            len(y) < fs // 2
            or len(y) > fs
            or not np.all(np.isfinite(y))
            or not 0.1 < peak(y) < 1
            or peak(y[-240:]) > 0.001
        ):
            raise ValueError(f"Check duration, peak or fade of {path}")
        if any(np.array_equal(y, old) for old in samples):
            raise ValueError(f"Duplicate variation: {path}")
        samples.append(y)
    return samples


def burst(key, samples, count, rng):
    # Match GunSeat and BallTurretSeat: decrement the delay before testing it.
    gap = 20 / RATES[key]
    wait = 0
    tick = 0
    out = np.zeros(fs * (2 + int(count / RATES[key])))
    for _ in range(count):
        while wait > 1:
            wait -= 1
            tick += 1
        wait += gap - 1
        y = samples[rng.integers(len(samples))]
        y = np.interp(
            np.arange(0, len(y), rng.uniform(0.95, 1.05)), np.arange(len(y)), y
        )
        pos = tick * (fs // 20)
        out[pos : pos + len(y)] += y
        tick += 1
    return out[: pos + len(y)]


def check(key, samples):
    rng = np.random.default_rng(1355)
    maximum = max(
        peak(s.resample_poly(burst(key, samples, 32, rng), 2, 1)) for _ in range(60)
    )
    print(
        f"{key}: 60 bursts of 32 shots, peak {db(maximum):.2f} dBFS (2x oversampling)"
    )
    if maximum >= 1:
        raise ValueError(f"Clipping during {key} burst")


def preview(bank):
    rng = np.random.default_rng(23)
    clips = []
    for key, samples in bank.items():
        for pause, count in [(9600, 1), (4400, 4), (4000, 2 * RATES[key] + 1)]:
            clips.extend([np.zeros(pause), burst(key, samples, count, rng)])
        clips.append(np.zeros(6000))
    mix = np.concatenate(clips)
    if peak(mix) >= 1:
        raise ValueError("Preview would clip")
    OUTPUT.mkdir(exist_ok=True, parents=True)
    path = OUTPUT / "preview.wav"
    sf.write(path, mix, fs)
    print(path)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["render", "preview", "check", "install"])
    action = parser.parse_args().action
    directory = ASSETS / "sounds"
    if action in ("render", "install"):
        directory = OUTPUT / "sounds"
        generate(directory)
    bank = {key: load_samples(key, directory) for key in RATES}
    if action != "preview":
        for key, samples in bank.items():
            check(key, samples)
    if action != "check":
        preview(bank)
    if action == "install":
        for key in RATES:
            target = ASSETS / "sounds" / key
            target.mkdir(parents=True, exist_ok=True)
            for name in resources(key):
                file = Path(name + ".ogg")
                (ASSETS / "sounds" / file).write_bytes((directory / file).read_bytes())


if __name__ == "__main__":
    main()
