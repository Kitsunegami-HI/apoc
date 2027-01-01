"""The land of the second stretch, from the footbridge on: the street's own level, the dike the street ends at, the river behind it, the fields and the hills round all of it.

The dike hides what is behind it from everybody in the street: seven high, and trees over the steps. Who stands on it sees the river, the fields, the safehouse and its balloon at once;
the woods round them keep to the edges, low, so that it is trees that close the view and not a hillside.
As in land.py all steps are whole blocks; the hills go on from those of the first stretch without a seam."""
from __future__ import annotations

import math
from collections import deque
from functools import lru_cache

from land import SOIL, STONE, TURF
from scene import B, DEEP, FIRST, LOW, WIDE, Scene, waves, weed

F = "apoc_facility:"
TOWN = (FIRST, 22, 185, 64)                                             # level with the street
YARD = (135, 15, 167, 21)                                               # cut into the hill behind the clinic
END = 183                                                               # the last column of the asphalt
STEPS = range(42, 46)                                                   # the rows of the steps up the dike and, one on, of the way down to the bridge
WEST, TOP, RIVER, LEVEE = (186, 192), (193, 197), (207, 216), (217, 218)        # x from and to: the slope to the street, the top, the water, the low bank beyond
VALLEY = (5, 90)                                                        # the dike and the river go from wood to wood, z from and to
CREST, BERM, BED, WATER_AT = 7, 1, -4, -1
DOWN = (198, 203)                                                       # the slope to the river
ROAD = range(43, 47)                                                    # the rows of the bridge and of the farm road
DITCH = 48
SAFE = (246, 0, 30)                                                     # the corner of the safehouse's template
HOUSE = (245, 28, 267, 54)                                              # what is kept level for it
# The fields, strip by strip from the north: rows from and to, how high the ridges round them stand (the floor lies one lower), where ridges cross them. The outer strips are a step higher.
STRIPS = ((15, 23, 1, (227, 241)), (25, 32, 0, (232, 244)), (34, 41, 0, (224, 237)), (50, 56, 0, (229, 243)), (58, 66, 0, (222, 236)), (68, 78, 1, (231, 246)))
BALLOON = (257, 21.5, 36)


def paddy(x, z):
    """How high the ridges round that field are if this is its floor, else None."""
    for z0, z1, high, ends in STRIPS:
        if z0 <= z <= z1 and 220 <= x <= 262 and x not in ends and not (HOUSE[0] - 1 <= x and HOUSE[1] - 1 <= z <= HOUSE[3] + 1):
            return high
    return None


