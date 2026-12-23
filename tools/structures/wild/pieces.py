"""Small things that stand alone in the land: heralds of a place some way off (SPEC 3.7), later what the looks strew (4.8).
Nothing to search in them, nobody there."""
from __future__ import annotations

from .wild_kit import *


def _patch(b, at: dict) -> None:
    """Other ground on those columns only: all else stays the land's."""
    for (x, z), name in at.items():
        b.set(x, 0, z, name)


def lantern_fallen() -> Wild:
    """One stone lantern that came down by a way nobody sees any more; moss has it. 5 x 5."""
    b = Wild(5, 5, 3, 0, dice=31)
    _patch(b, {(x, z): "moss_ground" for x, z in ((1, 0), (2, 0), (0, 1), (1, 1), (2, 1), (3, 1), (1, 2), (2, 2), (3, 2), (4, 2), (1, 3), (2, 3), (2, 4))} | {(3, 3): "flagstone_path", (0, 3): "flagstone_path", (4, 1): "flagstone_path"})
    b.thing("stone_lantern_fallen", 1, 1, 1, "east")
    b.set(3, 1, 2, "stone_rubble", {"size": "small", "facing": "south"})
    for x, z, name in ((1, 3, "fern[variant=1]"), (0, 1, "fern[variant=3]"), (3, 1, "moss_carpet_patch"), (2, 3, "leaf_litter"), (4, 2, "moss_carpet_patch"), (2, 0, "leaf_litter")):
        if b.get(x, 0, z)[0] == VOID:
            b.set(x, 0, z, "moss_ground")
        b.set(x, 1, z, name, {"facing": HORIZONTAL[(x + 2 * z) % 4]})
    return b


def strip() -> Wild:
    """A dead young tree with a strip of white cloth on a low branch, at breast height: this way up. 3 x 3."""
    b = Wild(3, 3, 7, 0, dice=8)
    b.set(1, 0, 1, UNDER)
    for y in range(1, 6):
        b.set(1, y, 1, "town_trunk[axis=y]" if y < 4 else "town_branch")
    b.set(2, 2, 1, "town_branch")
    b.set(2, 3, 1, "town_branch")
    b.set(0, 4, 1, "town_branch")
    b.set(1, 6, 1, "town_branch")
    from .wild_kit import join
    join(b, list({(x, y, z) for x in range(3) for y in range(8) for z in range(3)}))
    b.set(1, 1, 0, AIR)
    b.set(1, 2, 0, "white_strip", {"facing": "north"})
    return b


PIECES = {"lantern_fallen": lantern_fallen, "strip": strip}
