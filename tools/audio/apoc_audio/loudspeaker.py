"""The loudspeakers of a town (design doc: apoc-facility, the town loudspeakers), made here from nothing: the tune at five, an
announcement nobody can make out, the amplifier alone, a siren that does not get up to its tone. No recording is in them and no
voice of anybody's: the woman who reads is a row of harmonics that three or four formants go through, and what she reads are
syllables that mean nothing. The tunes are old ones whose composers are long out of copyright, the melody alone: 家路 (from the
Largo of Dvořák's ninth), 夕焼小焼 (Kusakawa Shin, died 1948), 故郷 (Okano Teiichi, died 1941).

All of it goes the same way: a tape that is dying (warp, dropouts), an amplifier (click, hum, hiss, overdrive), a horn (350 to
3500 Hz and two hard resonances), a town (echoes off its walls). Every take is written twice: as it is under a pole, and `_far`,
as it is some streets off, where the highs are gone, the echo is louder than what it is of, and the wind takes some of it away.
The game mixes the two by how far off the pole is (client/LoudspeakerSounds). The two are as long as each other, to the sample.

Mono, as the game needs of a sound with a place in the world. Random numbers from fixed seeds: the same bytes every time."""

from __future__ import annotations

import json
import math
from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band

QUALITY = 0.32
# How loud what comes out of the horn is (RMS of its louder half, dBFS): all takes alike, the machine alone further down.
LOUD = {"tune": -17.0, "announcement": -16.5, "machine": -27.0, "siren": -17.0}
FAR = -2.0          # the far one against the near one: the game sees to the rest
PEAK = 0.9
CONTROL = 500       # steps a second of everything that moves slowly


# --- What all of them use ------------------------------------------------------------------------------------------------------

def silence(seconds: float) -> np.ndarray:
    return np.zeros(int(seconds * RATE))


def clock(x: np.ndarray) -> np.ndarray:
    return np.arange(len(x)) / RATE


def along(points, t: np.ndarray, soft: float = 0.0) -> np.ndarray:
    """A line through (seconds, value), and level past its ends; {@code soft}: its corners rounded over so many seconds."""
    y = np.interp(t, [p[0] for p in points], [p[1] for p in points])
    return smooth(y, soft * RATE) if soft else y