def open_land(x, z):
    """Whether that column lies in the valley, between the woods: their edge wanders."""
    if x < RIVER[0]:
        return False
    north = 10 + 5 * (waves(151, x, 0, 13) - .5) + 3 * waves(152, x, 0, 5) + max(0, x - 256) * .5
    south = 85 - 6 * (waves(153, x, 0, 15) - .5) - 2 * waves(154, x, 0, 6) - max(0, x - 250) * .6
    east = 269 - 4 * (waves(155, 0, z, 12) - .5) - abs(z - 42) * .06
    return north <= z <= south and x <= east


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
    """The top of the ground of every column from FIRST on, and how far each is from what is level or people's work (0 on it)."""
    flat = {}
    for x in range(FIRST, WIDE):
        for z in range(DEEP):
            got = slope(x, z)
            if got is not None:
                flat[x, z] = got
            elif any(a <= x <= c and b <= z <= d for a, b, c, d in (TOWN, YARD, HOUSE)):
                flat[x, z] = 0
            elif x > LEVEE[1] and open_land(x, z):
                high = paddy(x, z)
                flat[x, z] = high - 1 if high is not None else 1 if z < 24 or z > 67 else 0
    far, base, todo = dict.fromkeys(flat, 0), dict(flat), deque(flat)
    while todo:
        x, z = todo.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = x + dx, z + dz
            if n not in far and FIRST <= n[0] < WIDE and 0 <= n[1] < DEEP:
                far[n], base[n] = far[x, z] + 1, max(0, base[x, z]) if x > LEVEE[1] else base[x, z]
                todo.append(n)
    out = {}
    for (x, z), steps in far.items():
        if not steps:
            out[x, z] = flat[x, z]
            continue
        b = base[x, z]
        wander = lambda seed, wide, much: much * (waves(seed, x, z, wide) - .5)
        edge = min(WIDE - 1 - x, z, DEEP - 1 - z)
        # Round the town: cut into the hill, as along the first stretch
        t = max(1, steps + 6.5 * (waves(31, x, z, 11) - .5) * min(1, (steps - 1) / 5)) if steps > 1 else 1
        rim = 19 + wander(4, 13, 7) - 1.7 * max(0, edge - 2 + wander(5, 6, 4))
        hill = b + 2.8 + 1.15 * (t - 1) + wander(21, 7, 3.4) * min(1, t / 3)
        hill = max(min(hill, max(17 + wander(3, 17, 9), b + 2.8)), min(rim, hill + 3))
        # Round the fields: low, in few and long shelves, in places no more than a slope of grass under the trees; highest in the corners
        corner = max(0, 14 - min(z, DEEP - 1 - z) - (WIDE - 1 - x)) * .35
        top, up, kind = 10.5 + corner + wander(161, 15, 3), steps / (steps + edge), waves(162, x, z, 19)
        low = 1 + (top - 1) * (max(0, up - .5) * 2) ** .8 if kind < .42 else 1.3 + (top - 1.3) * up ** .85
        low = max(low, b + (1 if b < CREST else .6))
        open_ = max(0., min(1., (x - 184) / 14))
        h, near = hill + (low - hill) * open_, steps == 1
        high = (1 if waves(45, x, z, 10) < .3 else 2 if waves(45, x, z, 10) < .62 else 3) if open_ < .5 else 1 if kind < .42 else 3 if kind < .7 else 4
        off = high * waves(46, x, z, 8 if open_ < .5 else 17)
        out[x, z] = round(h) if near else round(high * math.floor((h + off) / high + .5) - off)
        if near:
            least = max(flat[n] for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)) if n in flat)
            out[x, z] = max(out[x, z], least + (2 if x < 200 else 1))
    return out, far


@lru_cache(None)
def margin():
    """How far each level column east of the river lies from the woods, counted round corners too."""
    _, far = heights()
    out = {c: 0 for c in far if far[c] and c[0] > LEVEE[0]}
    todo = deque(out)
    while todo:
        x, z = todo.popleft()
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                n = x + dx, z + dz
                if n not in out and n in far and n[0] > LEVEE[1]:
                    out[n] = out[x, z] + 1
                    todo.append(n)
    return out


def ground(b: Scene):
    tops, far = heights()
    for (x, z), h in tops.items():
        for y in range(LOW, h + 1):
            b.set(x, y, z, "minecraft:bedrock" if y == LOW else STONE if y < h - 3 else F + SOIL)
        b.put(x, h, z, TURF)
    b.fill(FIRST, 0, 41, END, 0, 47, "asphalt_road")
    hill = [c for c in tops if far[c]]
    b.crags(hill, least=3)
    for x, z in hill:                                                   # round the town the foot of the cut is held by a wall, as it is along the first stretch
        if far[x, z] == 1 and x < DOWN[0]:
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
        for x in (*range(DOWN[1] + 1, RIVER[0]), *range(LEVEE[0], LEVEE[1] + 1)):
            b.put(x, BERM, z, "weathered_concrete" if x in (206, LEVEE[0]) else "road_gravel_shoulder" if r.random() < .5 else TURF)
        for x in range(TOP[0], TOP[1] + 1):                             # the track on top
            if x in (195, 196) and r.random() < .85 or x in (194, 197) and r.random() < .3:
                b.put(x, CREST, z, "road_gravel_shoulder")


