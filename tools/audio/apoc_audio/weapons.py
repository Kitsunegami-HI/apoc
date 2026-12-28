"""Synthesized sounds for apoc-gear's melee weapons: fluorescent tube swing hum and arc cut, and thermal katana sear.

Mono Ogg Vorbis with fixed RNG seeds so the same code writes the same bytes every time.
"""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np

from .supply import RATE, TAU, band, fall, settled, tone

QUALITY = 0.45


def _times(seconds: float) -> np.ndarray:
    return np.arange(int(seconds * RATE)) / RATE


def _doppler(t: np.ndarray, seconds: float) -> np.ndarray:
    """Smooth swing pitch curve: starts slightly low, peaks through the strike arc, settles down."""
    u = t / seconds
    return 0.92 + 0.34 * np.sin(np.pi * u) ** 1.35 - 0.06 * u


def tube_swing(take: int) -> np.ndarray:
    """Magnetic ballast hum (60/120 Hz + odd harmonics) swept through a Doppler arc with soft air whoosh."""
    seconds = 0.42
    rng = np.random.default_rng(7100 + take)
    t = _times(seconds)
    base = (60.0, 58.5, 62.0)[take]
    pitch = _doppler(t, seconds)
    env = np.sin(np.pi * t / seconds) ** 0.72
    fade = np.clip(t / 0.018, 0, 1) * np.clip((seconds - t) / 0.055, 0, 1)

    hum = np.zeros_like(t)
    for mult, gain in ((1.0, 0.95), (2.0, 0.72), (3.0, 0.48), (5.0, 0.24), (7.0, 0.14), (9.0, 0.07)):
        hum += gain * tone(base * mult * pitch, seconds, rng.uniform(0, TAU))
    # Subtle amplitude flutter like a live T8 tube vibrating as it whips through the air.
    flutter = 1.0 + 0.14 * np.sin(TAU * (19.0 + take * 2.5) * t + rng.uniform(0, TAU))
    whoosh = band(seconds, 260, 1850, rng, 4.5) * (np.sin(np.pi * t / seconds) ** 1.45)
    buzz = band(seconds, 1100, 3200, rng, 3.0) * 0.16 * (np.sin(np.pi * t / seconds) ** 1.1)
    out = (hum * flutter + 0.42 * whoosh + buzz) * env * fade
    return settled(out, 0.80)


def tube_cut() -> np.ndarray:
    """Sharp electric arc crackle plus thin borosilicate glass tube ring when the tube hits something."""
    seconds = 0.32
    rng = np.random.default_rng(7150)
    t = _times(seconds)
    # Initial arc pop and buzzing tail.
    pop = band(seconds, 1400, 7500, rng, 1.5) * fall(seconds, 0.038, 0.0005, 0.0003)
    crackle_env = fall(seconds, 0.21, 0.001, 0.0008) * (0.45 + 0.55 * (rng.uniform(0, 1, len(t)) > 0.78))
    crackle = band(seconds, 900, 6200, rng, 2.0) * crackle_env
    # Ballast zing dropping down.
    zap = tone(120.0 + 180.0 * np.exp(-t / 0.05), seconds) * fall(seconds, 0.16, 0.001, 0.001)
    # Hollow glass ring.
    glass = (
        0.55 * tone(980.0, seconds, 0.3) * fall(seconds, 0.14, 0.001, 0.0006)
        + 0.42 * tone(2420.0, seconds, 1.1) * fall(seconds, 0.09, 0.001, 0.0005)
        + 0.22 * tone(3710.0, seconds, 2.4) * fall(seconds, 0.055, 0.001, 0.0004)
    )
    thump = 0.45 * tone(88.0 + 48.0 * np.exp(-t / 0.018), seconds) * fall(seconds, 0.09, 0.001, 0.001)
    fade = np.clip((seconds - t) / 0.03, 0, 1)
    out = (0.85 * pop + 0.46 * crackle + 0.38 * zap + 0.50 * glass + thump) * fade
    return settled(out, 0.85)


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
        "tube_swing_1": tube_swing(0),
        "tube_swing_2": tube_swing(1),
        "tube_swing_3": tube_swing(2),
        "tube_cut": tube_cut(),
        "thermal_sear": thermal_sear(),
    }


def sounds_json() -> dict:
    return {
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
