"""Writes the chosen art (decision 34) into the mods' own assets, where the jars ship it.

Each generator module that has art in a mod defines ``export(root) -> list[Path]``, writing exactly the files it owns
under that mod's ``src/main/resources/assets`` (``assets(root, module, namespace)``); running it again writes the same
bytes. A generator without ``export`` has nothing in the mod yet: anything that needs the mod's code to change first
(new blocks, model parts, sprites, items) waits for that code to reach main (see #83).
"""
from __future__ import annotations

from pathlib import Path

from . import hud, infected, loot, medical, pod, trade

SOURCES = {
    'ark': (pod,),
    'medical': (medical, hud),
    'mobs': (infected,),
    'raid': (loot,),
    'trade': (trade,),
}
"""Which generators draw each mod's art."""


def assets(root: Path, module: str, namespace: str) -> Path:
    return root / f'apoc-{module}' / 'src/main/resources/assets' / namespace


def modules() -> list[str]:
    """The mods that have exported art."""
    return sorted(m for m, gens in SOURCES.items() if any(hasattr(g, 'export') for g in gens))


def run(root: Path, module: str) -> list[Path]:
    return [f for g in SOURCES[module] if hasattr(g, 'export') for f in g.export(root)]
