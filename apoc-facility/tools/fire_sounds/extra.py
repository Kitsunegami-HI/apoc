"""Additional facility sounds for the ground emplacements and existing seats."""

import argparse
import json
from pathlib import Path
import numpy as np
import soundfile as sf
from scipy import signal
from sfx import ASSETS, OUTPUT, db, filt, fs, peak, rms, shift

EVENTS = {
    "machine_gun.empty": (3, 0.32, 0.48),
    "aa_turret.overheat": (3, 2.38, 0.60),
    "grenade_launcher.fire": (5, 0.91, 0.66),
    "mortar.fire": (4, 1.57, 0.72),
    "recoilless_rifle.fire": (4, 1.96, 0.67),
}


def names(event):
    prefix = event.replace(".", "/")
    return [f"{prefix}_{i + 1}" for i in range(EVENTS[event][0])]


def synth(event, index):
    """Return the final sample and, for overheat, two aligned mix stems."""
    _, duration, level = EVENTS[event]
    rng = np.random.default_rng(374000 + 100 * list(EVENTS).index(event) + index)
    u = rng.uniform
    t = np.arange(round(fs * duration)) / fs
    tau = 2 * np.pi
    detune = u(0.965, 1.033)

    def env(decay, attack=0.00015):
        return np.exp(-t / decay) * (-np.expm1(-t / attack))

    def noise(lo, hi):
        a = filt(rng.standard_normal(len(t)), lo, hi)
        return a / rms(a)

    def mode(freq, decay, bend=0, glide=0.01, phase=0):
        cycles = freq * t - bend * glide * np.expm1(-t / glide)
        return np.sin(tau * cycles * detune + phase) * env(decay)

    def metal(base, decay):
        a = (
            noise(450, 8800) * env(0.0016) * 0.49
            + noise(185, 1940) * env(0.0032) * 0.36
        )
        for h in [1, 1.57, 2.64, 3.78, 5.31, 7.14]:
            a += (
                mode(base * h * u(0.988, 1.012), decay * u(0.64, 1.23), phase=u(-2, 2))
                * 0.44
                / h**0.5
            )
        return a

    def slap(x, reflections):
        a = filt(x, 118, 5500)
        return x + sum(
            shift(a, ms * u(0.96, 1.04)) * volume for ms, volume in reflections
        )

    def space(x, life, amount):
        # Emulate an outdoor reflection field. High bands dissipate first.
        a = filt(x, 90, 6400) * np.exp(-t / 0.07)
        wash = np.zeros_like(t)
        for lo, hi, vol, length in [
            (64, 388, 1, 1),
            (384, 1750, 0.79, 0.77),
            (1650, 6300, 0.39, 0.52),
        ]:
            ir = (
                noise(lo, hi)
                * env(life * length, 0.021)
                * (0.74 + 0.26 * np.sin(t * tau * u(6, 12)) ** 2)
            )
            tail = signal.fftconvolve(a, ir)[: len(t)]
            wash += tail * vol / rms(tail[:4800])
        return shift(wash, 12) * amount

    steam = None
    if event == "machine_gun.empty":
        # A little take-up, a hard stop, then a much quieter return.
        x = metal(961, 0.006) * 0.23
        x += shift(metal(542, 0.012) + mode(257, 0.011, 121) * 0.71, u(13, 18))
        x += shift(metal(734, 0.006), u(19, 23)) * 0.31
        x += shift(noise(1400, 5400) * env(0.009, 0.002), u(42, 57)) * 0.075
        x += shift(metal(847, 0.009), u(65, 86)) * 0.38
        x = slap(x, [(2.7, -0.22), (6.4, 0.19), (12, -0.09)])
        x = np.tanh(0.97 * x) + space(x, 0.047, 0.018)
    elif event == "aa_turret.overheat":
        # Leave space for the final AA transient before the locking sound.
        rub = noise(447, 2800) * env(0.022, 0.004) * 0.27
        rub += sum(
            shift(metal(481, 0.009), ms) * amp
            for ms, amp in [(1, 0.22), (16, 0.29), (29, 0.39)]
        )
        x = rub + shift(
            metal(214, 0.045)
            + mode(94, 0.038, 96) * 1.1
            + noise(104, 640) * env(0.02) * 0.52,
            49,
        )
        x += (
            shift(metal(413, 0.035), u(82, 90)) * 0.80
            + shift(metal(578, 0.014), 112) * 0.29
        )
        x = shift(slap(x, [(3.3, -0.24), (9, 0.26), (22, 0.12), (35, 0.086)]), 22)
        x = np.tanh(1.14 * x) + space(x, 0.107, 0.040)
        # The two vent pulses share a slowly varying airflow envelope.
        rough = filt(rng.standard_normal(len(t)), 0, 29)
        flow = np.clip(1 + rough / rms(rough) * 0.103, 0.6, 1.4)
        hiss = (
            0.65 * noise(2200, 9100) + 0.56 * noise(760, 3500) + 0.27 * noise(270, 920)
        )
        swell = env(0.59, 0.016) * 0.86 + env(0.088, 0.002) * 0.54
        swell *= 1 - 0.64 * np.exp(-(((t - 0.36) / 0.060) ** 2))
        swell += shift(env(0.36, 0.009), 438) * 0.54
        steam = shift(flow * hiss * swell * 0.217, 192)
        steam += shift(
            mode(1483, 0.32, 722, 0.22) * 0.046 + mode(693, 0.28, 500, 0.28) * 0.052,
            202,
        )
        for ms in [620, 918, 1310, 1590, 1810]:
            steam += shift(metal(u(820, 1150), 0.014), ms * u(0.97, 1.03)) * u(
                0.018, 0.046
            )
        steam = np.tanh(steam) * np.clip((duration - t) / 0.6, 0, 1)
    elif event == "grenade_launcher.fire":
        # A compact hollow punch with two metal sounds in the gap between shots.
        x = mode(89, 0.036, 163, 0.007) * 1.25 + mode(172, 0.021, 255, 0.003) * 0.77
        x += mode(344, 0.020, 195, 0.004) * 0.39 + noise(98, 538) * env(0.024) * 0.57
        x += (
            noise(563, 3500) * env(0.009) * 0.46
            + noise(1580, 8200) * env(0.0025) * 0.43
        )
        x += shift(noise(350, 1600) * env(0.017) * 0.30, 8)
        x += (
            shift(metal(397, 0.017), u(33, 41)) * 0.55
            + shift(metal(697, 0.012), u(86, 101)) * 0.36
        )
        x = slap(
            x,
            [
                (3.6, -0.22),
                (9, 0.29),
                (23, 0.18),
                (46, -0.11),
                (115, 0.068),
                (167, -0.038),
            ],
        )
        x = np.tanh(1.22 * x) + space(x, 0.16, 0.057)
    elif event == "mortar.fire":
        # Deep round transient and a short descending hollow resonance.
        x = mode(60, 0.069, 94, 0.015) * 1.38 + mode(116, 0.045, 260, 0.006) * 0.81
        x += (
            noise(48, 282) * env(0.048, 0.002) * 0.67
            + noise(270, 980) * env(0.029) * 0.42
        )
        x += noise(710, 4980) * env(0.007) * 0.5 + noise(2100, 8400) * env(0.002) * 0.34
        x += shift(
            mode(198, 0.081, 156, 0.029) * 0.60 + mode(455, 0.047, 176, 0.019) * 0.20, 6
        )
        x = filt(x, 0, 3200)
        x += shift(noise(210, 1580) * env(0.074, 0.010) * 0.23, 25)
        x += shift(mode(113, 0.106, 106, 0.054) * 0.25, 17)
        x += shift(metal(272, 0.037) * 0.22, 14)
        x = slap(
            x,
            [
                (7, -0.31),
                (16, 0.32),
                (34, 0.19),
                (72, -0.13),
                (153, 0.103),
                (237, -0.062),
                (340, 0.033),
            ],
        )
        x = np.tanh(1.16 * x) + space(x, 0.252, 0.091)
    else:
        # Brittle leading edge, low shock, then a longer turbulent broadband wash.
        x = mode(47, 0.087, 104, 0.012) * 1.45 + mode(117, 0.042, 287, 0.005) * 0.92
        x += noise(38, 204) * env(0.074) * 0.77 + noise(142, 690) * env(0.041) * 0.64
        x += (
            noise(780, 6050) * env(0.016) * 0.69
            + noise(2380, 12200) * env(0.004) * 0.53
        )
        x += shift(noise(135, 2680) * env(0.037) * 0.60, 12)
        x += shift(
            noise(239, 5200) * env(0.137, 0.018) * 0.39
            + noise(70, 508) * env(0.152, 0.023) * 0.60,
            24,
        )
        x = slap(
            x,
            [
                (3.1, -0.34),
                (12, 0.27),
                (26, -0.23),
                (54, 0.21),
                (131, -0.125),
                (206, 0.099),
                (283, -0.058),
                (400, 0.03),
            ],
        )
        x = np.tanh(1.33 * x) + space(x, 0.326, 0.104)

    def finish(y):
        a = filt(y, 30, 13900)
        a -= filt(a, 2550, 5500, 1) * 0.23
        return shift(np.tanh(a * 1.13) * np.clip((t[-1] - t) / 0.084, 0, 1) ** 2, 0.55)

    parts = [finish(x)]
    if steam is not None:
        parts.append(finish(steam))
    scale = level / peak(signal.resample_poly(sum(parts), 3, 1))
    parts = [a * scale for a in parts]
    return sum(parts), parts


