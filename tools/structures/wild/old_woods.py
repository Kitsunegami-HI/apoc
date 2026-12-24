"""What the old woods are of, and the single things the land strews (SPEC 4.3, 4.8). Nothing to search in them, nobody there.

``old_*``: the parts apoc-land puts its old trees together of (``Look.Parts``): roots, lengths of trunk, tops. Their lowest layer stands on the
ground. All others (``Look.Pieces``): the lowest layer is the ground, where they bring any, and what stands on it is set on the land thing by
thing, so that a stone lies a block lower than the one uphill of it. Each is drawn on level ground, with what is to be seen to the south.
"""
from __future__ import annotations

import math

from .wild_kit import *


def _part(block: str, w: int, high: int, kind: str):
    def make() -> Wild:
        b = Wild(w, w, high - 1, 0)
        b.thing(block, 0, 0, 0, "north", hangs=True, kind=kind)
        return b
    return make


# ---------------------------------------------------------------- stones

STONES = (
    # Corners of the big ones and which way they lie; then what broke off them.
    dict(size=(6, 5), big=((0, 0, "south"), (3, 1, "west")), small=((2, 3, "medium"), (5, 3, "small"), (3, 0, "small"))),
    dict(size=(7, 6), big=((1, 0, "east"), (4, 1, "south"), (2, 3, "north")), small=((0, 2, "small"), (5, 4, "large"), (4, 4, "small"))),
    dict(size=(7, 5), big=((0, 1, "west"), (4, 0, "north")), small=((3, 2, "large"), (2, 3, "small"), (5, 3, "medium"))),
)


def _stones(n: int, make: str):
    """Two or three rocks that came down together, long ago. Fern stands where two of them meet."""
    def build() -> Wild:
        s = STONES[n]
        b = Wild(*s["size"], 3, 0, dice=61 + n)
        for x, z, facing in s["big"]:
            b.thing("boulder", x, 1, z, facing, make=make)
        for x, z, size in s["small"]:
            b.set(x, 1, z, "stone_rubble", {"size": size, "facing": HORIZONTAL[(x + z) % 4]})
        for z in range(b.d):
            for x in range(b.w):
                near = sum(1 for dx, _, dz in DIR_VEC.values() if b.inside(x + dx, z + dz) and b.get(x + dx, 1, z + dz)[0] == F + "boulder")
                if near and b.get(x, 1, z)[0] == VOID and b.roll(x, z) < .12 + .14 * near:
                    if make == "mossy":
                        b.set(x, 1, z, "fern" if b.roll(x, z, 1) < .55 else "moss_carpet_patch", {"facing": HORIZONTAL[(x + 2 * z) % 4]})
                    else:
                        b.set(x, 1, z, "dry_grass", {"facing": HORIZONTAL[(x + 2 * z) % 4]})
        return b
    return build


# ---------------------------------------------------------------- giants that lie

def _lying(lengths: int, kind: str, stump: str | None, n: int):
    """A great tree that came down, its lengths end to end. ``stump``: what is left standing of it, broken off, and the log lies before it as it fell."""
    def build() -> Wild:
        first = 5 if stump else 0
        b = Wild(first + 4 * lengths, 5 if stump else 4, 8 if stump else 3, 0, dice=83 + n)
        z = 1
        if stump:
            b.thing("great_roots", 0, 1, 0, "south", over=True, kind=stump)
            b.thing("great_trunk_top", 1, 4, 1, "south", hangs=True, kind=stump)
        for k in range(lengths):
            b.thing("great_log", first + 4 * k, 1, z, "east", kind=kind)
        green = kind == "mossy"
        for x in range(first, b.w):
            for at in (z - 1, z + 2):
                if b.get(x, 1, at)[0] != VOID or b.roll(x, at) > .34:
                    continue
                name = ("fern", "moss_carpet_patch", "leaf_litter")[int(3 * b.roll(x, at, 1))] if green else ("twigs", "dry_grass")[int(2 * b.roll(x, at, 1))]
                b.set(x, 1, at, name, {"facing": HORIZONTAL[(x + 2 * at) % 4]})
        return b
    return build


