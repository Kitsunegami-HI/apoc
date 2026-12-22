"""Writes the chosen art (decision 34) into the mods' own assets, where the jars ship it.

Each generator module that has art in a mod defines ``export(root) -> list[Path]``, writing exactly the files it owns
under that mod's ``src/main/resources/assets`` (``assets(root, module, namespace)``); running it again writes the same
bytes. A generator without ``export`` has nothing in the mod yet: anything that needs the mod's code to change first
(new blocks, model parts, sprites, items) waits for that code to reach main (see #83).
"""
from __future__ import annotations

import json
import re
from pathlib import Path

from . import (anomaly, arkkit, arkstyle, armour, gear, ordnance, ball_turret, beacon, bench, boss, bunker_kit, coastal_kit, commercial_kit, containers, drugs, emplacements, facility, facility_military, ferry, generator, goods, hazmat, hud,
               infected, loot, mags, medical, medical_facility_kit, merchants, nest, nest_kit, optics, pad, pod, prepper_kit, purifier, raid_loot_export, raider, safehouse_kit, rounds, senryou, suit, supply, supply_pod, surgery, trade, ui)

SOURCES = {
    'anomaly': (anomaly,),
    'ark': (pod, ferry, arkkit, arkstyle, raider),
    'facility': (facility, facility_military, bunker_kit, prepper_kit, medical_facility_kit, commercial_kit, coastal_kit, generator, hazmat, emplacements, ball_turret, safehouse_kit),
    'guns': (bench, rounds, mags, armour),
    'medical': (medical, drugs, suit, hud, surgery, purifier),
    'mobs': (infected, boss),
    'optics': (optics,),
    'gear': (gear, ordnance),
    'raid': (loot, containers, pad, goods, raid_loot_export, nest, nest_kit, supply, supply_pod, beacon),
    'trade': (trade, merchants, senryou),
    'ui': (ui,),
}
"""Which generators draw each mod's art."""


def assets(root: Path, module: str, namespace: str) -> Path:
    return root / f'apoc-{module}' / 'src/main/resources/assets' / namespace


def model_json(obj) -> str:
    """A model as JSON the way hand-written models look: indented, but each list of numbers on one line."""
    text = json.dumps(obj, ensure_ascii=False, indent=2)
    text = re.sub(r'\[\s+([-\d.,\s]+?)\s+\]', lambda m: '[' + ', '.join(v.strip() for v in m.group(1).split(',')) + ']', text)
    return text + '\n'


def modules() -> list[str]:
    """The mods that have exported art."""
    return sorted(m for m, gens in SOURCES.items() if any(hasattr(g, 'export') for g in gens))


def run(root: Path, module: str) -> list[Path]:
    return [f for g in SOURCES[module] if hasattr(g, 'export') for f in g.export(root)]
