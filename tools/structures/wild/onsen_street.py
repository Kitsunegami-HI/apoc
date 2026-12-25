"""狐沢温泉街, a street of hot spring inns at the end of its valley, in the snow. 62 x 118, it climbs by four; the plan's coordinates, south is where one comes from.

Was: ten houses of timber on both sides of a warm stream, most of three and four storeys, among them a public bath and a great inn at the head where the spring rises, one road in, through a tunnel.
What happened: the road closes with the first big snow until the plough comes. That winter it did not come. The spring rises at the head and cools on its way down; whenever a house at the bottom
went cold they swept it, folded the bedding and moved up. The lower reach was given up tidily, bags still wait there for the bus; towards the weir a house has already lost its rails to
the stove. The frozen weir and the red bridge are where cold ends and warm begins. Above them 燠火屋 was burned last, board by board; then all were under one roof in the great inn, 狐火楼, 26 beds
in one hall on its fourth storey, from which a corridor goes over the street to the annex. At the pool under the frozen fall stand 26 pairs of footwear, toes to the water.
How long ago: long; the water is as hot as ever.

**Built whole, written in four bands** (BANDS), each with three dressings the game draws one by one: so on both sides of a cut all dressings are the same, checked in ``build``. Between the dressings
of a band differ: which windows are broken or boarded, which doors stand open and what snow came in by them, what lies about.

**The rooms** are in street_rooms_lower (six houses given up), street_rooms_upper (the annex, 燠火屋, the public bath, the hut, the room behind the fall) and street_rooms_great (狐火楼 and the corridor).
Each has ``furnish(b, n, street)``, called with this module after all walls stand and before the snow: what snow blows in lies where they left room. HOUSES has a Plot (street_kit) for each house;
``python -m tools.structures.wild.onsen_street`` prints every storey with its coordinates, ``o`` where something stands.
"""
from __future__ import annotations

from functools import lru_cache
import math
import sys

from . import street_rooms_great, street_rooms_lower, street_rooms_upper
from .house_kit import course, ring, roof, rows
from .street_kit import VB, Lot, Plot, clear, ice, luck, wrapped
from .wild_kit import *

MISSING = {
    "quilts hung over the way through the tunnel": "a blanket on the ground before the crates",
}

W, D, LOW, TOP_ = 62, 118, -6, 46
BANDS = {"head": (0, 25), "upper": (26, 64), "lower": (65, 102), "mouth": (103, 117)}

PLACE = {
    "size": "large",
    "weights": {"#apoc_land:snow_wood": 4, "#apoc_land:snow_field": 3, "#apoc_land:high_snow": 1},
    "site": {"type": "slope", "rise": [-4, 22], "side": 20, "dig": 12},
    "parts": [{"name": name, "at": [0, 0, north], "walls": [side for side, on in (("north", north > 0), ("south", south < D - 1)) if on]} for name, (north, south) in BANDS.items()],
    "lead": [{"way": "apoc_land:snow_way", "from": [37, 117], "side": "south", "straight": 6, "turn": "east", "long": [32, 48], "beside": "apoc_land:snow_poles"}],
    "heralds": [{"piece": "apoc_land:pieces/bench_in_snow", "side": "south", "off": [24, 40]}],
}
SHOTS = {"tunnel": {"eye": (26, 2.62, 101.6), "look": (30.2, 8, 60), "fov": 71, "fog": [8, 170]},
         "bridge": {"eye": (28.6, 2.62, 86.36), "look": (31.8, 7.8, 50), "fov": 78},
         "red": {"eye": (29, 2.62, 73.42), "look": (34.6, 8.2, 55), "fov": 78},
         "pool": {"eye": (30.8, 6.62, 26.4), "look": (34.2, 12.4, 10), "fov": 86},
         "down": {"eye": (29.8, 6.9, 14.9), "look": (33.2, 7.8, 60), "fov": 74},
         "corridor": {"eye": (25.6, 19.62, 54.3), "look": (40, 18.9, 53.6), "fov": 78},
         "lookout": {"eye": (45, 27.62, 43.2), "look": (36.5, 21, 62), "fov": 80},
         "mouth": {"eye": (37.8, 2.62, 121.4), "look": (37.1, 6.4, 108), "wide": 9, "fov": 78}}
WAY_IN = {"": [(37, 1, 116)], "head": [(32, 5, 25)], "upper": [(26, 3, 38)], "lower": [(26, 1, 37)], "mouth": [(37, 1, 13)]}
DRESSINGS = 3
LOOK = "snow_wood"
LEAD = [[(37, z) for z in range(118, 126)] + [(x, 126) for x in range(38, 58)]]

# ---------------------------------------------------------------- where all lies

BEND = (96, 91, 86, 82, 78, 73, 68)                                     # from these rows on to the south the channel lies a block further west
SIX = 6                                                                 # it is so wide
FALL = 34                                                               # the x of the middle of the fall
RED = (58, 59, 60)                                                      # the red bridge, over the head of the weir
BRIDGES = {"first": 86, "second": 73, "upper": 38}                      # the level ones, three rows each from here
CORRIDOR = (52, 55)                                                     # its two walls; 53 and 54 are inside
WEIR = (64, 65)


def cw(z: int) -> int:
    """The western column of the water there."""
    return 23 + sum(z < at for at in BEND)


def reach(z: int) -> int:
    """How high the street lies there."""
    return 4 if z < 62 else 0


LA1 = """
###w#####w#D##w#
#.%..<<<<.%....#
#.:..<<<<.%....#
#%%:%%%%%.%....#
#.........:....#
#.........%%%%%#
#==-=%.....%%%%#
#,,,,%.....:...#
#,,,,%.........#
#,,,,%.........#
#,,,,%.....%...#
#,,,,%.___.%...#
#....%h___h%...#
#WWWW#LD:DL#WWW#"""
LA2 = """
###w##w##w##w###
#.%..<<<<.%....#
#.:..<<<<.:....#
#%%..%%%%.%%%%%#
#..............#
#..............#
#==-=%==-=%==-=#
#,,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#....%....%....#
#WWWW#WWWW#WWWW#"""
LA3 = """
###w##w##w##w###
#....0000.%....#
#....0000.:....#
#%%..%%%%.%%%%%#
#..............#
#..............#
#====-====-====#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#..............#
#WWWWWWWWWWWWWW#"""
MA1 = """
#w#####wD###
#.%<<<<....#
#.:<<<<....#
#%:%%%%....#
#..........#
#..........#
#=-=%...%%%#
#,,,%......#
#,,,%......#
#,,,%...:..#
#,,,%...%..#
#,,,%.__%..#
#...%___%..#
#WWW#D:D#WW#"""
MA2 = """
##w##w###w##
#..<<<<.%..#
#..<<<<.:..#
#..%%%%.%%%#
#..........#
#..........#
#==-=%==-==#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#....%.....#
#WWWW#WWWWW#"""
MA3 = MA2.replace("<<<<", "0000")
AX2 = """
##w##w###w##
#..0000.%..#
#..0000.:..#
#..%%%%.%%%#
#..........#
#..........#
#==-==%..%:#
#,,,,,%..%.#
#,,,,,%..%.#
#,,,,,%..%.#
#,,,,,%..%.#
#,,,,,%..%.#
#.....%..%.#
#WWWWW#::#w#"""
S1 = """
##D##w##
#..%...#
#..%..^#
#..%..^#
#..%%.^#
#.....^#
#......#
#%%-%%%#
#......#
#......#
#......#
#..__..#
#..__..#
#W#dD#W#"""
S2 = """
###w##w#
#......#
#,,,,%^#
#,,,,%^#
#,,,,%^#
#,,,,%^#
#,,,,%.#
#=-==%.#
#......#
#,,,,,,#
#,,,,,,#
#,,,,,,#
#......#
#WWWWWW#"""
S3 = S2.replace("^", "0")
SB = """
###ww###
#~~~~~~#
#~~~~~~#
#~~~~~~#
#''''''#
#''''''#
#''''''#
#%%:%%%#
#......#
#......#
#%%.%%%#
#..__..#
#..__..#
#W#dD#W#"""
# The great inn: hall, kitchen and bath; two storeys of rooms; the hall of beds; the attic over the stairs, and over that a room with windows all round.
G1 = """
##ww##ww##w#w#####ww###D##w##w##
#''''''''''%..<<<<...%.........#
#'~~~~~~~~'%..<<<<...%.........#
#'~~~~~~~~'%:%%%%%...%%%%:%%%%%#
#'~~~~~~~~':...................#
#'~~~~~~~~'%...................#
D''''''''''%%%%%%:%%%%.........#
#%%%::%%%%%%.........%.........#
#.....%....:.........%.........#
#.....%....%.........%.........#
#.....:....%.........%.........#
#.....%....%.........%.._____..#
#.....%....%.........%hh_____h.#
#wwwww#wwww#WWWWWWWWW#WWLD:DLWW#"""
G2 = """
##w##w##w###w##w###w####w##w##w#
#......%...%..<<<<...%.........#
#......%...%..<<<<...%.........#
#%%%:%%%%:%%..%%%%...%%%%%:%%%%#
#..............................#
#..............................#
#===-==%==-===%===-===%..%==-==#
#,,,,,,%,,,,,,%,,,,,,,%..%,,,,,#
#,,,,,,%,,,,,,%,,,,,,,%..%,,,,,#
#,,,,,,%,,,,,,%,,,,,,,%..%,,,,,#
#,,,,,,%,,,,,,%,,,,,,,%..%,,,,,#
#,,,,,,%,,,,,,%,,,,,,,%..%,,,,,#
#......%......%.......%..%.....#
#WWWWWW#WWWWWW#WWWWWWW#WW#WWWWW#"""
G4 = """
##w##w##w###w##w###w####w##w##w#
#......%...%..<<<<...%.........#
#......%...%..<<<<...%.........#
#%%%:%%%%:%%..%%%%...%%%%%:%%%%#
#..............................#
#..............................#
#=====-=======....=======-=====#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#..............................#
#WWWWWWWWWWWWWWWWWWWWWWWWW#::#W#"""
ATTIC = """
#########
#..0000.#
#..0000.#
#.......#
#..<<<<.#
#..<<<<.#
#.......#
#.......#
#.......#
#.......#
#.......#
#########"""
LOOKOUT = """
#wwwwwww#
W..0000.W
W..0000.W
W.......W
W.......W
W.......W
W.......W
W.......W
#WWWWWWW#"""


