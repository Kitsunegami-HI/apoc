"""Melee one-shots for apoc-gear. The three mono FLACs in torch/ are original Sound effects:
the ignition and impact of a plasma torch, then a burning gas jet and its valve closing.
They are mixed here with a pitch-swept ballast, a shower of short hot sparks and the HF blade's sear.
"""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import soundfile as sf

from .supply import RATE, TAU, band, fall, settled, tone

QUALITY = 0.45


def _times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def _take(name: str, at: np.ndarray) -> np.ndarray:
    wave, rate = sf.read(Path(__file__).with_name("torch") / f"{name}.flac")
    return np.interp(at * rate, np.arange(len(wave)), wave, left=0, right=0)


def _finish(x, t, peak=.79):
    fade = np.clip(t / .001, 0, 1) * np.clip((t[-1] - t) / .045, 0, 1)
    return settled(x * fade, peak)


def tube_ignite() -> np.ndarray:
    seconds = .76
    t = _times(seconds)
    spark = _take("ignition", t * 1.22 + .046)
    fire = _take("jet", t + .26)
    pressure = np.clip((t - .063) / .09, 0, 1) * np.clip((.73 - t) / .32, 0, 1)
    start = tone(66 + 93 * (1 - np.exp(-t / .09)), seconds)
    return _finish(1.5 * spark + pressure * (.97 * fire + .087 * start), t)


def tube_swing(take: int) -> np.ndarray:
    seconds = (.39, .45, .35)[take]
    t = _times(seconds)
    u = t / seconds
    arc = np.sin(np.pi * u) ** 1.6
    pitch = 1.18 + .32 * arc - .52 * u
    jet = _take("jet", .12 + .45 * take + np.cumsum(pitch) / RATE)
    f = (119, 104, 139)[take] * pitch
    hum = tone(f, seconds) + .42 * tone(2 * f, seconds) + .2 * tone(3 * f, seconds)
    rush = band(seconds, 125, 1300, np.random.default_rng(7100 + take), 4)
    return _finish((1.34 * jet + .082 * hum + .089 * rush * arc) * arc, t, .68)


def tube_cut() -> np.ndarray:
    seconds = .57
    rng = np.random.default_rng(7150)
    t = _times(seconds)
    arc = _take("impact", .054 + t * .96)
    pop = tone(87 + 95 * np.exp(-t / .016), seconds) * fall(seconds, .18, .008)
    sparks = np.zeros_like(t)
    for _ in range(21):
        hit = .032 + rng.uniform(0, .63) ** 2
        sparks += fall(seconds, rng.uniform(.021, .111), hit, .00035) * rng.uniform(.22, .96) * np.exp(-3 * hit)
    sizzle = band(seconds, 2300, 9800, rng, 2) * sparks
    return _finish(arc + .53 * pop + .32 * sizzle, t, .87)


def tube_extinguish() -> np.ndarray:
    seconds = .54
    t = _times(seconds)
    closing = _take("jet", 1.692 + t)
    pitch = 162 - 107 * np.clip(t / .26, 0, 1)
    hum = tone(pitch, seconds) + .27 * tone(2 * pitch, seconds)
    flutter = band(seconds, 96, 760, np.random.default_rng(7170), 3)
    puff = (.24 * hum + .23 * flutter) * fall(seconds, .32, .115, .016)
    return _finish(closing * np.clip(t / .038, 0, 1) + puff, t, .68)


def thermal_sear() -> np.ndarray:
    """Superheated plasma-edge hiss, metallic ring, and sizzling sear when the thermal katana connects."""
    seconds = 0.38
    rng = np.random.default_rng(7190)
    t = _times(seconds)
    sizzle = band(seconds, 1800, 9200, rng, 1.2) * fall(seconds, 0.33, 0.001, 0.0015)
    body_hiss = band(seconds, 380, 2100, rng, 3.0) * fall(seconds, 0.24, 0.001, 0.002)
    steel_ring = (
        0.50 * tone(620.0 + 90.0 * np.exp(-t / 0.025), seconds, 0.2) * fall(seconds, 0.20, 0.001, 0.0008)
        + 0.34 * tone(1485.0, seconds, 1.4) * fall(seconds, 0.14, 0.001, 0.0006)
        + 0.18 * tone(2890.0, seconds, 2.2) * fall(seconds, 0.08, 0.001, 0.0005)
    )
    sub_cut = 0.40 * tone(110.0 - 38.0 * np.clip(t / 0.12, 0, 1), seconds) * fall(seconds, 0.12, 0.001, 0.001)
    fade = np.clip((seconds - t) / 0.04, 0, 1)
    out = (0.78 * sizzle + 0.46 * body_hiss + 0.52 * steel_ring + sub_cut) * fade
    return settled(out, 0.84)


def sounds() -> dict[str, np.ndarray]:
    return {
        "tube_ignite": tube_ignite(),
        "tube_extinguish": tube_extinguish(),
        "tube_swing_1": tube_swing(0),
        "tube_swing_2": tube_swing(1),
        "tube_swing_3": tube_swing(2),
        "tube_cut": tube_cut(),
        "thermal_sear": thermal_sear(),
    }


def sounds_json() -> dict:
    return {
        "weapon.tube_ignite": {"sounds": [{"name": "apoc_gear:weapon/tube_ignite", "attenuation_distance": 12}]},
        "weapon.tube_extinguish": {"sounds": [{"name": "apoc_gear:weapon/tube_extinguish", "attenuation_distance": 10}]},
        "weapon.tube_swing": {
            "sounds": [
                {"name": f"apoc_gear:weapon/tube_swing_{i}", "attenuation_distance": 14}
                for i in (1, 2, 3)
            ]
        },
        "weapon.tube_cut": {
            "sounds": [
                {"name": "apoc_gear:weapon/tube_cut", "attenuation_distance": 16}
            ]
        },
        "weapon.thermal_sear": {
            "sounds": [
                {"name": "apoc_gear:weapon/thermal_sear", "attenuation_distance": 16}
            ]
        },
    }


def write(resources: Path, save) -> list[Path]:
    """Writes weapon sounds under apoc-gear's sounds/weapon and updates assets/apoc_gear/sounds.json."""
    out: list[Path] = []
    for name, audio in sounds().items():
        path = resources / "assets/apoc_gear/sounds/weapon" / f"{name}.ogg"
        save(path, audio, RATE)
        out.append(path)
    meta = resources / "assets/apoc_gear/sounds.json"
    meta.parent.mkdir(parents=True, exist_ok=True)
    current = json.loads(meta.read_text(encoding="utf-8")) if meta.exists() else {}
    current.update(sounds_json())
    meta.write_text(json.dumps(dict(sorted(current.items())), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    out.append(meta)
    return out
