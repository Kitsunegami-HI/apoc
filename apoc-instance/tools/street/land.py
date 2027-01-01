"""The mountain road and the hills round the street: how high the ground is everywhere, what it is made of, and what grows on it.

The road comes out of a tunnel in the west, follows its slope with the drop on its right hand, and bends round a spur of the hill into the street;
from the lorry one sees the bend and no more. All steps are whole blocks but the road's own, which goes down by half ones (`asphalt_slab`)."""
from __future__ import annotations

import math
from collections import deque
from functools import lru_cache

from scene import DEEP, LOW, FIRST, B, waves, weed

PATH = ((-8, 62), (0, 62), (10, 62), (20, 62), (29, 62.2), (36.5, 61.6), (42, 58), (44, 52.8), (45.8, 48.4), (49.6, 45.4), (56, 44.5), (64, 44.5), (90, 44.5), (124, 44.5))
HALF, EDGE = 3.55, 5.1                  # from its middle to the end of the asphalt, and of its shoulder
HIGH = 3                                # how high the road is where the lorry lies
DOWN = (39, 59)                         # from here to here along its middle it goes down to the street
# What is level and at the street's own height: the street itself, the lots on its north side, those on its south side.
STREET = (43, 22, 115, 48)
SOUTH = (54, 49, 115, 64)
PORTAL = 4                              # the hill the tunnel goes into reaches to this x
SHELVES = ((16, 53), (32, 53))          # where poles stand
STONE, SOIL, TURF, ROCK = "minecraft:stone", "town_soil", "town_turf", "rough_rock"


@lru_cache(None)
def middle():
    """Points along the middle of the road, a quarter block apart: (x, z, how far along)."""
    out, far = [], 0.
    for i in range(1, len(PATH) - 2):
        p = PATH[i - 1:i + 3]
        for k in range(48):
            t = k / 48
            at = [.5 * (2 * p[1][a] + (p[2][a] - p[0][a]) * t + (2 * p[0][a] - 5 * p[1][a] + 4 * p[2][a] - p[3][a]) * t * t + (3 * p[1][a] - p[0][a] - 3 * p[2][a] + p[3][a]) * t ** 3) for a in (0, 1)]
            if out:
                far += math.dist(at, out[-1][:2])
            out.append((*at, far))
    return out


@lru_cache(None)
def along(x, z):
    """(how far that column is from the middle of the road, right of it more than 0; how far along)."""
    pts = middle()
    i = min(range(0, len(pts)), key=lambda i: (pts[i][0] - x - .5) ** 2 + (pts[i][1] - z - .5) ** 2)
    a, b = pts[max(0, i - 1)], pts[min(len(pts) - 1, i + 1)]
    side = (b[0] - a[0]) * (z + .5 - pts[i][1]) - (b[1] - a[1]) * (x + .5 - pts[i][0])
    return math.copysign(math.hypot(pts[i][0] - x - .5, pts[i][1] - z - .5), side), pts[i][2]


def level(far):
    """How high the road is, to half a block."""
    a, b = DOWN
    if far <= a:
        return HIGH
    return max(0, HIGH - .5 * math.ceil((far - a) / (b - a) * 2 * HIGH))


@lru_cache(None)
def on_road(x, z):
    """How far from its middle, how high; None beyond its shoulder."""
    if x > 62:
        return None
    d, far = along(x, z)
    return (d, level(far)) if abs(d) <= EDGE else None