# ---------------------------------------------------------------- what people left

def wayside_jizo() -> Wild:
    """One old jizo by a path that nobody walks any more: of the path a few stones are left. Moss has closed over his face. Somebody brought him
    flowers and a cup, and has not come for them."""
    b = Wild(9, 5, 3, 0, dice=17)
    for x, z in ((0, 3), (1, 3), (1, 4), (3, 3), (4, 3), (4, 4), (5, 3), (7, 3), (7, 4), (8, 4)):
        b.set(x, 0, z, "flagstone_path")
    for x, z in ((3, 1), (4, 1), (5, 1), (3, 2), (4, 2), (5, 2), (4, 0), (6, 2), (2, 3), (3, 4), (6, 3)):
        b.set(x, 0, z, "moss_ground")
    b.thing("jizo", 4, 1, 1, "south", figure="moss")
    b.set(4, 1, 2, "offering_set[facing=south,kind=cup]")
    b.set(5, 1, 2, "offering_set[facing=south,kind=flowers]")
    b.set(3, 1, 1, "stone_rubble[facing=west,size=small]")
    for x, z, name in ((5, 1, "fern"), (3, 2, "moss_carpet_patch"), (4, 0, "fern"), (2, 3, "moss_carpet_patch"), (6, 2, "leaf_litter"), (7, 3, "leaf_litter"), (1, 4, "moss_carpet_patch"), (6, 3, "weeds")):
        b.set(x, 1, z, name, {"facing": HORIZONTAL[(x + 2 * z) % 4]})
    return b


def phone_in_the_field() -> Wild:
    """A phone box in high grass, and no road to it. Its wire was cut: it hangs down behind and ends in the grass."""
    b = Wild(9, 9, 4, 0, dice=5)
    b.thing("phone_booth", 4, 1, 4, "south")
    b.set(4, 0, 4, "weathered_concrete")
    for y in (1, 2):                      # out of its back, not off its roof: there it looked like an aerial
        b.set(4, y, 3, "steel_cable[facing=south,rise=9]")
    for z in range(9):
        for x in range(9):
            off = math.hypot(x - 4, z - 4)
            # Trodden down nowhere, but one sees the door from the south.
            if b.get(x, 1, z)[0] != VOID or off > 4.4 or b.roll(x, z) > 1.25 - .12 * off:
                continue
            if x == 4 and z in (5, 6):
                b.set(x, 1, z, "dry_grass[facing=north]")
                continue
            b.set(x, 1, z, "tall_dry_grass[half=lower]")
            b.set(x, 2, z, "tall_dry_grass[half=upper]")
    return b


PIECES = {
    **{f"old_roots_{kind}": _part("great_roots", 5, 3, kind) for kind in ("cedar", "dead", "burnt")},
    **{f"old_trunk_{kind}": _part("great_trunk", 3, 4, kind) for kind in ("cedar", "roped", "dead", "burnt")},
    **{f"old_top_{kind}": _part("great_trunk_top", 3, 4, kind) for kind in ("cedar", "dead", "burnt")},
    **{f"stones_{make}_{n}": _stones(n, make) for make in ("mossy", "grey") for n in range(3)},
    "lying_mossy_0": _lying(3, "mossy", None, 0), "lying_mossy_1": _lying(2, "mossy", "dead", 1), "lying_mossy_2": _lying(2, "mossy", None, 2),
    "lying_grey_0": _lying(3, "grey", None, 3), "lying_grey_1": _lying(2, "grey", "dead", 4),
    "lying_burnt_0": _lying(2, "burnt", None, 5), "lying_burnt_1": _lying(2, "burnt", "burnt", 6),
    "wayside_jizo": wayside_jizo,
    "phone_in_the_field": phone_in_the_field,
}
