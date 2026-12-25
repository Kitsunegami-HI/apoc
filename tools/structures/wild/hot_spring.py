"""野湯, a hot spring in the snow that nobody owns. 21 x 18, level; the plan's coordinates.

Was: people from the valley laid black stones round it and three planks to undress on, and told no guest of the inn where it is. It steams as it
always did, and no snow lies within three steps of it; moss is green there in January.

What happened: somebody came through the snow, alone, folded his clothes, weapon belt under the shirt, set his boots beside them with their toes to
the water, and went in. The clothes are still folded. Nothing else is told: no blood, no tracks, nothing in the water.

South, where one comes from; the basket stands on the planks, seen before the water, the water and its steam behind it.

Dressings: 0 as told; 1 mirrored: a stone figure in a cap sits by the water in place of the clothes, a cup before it, and a pail that is clean, so somebody does come here;
2 two pools, a larger and a smaller one: a rucksack and a bedroll by a fire that is out, for it is the one warm place for a night, and he left in a hurry.
"""
from __future__ import annotations

from .wild_kit import *

MISSING = {
    "a towel hung over a branch": "left out: the one in the basket says it",
}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:snow_field": 5, "#apoc_land:snow_wood": 7, "#apoc_land:high_snow": 3},
    "site": {"type": "level", "slope": 4},
    "parts": [{}],
    "quiet": True,
}
# From the south, over the clothes to the water; low over the water from the west; from above.
SHOTS = {"clothes": {"eye": (10.4, 2.7, 16.6), "look": (10, .6, 8), "fans": [((10, 6, 8), 14)], "fov": 65},
         "water": {"eye": (2.4, 1.9, 9.5), "look": (12, .4, 7.4), "fov": 65}}
WAY_IN = [(10, 1, 17)]
DRESSINGS = 3
LOOK = "snow_wood"

W, D, LOW, TOP_ = 21, 18, -5, 8
ABOUT = {0: None, 1: (W - 1) / 2, 2: None}
# Pools: middle, half as long along x and along z.
POOLS = {0: ((10, 7, 5.6, 4.0),), 1: ((10, 7, 5.6, 4.0),), 2: ((8.4, 7.4, 4.8, 3.8), (15.6, 5.4, 2.3, 2.0))}


def away(n: int, x: int, z: int, b: Wild) -> float:
    """How far out from the nearest pool, 1 at its edge; the edge goes in and out by the dice."""
    return min(((x - cx) / rx) ** 2 + ((z - cz) / rz) ** 2 for cx, cz, rx, rz in POOLS[n]) ** .5 + .22 * (waves(b.dice ^ 21, x, z, 3) - .5)


def beside(cells: set, x: int, z: int) -> bool:
    return any((x + dx, z + dz) in cells for dx, _, dz in DIR_VEC.values() if dx or dz)


def ground(b: Wild, n: int) -> tuple[set, set]:
    pool = {(x, z) for x in range(2, W - 2) for z in range(2, D - 5) if away(n, x, z, b) < 1}
    # Where one goes in a step, then it is deep enough to sit.
    deep = {(x, z) for x, z in pool if not any((x + dx, z + dz) not in pool for dx in (-1, 0, 1) for dz in (-1, 0, 1))}
    rim = {(x, z) for x in range(W) for z in range(D) if (x, z) not in pool and any((x + dx, z + dz) in pool for dx in (-1, 0, 1) for dz in (-1, 0, 1))}

    def warm(x, z):
        return away(n, x, z, b) - 1 < .26 + .42 * waves(b.dice ^ 7, x, z, 3)

    def top(x, z, y):
        if (x, z) in pool:
            return "spring_stone"
        if (x, z) in rim:
            return "spring_rock"
        if not warm(x, z):
            return TOP
        luck = waves(b.dice ^ 9, x, z, 3)
        return "moss_ground" if luck > .3 else "spring_rock"            # on neither does snow lie

    b.ground(lambda x, z: -2 if (x, z) in deep else -1 if (x, z) in pool else 0, top=top, under=2, air=TOP_)
    for x, z in pool:
        for y in range(-1 if (x, z) in deep else 0, 1):
            b.set(x, y, z, WATER)
    for x, z in rim:
        b.set(x, -1, z, "spring_rock")                                 # one sees it through the water
    return pool, rim