@lru_cache(None)
def heights():
    """The top of the ground of every column, and which columns are level."""
    flat = {}
    for x in range(FIRST):
        for z in range(DEEP):
            got = on_road(x, z)
            if got and x > PORTAL:
                flat[x, z] = math.floor(got[1])
            elif any(a <= x <= c and b <= z <= d for a, b, c, d in (STREET, SOUTH)):
                flat[x, z] = 0
            elif any(abs(x - a) <= 1 and abs(z - b) <= 2 for a, b in SHELVES):
                flat[x, z] = HIGH
    far, base, todo = dict.fromkeys(flat, 0), dict(flat), deque(flat)
    while todo:
        x, z = todo.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = x + dx, z + dz
            if n not in far and 0 <= n[0] < FIRST and 0 <= n[1] < DEEP:
                far[n], base[n] = far[x, z] + 1, base[x, z]
                todo.append(n)
    out = {}
    for x in range(FIRST):
        for z in range(DEEP):
            if (x, z) in flat:
                out[x, z] = flat[x, z]
                continue
            b = base[x, z]
            t = max(1, far[x, z] + 6.5 * (waves(31, x, z, 11) - .5) * min(1, (far[x, z] - 1) / 5)) if far[x, z] > 1 else 1     # no contour runs straight
            wander = lambda seed, wide, much: much * (waves(seed, x, z, wide) - .5)
            crest = 17 + wander(3, 17, 9)
            rim = 19 + wander(4, 13, 7) - 1.7 * max(0, min(x, z, DEEP - 1 - z) - 2 + wander(5, 6, 4))
            drop = z > 60 and x < 44 and along(x, z)[0] > 0
            if drop:                                            # the valley side: down in ledges to a gully, up again to the rim
                near = b - 1.35 * max(0, t - 1) + wander(11, 6, 2.2)
                beyond = -6 + 1.35 * max(0, z - 79 + wander(12, 9, 5)) + 1.2 * max(0, x - 31 + wander(13, 7, 4))
                west = -6 + 2.6 * max(0, 11 - x + wander(14, 6, 4))
                h = max(near, beyond, west, -6, rim)
                h = min(h, max(crest, b))
                if t <= 1:
                    h = b
            else:                                               # cut into the hill
                bank = 45 <= x <= 53 and z > 48                 # between the bend and the first house
                h = b + (4.2 if bank else 2.8) + (1.35 if bank else 1.15) * (t - 1) + wander(21, 7, 3.4) * min(1, t / 3)
                h = max(min(h, crest), min(rim, h + 3))
            out[x, z] = round(h)
    # Ledges: elsewhere than beside what is level, hills of one block a step look like stairs.
    for (x, z), h in list(out.items()):
        if far[x, z] > 1:
            high = 1 if waves(45, x, z, 10) < .3 else 2 if waves(45, x, z, 10) < .62 else 3
            off = high * waves(46, x, z, 8)
            out[x, z] = round(high * math.floor((h + off) / high + .5) - off)
        if x <= PORTAL and 52 <= z <= 71:
            out[x, z] = max(out[x, z], round(13.5 - .32 * abs(z - 61.5) + .5 * (PORTAL - x) + 2 * waves(52, x, z, 5) - 1))
    # Where the van came to rest, and the way back up from it
    for x in range(27, 36):
        for z in range(76, 80):
            out[x, z] = -6
    for x, z, h in WAY_UP:
        out[x, z] = h
    # From everywhere down there one gets back to that way without a jump of two
    floor = [c for c in out if gully(*c) and c not in flat]
    back = {(x, z) for x, z, _ in WAY_UP}
    while True:
        todo = deque(back)
        while todo:
            x, z = todo.popleft()
            for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                if n not in back and (n in flat or gully(*n)) and out[x, z] - out[n] <= 1:
                    back.add(n)
                    todo.append(n)
        lost = [(out[n] - out[c], c, n) for c in floor if c not in back for n in ((c[0] + 1, c[1]), (c[0] - 1, c[1]), (c[0], c[1] + 1), (c[0], c[1] - 1)) if n in back]
        if not lost:
            break
        _, c, n = min(lost)
        out[c] = out[n] - 1
        back.add(c)
    # Nobody climbs out of it: where one would step off the road or out of the gully on to the hill, the hill stands three high.
    seen, todo = {(20, 62)}, deque([(20, 62)])
    while todo:
        x, z = todo.popleft()
        for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            n = x + dx, z + dz
            if n not in out or n in seen or out[n] - out[x, z] > 1 and (n in flat or gully(*n)):
                continue
            if n in flat or gully(*n):
                seen.add(n)
                todo.append(n)
            elif out[n] - out[x, z] < 3:
                out[n] = out[x, z] + 3
    # What lies along the road comes up to it: nobody sees into the side of the asphalt
    for x in range(PORTAL + 1, 57):
        for z in range(DEEP):
            got = on_road(x, z)
            if got and abs(got[0]) <= HALF:
                for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)):
                    beside = on_road(*n)
                    if n in flat and not (beside and abs(beside[0]) <= HALF) and out[n] < got[1]:
                        out[n] = math.ceil(got[1])
    return out, far


def gully(x, z):
    """Where one may go down there."""
    return z > 60 and 12 <= x <= 38 and 66 <= z <= 80


