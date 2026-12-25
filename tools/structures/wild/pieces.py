"""Small things that stand alone in the land: heralds of a place some way off (SPEC 3.7), later what the looks strew (4.8).
Nothing to search in them, nobody there."""
from __future__ import annotations

from .wild_kit import *


def _patch(b, at: dict) -> None:
    """Other ground on those columns only: all else stays the land's."""
    for (x, z), name in at.items():
        b.set(x, 0, z, name)


def lantern_fallen() -> Wild:
    """One stone lantern that came down by a way nobody sees any more; moss has it. 5 x 5. Its fire box with the window lies to the south, from where one comes up."""
    b = Wild(5, 5, 3, 0, dice=31)
    _patch(b, {(x, z): "moss_ground" for x, z in ((1, 0), (2, 0), (0, 1), (1, 1), (2, 1), (3, 1), (1, 2), (2, 2), (3, 2), (4, 2), (1, 3), (2, 3), (2, 4))} | {(3, 3): "flagstone_path", (0, 3): "flagstone_path", (4, 1): "flagstone_path"})
    b.thing("stone_lantern_fallen", 1, 1, 1, "south")
    b.set(3, 1, 2, "stone_rubble", {"size": "small", "facing": "south"})
    for x, z, name in ((0, 1, "fern[variant=3]"), (3, 1, "moss_carpet_patch"), (2, 3, "leaf_litter"), (4, 2, "moss_carpet_patch"), (2, 0, "leaf_litter")):
        if b.get(x, 0, z)[0] == VOID:
            b.set(x, 0, z, "moss_ground")
        b.set(x, 1, z, name, {"facing": HORIZONTAL[(x + 2 * z) % 4]})
    return b


def strip() -> Wild:
    """A dead young tree with a strip of white cloth round it at breast height, towards whoever comes from below: this way up. 3 x 3."""
    b = Wild(3, 3, 7, 0, dice=8)
    b.set(1, 0, 1, UNDER)
    b.dead(1, 1, 1, 4, ((1, 2, 0), (0, 5, 0), (-1, 5, 0)))
    b.set(1, 1, 2, AIR)
    b.set(1, 2, 2, "white_strip", {"facing": "south"})
    return b


def umbrella_in_snow() -> Wild:
    """An open umbrella the wind took and dropped. 1 x 1: a wider one would be let into the ground on a slope."""
    b = Wild(1, 1, 2, 0, dice=5)
    b.set(0, 0, 0, UNDER)
    b.set(0, 1, 0, "left_behind[facing=west,thing=umbrella]")
    return b


def bench_in_snow() -> Wild:
    """A bench up to its seat in the snow, a travel bag on the ground beside it: somebody waited out here for the bus. 4 x 3; it looks south. The snow at its back hides
    the green tuft it is painted with."""
    b = Wild(4, 3, 2, 0, dice=5)
    for x in range(4):
        for z in range(3):
            b.set(x, 0, z, UNDER)
    for x in (0, 1):
        b.set(x, 1, 0, "snow_drift", {"layers": 6 + x})
        b.set(x, 1, 1, "street_bench[facing=south]")
        b.set(x, 1, 2, "snow_drift", {"layers": 5 - x})
    b.set(2, 1, 0, "snow_drift[layers=3]")
    b.set(2, 1, 1, "snow_drift[layers=4]")
    b.set(2, 1, 2, "left_behind[facing=south,thing=travel_bag]")
    b.set(3, 1, 2, "snow_drift[layers=1]")
    return b


PIECES = {"lantern_fallen": lantern_fallen, "strip": strip, "umbrella_in_snow": umbrella_in_snow, "bench_in_snow": bench_in_snow}