def stones(b: Wild, n: int, pool: set, rim: set, keep: set) -> None:
    """The stones stand higher at the back and the sides, by one, here and there by two; in front one steps over them."""
    for x, z in sorted(rim):
        if (x, z) in keep or z > 9:
            continue
        luck = b.roll(x, z, 3)
        if luck < .46 or z < 4 and luck < .7:
            b.set(x, 1, z, "spring_rock")
            if z < 5 and luck < .13:
                b.set(x, 2, z, "spring_rock")


def planks(b: Wild, x0: int, x1: int, z: int, pool: set) -> set:
    """Three old planks at the water, level with the ground."""
    cells = {(x, z_) for x in range(x0, x1 + 1) for z_ in (z, z + 1)}
    for x, z_ in cells:
        b.set(x, 0, z_, "halt_deck", {"facing": "north"})
        b.kept.add((b.x(x), z_))
    return cells


def growth(b: Wild, n: int, pool: set, rim: set) -> None:
    for z in range(D):
        for x in range(W):
            if (x, z) in pool or (b.x(x), z) in b.kept or not b.free(x, 1, z):
                continue
            on, luck = b.get(x, 0, z)[0], b.roll(x, z, 4)
            if on == F + "moss_ground":
                if luck < .2:
                    b.strew("fern", x, z, 0, variant=int(4 * b.roll(x, z, 3)))
                elif luck < .34:
                    b.strew("weeds", x, z, 0, variant=int(4 * b.roll(x, z, 3)))
                elif luck < .44:
                    b.strew("dry_grass", x, z, 0)
            elif on == F + "spring_rock" and (x, z) not in rim:
                if luck < .3:
                    b.strew("stone_rubble", x, z, 0, size="small" if luck < .2 else "medium")
            elif on == TOP and luck < .16:
                b.strew("dwarf_bamboo", x, z, 0)
            elif on == TOP and luck < .24:
                b.strew("dry_grass", x, z, 0)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=2025 + 31 * n)
    with b.flipped(ABOUT[n]):
        pool, rim = ground(b, n)
        front = lambda x: max(z for px, z in pool if px == x) + 1
        at = {0: 9, 1: 9, 2: 6}[n]
        z = max(front(x) for x in range(at, at + 3))
        for x in range(at, at + 3):                                     # no gap between them and the water
            for up in range(front(x), z):
                b.set(x, 0, up, "spring_rock")
        keep = planks(b, at, at + 2, z, pool) | {(x, front(x)) for x in range(at - 1, at + 4) if any(px == x for px, _ in pool)}
        stones(b, n, pool, rim, keep)
        if n == 0:
            b.find(at, z + 1, 1, "clothes_basket", "suitcase", 15, "north", "what he had in his pockets")
            b.set(at + 2, 1, z + 1, "bath_bucket[facing=north]")
        elif n == 1:
            b.thing("jizo", at + 4, 1, z + 1, "north", figure="cap")
            b.set(at + 4, 1, z, "offering_set[facing=north,kind=cup]")
            b.set(at, 1, z + 1, "bath_bucket[facing=east]")
            b.find(at + 5, z + 2, 1, "loot_container[look=sack]", "sack", 10, "north", "what was brought for whoever comes next")
        else:
            b.set(at + 2, 1, z + 1, "bath_bucket[facing=north]")
            b.set(11, 1, 13, "burnt_drum")
            b.set(9, 1, 14, "left_behind[facing=east,thing=bedding]"); b.set(10, 1, 15, "left_behind[facing=north,thing=flask]")
            b.find(8, 15, 1, "loot_container[look=suitcase]", "suitcase", 15, "east", "what he did not go back for")
            b.marker(14, 14, 1, (1, 1), .4)
        for x in range(8, 13):                                          # the way in stays free
            for z_ in range(z + 2, D):
                b.kept.add((b.x(x), z_))
        growth(b, n, pool, rim)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-4, -5, -4], [24, 9, 21]]},
    "plan": {"yaw": 180, "pitch": 89, "cut": [[-4, -5, -4], [24, 5, 21]]},
}