def write_bank(directory):
    for event in EVENTS:
        for i, name in enumerate(names(event)):
            y, parts = synth(event, i)
            path = directory / (name + ".ogg")
            path.parent.mkdir(parents=True, exist_ok=True)
            sf.write(path, y, fs, subtype="VORBIS", compression_level=0.82)
            if len(parts) == 2:
                stems = OUTPUT / "stems"
                stems.mkdir(parents=True, exist_ok=True)
                for track, a in zip(("lock", "vent"), parts):
                    sf.write(stems / f"{track}_{i + 1}.wav", a, fs, subtype="PCM_24")


def load(directory):
    cfg = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    bank = {}
    for key in EVENTS:
        if (
            cfg[key]["sounds"] != ["apoc_facility:" + n for n in names(key)]
            or cfg[key]["subtitle"] != "subtitles.apoc_facility." + key
        ):
            raise ValueError(f"Check sound mapping for {key}")
        bank[key] = []
        for name in names(key):
            path = directory / (name + ".ogg")
            with sf.SoundFile(path) as f:
                if (f.samplerate, f.channels, f.format, f.subtype) != (
                    fs,
                    1,
                    "OGG",
                    "VORBIS",
                ):
                    raise ValueError(f"Check audio format: {path}")
                y = f.read()
            if (
                len(y) != round(fs * EVENTS[key][1])
                or not np.all(np.isfinite(y))
                or not 0.2 < peak(y) < 0.95
                or peak(y[-240:]) > 0.001
            ):
                raise ValueError(f"Check level, fade or duration: {path}")
            if any(np.array_equal(y, a) for a in bank[key]):
                raise ValueError(f"Duplicate variation: {path}")
            bank[key].append(y)
    return bank


