"""Generates 千両屋 (Senryō-ya): the shopkeeper's yellow kei truck with its stall open, for apoc-trade.

The truck is one block, ``apoc_trade:senryou_truck``, in many cells (``part``); its models are drawn by
``tools/art/apoc_art/senryou.py``, which also decides which of the truck's cells it fills. This script reads that from the
block state the art wrote (so export the art first: ``uv run --project tools/art apoc-art export trade``), puts the
fixtures where ``tools/art/apoc_art/senryou_layout.py`` says, and clears the rest of the box to air.

Template: 4 x 5 x 7 (X = 0..3, Y = 0..4, Z = 0..6), the truck's nose to the north (Z = 0), its wheels on the ground at
Y = 0. X = 0 is the shop lane on the truck's left (west), under the awning, where customers stand at the counter;
the truck is X = 1..3. The shopkeeper stands in the aisle behind the counter: X = 2, Z = 2..5, her feet on the box's floor
at Y = 0.75. A data marker at her post (X = 2, Y = 1, Z = 4) brings her in when apoc-ark puts the stall in the landing
area: ``apoc_ark:entity apoc_companion:companion west {open_shop:1b}``, apoc-companion's companion facing the counter,
who opens shop where she stands; without apoc-companion, nobody (apoc-ark's camp markers). The rear doors are shut; open, they stand out a block behind it (Z = 7). Turn it as you like; do not
mirror it.

Run from the repository root: python tools/structures/build_senryou_ya.py
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).resolve().parent))
sys.path.insert(0, str(ROOT / 'tools/art'))

from nbt_writer import StructureBuilder  # noqa: E402
from apoc_art.senryou_layout import CELLS, FIXTURES, part  # noqa: E402

ASSETS = ROOT / 'apoc-trade/src/main/resources/assets/apoc_trade'
OUT = ROOT / 'apoc-trade/src/main/resources/data/apoc_trade/structure/senryou_ya.nbt'
LANE = 1
"""How far the truck's cells sit from the template's west side: the shop lane."""
KEEPER = (2, 1, 4)
"""Where the shopkeeper's marker is: in the aisle, under the lantern inside."""
KEEPER_MARKER = 'apoc_ark:entity apoc_companion:companion west {open_shop:1b}'


def truck_cells() -> list[tuple[int, int, int]]:
    """The truck's cells that have a model with its doors shut, from the block state the art wrote."""
    states = json.loads((ASSETS / 'blockstates/senryou_truck.json').read_text(encoding='utf-8'))['variants']
    cells = []
    for z in range(CELLS[2]):
        for y in range(CELLS[1]):
            for x in range(CELLS[0]):
                if not states[f'facing=north,open=false,part={part((x, y, z))}']['model'].endswith('/empty'):
                    cells.append((x, y, z))
    return cells


def build() -> StructureBuilder:
    b = StructureBuilder(CELLS[0] + LANE, CELLS[1], CELLS[2])
    b.clear_air(0, 0, 0, b.sx - 1, b.sy - 1, b.sz - 1)
    truck = truck_cells()
    for x, y, z in truck:
        b.set(x + LANE, y, z, 'apoc_trade:senryou_truck', {'facing': 'north', 'open': 'false', 'part': str(part((x, y, z)))})
    for (x, y, z), (name, state) in FIXTURES.items():
        assert (x, y, z) not in truck, f'{name} at {(x, y, z)} would stand in the truck'
        b.set(x + LANE, y, z, 'apoc_trade:' + name, state)
    assert b.get(*KEEPER)[0] == 'minecraft:air', 'the shopkeeper\'s post is not clear'
    b.set(*KEEPER, 'minecraft:structure_block', {'mode': 'data'},
          {'id': 'minecraft:structure_block', 'mode': 'DATA', 'metadata': KEEPER_MARKER})
    return b


if __name__ == '__main__':
    build().write_nbt(OUT)