# The same storey with its back windows elsewhere
G3 = "\n" + "".join("w" if u in (3, 6, 9, 13, 16, 20, 23, 28) else "#" for u in range(32)) + "\n" + G2.strip("\n").split("\n", 1)[1]


def _out(art: str, *doors: int) -> str:
    """The storey with a door in its front at each of these u, on to its gallery."""
    lines = art.strip("\n").split("\n")
    assert all(lines[-1][u] == "W" for u in doors), f"no window at {doors} in {lines[-1]}"
    lines[-1] = "".join("D" if u in doors else ch for u, ch in enumerate(lines[-1]))
    return "\n" + "\n".join(lines)


def _over(art: str, u: int, v: int) -> str:
    """A small storey as one of the great inn, its corner at (u, v)."""
    part = rows(art)
    return "\n".join([" " * 32] * v + [" " * u + row + " " * (32 - u - len(row)) for row in part] + [" " * 32] * (14 - v - len(part)))


HOUSES = {p.name: p for p in (
    # the lower reach, given up
    Plot("W1", "雪待館", "west", 90, 101, 18, 0, (MA1, _out(MA2, 3), _out(MA2, 8), _out(MA3, 2))),
    Plot("W2", "鶺鴒館", "west", 74, 89, 20, 0, (LA1, LA2, _out(LA3, 11))),
    Plot("W3", "喫茶", "west", 66, 73, 22, 0, (S1, S3)),
    Plot("E1", "酒屋", "east", 94, 101, 33, 0, (S1, S2, S3)),
    Plot("E2", "霜月楼", "east", 78, 93, 37, 0, (LA1, _out(LA2, 12), LA2, _out(LA3, 3))),
    Plot("E3", "垂氷亭", "east", 66, 77, 39, 0, (MA1, MA2, _out(MA3, 7))),
    # the upper reach, lived in to the end
    Plot("W4", "狐火楼別館", "west", 50, 61, 24, 4, (MA1, _out(MA2, 8), MA2, AX2)),
    Plot("W5", "燠火屋", "west", 38, 49, 24, 4, (MA1.replace("D:D", ":::"), _out(MA2.replace("=", "-", 3), 8), MA3.replace("=", "-"))),
    Plot("W6", "松の湯", "west", 28, 35, 25, 4, (SB,)),
    Plot("E4", "狐火楼", "east", 26, 57, 41, 4, (G1, _out(G2, 4, 23), _out(G3, 4, 23), _out(G4, 5), _over(ATTIC, 11, 0), _over(LOOKOUT, 11, 3))),
)}
TUNNEL = {(x, z) for x in range(35, 40) for z in range(110, 113)} | {(x, z) for x in range(24, 40) for z in range(106, 110)} | {(x, z) for x in range(24, 28) for z in range(102, 106)}
CUTTING = {(x, z) for x in range(34, 41) for z in range(113, 118)}      # one comes in over snow

# ---------------------------------------------------------------- the ground


def _slow(row):
    """No step higher than one from one to the next; the first and the last stay."""
    row = list(row)
    for _ in range(len(row)):
        for i in range(1, len(row) - 1):
            row[i] = max(min(row[i], row[i - 1] + 1, row[i + 1] + 1), row[i - 1] - 1, row[i + 1] - 1)
    return row


# The rims, as the land comes up to them: both sides climb with the valley, the front lies low, the back is the hill.
_WEST, _EAST = (_slow([round(3 + 10 * (117 - z) / 117 + 2.6 * (waves(seed, x, z, wide) - .5) * min(1, z / 9, (117 - z) / 9)) for z in range(D)]) for seed, x, wide in ((3, 0, 19), (5, 9, 17)))
_SOUTH = _slow([min(round(.8 + 3 * waves(48, x, 0, 7)), max(0, 34 - x, x - 40)) if 0 < x < 61 else 3 for x in range(W)])
_NORTH = _slow([13 + round(2.2 * waves(4, x, 0, 11) * math.sin(math.pi * x / 61)) for x in range(W)])


def _level(z: int) -> tuple[int, int] | None:
    """From where to where the ground is level: the street, the houses, a lane behind them."""
    for north, span in ((102, None), (94, (3, 48)), (90, (3, 52)), (78, (5, 52)), (74, (5, 54)), (66, (7, 54)), (62, (10, 52)), (38, (9, 56)), (26, (10, 56)), (24, (15, 56)), (21, (15, 53)), (20, (15, 52)),
                        (19, (22, 52)), (17, (22, 48)), (14, (25, 44)), (12, (28, 41)), (0, None)):
        if z >= north:
            return span


OPEN = {(x, z) for z in range(D) if _level(z) for x in range(_level(z)[0], _level(z)[1] + 1)}
BESIDE = ((1, 0), (-1, 0), (0, 1), (0, -1))


def shoulder(x: int, z: int) -> float:
    """How high the rock stands beside and behind the ice."""
    d = abs(x - FALL)
    if z >= 11:
        return 10 + 4 * waves(16, x, 0, 3) if d > 6.4 else 4
    if z == 10:
        return 18 + 4 * waves(17, x, 0, 3) if d > 5.4 else 8
    top = 31.5 - max(0, d - 4.4) * .9 - 3.5 * waves(13, x, z, 3)
    return min(27 if d < 4.4 and z > 5 else top, _NORTH[x] + 1 + 3.1 * max(.6, z + 3.4 * (waves(33, x, z, 5) - .5) * min(1, z / 3)))


def _ledges(x: int, z: int, h: float, base: int = 0) -> float:
    """A slope as this land has it: here a block at a time, there in ledges two or three high with room on them. Else its steps would lie side by side like stairs."""
    kind = waves(45, x, z, 10)
    if kind < .28 and z < 102:
        return h
    high, off = 2 if kind < .6 else 3, 3 * waves(46, x, z, 8)
    return base + high * math.floor((h - base + off) / high + .5) - off + 3 * (waves(47, x, z, 5) - .5)


def _hill(x: int, z: int, side: float, here: float) -> float:
    """The hill the tunnel goes through, and what lies before it: ledges of different depth, none of them straight."""
    wander = lambda seed, wide, much: much * (waves(seed, x, z, wide) - .5)
    d = 117 - z + wander(8, 9, 6)
    crest = 8 + 4.2 * waves(10, x, z, 9) + 2.6 * max(0, 1 - abs(x - 33) / 9) - .4 * max(0, x - 45, 13 - x) + wander(36, 7, 6) * min(1, max(0, x - 43, 15 - x) / 5)
    bank = _SOUTH[x] + max(0, (1.05 - .04 * max(0, x - 43, 14 - x)) * d + wander(9, 8, 5.4) + wander(16, 3, .8) + wander(37, 5, 4) * min(1, d / 3))
    if x > 41:                                                          # east of the way in: a hummock, a hollow behind it, and rock that comes through
        out = min(1, (x - 41) / 4) * min(1, (117 - z) / 4)
        bank += out * (wander(41, 6, 7) + wander(42, 3, 1.2)) + 3 * out * max(0, 1 - math.hypot(x - 47, (z - 111) * 1.2) / 4.6)
    return min(bank, crest, 8.4 + 1.2 * (z - 102) + 1.5 * waves(7, x, z, 4), here + .75 * side + 4.6 * (waves(6, x, z, 7) - .4) + wander(26, 3, .7))


