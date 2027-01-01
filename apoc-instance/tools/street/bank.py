"""The land of the second stretch, from the footbridge on: the street's own level, the dike the street ends at, the river behind it, the fields and the hills round all of it.

The dike hides what is behind it from everybody in the street: seven high, and trees over the steps. Who stands on it sees the river, the fields, the safehouse and its balloon at once.
As in land.py all steps are whole blocks; the hills go on from those of the first stretch without a seam."""
from __future__ import annotations

import math
from collections import deque
from functools import lru_cache

from land import ROCK, SOIL, STONE, TURF
from scene import B, DEEP, FIRST, LOW, WIDE, Scene, waves, weed

F = "apoc_facility:"
TOWN = (FIRST, 22, 185, 64)                                             # level with the street
YARD = (137, 15, 166, 21)                                               # cut into the hill behind the clinic
END = 183                                                               # the last column of the asphalt
STEPS = range(42, 46)                                                   # the rows of the steps up the dike and, one on, of the way down to the bridge
WEST, TOP, RIVER, LEVEE = (186, 192), (193, 198), (207, 216), (217, 218)        # x from and to: the slope to the street, the top, the water, the low bank beyond
VALLEY = (11, 85)                                                       # the dike goes from hill to hill, z from and to
CREST, BERM, BED, WATER_AT = 7, 1, -4, -1
DOWN = (199, 204)                                                       # the slope to the river
FIELDS = (219, 22, 246, 74)
ROAD = range(43, 47)                                                    # the rows of the bridge and of the farm road
DITCH = 48
HOUSE = (246, 27, 267, 55)                                              # level ground for the safehouse; its template's corner is at SAFE
SAFE = (246, 0, 30)


def paddy(x, z):
    """Whether that is the floor of a field: a block lower than the road and than the ridges between them."""
    if not (220 <= x <= 244 and (24 <= z <= 41 or 50 <= z <= 72)):
        return False
    return x not in (220, 229, 237) and z not in (24, 32, 41, 50, 59, 67)


def slope(x, z):
    """The dike and the river in section, None for what is neither; the slopes do not run quite straight."""
    if not VALLEY[0] <= z <= VALLEY[1] or not WEST[0] <= x <= LEVEE[1]:
        return None
    off = 1 if waves(131, x // 4, z, 7) > .5 else 0
    if x <= WEST[1]:
        return (3, 3, 4, 5, 5, 6, 7, 7)[x - WEST[0] + (off if x > WEST[0] + 1 else 0)]
    if x <= TOP[1]:
        return CREST
    if x <= DOWN[1]:
        return CREST - 1 - (x - DOWN[0])
    if x < RIVER[0]:
        return BERM
    if x <= RIVER[1]:
        return BED + (1 if x in RIVER else 0)
    return BERM


@lru_cache(None)
def heights():
    """The top of the ground of every column from FIRST on, and how far each is from what people levelled (0 on it)."""
    flat = {}
    for x in range(FIRST, WIDE):
        for z in range(DEEP):
            got = slope(x, z)
            if got is not None:
                flat[x, z] = got
            elif paddy(x, z):
                flat[x, z] = -1
            elif any(a <= x <= c and b <= z <= d for a, b, c, d in (TOWN, YARD, FIELDS, HOUSE)):
                flat[x, z] = 0
    far, base, todo = dict.fromkeys(flat, 0), dict(flat), deque(flat)
    while todo:
        x, z = todo.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = x + dx, z + dz
            if n not in far and FIRST <= n[0] < WIDE and 0 <= n[1] < DEEP:
                far[n], base[n] = far[x, z] + 1, base[x, z]
                todo.append(n)
    out = {}
    for (x, z), t in far.items():
        if not t:
            out[x, z] = flat[x, z]
            continue
        b = base[x, z]
        wander = lambda seed, wide, much: much * (waves(seed, x, z, wide) - .5)
        t = max(1, t + 6.5 * (waves(31, x, z, 11) - .5) * min(1, (t - 1) / 5)) if t > 1 else 1
        open_ = max(0., min(1., (x - 196) / 22))                        # round the fields the hills lie lower and further back: there one is to see the sky
        crest = 17 - 4 * open_ + wander(3, 17, 9)
        rim = 19 - 3.5 * open_ + wander(4, 13, 7) - 1.7 * max(0, min(WIDE - 1 - x, z, DEEP - 1 - z) - 2 + wander(5, 6, 4))
        h = b + 2.8 + (1.15 - .25 * open_) * (t - 1) + wander(21, 7, 3.4) * min(1, t / 3)
        out[x, z] = round(max(min(h, max(crest, b + 2.8)), min(rim, h + 3)))
    for (x, z), h in list(out.items()):                                 # ledges, as in land.py
        if far[x, z] > 1:
            high = 1 if waves(45, x, z, 10) < .3 else 2 if waves(45, x, z, 10) < .62 else 3
            off = high * waves(46, x, z, 8)
            out[x, z] = round(high * math.floor((h + off) / high + .5) - off)
    for x, z in out:                                                    # and nobody climbs them from the level
        if far[x, z] == 1:
            least = max(out[n] for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)) if n in flat)
            out[x, z] = max(out[x, z], least + 2)
    return out, far


def ground(b: Scene):
    tops, far = heights()
    for (x, z), h in tops.items():
        for y in range(LOW, h + 1):
            b.set(x, y, z, "minecraft:bedrock" if y == LOW else STONE if y < h - 3 else F + SOIL)
        b.put(x, h, z, TURF)
    b.fill(FIRST, 0, 41, END, 0, 47, "asphalt_road")
    hill = [c for c in tops if far[c]]
    b.crags(hill, least=3)
    for x, z in hill:                                                   # the foot of the cut is held by a wall, as it is along the first stretch; not where the river comes out of the rock
        if far[x, z] == 1 and not (DOWN[0] <= x <= LEVEE[1]):
            foot = min(tops[n] for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)) if n in tops and not far[n])
            for y in range(foot + 1, min(tops[x, z], foot + 3) + 1):
                b.put(x, y, z, "dry_stone_wall")
    dike(b)
    river(b)
    fields(b)


