"""How 千両屋 (the shopkeeper's truck, ``senryou.py``) and its structure template (``tools/structures/build_senryou_ya.py``)
share out its cells: plain Python, so the structure script can read it without the art's libraries.

The truck's cells: x across from its left (the shop side) to its right, y up, z back from the nose; facing north its left
is the west. The shop lane, where the customers stand under the awning, is x = -1.
"""
from __future__ import annotations

CELLS = (3, 5, 7)
"""The truck's cells: across, up, along."""

FIXTURES = {
    # Where the stall's fixtures stand: block (in apoc_trade), its state. The maneki-neko sits half a block down, on
    # the counter in the cell under her.
    (0, 2, 3): ('maneki_neko', {'facing': 'west', 'low': 'true'}),
    (0, 3, 3): ('noren', {'facing': 'west', 'glyph': 'sen'}),
    (0, 3, 4): ('noren', {'facing': 'west', 'glyph': 'ryo'}),
    (0, 3, 5): ('noren', {'facing': 'west', 'glyph': 'ya'}),
    (-1, 3, 2): ('chochin', {}),
    (-1, 3, 6): ('chochin', {}),
    (1, 3, 4): ('chochin', {}),
    (1, 4, 2): ('crystal_lantern', {}),
}

AISLE = tuple((1, y, z) for y in (1, 2) for z in range(2, 6))
"""Where the shopkeeper stands, behind the counter (her feet on the box's floor, three quarters of a block up): nothing
of the truck is there."""

FREE = frozenset(FIXTURES) | frozenset(AISLE)
"""Cells the truck leaves to others."""


def part(cell) -> int:
    """The truck block's ``part`` for a cell."""
    return cell[0] + CELLS[0] * (cell[1] + CELLS[1] * cell[2])