@lru_cache(maxsize=None)
def heights() -> dict[tuple[int, int], int]:
    """The top of the ground on every column."""
    far, todo = {at: 0 for at in OPEN}, list(OPEN)
    for x, z in todo:                                                   # how far each is from what is level
        for dx, dz in BESIDE:
            n = (x + dx, z + dz)
            if n not in far and 0 <= n[0] < W and 0 <= n[1] < 102:
                far[n] = far[(x, z)] + 1
                todo.append(n)
    ledges = ((0, 5.4), (1.9, 9.5), (4.2, 13.6), (6.4, 18), (8.2, 22), (10, 25.5))
    H = {}
    for x in range(W):
        for z in range(D):
            edge, here = min(x, W - 1 - x), (_WEST if x < 31 else _EAST)[z]
            # The same distances from the sides, but wandering: no contour runs straight.
            side = max(0, edge + 7 * (waves(31, x, z, 9) - .5) * min(1, edge / 4))
            back = max(0, z + 7 * (waves(32, x, z, 9) - .5) * min(1, z / 4))
            if (x, z) in CUTTING:
                H[(x, z)] = 0
            elif z >= 102:
                h = _ledges(x, z, _hill(x, z, side, here)) if edge > 1 and z < 116 else _hill(x, z, side, here)
                if 32 <= x <= 42 and z >= 112:                          # the cutting before the tunnel
                    h = min(h, max(0, 33.6 - x, x - 40.4) * (1 + .9 * (117 - z) / 4))
                H[(x, z)] = round(h)
            elif (x, z) in OPEN:
                H[(x, z)] = reach(z)
            else:
                t, base = far[(x, z)], 4 if z < 64 else 0
                steep = 1 if z < 22 else max(0, (34 - z) / 12)          # rock round the pool, a slope along the houses
                mild = 3 + .8 * (t - 1) + 3 * (waves(11, x, z, 6) - .35) + 4.5 * (waves(15, x, z, 13) - .45)
                off = t - .7 + 2.8 * (waves(12, x, z, 7) - .5)
                ledge = next((high for at, high in reversed(ledges) if off >= at), 3.4) + 2.4 * (waves(18, x, z, 11) - .5)
                h = base + (1 - steep) * mild + steep * ledge
                h = min(h, here + 3.2 * math.sin(math.pi * min(1, edge / 12)) + (1.7 + waves(19, x, z, 6)) * steep * side, 28.5 - .5 * max(0, abs(x - 34) - 8) + 3 * (waves(13, x, z, 6) - .5),
                        _NORTH[x] + 2.1 * back + (5 * (waves(14, x, z, 6) - .4) + 2 * (waves(24, x, z, 3) - .5) if z else 0))
                if z < 13 and 22 <= x <= 47:                            # close to the fall the rock stands higher than the ice
                    h = max(h, min(shoulder(26 if x < 34 else 42, min(z, 11)) - 1.2 * max(0, 26 - x, x - 42) + 2.4 * (waves(25, x, z, 5) - .5), _NORTH[x] + 3.1 * back))
                H[(x, z)] = round(max(_ledges(x, z, h, base) if steep < .5 and edge > 1 else h, base))
    for _ in range(3):                                                  # no pillar and no pit one block wide
        for (x, z), h in list(H.items()):
            near = sorted(H[(x + dx, z + dz)] for dx, dz in BESIDE if (x + dx, z + dz) in H)
            if (x, z) not in OPEN and (x, z) not in CUTTING and len(near) == 4 and not near[0] <= h <= near[3]:
                H[(x, z)] = max(near[1], min(near[2] if h > near[3] else h, near[3]))
    for z in range(113, 117):                                           # the sides of the cutting: not straight up
        for i in range(1, 5):
            for x in (34 - i, 40 + i):
                H[(x, z)] = max(i, min(H[(x, z)], i + (z < 115) if i < 3 else 99))
    for x in range(33, 42):                                             # no gap behind the wall over the way in
        H[(x, 111)] = max(8, H[(x, 111)])
    for z in range(D):
        H[(0, z)], H[(W - 1, z)] = _WEST[z], _EAST[z]
    for x in range(1, W - 1):
        H[(x, D - 1)], H[(x, 0)] = _SOUTH[x], _NORTH[x]
    # Out of every hollow one gets by a jump at a time, to the street or over the edge.
    out = [at for at in H if at in OPEN or at in CUTTING or at[0] in (0, W - 1) or at[1] in (0, D - 1)]
    free = set(out)
    while len(free) < len(H):
        for x, z in out:
            for dx, dz in BESIDE:
                n = (x + dx, z + dz)
                if n in H and n not in free and H[(x, z)] - H[n] <= 1:
                    free.add(n)
                    out.append(n)
        shut = [(H[(x + dx, z + dz)], x, z) for x, z in H if (x, z) not in free for dx, dz in BESIDE if (x + dx, z + dz) in free]
        if shut:
            high, x, z = min(shut)
            H[(x, z)] = high - 1
    return H


def ground(b: Wild) -> None:
    H = heights()
    for (x, z), h in H.items():
        paved = (x, z) in OPEN
        for y in range(LOW, TOP_ + 1):
            b.cells[(x, y - LOW, z)] = (AIR if y > h else F + "valley_stone" if paved and y == h else TOP if y == h else UNDER if y >= h - 2 else DEEP, {}, None)
    for (x, z), h in H.items():                                         # what falls by two or more is rock, with loose snow on its ledges
        foot = min(H[(x + dx, z + dz)] for dx, dz in BESIDE if (x + dx, z + dz) in H)
        if (x, z) not in OPEN and h - foot >= 2:
            for y in range(foot, h + 1):
                b.set(x, y, z, "snow_rock")
            if 0 < x < W - 1 and 0 < z < D - 1 and waves(23, x, z, 5) > .3:
                b.set(x, h + 1, z, "snow_drift", {"layers": 1 + int(4 * waves(24, x, z, 3))})


# ---------------------------------------------------------------- the water

HOT = {*range(66, 71), *range(77, 83), *range(90, 96)}                  # where hot water still comes up in the lower reach; elsewhere it freezes at its edges
# Out of the water: its column, the row it begins at, how high the street is; four steps to the north and on to what is dry.
OUT = ((26, 85, 0), (34, 71, 0), (35, 48, 4))
GAPS = {(26, 81), (36, 67), (36, 44)}                                   # there the chain is left out


def channel(b: Wild) -> None:
    def column(x, z, *layers):
        """From the bottom up to y ``layers[-1][0]``: each (y, block) from there on down to the one before."""
        y = LOW
        for top, name in layers:
            for y in range(y, top + 1):
                b.set(x, y, z, name)
            y = top + 1

    for z in range(26, 102):
        c, up = cw(z), reach(z)
        for x in (c - 1, c + SIX):                                      # its walls
            column(x, z, (up, "valley_stone"))
        if z in WEIR:
            continue
        for i, x in enumerate(range(c, c + SIX)):
            top, hot = (1 if z < 64 else -3), z < 64 or z in HOT
            column(x, z, (top - 2, DEEP), (top - 1, "spring_stone" if hot else "spring_rock"), (top, WATER), (5, AIR))
            if not hot and waves(21, x, z, 3) < {0: .55, 1: .22, 4: .22, 5: .55}.get(i, 0):
                b.set(x, top, z, "shore_ice")
    for i, x in enumerate(range(30, 36)):                               # the weir: one sheet of ice, four high, that ran out at its foot
        for z, top in zip(WEIR, (1, (-1, 0, -2, -1, 0, -1)[i])):
            column(x, z, (-4, DEEP), (top, "ice_fall"), (5, AIR))
        if x != 32:
            b.set(x, -3, 66, "ice_fall" if x in (31, 34) else "shore_ice")
    for x in range(22, 30):                                             # its southern end: under the street, behind a grate, and there the hill begins
        for z in (99, 100, 101):
            b.set(x, 0, z, "valley_stone")
        column(x, 102, (-1, "valley_stone"))
        if 22 < x < 29:
            for y in (-2, -1):
                b.set(x, y, 100, "rusted_iron_grate")
    for x, tall in zip(range(30, 36), (1, 3, 4, 4, 3, 2)):              # its northern end, where the pool ran over
        column(x, 25, (4, "valley_stone"))
        column(x, 26, (-1, DEEP), (0, "spring_stone"), (tall, "ice_fall"), (5, AIR))
    for x, z0, up in OUT:
        for i in range(4):
            column(x, z0 - i, (up - 4 + i, "valley_stone"))
            b.set(x, up - 3 + i, z0 - i, "valley_stone_stairs", {"facing": "north", "half": "bottom", "waterlogged": "false" if i else "true"})      # its lowest step lies in the water
        _trim(b, (x, up - 3, z0))
    for x, z, up in ((34, 67, 0), (35, 67, 0), (35, 44, 4)):            # what they lead on to, where that is not the street itself
        column(x, z, (up, "valley_stone"))


