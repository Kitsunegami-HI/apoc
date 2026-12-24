"""A level crossing that rings for a train that does not come (design doc: apoc-facility, level crossings), made here from
nothing: the bell, the rails before a train, the push of air it would have, a relay. Mono; random numbers from fixed seeds.

The bell is the electronic one Japanese crossings have: two tones, 700 and 750 hertz, switched on and off 130 times a minute
(ja.wikipedia.org, 踏切警報機); of a real one somebody measured 688 and 735 (ne.jp/asahi/shared/o-family, a bell for a model
railway), which is this pair a little low. The game plays it at those two paces for the two signals of a crossing, so that
they beat against each other and drift apart. Between two strokes the tone runs down, as the horn's circuit does, and is not
quite gone when the next one comes. Read about, not recorded: no sound of anybody's is in here.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled, tone

TONES = (700.0, 750.0)
A_MINUTE = 130
# A loop of so many strokes: a whole number of seconds, six.
STROKES = 13
# How long the rails take, in seconds: client/crossing/CrossingSounds plays them a little faster or slower.
RAILS = 30.0
QUALITY = 0.5


def times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def horn(x: np.ndarray, around: bool) -> np.ndarray:
    """Through a small horn loudspeaker, driven a little too hard: hardly anything under 450 hertz, a hump at 1.6 to 2.8 kHz, nothing over 7."""
    x = np.tanh(1.5 * x) + 0.10 * x * np.abs(x)          # not the same up and down: even overtones, too
    n = len(x) if around else len(x) + RATE // 4
    f = np.fft.rfftfreq(n, 1 / RATE)
    pass_ = 1 / np.sqrt(1 + (430 / np.maximum(f, 1)) ** 6) / np.sqrt(1 + (f / 5200) ** 8)
    hump = 1 + 1.3 * np.exp(-((np.log2(np.maximum(f, 1) / 2150)) / 0.42) ** 2)
    return np.fft.irfft(np.fft.rfft(x, n) * pass_ * hump, n)[:len(x)]


def stroke(since: np.ndarray) -> np.ndarray:
    """One stroke, {@code since} its beginning in seconds: on in four thousandths, held for a moment, and run down."""
    on = np.clip(since / 0.004, 0, 1) * np.where(since < 0.03, 1, np.exp(-(since - 0.03) / 0.145)) * (since >= 0)
    # The clapper there no longer is: the circuit's click.
    click = 0.25 * np.sin(TAU * 2900 * since) * np.exp(-np.maximum(since, 0) / 0.003) * (since >= 0)
    return on * (0.56 * np.sin(TAU * TONES[0] * since) + 0.5 * np.sin(TAU * TONES[1] * since + 0.4)) + click


def bell() -> np.ndarray:
    """Thirteen strokes that go round without a seam."""
    seconds = STROKES * 60 / A_MINUTE
    t = times(seconds)
    out = np.zeros_like(t)
    for k in range(STROKES):
        out += stroke(np.mod(t - k * 60 / A_MINUTE, seconds))
    return 1.25 * out_of_doors(horn(out, True), True)


def last_stroke() -> np.ndarray:
    """One by itself, let run down."""
    t = times(1.4)
    out = out_of_doors(horn(stroke(t), False), False)
    return 1.25 * out * np.clip((1.4 - t) / 0.3, 0, 1)


def out_of_doors(x: np.ndarray, around: bool) -> np.ndarray:
    """What the ground and a wall of trees give back of it, dull and late; as loud as one stroke of the bell alone would be."""
    f = np.fft.rfftfreq(len(x), 1 / RATE)
    dull = np.fft.irfft(np.fft.rfft(x) / (1 + (f / 1500) ** 2), len(x))
    out = x.copy()
    for late, loud in ((0.007, 0.25), (0.061, 0.13), (0.118, 0.08), (0.173, 0.05)):
        n = int(late * RATE)
        back = np.roll(dull, n)
        if not around:
            back[:n] = 0
        out += loud * back
    return out / 2.2


def rails() -> np.ndarray:
    """The rails before a train: a hum one feels before one hears it, a singing in the steel, then the joints under its wheels, then
    all of it. It is at its loudest at the last moment, and there it is cut off."""
    rng = np.random.default_rng(1130)
    t = times(RAILS)
    u = t / RAILS                                        # how near
    db = lambda x: 10 ** (x / 20)
    swell = lambda first, bend: db(first * (1 - u ** bend))      # from {@code first} decibels under its loudest to that
    # The hum: the ground's own note, three times over, wavering, a little higher as it comes.
    waver = 1 + 0.010 * np.sin(TAU * 0.31 * t) + 0.006 * np.sin(TAU * 0.83 * t + 1)
    base = 41 * (1 + 0.10 * u ** 2) * waver
    turn = TAU * np.cumsum(base) / RATE
    hum = sum(level * np.sin(k * turn + p) for k, level, p in ((1, 0.8, 0), (2, 1.0, 1.1), (3, 0.62, 0.4), (4, 0.34, 2.2), (6, 0.2, 0.9), (8, 0.1, 3)))
    hum *= 1 + 0.22 * np.sin(TAU * (0.9 + 1.6 * u) * t)
    # The rolling: noise that opens upwards as it comes nearer.
    low, middle, high = band(RAILS, 45, 190, rng, 4), band(RAILS, 170, 900, rng, 5), band(RAILS, 800, 4200, rng, 6)
    # The singing of the steel: thin, high, and it comes first of all that is not hum.
    sing = np.zeros_like(t)
    for hertz, level in ((1870, 1.0), (2540, 0.8), (3310, 0.6), (4480, 0.35)):
        slow = band(RAILS, 0.3, 14, rng)
        sing += level * np.sin(TAU * hertz * t * (1 + 0.0) + 2.2 * np.cumsum(slow) / RATE * TAU) * np.clip(0.5 + 0.4 * band(RAILS, 0.4, 5, rng), 0, 2)
    # The joints: two knocks and two more, as a carriage goes over one, steady; muffled at first.
    knocks = np.zeros_like(t)
    at, apart = 11.0, 1.02
    while at < RAILS - 0.1:
        for off, loud in ((0, 1.0), (0.13, 0.8), (0.56, 0.9), (0.69, 0.72)):
            start = at + off + rng.uniform(-0.006, 0.006)
            if start > RAILS - 0.05:
                continue
            i = int(start * RATE)
            since = t[:min(int(0.3 * RATE), len(t) - i)]
            near = i / len(t)
            knock = np.sin(TAU * (74 + 30 * np.exp(-since / 0.02)) * since) * np.exp(-since / 0.07)
            knock += near ** 2 * 0.5 * np.sin(TAU * 410 * since) * np.exp(-since / 0.03) + near ** 3 * 0.35 * np.sin(TAU * 1130 * since + 1) * np.exp(-since / 0.016)
            knocks[i:i + len(since)] += loud * knock
        at += apart
        apart *= 0.996
    out = 0.62 * hum * swell(-23, 0.8) + 0.42 * low * swell(-34, 0.9) + 0.62 * middle * swell(-52, 1.15) + 0.50 * high * swell(-66, 1.5)
    out += 0.075 * sing * swell(-20, 0.7) * np.clip((t - 2.5) / 5, 0, 1) + 1.05 * knocks * swell(-38, 1.0)
    # Loud things press the ear: the last of it is held, or it would only clip.
    out = np.tanh(0.62 * out)
    return out / np.abs(out).max() * 0.86 * np.clip(t / 2.5, 0, 1) * np.clip((RAILS - t) / 0.012, 0, 1)


def gust() -> np.ndarray:
    """The air a train pushes before it and drags behind it, without the train: a thump, a rush through the grass, gone."""
    seconds = 4.6
    rng = np.random.default_rng(1131)
    t = times(seconds)
    push = np.clip(t / 0.42, 0, 1) ** 1.8 * np.exp(-np.maximum(t - 0.42, 0) / 0.75)
    late = np.clip((t - 0.15) / 0.55, 0, 1) ** 1.5 * np.exp(-np.maximum(t - 0.7, 0) / 0.95)
    flutter = 1 + 0.35 * np.clip(band(seconds, 5, 17, rng), -2, 2)
    out = 0.9 * band(seconds, 38, 170, rng, 3) * push + 0.6 * band(seconds, 160, 760, rng, 4) * push * flutter
    out += 0.34 * band(seconds, 1900, 8200, rng, 2) * late * flutter
    whistle = np.sin(TAU * np.cumsum(420 + 260 * push) / RATE) * push ** 2
    out += 0.08 * whistle + 0.9 * np.sin(TAU * 44 * t) * np.clip(t / 0.05, 0, 1) * np.exp(-np.maximum(t - 0.3, 0) / 0.22)
    return settled(out, 0.86) * np.clip((seconds - t) / 0.6, 0, 1)


def relay() -> np.ndarray:
    """In the box on the post: the armature goes over, and its two springs knock after it."""
    seconds = 0.14
    rng = np.random.default_rng(1132)
    out = np.zeros(int(seconds * RATE))
    for at, loud in ((0.003, 1.0), (0.011, 0.45), (0.019, 0.2)):
        for hertz, level, by in ((1650, 0.6, 0.02), (3100, 0.8, 0.012), (4700, 0.4, 0.008), (380, 0.5, 0.045)):
            out += loud * level * tone(hertz, seconds) * fall(seconds, by, at, 0.0003)
        out += loud * 0.7 * band(seconds, 1500, 9000, rng) * fall(seconds, 0.007, at, 0.0002)
    return settled(out, 0.55)


def sounds() -> dict[str, np.ndarray]:
    return {"bell": bell(), "stroke": last_stroke(), "rails": rails(), "gust": gust(), "relay": relay()}


def write(resources: Path, save) -> list[Path]:
    """Writes them all under apoc-facility's sounds/crossing; {@code save(path, audio, rate)} writes one."""
    out = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_facility/sounds/crossing" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    return out