def dike(b):
    """Turf on both sides; to the street it stands on an old wall of stone, to the river on steps of concrete, of which the years have taken some back."""
    r = b.rng
    for z in range(VALLEY[0], VALLEY[1] + 1):
        for y in range(1, 4):
            b.put(WEST[0], y, z, "dry_stone_wall")
        for x in range(DOWN[0], DOWN[1] + 1):
            h = slope(x, z)
            if waves(133, x, z, 5) < .62:
                b.put(x, h, z, "weathered_concrete")
        for x in (205, 206, *range(LEVEE[0], LEVEE[1] + 1)):
            b.put(x, BERM, z, "weathered_concrete" if x in (206, LEVEE[0]) else "road_gravel_shoulder" if r.random() < .5 else TURF)
        for x in range(TOP[0], TOP[1] + 1):                             # the track on top
            if x in (195, 196) and r.random() < .85 or x in (194, 197) and r.random() < .3:
                b.put(x, CREST, z, "road_gravel_shoulder")


def river(b):
    """Two walls of concrete, silt between them, and what is left of the water."""
    for z in range(VALLEY[0], VALLEY[1] + 1):
        for x in range(RIVER[0], RIVER[1] + 1):
            bed = slope(x, z)
            b.put(x, bed, z, "road_gravel_shoulder" if (x + z) % 3 else SOIL)
            for y in range(bed + 1, WATER_AT + 1):
                b.set(x, y, z, "minecraft:water", {"level": "0"})
        for x in (206, 217):
            for y in range(BED, BERM):
                b.put(x, y, z, "weathered_concrete")


def fields(b):
    r = b.rng
    x0, z0, x1, z1 = FIELDS
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            h = heights()[0][x, z]
            if z in ROAD:
                b.put(x, h, z, "road_gravel_shoulder" if z in (43, 46) or r.random() < .8 else SOIL)
            elif paddy(x, z):
                b.put(x, h, z, "cracked_mud" if waves(141, x, z, 6) > .66 else SOIL)
            elif r.random() < .25:
                b.put(x, h, z, SOIL)
        for z in (DITCH - 1, DITCH + 1):
            b.put(x, 0, z, "quay_concrete")
        b.put(x, 0, DITCH, None)
        b.put(x, -1, DITCH, "quay_concrete" if r.random() < .6 else SOIL)


def wood(b, clear, low):
    """Trees on the hills of the second stretch; `low` says of a column that what grows there must stay under the line of sight to the balloon."""
    tops, far = heights()
    r, stands = b.rng, []
    spots = [c for c in tops if far[c] >= 2 and c not in clear and FIRST + 2 <= c[0] <= WIDE - 4 and 3 <= c[1] <= DEEP - 4]
    r.shuffle(spots)
    for x, z in spots:
        h = tops[x, z]
        apart = 3.2 + 2.6 * waves(61, x, z, 14)
        if any(math.hypot(x - a, z - c) < apart for a, c in stands):
            continue
        near, kind = far[x, z] <= 3, r.random()
        if near and kind < .55:
            continue
        shape, least, most, leaf = ("cedar", 12, 19, "town_leaves_pine") if kind < .72 and not near else ("broadleaf", 5, 9, "town_leaves") if kind < .93 else ("dead", 6, 10, None)
        if low(x, z):
            if shape == "cedar":
                continue
            least, most = 4, 5
        trunk, branch = ("bare_trunk", "bare_branch") if shape == "dead" else ("town_trunk", "town_branch")
        if h + most + 3 > b.top:
            least, most = b.top - h - 9, b.top - h - 4
        try:
            stood = b.tree(x, h + 1, z, shape, least, most, leaf=leaf, trunk=trunk, branch=branch)
        except AssertionError:
            continue
        if stood:
            stands.append((x, z))
    b.earthed()


def undergrowth(b, clear=()):
    """On the hills and on the slopes of the dike."""
    tops, far = heights()
    r = b.rng
    for (x, z), h in tops.items():
        bank = WEST[0] <= x <= DOWN[1]
        if not (far[x, z] or bank) or (x, z) in clear or b.name(x, h, z) not in (TURF, SOIL, "moss_ground", "weathered_concrete") or b.name(x, h + 1, z):
            continue
        k, damp = r.random(), waves(71, x, z, 9)
        if b.name(x, h, z) == "weathered_concrete":
            if k < .16:
                b.put(x, h + 1, z, weed(r))
            continue
        if k > (.5 if bank else .3) + .35 * damp:
            continue
        what = r.random()
        if bank and TOP[0] <= x <= TOP[1]:
            b.put(x, h + 1, z, weed(r) if what < .8 else f"dry_grass[facing={r.choice(B.SIDES)}]")
        elif what < .16:
            b.put(x, h + 1, z, "shrub")
        elif what < (.2 if bank else .42):
            b.put(x, h + 1, z, f"fern[facing={r.choice(B.SIDES)}]")
        elif what < (.42 if bank else .5) and b.name(x, h + 2, z) is None:
            b.big(x, h + 1, z, "silver_grass", r.choice(B.SIDES))
        elif what < (.66 if bank else .5):
            b.put(x, h + 1, z, f"dry_grass[facing={r.choice(B.SIDES)}]")
        else:
            b.put(x, h + 1, z, weed(r))