def _trim(b: Wild, *cells) -> None:
    """Stairs that end at a post or under a rail, or in the water: what is asked of a flight one walks up is not asked of them."""
    b.trim |= {(x, y - LOW, z) for x, y, z in cells}


def steps(b: Wild) -> None:
    """From the lower reach up to the upper one, between its wall and the water; the yards on both sides of them lie on the upper level."""
    for z in range(62, 66):
        rise = 66 - z
        for x in (*range(24, 30), *range(36, 41)):
            for y in range(LOW, 9):
                b.set(x, y, z, "valley_stone" if y < rise else AIR)
            b.set(x, rise, z, "valley_stone_stairs", {"facing": "north", "half": "bottom"})
        for x in (*range(10, 24), *range(41, 53)):
            for y in range(LOW, 5):
                b.set(x, y, z, "valley_stone" if y >= 0 else DEEP)
    _trim(b, (24, 4, 62), *((x, 66 - z, z) for x in (29, 36) for z in (62, 65)))
    # Under the walls a heap has run up over the lowest steps; never lower than the step under it, or that looks broken out.
    for x, z in ((24, 65), (25, 65), (24, 64), (40, 65), (39, 65), (40, 64)):
        b.set(x, 66 - z, z, "snow_drift[layers=8]")


def bridges(b: Wild) -> None:
    for name, z0 in BRIDGES.items():
        up, span = reach(z0), range(z0, z0 + 3)
        a, e = min(map(cw, span)) - 1, max(map(cw, span)) + SIX
        for z in span:
            for x in range(cw(z), cw(z) + SIX):
                b.set(x, up, z, "halt_deck[facing=east]" if z == z0 + 1 else "town_wood_slab[type=double]")
        for z, way in ((z0, "south"), (z0 + 2, "north")):
            for x in range(a, e + 1):
                out = name == "second" and way == "north" and x in (a + 4, a + 5)
                b.set(x, up + 1, z, "timber_rail", {"facing": way, "make": "broken" if out else "wood"})
                if a < x < e and b.get(x, up - 1, z)[0] == AIR:
                    b.set(x, up - 1, z, "heavy_timber[axis=x]")
                    if luck(31, x, z) < .55:
                        assert b.get(x, up - 2, z)[0] == AIR
                        b.set(x, up - 2, z, "icicles", {"facing": OPP[way], "size": "medium" if luck(32, x, z) < .4 else "small"})


def red_bridge(b: Wild) -> None:
    """It rises by two over ten blocks: a line of red from the tunnel on. One lands at the door of the great inn."""
    north, middle, south = RED
    deck = {28: ("stairs", 5, "east"), 29: ("full", 5), 30: ("stairs", 6, "east"), **{x: ("full", 6) for x in range(31, 35)}, 35: ("stairs", 6, "west"), 36: ("full", 5), 37: ("stairs", 5, "west")}
    for x, (kind, y, *way) in deck.items():
        for z in RED:
            for up in range(y + 1, y + 4):
                b.set(x, up, z, AIR)
            if kind == "stairs":
                b.set(x, y, z, "town_wood_stairs", {"facing": way[0], "half": "bottom"})
                if z != middle:
                    _trim(b, (x, y, z))
            elif z == middle:
                b.set(x, y, z, "halt_deck[facing=east]")
            else:
                b.set(x, y, z, "town_wood_slab", {"type": "double" if y == 5 else "top"})
        b.set(x, y + 1, north, "timber_rail[facing=south,make=red]")
        b.set(x, y + 1, south, "timber_rail[facing=north,make=red]")
    for z in RED:                                                       # what bears it: struts from both banks, a beam under the middle; from the side it is thin
        for x, way in ((30, "west"), (35, "east")):
            b.set(x, 5, z, "town_wood_stairs", {"facing": way, "half": "top"})
    for x in range(31, 35):
        b.set(x, 5, middle, "heavy_timber[axis=x]")


def lamp(b: Wild, x: int, y: int, z: int, way: str = "east") -> None:
    for up in (0, 1):
        b.set(x, y + up, z, "gas_lamp_post", {"facing": way})
    for half, up in (("lower", 2), ("upper", 3)):
        b.set(x, y + up, z, "gas_lamp", {"facing": way, "half": half, "state": "off"})


LAMPS = {(23, 95), (31, 90), (26, 80), (33, 78), (35, 69), (36, 56), (29, 43), (36, 46), (36, 33), (29, 30)}


def kerb(b: Wild) -> None:
    """Posts with a chain along the water, a lamp now and then."""
    taken = {(x, z) for z0 in BRIDGES.values() for z in range(z0, z0 + 3) for x in range(cw(z) - 1, cw(z) + 7)} | {(x, z) for x in (29, 36) for z in (*RED, *range(62, 66))} | GAPS
    for x, z in LAMPS:
        assert x in (cw(z) - 1, cw(z) + SIX) and (x, z) not in taken, f"no kerb for a lamp at {(x, z)}"
        lamp(b, x, reach(z) + 1, z)
    for z in range(27, 99):
        for x in (cw(z) - 1, cw(z) + SIX):
            if (x, z) in taken | LAMPS:
                continue
            ends = cw(z) != cw(z - 1) or cw(z) != cw(z + 1) or any((x, z + d) in taken | LAMPS for d in (-1, 1)) or z in (27, 98)
            b.set(x, reach(z) + 1, z, "chain_post", {"facing": "east", "piece": "post" if z % 2 == 0 or ends else "chain"})
    for x in range(22, 30):                                             # before the tunnel one stands over the water: a low kerb, and the whole street behind it
        b.set(x, 1, 99, "chain_post[facing=north,piece=post]" if x in (22, 29) else "valley_stone_slab[type=bottom]")


# ---------------------------------------------------------------- the head


def basin(b: Wild, inside: set, up: int, raised) -> None:
    """Hot water in the floor, two deep in the middle, black stones round it, some a block higher where ``raised(x, z)``."""
    round_ = lambda x, z: [(x + i, z + k) for i in (-1, 0, 1) for k in (-1, 0, 1)]
    for x, z in inside:
        b.set(x, up, z, WATER)
        b.set(x, up - 1, z, WATER if all(n in inside for n in round_(x, z)) else "spring_stone")
        b.set(x, up - 2, z, "spring_stone")
        for y in range(up + 1, up + 5):
            if b.get(x, y, z)[0] not in (F + "ice_fall", F + "icicles"):
                b.set(x, y, z, AIR)
    for x, z in {n for at in inside for n in round_(*at)} - inside:
        if b.get(x, up + 1, z)[0] in (AIR, F + "icicles", F + "snow_drift"):
            b.set(x, up, z, "spring_rock")
            b.set(x, up - 1, z, "spring_rock")
            if raised(x, z) and luck(52, x, z) < .55:
                b.set(x, up + 1, z, "spring_rock")


# What 26 people took off, in the order they came
FOOTWEAR = ("indoor_shoes", "work_boots", "sandals", "trainers", "indoor_shoes", "small_trainers", "work_boots", "trainers", "sandals", "indoor_shoes")