WAY_UP = tuple((x, 67 + k, 3 - k) for k in range(1, 9) for x in range(34 - k // 2, 37 - k // 2))


def ground(b):
    """Lays all of it."""
    tops, far = heights()
    for (x, z), h in tops.items():
        got = on_road(x, z)
        for y in range(LOW, h + 1):
            b.set(x, y, z, "minecraft:bedrock" if y == LOW else STONE if y < h - 3 else "apoc_facility:" + SOIL)
        b.put(x, h, z, TURF)
        if got and abs(got[0]) <= HALF and PORTAL < x < 57:
            b.put(x, h, z, "asphalt_road")
            b.road.add((x, z))
            if got[1] > h:
                b.put(x, h + 1, z, "asphalt_slab[type=bottom]")
        elif got and x > PORTAL:
            b.put(x, h, z, "road_gravel_shoulder" if b.roll(x, z) < .72 else TURF)
    b.fill(57, 0, 41, FIRST - 1, 0, 47, "asphalt_road")
    b.road |= {(x, z) for x in range(57, FIRST) for z in range(41, 48)}
    hill = [c for c in tops if far[c]]
    b.crags(hill, least=3)
    # Along the road the foot of the cut is held by a wall, old and dry
    for x, z in hill:
        if far[x, z] == 1 and not (z > 60 and along(x, z)[0] > 0):
            foot = min(tops[n] for n in ((x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)) if n in tops and not far[n])
            for y in range(foot + 1, min(tops[x, z], foot + 3) + 1):
                b.put(x, y, z, "dry_stone_wall")
            if tops[x, z] <= foot + 3:
                b.put(x, tops[x, z], z, TURF if tops[x, z] > foot + 3 else "dry_stone_wall")


SCREEN = ((47, 60), (50, 57), (49, 63), (51, 53), (46, 66), (52, 60), (38, 47), (34, 45), (40, 41), (36, 38), (41, 36))


def wood(b, clear=()):
    """Trees, and what grows under them. `clear`: columns nobody plants anything on."""
    tops, far = heights()
    r, stands = b.rng, []
    spots = [c for c in tops if far[c] >= 2 and c not in clear and 3 <= c[0] <= FIRST - 4 and 3 <= c[1] <= DEEP - 4]
    r.shuffle(spots)
    for x, z in SCREEN:                                                 # these stand between the lorry and the roofs of the town
        if b.tree(x, tops[x, z] + 1, z, "cedar", 15, 19):
            stands.append((x, z))
    for x, z in ((46, 57), (50, 60), (53, 57), (48, 54)):
        if b.tree(x, tops[x, z] + 1, z, "broadleaf", 6, 8, leaf="town_leaves"):
            stands.append((x, z))
    for x, z in spots:
        h = tops[x, z]
        gully = h < 1
        thick = waves(61, x, z, 14)
        apart = 3.2 + 2.6 * thick + (2 if gully else 0)
        if any(math.hypot(x - a, z - c) < apart for a, c in stands):
            continue
        near = far[x, z] <= 3
        kind = r.random()
        if near and kind < .55:
            continue
        shape, low, top, leaf = ("cedar", 12, 19, "town_leaves_pine") if kind < .72 and not near else ("broadleaf", 5, 9, "town_leaves") if kind < .93 else ("dead", 6, 10, None)
        trunk, branch = ("bare_trunk", "bare_branch") if shape == "dead" else ("town_trunk", "town_branch")
        if h + top + 3 > b.top:
            low, top = b.top - h - 9, b.top - h - 4
        try:
            stood = b.tree(x, h + 1, z, shape, low, top, leaf=leaf, trunk=trunk, branch=branch)
        except AssertionError:
            continue
        if stood:
            stands.append((x, z))
    b.earthed()
    return stands


def undergrowth(b, clear=()):
    tops, far = heights()
    r = b.rng
    for (x, z), h in tops.items():
        if not far[x, z] or (x, z) in clear or b.name(x, h, z) not in (TURF, SOIL, "moss_ground") or b.name(x, h + 1, z):
            continue
        k, damp = r.random(), waves(71, x, z, 9)
        if k > .3 + .35 * damp:
            continue
        what = r.random()
        if what < .16:
            b.put(x, h + 1, z, "shrub")
        elif what < .42:
            b.put(x, h + 1, z, f"fern[facing={r.choice(B.SIDES)}]")
        elif what < .5 and b.name(x, h + 2, z) is None:
            b.big(x, h + 1, z, "silver_grass", r.choice(B.SIDES))
        else:
            b.put(x, h + 1, z, weed(r))


def floor_of(x, z):
    """The y of the topmost block one walks on there, before anything stands on it; a half one of the road's counts."""
    got = on_road(x, z)
    h = heights()[0][x, z]
    return h + 1 if got and abs(got[0]) <= HALF and got[1] > h and x < 57 else h