def bar(x, z):
    """How high silt lies in the river there, None where there is water over its bed: in banks along the walls, in the south from side to side."""
    if not RIVER[0] <= x <= RIVER[1]:
        return None
    wall = min(x - RIVER[0], RIVER[1] - x)
    much = 1.25 * waves(171, x, z, 9) + .5 * waves(172, x, z, 4) - .16 * wall - (.25 if 38 <= z <= 51 else 0) + max(0, z - 74) * .05 + max(0, 15 - z) * .05
    return 0 if much > .98 else -1 if much > .78 else None


def river(b):
    """Two walls of concrete, silt between them, and what is left of the water. In the north it comes over an old weir, in the south it goes under the wood."""
    r = b.rng
    for z in range(VALLEY[0], VALLEY[1] + 1):
        for x in range(RIVER[0], RIVER[1] + 1):
            bed, silt = slope(x, z), bar(x, z)
            b.put(x, bed, z, "road_gravel_shoulder" if (x + z) % 3 else SOIL)
            for y in range(bed + 1, WATER_AT + 1):
                if silt is None:
                    b.set(x, y, z, "minecraft:water", {"level": "0"})
                else:
                    b.put(x, y, z, SOIL)
            if silt is not None:
                b.put(x, silt, z, TURF if r.random() < .5 * silt + .6 else "road_gravel_shoulder")
        for x in (206, 217):
            for y in range(BED, BERM):
                b.put(x, y, z, "weathered_concrete")
    for z in (VALLEY[0], VALLEY[0] + 1):                                # the weir: a notch in the middle, a little water before it
        for x in range(RIVER[0] - 1, RIVER[1] + 2):
            for y in range(BED, 5 - 2 * (210 <= x <= 213)):
                b.put(x, y, z, "weathered_concrete")


def reeds(b):
    """On the silt and along the top of the walls."""
    r = b.rng
    for z in range(VALLEY[0] + 2, VALLEY[1] + 1):
        for x in range(RIVER[0], RIVER[1] + 1):
            silt, k = bar(x, z), r.random()
            if silt is None or b.name(x, silt + 1, z) or b.name(x, silt + 2, z):
                continue
            if k < .5:
                b.put(x, silt + 1, z, "dead_reeds" if r.random() < .45 else "tall_dry_grass")
            elif k < .66:
                b.big(x, silt + 1, z, "silver_grass", r.choice(B.SIDES))
            elif k < .8:
                b.put(x, silt + 1, z, f"stone_rubble[facing={r.choice(B.SIDES)}]" if r.random() < .3 else weed(r))


def fields(b):
    """The lane, the channel beside it, the strips with their ridges, and round all of it the fence that kept the boars out."""
    r, (tops, far) = b.rng, heights()
    for (x, z), h in tops.items():
        if x <= LEVEE[1] or far[x, z]:
            continue
        if z in ROAD and x < 248:
            b.put(x, h, z, "road_gravel_shoulder" if r.random() < (.9 if z in (43, 46) else .6) else SOIL if r.random() < .7 else TURF)
        elif paddy(x, z) is not None:
            b.put(x, h, z, "cracked_mud" if waves(141, x, z, 6) > .72 else SOIL)
        elif r.random() < .2:
            b.put(x, h, z, SOIL)
    for x in range(LEVEE[1] + 1, HOUSE[0]):
        for z in (DITCH - 1, DITCH + 1):
            if waves(142, x, z, 4) > .22:
                b.put(x, 0, z, "quay_concrete")
        b.put(x, 0, DITCH, None)
        b.put(x, -1, DITCH, "quay_concrete" if r.random() < .6 else SOIL)
    for (x, z), m in margin().items():
        if m == 2 and x > LEVEE[1] + 2:
            y = tops[x, z] + 1
            b.put(x, y, z, "wire_mesh_fence")
            b.put(x, y + 1, z, "wire_mesh_fence")