def head(b: Wild, n: int) -> None:
    """The fall in three drops, each broader and nearer than the one above, a room behind the last; the pool; the plaza before it."""
    for x in range(26, 43):
        for z in range(1, 12):
            top = round(shoulder(x, z))
            for y in range(4, TOP_ + 1):
                b.set(x, y, z, AIR if y > top else "snow_rock")
    drops = ((9, 4.3, 19, lambda x, d: 27 - round(1.3 * waves(5, x, 0, 2))), (10, 5.3, 9, lambda x, d: 20 + round(2.4 * waves(5, x, 1, 2) - .3 * d)),
             (11, 6.3, 4, lambda x, d: 11 + round(3.4 * waves(6, x, 0, 2) - .3 * d)), (12, 5.3, 4, lambda x, d: (6, 0, 8, 6, 0, 9, 7, 0, 7, 5, 0)[x - 29]))
    for z, wide, low, high in drops:
        for x in range(26, 43):
            d = abs(x - FALL)
            if d < wide:
                for y in range(low, high(x, d) + 1):
                    b.set(x, y, z, "ice_fall")
                if low > 4 and b.get(x, low - 1, z)[0] == AIR and luck(43, x, z) < .7:      # what hangs over the ledge
                    b.set(x, low - 1, z, "icicles[facing=south,size=large]")
    for x in range(30, 39):                                             # where it came from: a cleft in the crag, ice in it too
        for z in range(6, 9):
            b.set(x, 27, z, "ice_fall")
    # The room behind it, and the way in from the west, along the foot of the ice.
    for x, z in {(x, z) for x in range(31, 38) for z in (8, 9, 10)} - {(31, 8), (37, 8)}:
        for y in range(5, 9):
            b.set(x, y, z, AIR)
        b.set(x, 4, z, "spring_rock")
    for x, z in ((30, 10), (30, 11), (29, 11), (29, 10), (28, 11), (28, 12), (29, 12)):
        for y in (5, 6, 7):
            b.set(x, y, z, AIR)
        b.set(x, 4, z, "spring_rock")
    for x in (28, 29, 30):
        if b.get(x, 8, 11)[0] == F + "ice_fall":
            b.set(x, 7, 11, "icicles", {"facing": "south", "size": "large" if x != 29 else "medium"})
    for x in range(26, 43):                                             # snow on every ledge of it
        for z in range(4, 13):
            y = next((y for y in range(TOP_ - 1, 4, -1) if b.get(x, y, z)[0] != AIR), None)
            if y and b.get(x, y, z)[0] in (F + "ice_fall", F + "snow_rock") and not (z == 12 and x % 3 == 0):
                b.set(x, y + 1, z, "snow_drift", {"layers": 1 + int(4 * waves(6, x, z, 3))})
    # Round at the rock, straight where they went in
    basin(b, {(x, z) for x in range(26, 44) for z in range(12, 19) if ((x - FALL) / 7.9) ** 2 + ((z - 15.8) / 4.2) ** 2 + .3 * (waves(51, x, z, 3) - .5) < 1} - {(x, 12) for x in range(26, 31)}, 4, lambda x, z: z < 17 and (x < 28 or x > 40))
    for k, (x, z) in enumerate((x, z) for z in (20, 21) for x in range(28, 41)):
        b.set(x, 5, z, "left_behind", {"facing": "north", "thing": FOOTWEAR[(k * 7 + z + 3 * n) % 10]})
    for x, z, way in ((26, 20, "east"), (26, 21, "north"), (42, 20, "west")) if n != 1 else ((42, 20, "west"), (42, 21, "north"), (26, 21, "east")):
        b.find(x, z, 5, "clothes_basket", "suitcase", 15, way, "by the pool")
    b.set(27, 5, 19, "bath_bucket", {"facing": "west" if n != 2 else "south"})
    b.set(41 if n != 2 else 42, 5, 19, "bath_bucket[facing=north]")
    lamp(b, 23, 5, 25)
    lamp(b, 42, 5, 22)


def garden(b: Wild, n: int) -> None:
    """The great inn's own bath in the open, north of its bath house, behind bamboo; two pieces of that have come down."""
    basin(b, {(x, z) for x in range(46, 51) for z in range(20, 23)} - {(46, 20), (50, 22)}, 4, lambda x, z: x > 48 or z < 20)
    for z in range(19, 26):
        if b.get(44, 5, z)[0] == AIR:
            out = z in ((22, 23), (21, 22), (20, 21))[n]
            for y in (5,) if out else (5, 6):
                b.set(44, y, z, "bamboo_fence", {"facing": "west", "condition": "broken" if out else "whole"})
    for x in (46, 47, 48):
        for z in (24, 25):
            b.set(x, 4, z, "halt_deck[facing=north]")
    b.set(46, 5, 24, "bath_bucket[facing=north]")


def hut(b: Wild) -> None:
    """Where one changed, beside the pool: a gable to the water, two cloths in its door."""
    x0, z0, x1, z1 = 16, 20, 21, 25
    for x in range(x0, x1 + 1):
        for z in range(z0, z1 + 1):
            wall = x in (x0, x1) or z in (z0, z1)
            b.set(x, 4, z, "pier_timber_planks")
            for y in range(5, 9):
                b.set(x, y, z, "town_wood_siding" if wall and not (x == x1 and z in (22, 23) and y < 8) else AIR)
            if not wall:
                b.set(x, 9, z, "town_wood_slab[type=top]")
    for z in (21, 24):
        b.set(x1, 6, z, "window_ribbon[facing=east,condition=whole]")
    for y, z in ((5, 21), (5, 24), (7, 21), (7, 24), (8, 22), (8, 23)):  # timber under and over each opening
        b.set(x1, y, z, "town_wood_slab[type=double]")
    for z in (22, 23):                                                  # with a word two of them read as the women's
        b.set(x1, 7, z, "noren[facing=east,text=1]")
    for z in (21, 22, 24):
        b.find(17, z, 5, "clothes_basket", "suitcase", 10, "east", "in the changing hut")
    roof(b, x0 - 1, x1 + 1, z0 - 1, z1 + 1, 9, wall="town_wood_siding", gables=(z0, z1), along="z")


# ---------------------------------------------------------------- the mouth


def tunnel(b: Wild, n: int) -> None:
    beside = (-1, 0), (1, 0), (0, -1), (0, 1)
    for x, z in sorted(TUNNEL):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                if (x + dx, z + dz) not in TUNNEL and 102 <= z + dz <= 112:
                    for y in range(-2, 6):
                        b.set(x + dx, y, z + dz, "valley_stone")
        b.set(x, -1, z, "valley_stone")
        b.set(x, 0, z, "valley_stone" if z < 104 or z > 110 else M + "gravel")
        for y in range(1, 5):
            b.set(x, y, z, AIR)
        b.set(x, 5, z, "valley_stone")
        if any((x + dx, z + dz) not in TUNNEL and 102 <= z + dz <= 112 for dx, dz in beside):      # its vault; stairs hanging there would show the snow on their treads
            b.set(x, 4, z, "valley_stone_slab[type=top]")
    for x in range(19, 33):                                             # the wall it comes out of on the street, and the one outside
        for y in range(10):
            if (x, 102) not in TUNNEL or y > 4:
                b.set(x, y, 102, TOP if y == 9 else "valley_stone")
    for x in range(32, 43):
        for y in range(9 if 34 <= x <= 40 else 7 if x in (33, 41) else 5):
            if (x, 112) not in TUNNEL or y > 4:
                b.set(x, y, 112, "valley_stone")
        if 34 <= x <= 40 and b.get(x, 9, 112)[0] == AIR:
            b.set(x, 9, 112, "valley_stone_slab[type=bottom]")
    for x, z in sorted(CUTTING):
        for y in range(1, 9):
            b.set(x, y, z, AIR)
        if z < 115:
            b.set(x, 0, z, "valley_stone")
    b.thing("inn_sign", 36, 6, 113, "south", of="kitsunezawa")
    for x, z, layers in ((35, 113, 4), (39, 113, 5), (35, 112, 2), (39, 112, 3), (36, 113, 2), (38, 113, 1), (35, 114, 2), (38, 112, 1), (35, 111, 1), (34, 113, 7), (40, 113, 6), (34, 114, 4), (40, 114, 3), (34, 115, 2),
                    (35, 115, 1), (39, 115, 1), (40, 116, 1), (34, 116, 1), (36, 115, 1), (37, 116, 1)):
        b.set(x, 1, z, "snow_drift", {"layers": layers})
    lamp(b, 33, heights()[(33, 114)] + 1, 114)
    # Crates against the wind, the way through left open; a blanket for whoever sat behind them, and his lantern.
    for x, y, z, what in CRATES[n]:
        assert b.get(x, y, z)[0] == AIR, f"{what} at {(x, y, z)}: {b.get(x, y, z)[0]} is there"
        b.set(x, y, z, what)