def mix(cues):
    out = np.zeros(max(round(sec * fs) + len(y) for sec, y in cues))
    for sec, y in cues:
        pos = round(sec * fs)
        out[pos : pos + len(y)] += y
    return out


def sequence(samples, rate, count, r):
    # Tick scheduling in EmplacementSeat, with per-event pitch randomization.
    cues = []
    for i in range(count):
        a = samples[r.integers(len(samples))]
        pitched = np.interp(
            np.arange(0, len(a), r.uniform(0.95, 1.05)), np.arange(len(a)), a
        )
        tick = max(0, int(np.ceil(i * 20 / rate)) - 1)
        cues.append((tick / 20, pitched))
    return mix(cues)


def check(bank):
    r = np.random.default_rng(374)
    for key, samples in bank.items():
        maximum = max(peak(signal.resample_poly(y, 3, 1)) for y in samples)
        if key == "grenade_launcher.fire":
            for _ in range(60):
                maximum = max(
                    maximum,
                    peak(signal.resample_poly(sequence(samples, 3.5, 12, r), 2, 1)),
                )
        if key == "aa_turret.overheat":
            for path in (ASSETS / "sounds/aa_turret").glob("fire_*.ogg"):
                a = sf.read(path)[0]
                for y in samples:
                    maximum = max(
                        maximum, peak(signal.resample_poly(mix([(0, a), (0, y)]), 2, 1))
                    )
        print(f"{key}: {len(samples)} samples, maximum {db(maximum):.2f} dBFS")
        if maximum >= 1:
            raise ValueError(f"Mix would clip: {key}")


def preview(bank):
    r = np.random.default_rng(37)
    cues = [(0.18 + i * 0.36, y) for i, y in enumerate(bank["machine_gun.empty"])]
    cues.extend(
        [
            (1.49, bank["aa_turret.overheat"][0]),
            (4.03, bank["grenade_launcher.fire"][1]),
            (5.05, sequence(bank["grenade_launcher.fire"], 3.5, 6, r)),
            (7.72, bank["mortar.fire"][0]),
            (9.67, bank["mortar.fire"][2]),
            (11.67, bank["recoilless_rifle.fire"][0]),
            (14.52, bank["recoilless_rifle.fire"][2]),
        ]
    )
    y = mix(cues)
    if peak(y) >= 1:
        raise ValueError("Preview clips")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    sf.write(OUTPUT / "extra-preview.wav", y, fs)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("render", "install", "check", "preview"))
    action = parser.parse_args().action
    directory = ASSETS / "sounds"
    if action in ("render", "install"):
        directory = OUTPUT / "sounds"
        write_bank(directory)
    bank = load(directory)
    if action != "preview":
        check(bank)
    if action != "check":
        preview(bank)
    if action == "install":
        for key in EVENTS:
            for name in names(key):
                file = Path(name + ".ogg")
                target = ASSETS / "sounds" / file
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_bytes((directory / file).read_bytes())


if __name__ == "__main__":
    main()