def smooth(y: np.ndarray, steps: float) -> np.ndarray:
    n = max(1, int(steps)) | 1
    if n < 3: return y
    window = np.hanning(n + 2)[1:-1]
    return convolve(np.pad(y, n // 2, mode="edge"), window / window.sum())[n - 1:len(y) + n - 1]


def convolve(a: np.ndarray, b: np.ndarray) -> np.ndarray:
    n = len(a) + len(b) - 1
    size = 1 << (n - 1).bit_length()
    return np.fft.irfft(np.fft.rfft(a, size) * np.fft.rfft(b, size), size)[:n]


def slow(rng: np.random.Generator, n: int, hertz: float, rate: float = RATE) -> np.ndarray:
    """Something that wanders, about so many times a second: most of the time within -1 to 1."""
    knots = int(n / rate * hertz * 2) + 5
    x = np.arange(n) / rate * hertz * 2 + 1
    i = x.astype(int)
    f = x - i
    f = f * f * (3 - 2 * f)
    v = rng.normal(0, 0.55, knots + 2)
    return v[i] * (1 - f) + v[i + 1] * f


def filtered(x: np.ndarray, gain) -> np.ndarray:
    """Through what lets {@code gain(hertz)} of each tone by; it rings on past its end no longer than half a second."""
    n = len(x) + RATE // 2
    size = 1 << (n - 1).bit_length()
    f = np.fft.rfftfreq(size, 1 / RATE)
    return np.fft.irfft(np.fft.rfft(x, size) * gain(np.maximum(f, 1)), size)[:len(x)]


def slopes(low: float, high: float, below: float, above: float):
    """Level between two frequencies; so many dB an octave are gone below and above."""
    return lambda f: 1 / np.sqrt(1 + (low / f) ** (below / 3.01)) / np.sqrt(1 + (f / high) ** (above / 3.01))


def loudness(x: np.ndarray) -> float:
    """RMS of the louder half of it, in twentieths of a second: pauses do not count."""
    n = len(x) // (RATE // 20)
    parts = np.sort((x[:n * (RATE // 20)].reshape(n, -1) ** 2).mean(1))
    return math.sqrt(parts[n // 2:].mean())


# --- The tape --------------------------------------------------------------------------------------------------------------------

def played(x: np.ndarray, rng: np.random.Generator, speed=((0, 1),), wow: float = 0.004, flutter: float = 0.0015) -> np.ndarray:
    """A tape run past the head at {@code speed} (seconds of what is heard, 1 as it should be), which wavers: slowly by {@code
    wow}, quickly by {@code flutter}. Where it slows, all of it goes down."""
    n = int(len(x) * 4)
    t = np.arange(n) / RATE
    v = np.maximum(along(speed, t, 0.12) + wow * slow(rng, n, 0.7) + wow * 0.6 * np.sin(TAU * 0.55 * t) + flutter * np.sin(TAU * 7.3 * t + 2 * slow(rng, n, 1.5)), 0)
    at = np.cumsum(v)
    end = int(np.searchsorted(at, len(x) - 2))
    stop = speed[-1][0] if speed[-1][1] == 0 else n / RATE
    return np.interp(at[:min(end, int(stop * RATE))], np.arange(len(x)), x)


def dropouts(x: np.ndarray, rng: np.random.Generator, many: int, longest: float = 0.25, begin: float = 0.5) -> np.ndarray:
    """The tape has lost its coat in places: it is gone, or all but gone, and back."""
    gain = np.ones(len(x))
    for _ in range(many):
        size = int(rng.uniform(0.03, longest) * RATE)
        at = int(rng.uniform(begin, max(begin + 0.1, len(x) / RATE - 0.5)) * RATE)
        gain[at:at + size] = np.minimum(gain[at:at + size], rng.uniform(0, 0.25))
    return x * smooth(gain, 0.012 * RATE)


# --- The amplifier and the horn ---------------------------------------------------------------------------------------------------

def throat(f: np.ndarray) -> np.ndarray:
    """What a cheap re-entrant horn lets by: nothing low, nothing high, and too much of two or three tones between."""
    bumps = sum(db * np.exp(-(np.log2(f / at) / wide) ** 2) for at, db, wide in ((760, 5, 0.16), (1480, 9, 0.11), (2650, 7, 0.09), (1050, -4, 0.12)))
    return slopes(350, 3500, 22, 30)(f) * 10 ** (bumps / 20)


def relay(rng: np.random.Generator, hard: float = 1.0) -> np.ndarray:
    """The amplifier is switched on: a contact, and the coil of the horn jumps."""
    t = np.arange(int(0.22 * RATE)) / RATE
    x = rng.normal(0, 1, len(t)) * np.exp(-t / 0.0012) * 0.8
    x += np.sin(TAU * 118 * t) * np.exp(-t / 0.03) * 1.4 + np.sin(TAU * 760 * t) * np.exp(-t / 0.012) * 0.7
    late = np.maximum(t - 0.031, 0)
    x += (t > 0.031) * (rng.normal(0, 1, len(t)) * np.exp(-late / 0.0009) * 0.35 + np.sin(TAU * 1480 * late) * np.exp(-late / 0.008) * 0.3)
    return x * np.clip(t / 0.0006, 0, 1) * hard


def add(x: np.ndarray, what: np.ndarray, at: float, level: float = 1.0) -> None:
    i = int(at * RATE)
    end = min(len(x), i + len(what))
    if end > i >= 0: x[i:end] += level * what[:end - i]


def aired(content: np.ndarray, seed: int, lead: float = 1.5, after: float = 1.3, drive: float = 1.7, hiss: float = 1.0, hum: float = 1.0,
          breathes: float = 0.0, cut: bool = False) -> np.ndarray:
    """{@code content} out of the horn: a click, a breath of hiss and the hum come first, and stay for a moment after it.
    {@code breathes}: the hiss comes and goes, like somebody at the microphone. {@code cut}: what is said ends as if a plug were pulled."""
    rng = np.random.default_rng([1711, seed])
    x = np.concatenate([silence(lead), content / loudness(content) if len(content) else content, silence(after + 0.4)])
    n, t = len(x), clock(x)
    seconds = n / RATE
    on, off = 0.12, seconds - 0.4
    there = along(((on, 0), (on + 0.35, 1), (off, 1), (off + 0.02, 0)), t, 0.01)
    breath = 1 + breathes * np.clip(np.sin(TAU * t / 3.7 + 0.8 * slow(rng, n, 0.3)) + 0.3 * np.sin(2 * TAU * t / 3.7), -1, 1.2)
    air = (band(seconds + 0.01, 500, 6000, rng)[:n] * 0.05 + band(seconds + 0.01, 900, 1900, rng)[:n] * 0.03) * breath * (1 + 0.12 * slow(rng, n, 3))
    # Fifty hertz and what a tired rectifier makes of it. The horn has next to nothing of the lowest: one hears it by the others.
    buzz = sum(a * np.sin(TAU * 50 * k * t + p) for k, a, p in ((1, 0.5, 0), (2, 0.6, 1), (4, 0.3, 2), (6, 0.22, 0.4), (8, 0.13, 3), (12, 0.08, 1), (18, 0.05, 2)))
    body = np.tanh(drive * x + 0.12) - math.tanh(0.12)
    body = body / math.tanh(drive) + there * (hiss * air + hum * 0.11 * buzz * (1 + 0.15 * slow(rng, n, 0.8)))
    add(body, relay(rng), on - 0.02, 1.1)
    add(body, relay(rng, 0.8), off if not cut else lead + len(content) / RATE - 0.005, 1.0 if not cut else 1.5)
    if cut: add(body, relay(rng, 0.7), off, 0.8)
    out = filtered(body, throat)
    out = np.tanh(1.5 * out / max(1e-9, loudness(out)) * 0.42) / 1.5          # the horn itself has had enough
    return filtered(out, slopes(300, 4200, 12, 24)) * np.clip(t / 0.02, 0, 1) * np.clip((seconds - t) / 0.05, 0, 1)


# --- The town ---------------------------------------------------------------------------------------------------------------------

ECHOES = ((0.093, -15), (0.171, -12), (0.262, -13), (0.418, -14.5), (0.59, -17), (0.86, -20), (1.21, -24), (1.67, -29))


def answer(rng: np.random.Generator, seconds: float, dull: float) -> np.ndarray:
    """What a street of concrete and tin gives back of one clap: some walls, one after another, and all the rest of them together."""
    n = int(seconds * RATE)
    t = np.arange(n) / RATE
    wash = band(seconds + 0.01, 350, dull, rng, 3)[:n] * np.exp(-6.9 * t / seconds) * np.clip((t - 0.05) / 0.12, 0, 1)
    walls = np.zeros(n)
    for at, db in ECHOES:
        # A wall is no mirror: a few hundredths of a second of it.
        size = int(rng.uniform(0.006, 0.02) * RATE)
        i = int(at * rng.uniform(0.94, 1.06) * RATE)
        if i + size < n: walls[i:i + size] += 10 ** (db / 20) * rng.normal(0, 1, size) * np.hanning(size) / math.sqrt(size * 0.375)
    return walls + wash / math.sqrt((wash ** 2).sum()) * 0.16


def in_town(x: np.ndarray, seed: int, wet: float) -> tuple[np.ndarray, np.ndarray]:
    """As it is under the pole, and some streets off. {@code wet}: how much of its own echo it drowns in."""
    rng = np.random.default_rng([1712, seed])
    room = 2.6
    x = np.concatenate([x, silence(room)])
    back = filtered(convolve(x, answer(rng, 2.4, 2400))[:len(x)], slopes(380, 2300, 12, 12))
    near = x + wet * back
    # Far off nothing comes straight: each sound is some hundredths of a second long, and dull.
    t = np.arange(int(0.11 * RATE)) / RATE
    blur = np.exp(-t / 0.022) * rng.normal(0, 1, len(t)) * np.clip(t / 0.004, 0, 1)
    blur[0] += 6
    blur /= math.sqrt((blur ** 2).sum())
    past = convolve(x, blur)[:len(x)]
    past = filtered(past + (0.75 + 0.9 * wet) * convolve(past, answer(rng, 3.2, 1500))[:len(x)], slopes(420, 1500, 18, 14))
    duller = filtered(past, slopes(420, 800, 12, 14)) * 1.25
    wind = np.clip(0.5 + 0.55 * slow(rng, len(x), 0.22), 0, 1)
    far = (past * wind + duller * (1 - wind)) * 10 ** ((2.6 * slow(rng, len(x), 0.35) - 1.5 * (1 - wind)) / 20)
    end = np.clip((len(x) - np.arange(len(x))) / (0.8 * RATE), 0, 1) ** 2
    return near * end, far * end


# --- The tune ---------------------------------------------------------------------------------------------------------------------

def held(x: np.ndarray, by: float = 0.32) -> np.ndarray:
    """What the amplifier does by itself to keep all of it as loud: what dies away is turned up, by so much of what it has lost."""
    loud = np.sqrt(np.maximum(smooth(x ** 2, 0.18 * RATE), 0))
    return x / np.maximum(loud, loud.max() * 0.02) ** by


def bell(hertz: float, by: float) -> np.ndarray:
    """One note of an electric chime: a struck rod before a coil, as a town hall has them. {@code by}: seconds until it is gone."""
    t = np.arange(int(by * RATE)) / RATE
    x = sum(a * np.sin(TAU * hertz * part * t + p) * np.exp(-6.9 * t / (by * long)) for part, a, long, p in
            ((1, 1, 1, 0), (1.0032, 0.35, 0.9, 1), (2.0, 0.42, 0.7, 0.5), (2.76, 0.2, 0.35, 2), (3.0, 0.13, 0.5, 1), (5.4, 0.1, 0.12, 0), (8.9, 0.05, 0.05, 1)))
    return x * np.clip(t / 0.004, 0, 1)


DO = 392.0          # sol-fa's do, in the middle of what the horn can do
STEP = {"do": 0, "re": 2, "mi": 4, "fa": 5, "so": 7, "la": 9, "ti": 11}


def tune(notes: str, beat: float, ring: float = 5.5, do: float = DO, last: float = 4.2) -> np.ndarray:
    """`mi:1.5` a note and its beats, `re+` and `ti-` an octave up and down, `_:1` a rest;
    {@code last}: how long the last one is heard, in seconds."""
    parsed = []
    for note in notes.split():
        name, _, beats = note.partition(":")
        parsed.append((name, float(beats or 1)))
    out = silence(sum(b for _, b in parsed[:-1]) * beat + last)
    at = 0.0
    for name, beats in parsed:
        if name != "_":
            octave = name.count("+") - name.count("-")
            hertz = do * 2 ** (STEP[name.strip("+-")] / 12 + octave)
            add(out, bell(hertz, ring), at, 0.9)
            add(out, bell(hertz / 2, ring * 0.8), at + 0.006, 0.28)         # the lower rod of the pair
        at += beats * beat
    return held(out) * np.clip((len(out) - np.arange(len(out))) / (0.6 * RATE), 0, 1)


GOING_HOME = "mi:1.5 so:.5 so:2 mi:1.5 re:.5 do:2 re:1 mi:1 so:1 mi:1 re:4"
GOING_HOME_END = "mi:1.5 so:.5 so:2 mi:1.5 re:.5 do:2 re:1 mi:1 re:1 do:1 do:3"
SUNSET = "so:1 so:1 so:.5 la:.5 so:.5 so:.5 so:.5 mi:.5 do:.5 do:.5 re:.5 mi:.5 re:2"
HOME = "do:1 do:1 do:1 re:1.5 mi:.5 re:1 mi:1 mi:1 fa:1 so:3"


def tune_1() -> np.ndarray:
    """家路, almost whole: only the pitch gives a little, now and then."""
    rng = np.random.default_rng(1701)
    x = played(tune(GOING_HOME, 0.86), rng, ((0, 1), (6.2, 1), (6.6, 0.965), (7.4, 1.005), (12, 1), (12.4, 0.98), (13, 1)), 0.005)
    return aired(dropouts(x, rng, 2, 0.08), 1)


def tune_2() -> np.ndarray:
    """夕焼小焼: it sags in the middle, nearly stops, catches itself and comes in again too quick."""
    rng = np.random.default_rng(1702)
    x = played(tune(SUNSET, 1.05), rng, ((0, 1), (3.0, 1), (4.1, 0.80), (4.9, 0.74), (5.3, 1.07), (6.2, 0.99), (9.5, 0.98), (11, 0.93)), 0.007, 0.002)
    return aired(dropouts(x, rng, 4, 0.16), 2)


def tune_3() -> np.ndarray:
    """故郷: a note sticks and is struck again and again, and a bar comes twice."""
    rng = np.random.default_rng(1703)
    notes = "do:1 do:1 do:1 re:1.5 mi:.5 re:1 re:.42 re:.42 re:.42 re:.42 re:.42 _:.3 re:1.5 mi:.5 re:1 mi:1 mi:1 fa:1 so:3"
    x = played(tune(notes, 0.72), rng, ((0, 0.98), (5.5, 1), (7.2, 0.93), (7.9, 1.02), (12, 0.99), (14.5, 0.9)), 0.008, 0.002)
    return aired(dropouts(x, rng, 5, 0.2), 3)


def tune_4() -> np.ndarray:
    """家路, its end: it goes on more and more slowly, and down, until it is a groan and stands."""
    rng = np.random.default_rng(1704)
    x = played(tune(GOING_HOME_END, 0.86, 9.0), rng, ((0, 0.97), (3.5, 0.95), (6.5, 0.84), (9.5, 0.7), (13, 0.52), (16.5, 0.36), (19, 0.2), (20.6, 0.08), (21.3, 0)), 0.011, 0.003)
    return aired(dropouts(x, rng, 6, 0.22), 4, drive=2.2)


def tune_5() -> np.ndarray:
    """夕焼小焼, hardly a tune any more: too slow, the pitch swims, half of it is gone."""
    rng = np.random.default_rng(1705)
    speed = [(0.0, 0.55), (0.7, 0.72)]
    while speed[-1][0] < 21: speed.append((speed[-1][0] + rng.uniform(0.35, 1.3), rng.uniform(0.52, 0.80)))
    speed += [(22, 0.4), (23.2, 0)]
    x = played(tune(SUNSET, 1.0, 7.0), rng, speed, 0.02, 0.006)
    return aired(dropouts(x, rng, 22, 0.55, 0.2), 5, drive=2.8, hiss=1.6)


# --- The voice --------------------------------------------------------------------------------------------------------------------

# A woman's formants, in hertz, and how wide they are.
VOWELS = {"a": (880, 1380, 2850, 4100), "i": (340, 2650, 3350, 4300), "u": (410, 1420, 2750, 4050), "e": (550, 2200, 2950, 4200), "o": (520, 920, 2800, 4000)}
HUM = (290, 1300, 2550, 3900)
WIDE = (95, 125, 190, 280)
# How each consonant goes: closed for so long, a noise for so long, of which sort and how loud, breath after it, how much voice
# there is meanwhile, and where the second and third formants come from.
CONSONANTS = {
    "": (0, 0, "", 0, 0, 0, None), "k": (0.055, 0.018, "k", 0.55, 0.022, 0, (2050, 2600)), "t": (0.052, 0.012, "t", 0.5, 0.012, 0, (1800, 2900)),
    "s": (0, 0.095, "s", 0.45, 0.005, 0, (1750, 2800)), "sh": (0, 0.1, "sh", 0.6, 0.005, 0, (2050, 2700)), "ch": (0.04, 0.062, "sh", 0.6, 0.005, 0, (2050, 2800)),
    "ts": (0.04, 0.06, "s", 0.5, 0.005, 0, (1750, 2800)), "h": (0, 0, "", 0, 0.065, 0, None), "g": (0.045, 0.01, "k", 0.2, 0, 0.35, (2050, 2500)),
    "d": (0.04, 0.008, "t", 0.2, 0, 0.35, (1800, 2800)), "b": (0.045, 0.006, "k", 0.12, 0, 0.35, (950, 2300)), "z": (0.02, 0.05, "s", 0.25, 0, 0.4, (1750, 2800)),
    "j": (0.025, 0.05, "sh", 0.3, 0, 0.4, (2050, 2700)), "n": (0.062, 0, "", 0, 0, 0.6, (1800, 2700)), "m": (0.065, 0, "", 0, 0, 0.6, (950, 2300)),
    "r": (0.024, 0, "", 0, 0, 0.45, (1650, 2200)), "y": (0, 0, "", 0, 0, 0, (2500, 3200)), "w": (0, 0, "", 0, 0, 0, (800, 2400))}
NASAL = ("n", "m")
NOISES = {"k": ((1500, 1.0), (2300, 1.0), (3300, 0.4)), "t": ((2600, 0.35), (3600, 1.0), (4800, 1.0)), "sh": ((2300, 0.5), (3000, 1.0), (4200, 0.9)), "s": ((3400, 0.25), (5200, 1.0), (6500, 0.9))}
BANDS = np.geomspace(320, 6500, 22)

# What she reads: phrases, as a municipal announcer cuts them, with a pause after each. Syllables with spaces between, `-` draws the
# last one out, `N` hums; then on which syllable the voice falls (0: on none), and how long the pause is. They mean nothing.
PHRASES = {
    "opens": ("to me ra wa -", 0, 1.15), "town": ("ka yu mo ri shi no N -", 3, 0.5), "office": ("bo - ze N ka so ra te - ru", 5, 1.35),
    "today": ("ho N gu tsu -", 0, 0.7), "place": ("ki ta no so e - ku ni", 4, 0.8), "it is": ("he - ka N shi te o ri ma ru -", 8, 1.4),
    "all": ("mi ne sa ga ta ni wa -", 2, 0.95), "please": ("go re - hi ku da sa re -", 7, 1.3), "again": ("ku ri ka - shi", 2, 0.8), "long": ("yu - ga ta no a ne mo ya -", 3, 0.75),
    "ends": ("o wa ri mo - shi ta ru -", 6, 0.3)}
# A number, read out: each figure on two beats, high and then low.
FIGURES = "ni - ,ro ku ,na - ,go - ,re ni ,ha to"


def shape(f: np.ndarray, formants: np.ndarray) -> np.ndarray:
    """What the mouth makes of a tone of {@code f} hertz: complex, for each step in time."""
    out = np.ones(np.broadcast_shapes(f.shape, formants.shape[:1]), complex)
    for i, wide in enumerate(WIDE):
        at = formants[:, i]
        out = out * at ** 2 / (at ** 2 - f ** 2 + 1j * f * wide)
    return out


def speech(phrases, seed: int, pitch: float = 232.0, pace: float = 0.185, tired: float = 0.0) -> np.ndarray:
    """Reads {@code phrases}. {@code pace}: seconds a syllable; {@code tired}: how much lower and slower she is by the end."""
    rng = np.random.default_rng([1713, seed])
    tract, second, loud, breath, noise, high = [], [], [], [], {k: [] for k in NOISES}, []

    def put(seconds, formants, voice, asp=0.0, kind="", level=0.0, tone=None):
        n = max(1, round(seconds * CONTROL))
        tract.extend([formants] * n); loud.extend([voice] * n); breath.extend([asp] * n); high.extend([tone] * n)
        for k in NOISES: noise[k].extend([level if k == kind else 0.0] * n)

    def dies(seconds, formants, voice, tone):
        """The end of a phrase: the voice goes down and out, and leaves some breath."""
        for part in range(10):
            f = (part + 0.5) / 10
            put(seconds / 10, formants, voice * (1 - f ** 2.2), 0.02 + 0.1 * f * f, tone=tone - 2.4 * f ** 1.5)

    for which, (text, fall, pause) in enumerate(phrases):
        syllables = text.split()
        # She draws breath, close to the microphone.
        if which == 0 or phrases[which - 1][2] > 0.6:
            for part in range(8): put(0.035, (620, 1500, 2500, 3900), 0, 0.055 * math.sin(math.pi * (part + 0.5) / 8), tone=3)
            put(0.07, (520, 1400, 2600, 3900), 0, tone=2)
        late = which / max(1, len(phrases) - 1)
        step = pace * (1 + tired * late) * rng.uniform(0.96, 1.04)
        for i, syllable in enumerate(syllables):
            # The melody of standard Japanese: the first syllable low, then high until the voice falls, all of it sinking.
            up = 1.0 if (i > 0 or fall == 1) and (fall == 0 or i < fall) else 0.0
            sink = i / max(1, len(syllables))
            tone = (4.6 * up + 2.2 * (1 - sink) - 2.6 * sink - 1.2 * (which == len(phrases) - 1) * sink) - 5 * tired * late
            last = i == len(syllables) - 1
            long = step * (1.55 if last else 1.0) * rng.uniform(0.93, 1.07)
            strong = (1.0 - 0.32 * sink) * rng.uniform(0.92, 1.05)
            if syllable == "-" and last: dies(long, tract[-1], strong * 0.8, tone - 0.6); continue
            if syllable == "-": put(long, tract[-1], strong * 0.92, 0.02, tone=tone); continue
            if syllable == "N": put(long, HUM, strong * 0.55, 0.0, tone=tone); continue
            onset, vowel = syllable[:-1], VOWELS[syllable[-1]]
            closed, rush, kind, level, puff, voiced, locus = CONSONANTS[onset]
            start = (min(vowel[0], 420), *locus, vowel[3]) if locus else vowel
            nose = (280, locus[0], locus[1], 3900) if onset in NASAL else start
            following = syllables[i + 1] if i + 1 < len(syllables) else ""
            # Between two sounds without voice, i and u have none either.
            mute = syllable[-1] in "iu" and voiced == 0 and onset not in ("", "y", "w") and following[:-1] in ("k", "t", "s", "sh", "ch", "ts", "h") and len(following) > 1
            # A voiced stop pulls the pitch down where it is, one without voice leaves it high after it; so do i and u.
            tone += 0.5 * (syllable[-1] in "iu") + 0.4 * (voiced == 0 and closed > 0)
            if closed: put(closed, nose, voiced * strong * (1 if onset in NASAL else 0.6), tone=tone - 1.6 * (0 < voiced < 0.5))
            if rush: put(rush, start, 0.12 * (voiced > 0) * strong, 0, kind, level * strong, tone)
            if puff: put(puff, tuple(0.5 * (a + b) for a, b in zip(start, vowel)) if onset != "h" else vowel, 0.1 * strong, 0.38 * strong, tone=tone)
            glide = 0.045 if onset in ("y", "w") else 0.02
            put(glide, start, 0 if mute else strong * 0.7, 0.25 * mute, tone=tone)
            rest = max(0.045, long - closed - rush - puff - glide)
            if last and not mute: dies(rest, vowel, strong, tone)
            else: put(rest * (0.6 if mute else 1), vowel, 0 if mute else strong, 0.22 * mute * strong + 0.02, tone=tone)
        put(pause * rng.uniform(0.92, 1.1), tract[-1], 0, tone=high[-1])

    formants = np.array(tract, float)
    n = len(formants)
    formants = np.stack([smooth(formants[:, i], 0.052 * CONTROL) for i in range(4)], 1)
    voice, puffs = smooth(np.array(loud, float), 0.022 * CONTROL), smooth(np.array(breath, float), 0.016 * CONTROL)
    voice *= 1 + 0.16 * slow(rng, n, 4.5, CONTROL)
    tones = smooth(np.array(high, float), 0.15 * CONTROL) + 0.7 * slow(rng, n, 2.0, CONTROL) + 0.3 * slow(rng, n, 6, CONTROL)
    size = int(n / CONTROL * RATE)
    t, steps = np.arange(size) / RATE, np.arange(n) / CONTROL
    f0 = pitch * 2 ** (np.interp(t, steps, tones) / 12) * (1 + 0.006 * slow(rng, size, 24))
    turn = np.cumsum(f0) / RATE
    slow0 = np.interp(steps, t, f0)
    out = np.zeros(size)
    for k in range(1, int(4600 / f0.min()) + 1):
        f = slow0 * k
        through = shape(f, formants) * voice * k ** -1.05 * (f < 4600)
        size_, bend = np.abs(through), np.unwrap(np.angle(through))
        # No throat is a clockwork: the higher a harmonic, the less it keeps in step.
        bend = bend + 0.05 * k * slow(rng, n, 34, CONTROL)
        out += np.interp(t, steps, size_) * np.sin(TAU * k * turn + np.interp(t, steps, bend))
    out *= 1 + 0.05 * slow(rng, size, 30)
    air = np.zeros(size)
    for f in BANDS:
        wide = f * 0.13
        hiss = band(size / RATE + 0.01, max(60, f - wide / 2), f + wide / 2, rng)[:size]
        asp = np.abs(shape(np.array(f), formants)) * (puffs + (0.05 + 0.13 * min(1, f / 3000) ** 2) * voice)
        rush = sum(np.interp(f, [q for q, _ in NOISES[k]], [a for _, a in NOISES[k]], left=0.03, right=0.3) * smooth(np.array(noise[k], float), 0.007 * CONTROL) for k in NOISES)
        air += hiss * np.interp(t, steps, 0.2 * asp + 0.5 * rush)
    return out + 0.55 * air


def figures(times: int = 1):
    one = [(part.strip(), 1, 0.16) for part in FIGURES.split(",")]
    one[-1] = (one[-1][0], 1, 0.95)
    return one * times


def reads(*names) -> list:
    return [PHRASES[n] for n in names]


def four(rising: bool) -> np.ndarray:
    """The chime before and after: four notes up, four down."""
    notes = "do:1 mi:1 so:1 do+:3" if rising else "do+:1 so:1 mi:1 do:3"
    return tune(notes, 0.47, 3.4, 440, 2.0)


def announced(voice: np.ndarray, before: bool = True, after: bool = True) -> np.ndarray:
    """Chime, voice, chime, as loud as each other."""
    parts = []
    voice = voice / loudness(voice)
    if before:
        up = four(True)
        parts += [0.95 * up / loudness(up), silence(0.1)]
    parts.append(voice)
    if after:
        down = four(False)
        parts += [silence(0.4), 0.9 * down / loudness(down)]
    return np.concatenate(parts)


def announcement_1() -> np.ndarray:
    """As it should be, from the chime to the chime."""
    rng = np.random.default_rng(1721)
    voice = speech(reads("opens", "town", "office", "today", "place", "it is", "ends"), 1)
    return aired(dropouts(played(announced(voice), rng, wow=0.003), rng, 2, 0.08), 21)


def announcement_2() -> np.ndarray:
    """She reads out a number, and reads it out again."""
    rng = np.random.default_rng(1722)
    voice = speech([*reads("opens", "all"), *figures(), *reads("again"), *figures(), *reads("ends")], 2, 226, 0.19)
    return aired(dropouts(played(announced(voice), rng, wow=0.004), rng, 4, 0.12), 22)


def announcement_3() -> np.ndarray:
    """Broken off in the middle of a phrase. The line stays open for a moment."""
    rng = np.random.default_rng(1723)
    voice = speech(reads("opens", "town", "office", "long", "it is"), 3, 238)
    voice = voice[:int(len(voice) * 0.86)]
    return aired(dropouts(played(announced(voice, after=False), rng, wow=0.004), rng, 3, 0.15), 23, after=3.4, cut=True)


def announcement_4() -> np.ndarray:
    """The tape is in the wrong way round: the chime as well."""
    rng = np.random.default_rng(1724)
    voice = speech(reads("opens", "today", "place", "please", "it is"), 4, 228, 0.2)
    return aired(dropouts(played(announced(voice)[::-1], rng, wow=0.007), rng, 4, 0.15), 24)


def announcement_5() -> np.ndarray:
    """Two of her, a little apart: another station sends the same, and not at the same pace."""
    rng = np.random.default_rng(1725)
    text = reads("opens", "town", "office", "all", "please", "ends")
    one, other = speech(text, 5, 232, 0.188), speech(text, 6, 214, 0.194)
    voice = np.zeros(max(len(one), len(other) + int(0.55 * RATE)))
    add(voice, one / loudness(one), 0)
    add(voice, other / loudness(other), 0.55, 0.72)
    return aired(dropouts(played(announced(voice), rng, wow=0.005), rng, 3, 0.1), 25, drive=1.9)


def announcement_6() -> np.ndarray:
    """No chime: she is in the middle of it, tired, and the tape stops under her."""
    rng = np.random.default_rng(1726)
    voice = speech(reads("place", "it is", "long", "please", "again", "all", "it is"), 7, 224, 0.2, 0.25)
    speed = ((0, 0.4), (0.5, 0.97), (6, 0.96), (7, 0.85), (7.8, 0.98), (11, 0.93), (14, 0.8), (16.5, 0.5), (18, 0.2), (18.8, 0))
    return aired(dropouts(played(voice / loudness(voice), rng, speed, 0.009, 0.002), rng, 7, 0.25), 26, drive=2.1)


# --- Only the machine, and the siren -----------------------------------------------------------------------------------------------

def cough(rng: np.random.Generator, seconds: float = 0.55) -> np.ndarray:
    """The amplifier chokes: some twenty blows a second, uneven, each through the cone."""
    x, at = silence(seconds), 0.0
    while at < seconds - 0.08:
        t = np.arange(int(0.05 * RATE)) / RATE
        blow = (np.sin(TAU * rng.uniform(390, 520) * t) * np.exp(-t / 0.009) + 1.1 * rng.normal(0, 1, len(t)) * np.exp(-t / 0.005)) * np.clip(t / 0.0008, 0, 1)
        add(x, blow, at, rng.uniform(0.5, 1) * math.sin(math.pi * min(1, (at + 0.08) / seconds)) ** 0.6)
        at += rng.uniform(0.032, 0.075) * (1 + 0.7 * at / seconds)
    return x


def machine(seed: int, seconds: float, coughs, howl: float | None = None) -> np.ndarray:
    """Somebody has switched it on, and says nothing."""
    rng = np.random.default_rng([1730, seed])
    x = silence(seconds)
    for at in coughs: add(x, cough(rng, rng.uniform(0.35, 0.7)), at, 0.55)
    if howl:                                                       # it begins to hear itself, and somebody turns it down
        t = clock(x)
        up = np.exp(np.minimum((t - howl) * 3.2, 0)) * (t < howl + 0.25) * np.clip((howl + 0.25 - t) / 0.06, 0, 1)
        x += 0.3 * np.sin(TAU * np.cumsum(1478 + 9 * slow(rng, len(x), 1.2)) / RATE) * up
    out = aired(np.zeros(0), 40 + seed, lead=seconds, after=0.0, hiss=1.5, hum=3.4, breathes=0.8)
    return out + 2.2 * filtered(np.tanh(2 * np.pad(x, (0, len(out) - len(x)))), throat)


def siren(seed: int, speed, beat: float = 0.0) -> np.ndarray:
    """A motor turns a slotted drum: how high it sings is how fast it turns. It never gets there."""
    rng = np.random.default_rng([1740, seed])
    seconds = speed[-1][0]
    t = np.arange(int(seconds * RATE)) / RATE
    f = np.maximum(along(speed, t, 0.5) * (1 + 0.012 * slow(rng, len(t), 1.7) + 0.02 * np.sin(TAU * 0.8 * t) * (t > seconds * 0.4)), 0.1)
    turn = np.cumsum(f) / RATE
    # The slots open and shut: near a triangle, with an edge to it, and louder the faster it goes.
    x = sum(np.sin(TAU * k * turn + 0.4 * k) * k ** -0.9 * (1 if k % 2 else 0.6) * (f * k < 5000) for k in range(1, 26))
    if beat: x += 0.6 * sum(np.sin(TAU * k * turn * beat) * k ** -1.0 * (f * k < 5000) for k in range(1, 18))
    rush = band(seconds + 0.01, 400, 3000, rng, 3)[:len(t)] * (0.6 + 0.4 * np.sin(TAU * turn))
    top = max(v for _, v in speed)
    return aired((x + 0.35 * rush) * (np.clip(f / top, 0, 1) ** 1.6) * np.clip((seconds - t) / 0.4, 0, 1), 60 + seed, lead=1.1, after=0.8, drive=1.5)


KINDS = {
    "tune": (tune_1, tune_2, tune_3, tune_4, tune_5),
    "announcement": (announcement_1, announcement_2, announcement_3, announcement_4, announcement_5, announcement_6),
    "machine": (lambda: machine(1, 9.6, (6.3,)), lambda: machine(2, 11.0, (3.1, 8.2)), lambda: machine(3, 10.0, (7.6,), 5.2)),
    "siren": (lambda: siren(1, ((0, 0), (1.2, 105), (4, 215), (7, 292), (8.1, 300), (9, 262), (10, 284), (12, 190), (15, 86), (17.5, 20))),
              lambda: siren(2, ((0, 0), (1.5, 90), (5, 236), (6, 246), (6.5, 170), (8, 232), (9.4, 238), (11.5, 140), (14, 40)), 1.335)),
}
# How much of its own echo each drowns in.
WET = {"tune": 0.55, "announcement": 1.25, "machine": 0.35, "siren": 0.7}


def takes(kind: str) -> list[tuple[np.ndarray, np.ndarray]]:
    out = []
    for n, make in enumerate(KINDS[kind]):
        near, far = in_town(make(), 10 * list(KINDS).index(kind) + n, WET[kind])
        level = 10 ** (LOUD[kind] / 20)
        near, far = near * level / loudness(near), far * level * 10 ** (FAR / 20) / loudness(far)
        # What sticks out is bent, not cut: a horn does not do otherwise.
        near, far = (PEAK * np.tanh(x / PEAK) for x in (near, far))
        out.append((near, far))
    return out


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/loudspeaker, their sound events, and how long each runs, for the server.
    {@code save(path, audio, rate)} writes one."""
    out = []
    events_file = resources / "assets/apoc_facility/sounds.json"
    events = {}
    for kind in KINDS:
        runs = []
        for n, both in enumerate(takes(kind), start=1):
            for audio, end in zip(both, ("", "_far")):
                path = resources / "assets/apoc_facility/sounds/loudspeaker" / f"{kind}_{n}{end}.ogg"
                save(path, audio, RATE)
                out.append(path)
                # The pole's own voice has the subtitle, its echo none: it would be there twice.
                event = {} if end else {"subtitle": "subtitles.apoc_facility.loudspeaker"}
                events[f"loudspeaker.{kind}_{n}{end}"] = event | {"sounds": [{"name": f"apoc_facility:loudspeaker/{kind}_{n}{end}", "attenuation_distance": 160}]}
            runs.append({"sound": f"apoc_facility:loudspeaker.{kind}_{n}", "ticks": math.ceil(len(both[0]) / RATE * 20)})
        file = resources / "data/apoc_facility/apoc_facility/broadcast" / f"{kind}.json"
        # When and how often is written by hand there, and stays.
        kept = json.loads(file.read_text(encoding="utf-8")) if file.exists() else {}
        file.parent.mkdir(parents=True, exist_ok=True)
        lines = [f"  {json.dumps(k)}: {json.dumps(v)}," for k, v in kept.items() if k != "takes"] + ['  "takes": [', ",\n".join(f"    {json.dumps(r)}" for r in runs), "  ]"]
        file.write_text("{\n" + "\n".join(lines) + "\n}\n", encoding="utf-8", newline="\n")
        out.append(file)
    was = events_file.read_text(encoding="utf-8")
    # The rest of the file stays as somebody wrote it: ours go behind it.
    cut = was.find('  "loudspeaker.')
    others = (was[:cut] if cut >= 0 else was.rstrip()[:-1]).rstrip().rstrip(",")
    ours = ",\n".join(f'  {json.dumps(name)}: ' + json.dumps(event, ensure_ascii=False, indent=2).replace("\n", "\n  ") for name, event in events.items())
    events_file.write_text(others + ",\n" + ours + "\n}\n", encoding="utf-8", newline="\n")
    return out