CRATES = {
    0: ((29, 1, 109, "crate_stack"), (30, 1, 109, "crate_stack"), (29, 2, 109, "crate_stack"), (31, 1, 109, "paper_box_stack[facing=north]"), (30, 1, 108, "left_behind[facing=west,thing=blanket]"), (31, 1, 106, "left_behind[facing=south,thing=lantern]")),
    1: ((29, 1, 109, "crate_stack"), (29, 2, 109, "crate_stack"), (30, 1, 109, "crate_stack"), (30, 2, 109, "paper_box_stack[facing=north]"), (28, 1, 109, "left_behind[facing=west,thing=blanket]"), (33, 1, 109, "left_behind[facing=north,thing=lantern]"),
        (36, 1, 111, "snow_drift[layers=2]"), (37, 1, 111, "snow_drift[layers=1]"), (36, 1, 110, "snow_drift[layers=1]"), (35, 1, 110, "snow_drift[layers=2]"), (35, 1, 109, "snow_drift[layers=1]")),
    2: ((31, 1, 106, "crate_stack"), (32, 1, 106, "crate_stack"), (31, 2, 106, "crate_stack"), (33, 1, 106, "paper_box_stack[facing=south]"), (30, 1, 106, "left_behind[facing=west,thing=blanket]"), (29, 1, 107, "left_behind[facing=south,thing=lantern]"),
        (39, 1, 111, "snow_drift[layers=2]"), (39, 1, 110, "snow_drift[layers=1]")),
}


# ---------------------------------------------------------------- the houses

SHUT, OLD, WARM = (2, 3, 4), (4, 4, 3), (7, 4, 0)                       # how their windows are: shut up and left; stripped; lived in to the end
_far = lambda u, v: abs(u - 3.5) + abs(v - 9.5) * .8
HOLE = {(u, v) for u in range(1, 9) for v in range(6, 13) if _far(u, v) < 3.2}                            # where the roof of W5 has come down, in the frame of the house


def houses(b: Wild, n: int) -> None:
    H = HOUSES
    # ---- the lower reach. 雪待館, four storeys right at the tunnel
    h = Lot(H["W1"], n, 21, fate=SHUT, open_=.2)
    for i in (1, 2, 3):
        h.pent(i), h.gallery(i)
    h.roofed("eaves"), h.porch(4, "yukimachi"), h.cloth(6)
    h.windows("right", (3,), ((4, 4), (7, 8), (11, 12)), 1), h.windows("left", (3,), ((4, 4), (11, 12)), 1)
    h.worn([(1, 3, 6, 8), (8, 10, 10, 12)]), h.paste(b)
    # 鶺鴒館, three: a long front of glass on the second, open above
    h = Lot(H["W2"], n, 22, ("inn_wall", "town_wood_siding", "inn_wall"), fate=SHUT, open_=.3)
    h.pent(1), h.glazed(1), h.pent(2), h.gallery(2, gone=.12)
    h.roofed("hipfront", 1, 2), h.trimmed(), h.porch(6, "sekirei"), h.cloth(8), h.paste(b)
    # the tea room, its plaster coming off; the end of its ridge lies under the eave of the taller house beside it
    h = Lot(H["W3"], n, 23, ("inn_wall", "inn_wall_worn"), low="burnt_siding", fate=(4, 3, 3), open_=.4)
    h.pent(1), h.windows("right", (1,), ((5, 5), (9, 9), (12, 12)), 1), h.roofed("eaves", 0, 1, gone={(u, v) for u in (2, 3) for v in (8, 9)}), h.board("shop_sign_cafe", 2, 5, 2), h.paste(b)
    # drinks and dry goods, narrow, a steep gable to the street; the bus stopped behind the hill, they waited here
    h = Lot(H["E1"], n, 31, ("inn_wall", "town_wood_siding", "town_wood_siding"), fate=SHUT, open_=.4)
    h.pent(1), h.pent(2), h.roofed("steep"), h.board("shop_sign_liquor", 2, 5, 2), h.windows("left", (1, 2), ((13, 14),), 1), h.trimmed(), h.paste(b)
    # 霜月楼, the tallest below, two gables
    h = Lot(H["E2"], n, 32, fate=SHUT, open_=.3)
    for i in (1, 2, 3):
        h.pent(i)
    h.gallery(1), h.glazed(2, 0, 15, ("whole", "broken", "whole")), h.gallery(3, gone=.15)
    h.roofed("hip"), h.gable(0, 6), h.gable(9, 15), h.porch(6, "shimotsuki"), h.cloth(8), h.windows("left", (3,), ((4, 4), (7, 8), (11, 12)), 1), h.worn([(10, 13, 14, 16)]), h.paste(b)
    # 垂氷亭, three, a low gable; half its rails went into the stove
    h = Lot(H["E3"], n, 33, ("town_wood_siding", "inn_wall", "inn_wall"), fate=OLD, open_=.3)
    h.pent(1), h.pent(2), h.gallery(2, gone=.5), h.roofed("front"), h.windows("left", (1, 2), ((4, 4), (7, 8), (11, 12)), 1), h.trimmed(), h.board("inn_sign", 4, 5, 2, of="tsurara"), h.worn([(1, 5, 6, 8)]), h.paste(b)
    # ---- the upper reach. The annex of the great inn, joined to it over the street
    h = Lot(H["W4"], n, 71, fate=WARM, open_=.3)
    h.pent(1), h.gallery(1), h.pent(2), h.roofed("hipfront", 2, 1), h.windows("left", (0, 1, 2, 3)), h.windows("right", (3,), ((4, 4), (7, 8), (11, 12)), 1), h.cloth(6), h.paste(b)
    # 燠火屋, boards all over: it gave its rails and its doors to the stove, last of all
    h = Lot(H["W5"], n, 72, "town_wood_siding", low=None, fate=(3, 6, 0), open_=.7)
    h.pent(1), h.pent(2), h.gallery(1, gone=.7), h.windows("right", (1,), ((4, 4),), 1), h.windows("right", (2,), ((4, 4), (13, 13)), 1), h.trimmed()
    h.roofed("front", gone={(u + 2, v + 2) for u, v in HOLE}), h.board("inn_sign", 4, 5, 2, of="okibi")
    fallen(h), h.paste(b)
    # the public bath, with a vent for the steam on its ridge
    h = Lot(H["W6"], n, 73, fate=WARM, open_=.4)
    h.roofed("eaves"), vent(h), h.board("shop_sign_bath", 2, 4, 1), h.windows("right", (0,), ((4, 5),), 1), h.paste(b)
    # 狐火楼
    h = Lot(H["E4"], n, 81, fate=WARM, open_=.3, high=4)
    for i in (1, 2):
        h.pent(i), h.gallery(i, u0=0, u1=10), h.gallery(i, u0=22, u1=31), h.glazed(i, 11, 21)
    h.pent(3), h.gallery(3)
    h.roofed("hip", 2, 2), lookout(h), h.gable(12, 20), h.porch(24, "kitsunebi"), h.cloth(26), h.windows("left", (0,), ((4, 4), (11, 12)), 1, True), h.windows("left", (1, 2, 3), same=True), h.windows("right", (0, 1, 2, 3)), h.paste(b)
    wrapped(b, H["W4"], (1, 2)), wrapped(b, H["E4"], (1, 2, 3))         # both stand free to the south, over the steps
    corridor(b)
    for p in H.values():
        clear(b, p)


def fallen(h: Lot) -> None:
    """Under the hole in the roof of W5: the ceiling is through as well, what came down lies on the third floor."""
    for u, v in HOLE:
        if _far(u, v) < 2.4:
            h.b.set(2 + u, h.T, VB + v, AIR)
    h.b.set(2 + 3, h.T - 3, VB + 10, "roof_debris[facing=north]")
    h.b.set(2 + 2, h.T - 3, VB + 8, "wood_debris[facing=west]")


def vent(h: Lot) -> None:
    for u in range(3, 9):
        for y in (h.T + 4, h.T + 5):
            for v in (7, 10):
                h.b.set(u, y, v, "lattice_panel", {"facing": "north" if v == 7 else "south", "condition": "whole"})
            for v in (8, 9):
                h.b.set(u, y, v, AIR if 3 < u < 8 else "town_wood_siding")
    roof(h.b, 2, 9, 6, 11, h.T + 6, wall="town_wood_siding", gables=(3, 8))