def grass(b):
    """What has come up on the fields since: each has its own, thick in the middle, thin along the lane."""
    r, (tops, far) = b.rng, heights()
    for (x, z), h in sorted(tops.items()):
        if x <= LEVEE[1] or far[x, z] or (x, z) in b.kept or b.name(x, h + 1, z) or b.name(x, h + 2, z) or b.name(x, h, z) not in (SOIL, TURF, "cracked_mud", "road_gravel_shoulder"):
            continue
        if z in ROAD:
            if r.random() < (.16 if z in (44, 45) else .3):
                b.put(x, h + 1, z, weed(r))
            continue
        high, k = paddy(x, z), r.random()
        if high is None:                                                # ridges, verges, the edge of the wood
            if k < .5:
                b.put(x, h + 1, z, f"dry_grass[facing={r.choice(B.SIDES)}]" if r.random() < .45 else weed(r))
            elif k < .56 and abs(z - 44.5) > 6:
                b.big(x, h + 1, z, "silver_grass", r.choice(B.SIDES))
            continue
        which, thick = int(4.99 * waves(144, x // 2, z, 9)), waves(145, x, z, 5)
        if k > .25 + .75 * thick:
            continue
        if which == 0:
            b.put(x, h + 1, z, f"dry_grass[facing={r.choice(B.SIDES)}]")
        elif which == 1:
            b.put(x, h + 1, z, "dead_reeds" if r.random() < .7 else "tall_dry_grass")
        elif which in (2, 3):
            b.put(x, h + 1, z, "tall_dry_grass" if r.random() < .72 else f"dry_grass[facing={r.choice(B.SIDES)}]")
        elif r.random() < .55:
            b.big(x, h + 1, z, "silver_grass", r.choice(B.SIDES))
        else:
            b.put(x, h + 1, z, weed(r))


def under_sight(x, z):
    """How high anything may reach there so that the balloon stands over it for who looks from the dike; no limit beside that line."""
    along = (x - 195) / (BALLOON[0] - 195)
    if along < .1 or abs(z - 44 - along * (BALLOON[2] - 44)) > 7 * max(1, along):
        return 99
    return 9.6 + along * (BALLOON[1] - 5 - 9.6)


def wood(b, clear=()):
    """Trees on the hills: round the town as along the first stretch, round the fields a belt of old cedars and what grew up before them, close behind the safehouse."""
    tops, far = heights()
    r, stands = b.rng, []
    spots = [c for c in tops if far[c] >= 2 and c not in clear and FIRST + 2 <= c[0] <= WIDE - 4 and 3 <= c[1] <= DEEP - 4]
    r.shuffle(spots)
    for x, z in spots:
        h, belt = tops[x, z], x > 200
        near, kind = far[x, z] <= (2 if belt else 3), r.random()
        apart = 2.6 + 1.6 * waves(61, x, z, 14) - (.5 if x > 264 else 0) if belt else 3.2 + 2.6 * waves(61, x, z, 14)
        if any(math.hypot(x - a, z - c) < apart for a, c in stands) or near and kind < (.3 if belt else .55):
            continue
        shape, least, most, leaf = ("cedar", 10 if belt else 12, 17 if belt else 19, "town_leaves_pine") if kind < (.6 if belt else .72) and not near else \
            ("broadleaf", 5, 9, "town_leaves" if kind < .88 or not belt else "town_leaves_withered") if kind < .93 else ("dead", 6, 10, None)
        most = min(most, int(under_sight(x, z) - h - 2), b.top - h - 4)
        if most < 4:
            continue
        if shape == "cedar" and most < 9:
            shape, leaf = "broadleaf", "town_leaves"
        trunk, branch = ("bare_trunk", "bare_branch") if shape == "dead" else ("town_trunk", "town_branch")
        try:
            stood = b.tree(x, h + 1, z, shape, min(least, most), most, leaf=leaf, trunk=trunk, branch=branch)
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