def lookout(h: Lot) -> None:
    """Over the stairs of the great inn: an attic, then a room with windows all round, three rows nearer to the street than the stairs."""
    b, T, low = h.b, h.T, h.h.low
    h.h.low = None
    h.h.storey(h.plot.plans[4], T)
    h.h.storey(h.plot.plans[5], T + 4)
    h.h.low = low
    for u in range(13, 22):
        for v in range(5, 14):
            b.set(u, T + 8, v, "inn_wall" if u in (13, 21) or v in (5, 13) else "town_wood_slab[type=top]")
    k = 0
    while 12 + k < 22 - k:
        ring(b, 12 + k, 22 - k, 4 + k, 14 - k, T + 8, k)
        k += 1
    course(b, 17, T + 8, 9, k, "south", "ridge")
    for u in range(12, 23):                                             # the attic's own roof behind it
        for v, k in ((1, 0), (2, 1), (3, 2), (4, 3)):
            course(b, u, T + 4, v, k, "south")
            if k > 1 and 13 <= u <= 21:
                b.set(u, T + 4, v, "inn_wall" if u in (13, 21) else "town_wood_slab[type=top]")
    for u in range(14, 21):                                             # its ceiling comes down half a block along the walls, where the lowest courses lie on them
        for v in range(6, 13):
            if u in (14, 20) or v in (6, 12):
                b.set(u, T + 8, v, "town_wood_slab[type=double]")


def corridor(b: Wild) -> None:
    """Over the street on the fourth storey, from the hall of beds to the annex: floor y 17. From the tunnel the whole fall stands under it."""
    a, e, (north, south) = 25, 40, CORRIDOR
    for x in range(a, e + 1):
        for z in range(north, south + 1):
            for y in range(17, 21):
                b.set(x, y, z, AIR)
            if z in (north, south):
                broken = x in ((30, 34) if z == north else (31, 32, 36))
                b.set(x, 17, z, "town_wood_slab[type=double]")
                b.set(x, 18, z, "town_wood_siding")
                b.set(x, 19, z, "window_ribbon", {"facing": "north" if z == north else "south", "condition": "broken" if broken else "whole"})
                b.set(x, 20, z, "inn_wall")
            else:
                b.set(x, 17, z, "pier_timber_planks")
                assert b.get(x, 21, z)[0] in (AIR, F + "roof_snow_slope")
                b.set(x, 21, z, "town_wood_slab[type=top]")             # also where the eaves of the great roofs would hang into it
    for x in range(27, 39):                                             # what bears it
        for z in (north, south):
            b.set(x, 16, z, "heavy_timber[axis=x]")
        if x in (29, 33, 36):
            for z in (north + 1, south - 1):
                b.set(x, 16, z, "heavy_timber[axis=z]")
    for x in range(a, e + 1):                                           # its roof runs into the two great ones
        for k in range(3):
            for z, way in ((north - 1 + k, "south"), (south + 1 - k, "north")):
                if 27 <= x <= 38 or k == 1 or k == 2 and b.get(x, 22, z)[0] == AIR:
                    course(b, x, 21, z, k, way, "edge" if k == 2 else "")


def yards(b: Wild) -> None:
    """Rails over the steps and the lower lanes."""
    for z in range(62, 66):
        b.set(23, 5, z, "timber_rail[facing=west,make=wood]")
        b.set(41, 5, z, "timber_rail", {"facing": "east", "make": "broken" if z == 64 else "wood"})
    for x in range(14, 24):
        if b.get(x, 5, 66)[0] == AIR:
            b.set(x, 5, 65, "timber_rail[facing=north,make=wood]")


# ---------------------------------------------------------------- what the winter did, and what lies about

# Where it slid off a roof in one piece: x, z, how many layers, how far it ran out.
HEAPS = ((19.3, 90, 8, 3.6), (19.5, 100, 7, 3.4), (31.4, 100, 8, 3.6), (31.5, 91.5, 7, 3), (35.5, 77, 7, 3.2), (24, 69.6, 5.5, 2.8), (37.5, 67.5, 7, 3.2), (26.6, 57, 5, 2.6), (39.6, 34, 6, 3), (26, 27, 6, 3), (39.4, 61, 5, 2.4))


def snow(b: Wild) -> None:
    """Heaps under the eaves, a little along the kerb, deep where nobody goes; the middle of the way bare. It lies in lumps, and frays out at every edge."""
    solid = lambda x, y, z: bumps(*b.get(x, y, z)[:2]) == WHOLE
    doors = {(x, z) for x in (25, 26, 27, 38, 39, 40) for z in RED} | {(x, z) for x in range(24, 41) for z in (60, 61)} | {(x, z) for x in range(26, 40) for z in (66, 67)}      # and before the steps and the red bridge
    for (x, cy, z), (name, props, _) in b.cells.items():
        if name in (F + "sliding_door_wood", F + "noren"):
            dx, _, dz = DIR_VEC[props["facing"]]
            doors |= {(x + k * dx + j * dz, z + k * dz + j * dx) for k in range(1, 5) for j in (-1, 0, 1)}
    front = {bank: {z: p.front for p in HOUSES.values() if p.bank == bank for z in range(p.z0, p.z1 + 1)} for bank in ("west", "east")}
    deep = {}
    for x, z in OPEN:
        up, c = reach(z) if not 62 <= z <= 65 else 4, cw(z)
        if 62 <= z <= 65 and 24 <= x <= 40 or b.get(x, up, z)[0] != F + "valley_stone" or b.get(x, up + 1, z)[0] != AIR or (x, z) in doors:
            continue
        near = min([d for d in (1, 2, 3) if any(solid(x + i * d, up + 1, z + k * d) for i, k in BESIDE)] or [4])
        a, e = front["west"].get(z, 21 if z < 62 else 23), front["east"].get(z, 42)
        lump = waves(71, x, z, 6)
        if (x < a or x > e) and not (z < 27 and x < 46):                # behind the houses, in the yards
            n = 2.5 + 6 * lump
        elif z >= 99:                                                   # where one comes out it is trodden
            n = 7 * lump - near if near < 3 and not 23 <= x <= 28 else 0
        elif z < 27:                                                    # the plaza: only along the rock
            n = 6 * lump - 1.6 * near + .5
        else:                                                           # under the edge of the eaves, in heaps; where the pavement is narrow against the wall
            sway = 2.6 * (waves(76, 0, z, 3) - .5)                      # the edge it slid off is straight, the heap is not
            off = min(abs(x + sway - (a + (3 if c - a > 5 else 1))), abs(x + sway - (e - (3 if e - c - 6 > 5 else 1))))
            n = 21 * max(0, waves(71, x, z, 5) - .33) - 1.3 * off - .9 * (z < 62)
            if x in (c - 1, c - 2, c + 6, c + 7):
                n = max(n, 9 * waves(73, x, z, 4) - 3.2 - .8 * (z < 62))
        for hx, hz, high, wide in HEAPS:
            n = max(n, high * (1 - math.hypot(x - hx, (z - hz) * .8) / wide) + .6)
        deep[(x, z)] = max(0, n + 2.8 * (waves(72, x, z, 2) - .5) + 2.4 * (luck(74, x, z) - .5)) if n > 0 else 0
    lies = {at for at, n in deep.items() if n >= .7}
    lies = {(x, z) for x, z in lies if sum((x + i, z + k) in lies for i in (-1, 0, 1) for k in (-1, 0, 1)) >= 4 + 3 * (luck(77, x, z) < .3)}
    walls = {(x + i, z + k) for x, z in lies for i, k in BESIDE if (x + i, z + k) not in OPEN or solid(x + i, (4 if z < 66 else 0) + 1, z + k)}
    deep = {at: deep[at] for at in lies}
    for _ in range(6):                                                  # thin where it ends, and from there a layer or two deeper from one block to the next
        deep = {(x, z): min(n, 1.4 + min((99 if at in walls else deep.get(at, 0)) for at in ((x + i, z + k) for i, k in BESIDE))) for (x, z), n in deep.items()}
    for (x, z), n in sorted(deep.items()):
        b.set(x, (4 if z < 66 else 0) + 1, z, "snow_drift", {"layers": max(1, min(8, round(n)))})
    # Loose on the land's own ground close to the street: nothing grows through it.
    for (x, z), h in heights().items():
        if b.get(x, h, z)[0] == TOP and b.get(x, h + 1, z)[0] == AIR and 0 < x < W - 1 and 0 < z < D - 1 and (z < 26 or any((x + i, z + k) in OPEN for i in (-1, 0, 1) for k in (-1, 0, 1))):
            b.set(x, h + 1, z, "snow_drift", {"layers": 1 + int(3 * waves(75, x, z, 3))})


def blown(b: Wild, n: int) -> None:
    """What came in: by the doors that stand open, and here and there by a broken window. Where something stands it lies beside it."""
    for p in HOUSES.values():
        view = p.view(b)
        for i, y in enumerate(p.floors):
            plan = rows(p.plans[i])
            for v, row in enumerate(plan):
                for u, ch in enumerate(row):
                    if ch in "Dd:" and i == 0 and v == 13:
                        name, props, _ = view.get(u, y, v)
                        if name == AIR or props.get("open") == "true":
                            for du, dv, layers in ((0, 1, 1), (-1, 1, 3), (1, 1, 3), (0, 2, 2), (0, 3, 1)):       # under the lintel no deeper: one would not get in
                                at = (u + du, y if plan[v - dv][u + du] == "_" else y + 1, v - dv)
                                if view.free(*at) and plan[v - dv][u + du] in "_.":
                                    _lay(view, at, layers - (luck(91 + n, u, v, dv) < .4))
                    elif ch in "Ww" and i and luck(92 + n, 31 * i + u, v, p.z0) < .25:
                        up = 1 if ch == "W" else 2
                        if view.get(u, y + up, v)[1].get("condition") == "broken":
                            at = (u + (u == 0) - (u == p.long - 1), y + 1, v + (v == 0) - (v == 13))
                            if view.free(*at) and not any(plan[at[2] + k][at[0] + j] in "<>^v0" for j, k in BESIDE):
                                _lay(view, at, 1 + (ch == "W" and luck(93 + n, u, v, i) < .5))
    view, y = HOUSES["W5"].view(b), HOUSES["W5"].floors[2] + 1          # and through the hole in that roof
    for u, v in sorted(HOLE):
        if view.free(u, y, v):
            _lay(view, (u, y, v), max(1, min(7, round(7.5 - 2 * _far(u, v) + 2 * luck(94, u, v)))))


def _lay(view, at, layers: int) -> None:
    u, y, v = at
    if layers > 0 and bumps(*view.get(u, y - 1, v)[:2]) == WHOLE:
        view.set(u, y, v, "snow_drift", {"layers": layers})


ABOUT = {  # by dressing: what lies in the street, each band for itself
    0: ((34, 1, 90, "left_behind[facing=north,thing=umbrella]"), (24, 1, 75, "bath_bucket[facing=east]"), (26, 5, 35, "left_behind[facing=west,thing=glove]")),
    1: ((21, 1, 96, "left_behind[facing=south,thing=glove]"), (35, 1, 83, "left_behind[facing=east,thing=doll]"), (38, 5, 48, "bath_bucket[facing=south]"), (24, 5, 22, "left_behind[facing=west,thing=blanket]")),
    2: ((22, 1, 84, "left_behind[facing=west,thing=umbrella]"), (37, 1, 72, "left_behind[facing=north,thing=small_trainers]"), (28, 5, 47, "left_behind[facing=east,thing=lantern]"), (38, 5, 24, "left_behind[facing=west,thing=flask]")),
}


def left(b: Wild, n: int) -> None:
    """By the shop at the mouth, where the bus stopped behind the hill: they waited here with their bags."""
    for x, z in ((32, 94), (32, 95), (32, 96), (32, 97)):
        b.set(x, 1, z, AIR)
    b.find(32, 94, 1, "left_suitcase", "suitcase", 25, "west", "they waited for the bus")
    for z, thing in ((95, "travel_bag"), (96, "travel_bag"), (97, "rucksack")):
        b.set(32, 1, z, "left_behind", {"facing": "west", "thing": thing})
    for x, y, z, what in ABOUT[n]:
        there = b.get(x, y, z)[0]
        assert there in (AIR, F + "snow_drift") and bumps(*b.get(x, y - 1, z)[:2]) == WHOLE, f"{what} at {(x, y, z)}: {there} is there"
        b.set(x, y, z, what)


def trees(b: Wild) -> int:
    """Firs on both sides of the valley, close together, and none before the fall."""
    H, spots, had = heights(), [], []
    for x in range(4, W - 4):
        for z in range(4, D - 4):
            if (x, z) in OPEN or (x, z) in TUNNEL or b.get(x, H[(x, z)], z)[0] != TOP or 32 <= x <= 42 and z > 109 or 24 <= x <= 44 and z < 14 or 17 <= x <= 37 and 101 < z < 111:
                continue
            if any((x + i, z + k) in OPEN for i in range(-4, 5) for k in range(-4, 5) if abs(i) + abs(k) < 2):
                continue
            spots.append((luck(81, x, z), x, z))
    for _, x, z in sorted(spots):
        apart = 9 if z > 100 and x > 12 else 6 if z > 25 else 5
        if any(abs(x - a) + abs(z - c) < apart for a, c in had):
            continue
        foot = H[(x, z)] + 1
        if b.get(x, foot, z)[0] == F + "snow_drift":
            b.set(x, foot, z, AIR)
        if foot < TOP_ - 14 and b.tree(x, foot, z, "cedar", 7, 12, leaf="snowy_leaves", own=z + 200):
            had.append((x, z))
    return len(had)


def sky(b: Wild) -> None:
    """High over the street nothing is written: only as much air as the land there may be higher. Within the street it may lie further over the rims than ``site`` lets it do at them: on 182 pieces of ground
    up to 25 blocks."""
    for x in range(W):
        for z in range(D):
            top = max(y for y in range(b.sy) if b.cells[(x, y, z)][0] != AIR)
            clear = max(top + 3, (_WEST if x < 31 else _EAST)[z] + 25 - LOW)
            for y in range(clear + 1, b.sy):
                b.cells[(x, y, z)] = (VOID, {}, None)


# ---------------------------------------------------------------- all of it


@lru_cache(maxsize=None)
def whole(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=7)
    ground(b), channel(b), steps(b), head(b, n), garden(b, n), tunnel(b, n), houses(b, n), bridges(b), red_bridge(b), kerb(b), hut(b), yards(b)
    icy = lambda x, y, z: 0 if 50 <= z <= 57 and 25 <= x <= 40 and 16 < y < 21 else .75 if CORRIDOR[0] - 1 <= z <= CORRIDOR[1] + 1 and 27 <= x <= 38 else .6
    ice(b, 65, icy)
    for rooms in (street_rooms_lower, street_rooms_upper, street_rooms_great):
        rooms.furnish(b, n, sys.modules[__name__])
    snow(b), blown(b, n), left(b, n), trees(b), sky(b)
    for p in HOUSES.values():                                           # up from the street to every storey without a jump
        door = 13, next(u for u, ch in enumerate(rows(p.plans[0])[13]) if ch in "Dd:")
        for i, y in enumerate(p.floors):
            v, u = next((v, u) for v, row in enumerate(rows(p.plans[i])) if v > 3 for u, ch in enumerate(row) if ch in ".,")
            p.view(b).smooth((door[1], p.ground + 1, 15), (u, y + 1, v))
    b.smooth((37, 1, 116), (26, 1, 100), TUNNEL | CUTTING | {(x, z) for x in range(24, 28) for z in range(99, 102)})      # the only road in: over the hill one would get in as well
    return b


def cuts(n: int) -> dict:
    """The rows on both sides of every cut."""
    b = whole(n)
    b.auto_connect_blocks()
    rows_ = {z for north, south in BANDS.values() for z in (north, south)} - {0, D - 1}
    return {at: cell for at, cell in b.cells.items() if at[2] in rows_}


@lru_cache(maxsize=None)
def walked(n: int) -> dict:
    """The whole of it is right, and where one gets in it."""
    return whole(n).check(WAY_IN[""], name=f"onsen_street {n}, whole")


def build(n: int, name: str = "") -> Wild:
    b = whole(n)
    if not name:
        return b
    walked(n)
    if n:
        here, first = cuts(n), cuts(0)
        other = [(x, y + LOW, z) for (x, y, z), cell in here.items() if cell[:2] != first[(x, y, z)][:2]]
        assert not other, f"dressing {n} is not as 0 on a cut: {len(other)} cells, {other[:5]}"
    return b.band(*BANDS[name])


MORE = {
    "bird": {"high": True, "eye": (34, 54, 125), "look": (33, 2, 57), "fov": 58, "fog": [40, 230]},
    "inn": {"eye": (27.6, 6.62, 47.6), "look": (37.4, 9, 57), "fov": 84},
    "fall": {"eye": (31.2, 6.62, 36.4), "look": (34, 14.5, 10), "fov": 80},
    "air": {"yaw": 180 - 38, "pitch": 38, "width": 2200, "height": 1600, "cut": [[-8, LOW, -8], [W + 7, 60, D + 7]]},
    "plan": {"yaw": 180, "pitch": 89, "width": 1200, "height": 2100, "scale": 17, "centre": [31, 5, 59], "cut": [[0, LOW, 0], [W - 1, 60, D - 1]]},
}

if __name__ == "__main__":
    made = whole(0)
    for p in HOUSES.values():
        for i, y in enumerate(p.floors):
            print(f"\n{p.name} {p.called}, storey {i}, floor y {y}; (0, 0) is {p.at(0, 0)}, its front looks {p.way('south')}\n{p.told(made, i)}")
