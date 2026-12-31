"""The house in the hills: a western house of black stone, built a hundred years ago for a family that had brought the taste home with it. 52 x 62, level;
south, where one comes from, is the garden. After 旧古河邸 in Tokyo: two gabled wings, three arches between them, a balcony on those, roses before the terrace.

Was: below the great dining room, the hall, a study and the billiard room; above the music room, and in the east two rooms with mats behind western doors, for that
is how they really lived.
What happened: the one who played the piano died. The others still laid the table for eight; then they left, one day, all of them.
How it is told: seven plates on the long table and one gap. Seven chairs in the room before the music room, all turned to its door. The eighth meal stands before the altar
upstairs. The eighth seat is the piano's. Nobody has moved the piano, and the roof has come down over it.
How long ago: the slates over the music room are gone, ivy has the east wing, nobody has cut the roses.

The plan's own coordinates (``Plan``): the west wing's outer wall is x 0, the back wall z 2, y 0 the garden's ground; the template begins WEST blocks further west and NORTH further north.

Dressings: 0 as told. 1 mirrored, the hall's chandelier still hangs. 2 people came later and lived in the billiard room; they burned what chairs there were, but not those seven, and
left the table laid.
Without the orchestra mod there is no piano: its three feet have left their marks in the dust (``manor_piano_marks``).
"""
from __future__ import annotations

import math
import random

from .wild_kit import *
from .wild_kit import BIG_MAIN, BIG_SPECS, F, OPP

PLACE = {
    "size": "large",
    "weights": {"#apoc_land:cedar_hills": 3, "#apoc_land:mist_wood": 2, "#apoc_land:dead_wood": 1},
    "site": {"type": "level", "slope": 8},
    "parts": [{}],
    "lead": [{"way": "apoc_land:flagstone", "from": [27, 61], "side": "south", "straight": 6, "turn": "east", "long": [32, 64], "beside": "apoc_land:choishi"}],
    "quiet": True,
    "rooms": [{"atmosphere": "apoc_facility:manor", "from": [5, 4, 7], "to": [50, 17, 36]}],
}
WEST, NORTH = 4, 5                                                       # what is added to the plan's x and z
W, D, LOW, TOP_ = 52, 62, -4, 31
SHOTS = {"garden": {"eye": (27, 2.6, 60), "look": (27, 11, 27), "wide": 40, "fov": 62},
         "steps": {"eye": (27.4, 2.6, 57), "look": (25, 11.5, 31), "fov": 70},
         "loggia": {"eye": (37, 6.62, 39.5), "look": (21, 8, 27), "fov": 70},
         "dining": {"eye": (15.6, 5.62, 18.2), "look": (9, 5.6, 33), "fov": 80, "high": True},
         "dining2": {"eye": (13.6, 5.62, 30.4), "look": (8.4, 4.9, 17), "fov": 78, "high": True},
         "hall": {"eye": (32.8, 5.62, 22.6), "look": (23.5, 8.4, 11), "fov": 84, "high": True},
         "study": {"eye": (46.6, 5.62, 16), "look": (38.4, 5.6, 10), "fov": 80, "high": True},
         "billiard": {"eye": (46.6, 5.62, 29.6), "look": (38.8, 5.2, 20.4), "fov": 80, "high": True},
         "kitchen": {"eye": (15.6, 5.62, 13.8), "look": (7.2, 5.2, 9.6), "fov": 78, "high": True},
         "gallery": {"eye": (20, 12.62, 22.8), "look": (32, 12, 11), "fov": 82, "high": True},
         "before": {"eye": (15.4, 12.62, 9.8), "look": (8, 11.8, 20.4), "fov": 80, "high": True},
         "piano": {"eye": (15.3, 12.62, 29.9), "look": (9.6, 12.35, 24.2), "fov": 66, "high": True},
         "family": {"eye": (46.6, 12.62, 30), "look": (38, 12, 21.4), "fov": 80, "high": True},
         "beds": {"eye": (37.6, 12.62, 16.2), "look": (46.6, 11.8, 9.6), "fov": 80, "high": True}}
WAY_IN = [(27, 1, 60)]
DRESSINGS = 3
LOOK = "cedar_hills"
LEAD = [[(x, z) for x in (26, 27) for z in range(62, 78)]]
ABOUT = {0: None, 1: (W - 1) / 2, 2: None}

F1, F2, CE = 3, 10, 17                                                   # the floors of both storeys, the ceiling over them
G, U = F1 + 1, F2 + 1                                                    # one's feet below and above
T = 36                                                                   # the terrace's edge
RIGHT = {"north": (1, 0), "east": (0, 1), "south": (-1, 0), "west": (0, -1)}
BACK = {"north": (0, 1), "east": (-1, 0), "south": (0, -1), "west": (1, 0)}


def rect(x0, x1, z0, z1):
    return {(x, z) for x in range(x0, x1 + 1) for z in range(z0, z1 + 1)}


# Inside; round that the paper, round that the stone.
ROOMS = rect(2, 12, 4, 25) | rect(33, 43, 4, 25) | rect(15, 30, 4, 18) | rect(4, 10, 26, 30)
near = lambda cells: {(x + a, z + b) for x, z in cells for a in (-1, 0, 1) for b in (-1, 0, 1)}
PAPER = near(ROOMS) - ROOMS
STONE = near(PAPER) - PAPER - ROOMS
HOUSE = ROOMS | PAPER | STONE


def st(name, **props):
    return name + ("[" + ",".join(f"{k}={v}" for k, v in props.items()) + "]" if props else "")


class Plan:
    """The house in its own coordinates, block by block, before it goes into the template: what is put down later takes the place of what was there."""

    def __init__(self, seed: int):
        self.g, self.rnd, self.finds, self.markers = {}, random.Random(seed), [], []

    def put(self, x, y, z, s):
        if s is None:
            self.g.pop((x, y, z), None)
        else:
            self.g[x, y, z] = s

    def at(self, x, y, z) -> str:
        return self.g.get((x, y, z), "")

    def box(self, x0, x1, y0, y1, z0, z1, s):
        for x in range(x0, x1 + 1):
            for y in range(y0, y1 + 1):
                for z in range(z0, z1 + 1):
                    self.put(x, y, z, s)

    def big(self, name, x, y, z, facing, **props):
        """By its lower front left cell, as it looks itself."""
        w, h, d = BIG_SPECS[F + name]
        for k in range(d):
            for j in range(h):
                for i in range(w):
                    self.put(x + RIGHT[facing][0] * i + BACK[facing][0] * k, y + j, z + RIGHT[facing][1] * i + BACK[facing][1] * k, st(name, facing=facing, part=i + w * (j + h * k), **props))

    def find(self, x, y, z, block, kind, base, facing, note, put=True):
        """``x, y, z``: of a big thing its lower front left cell."""
        self.finds.append((x, y, z, block, kind, base, facing, note, put))

    def turned(self):
        return self.rnd.choice(list(RIGHT))

    def strew(self, x0, x1, z0, z1, y, n, names=("manor_scraps", "leaf_litter", "scattered_papers")):
        for _ in range(n):
            self.lay(self.rnd.randint(x0, x1), y, self.rnd.randint(z0, z1), self.rnd.choice(names))

    def lay(self, x, y, z, name, facing=None):
        if (x, y, z) not in self.g and self.at(x, y - 1, z):
            self.put(x, y, z, st(name, facing=facing or self.turned()))

    def carpet(self, x0, x1, z0, z1, y):
        for x, z in rect(x0, x1, z0, z1):
            if (x, y, z) not in self.g and self.at(x, y - 1, z):
                self.put(x, y, z, "manor_carpet[facing=north]")

    def bare(self, x, y, z, along, n, seed):
        """Where the paper has come off: ``n`` blocks together, on a wall that runs ``along``."""
        q, cells = random.Random(seed), [(0, 0)]
        while len(cells) < n:
            a, b = q.choice(cells)
            c = q.choice(((a + 1, b), (a - 1, b), (a, b + 1), (a, b - 1)))
            if c not in cells and -2 <= c[1] <= 2:
                cells.append(c)
        for a, b in cells:
            at = (x + a * (along == "x"), y + b, z + a * (along == "z"))
            if self.at(*at) == "manor_wallpaper":
                self.put(*at, "manor_wallpaper_worn")

    # ------------------------------------------------ walls and what is in them

    def partition(self, x0, x1, z0, z1, y0):
        """Two thick, papered on both sides."""
        for x, z in rect(x0, x1, z0, z1):
            across = z0 != z1 and x1 - x0 > z1 - z0
            way = ("south" if z == z1 else "north") if across else ("east" if x == x1 else "west")
            for y in range(y0, y0 + 6):
                self.put(x, y, z, st("manor_wainscot", facing=way) if y == y0 else "manor_wallpaper")

    def door(self, x, y, z, facing):
        """A way two wide through a wall two thick, cased on both sides; (x, z) the left cell of the casing that looks to ``facing``."""
        (rx, rz), (bx, bz) = RIGHT[facing], BACK[facing]
        for i in range(2):
            for j in range(4):
                self.put(x + rx * i, y + j, z + rz * i, None), self.put(x + rx * i + bx, y + j, z + rz * i + bz, None)
        self.big("manor_doorway", x, y, z, facing)
        self.big("manor_doorway", x + rx + bx, y, z + rz + bz, OPP[facing])

    def window(self, x, y, z, facing, shut=(0, 0), condition="broken"):
        """In the inner wall, its front to the room; the wall outside is cut, sill dressed, a shutter either side (None: none)."""
        self.big("manor_window", x, y, z, facing, condition=condition)
        (rx, rz), (bx, bz), out = RIGHT[facing], BACK[facing], OPP[facing]
        for i in range(3):
            for j in range(4):
                self.put(x + rx * i + bx, y + j, z + rz * i + bz, None)
            self.put(x + rx * i + bx, y - 1, z + rz * i + bz, "manor_trim")
        for i, v in ((-1, shut and shut[0]), (3, shut and shut[1])):
            if shut:
                self.big("manor_shutter", x + rx * i + bx * 2, y, z + rz * i + bz * 2, out, variant=v)


# ---------------------------------------------------------------- the house

def gable(x, z):
    """The roof over a column: its height and which way it climbs."""
    best = (-1, None)
    for x0 in (-1, 30):
        if x0 <= x <= x0 + 16 and 1 <= z <= 28:
            i = min(x - x0, x0 + 16 - x)
            best = max(best, (CE + i, "east" if x - x0 < 8 else "west" if x - x0 > 8 else "ridge"))
    if 1 <= z <= 21 and 7 <= x <= 38:
        i = min(z - 1, 21 - z)
        h = (CE + min(i, 7), ("south" if z - 1 <= 7 else "north") if i < 7 else "flat")
        if h[0] > best[0] or not (-1 <= x <= 15 or 30 <= x <= 46):
            best = h
    return best


def walls(p: Plan) -> None:
    looks = lambda x, z: next((f for f, (a, b) in (("east", (1, 0)), ("west", (-1, 0)), ("south", (0, 1)), ("north", (0, -1))) if (x + a, z + b) in ROOMS), None)
    for x, z in sorted(HOUSE):
        for y in range(-1, F1):
            p.put(x, y, z, "manor_stone")
        for f in (F1, F2):
            p.put(x, f, z, "manor_stone" if (x, z) in STONE else "manor_floor")
            for y in range(f + 1, f + 7):
                if (x, z) in STONE:
                    p.put(x, y, z, "manor_stone")
                elif (x, z) in PAPER:
                    way = looks(x, z)
                    p.put(x, y, z, st("manor_wainscot", facing=way) if y == f + 1 and way else "manor_wallpaper")
        p.put(x, CE, z, "manor_stone" if (x, z) in STONE else "manor_ceiling")
    # From wing to wing
    for f, x, z in ((G, 13, 14), (G, 13, 7), (G, 31, 10), (G, 31, 17), (U, 13, 14), (U, 31, 14)):
        p.door(x, f, z, "west")
    pick = p.rnd.choice
    for f in (F1, F2):
        y = f + 2
        for z in (6, 18, 22):
            if not (z == 6 and f == F1):                                 # there is the kitchen's door
                p.window(1, y, z, "east", (3, 0) if z == 18 and f == F2 else (0, pick((0, 1, 3))))
        for x in (4, 8):
            p.window(x, y, 31, "north", None)                            # the bay's front, and its cheeks
        p.window(3, y, 28, "east", None), p.window(11, y, 30, "west", None)
        for z in (8, 14, 20):
            p.window(44, y, z + 2, "west", (0, pick((0, 1))), pick(("broken", "whole")))
        for x in (4, 9, 16, 21, 26, 35, 40):
            if not (x == 21 and f == F1):                                # there is the front door
                p.window(x + 2, y, 3, "south", (pick((0, 3)), 0), pick(("broken", "whole")))
    p.window(37, F2 + 2, 26, "north", (1, 0)), p.window(34, F1 + 2, 26, "north", (0, 0)), p.window(40, F1 + 2, 26, "north", (0, 2))
    p.window(16, F2 + 2, 19, "north", (0, 0)), p.window(27, F2 + 2, 19, "north", (0, 0), "whole")


def loggia(p: Plan) -> None:
    """Three arches, a balcony on them."""
    for x, z in rect(15, 30, 21, 26):
        for y in range(-1, F1):
            p.put(x, y, z, "manor_stone")
        p.put(x, F1, z, "manor_tile" if z < 26 else "manor_trim")
        if z < 26:
            p.put(x, F2, z, "manor_trim"), p.put(x, F2 - 1, z, "manor_ceiling" if z < 25 else "manor_stone")
    for x in (15, 21, 27):
        p.big("manor_arch", x + 3, G + 3, 25, "south")
        for i in (x + 1, x + 2):
            p.put(i, G + 3, 25, None)                                    # its opening
    for x in (19, 20, 25, 26):
        for y in range(G, F2 - 1):
            p.put(x, y, 25, "manor_stone")
    for x in range(15, 31):
        p.put(x, U, 25, st("manor_balustrade", facing="south", variant=int(x == 24)))
    for x, y, condition in ((17, G, "whole"), (22, G, "broken"), (27, G, "whole"), (22, U, "broken")):
        for i in (x, x + 1):
            for j in range(4):
                p.put(i, y + j, 19, None), p.put(i, y + j, 20, None)
        p.big("manor_glass_door", x + 1, y, 20, "south", condition=condition), p.big("manor_doorway", x, y, 19, "north")


KEPT = {(4, 17), (4, 18), (4, 22), (4, 23), (5, 23), (4, 24), (5, 24), (4, 25), (5, 25), (6, 25), (7, 25), (11, 17), (12, 17), (13, 17), (12, 18), (13, 18), (13, 24), (13, 25)}
GONE = rect(4, 13, 17, 25) - KEPT | {(17, 18), (18, 18), (18, 19), (19, 19), (17, 19), (18, 17), (28, 19), (29, 19), (29, 20)}


def slates(p: Plan) -> None:
    stairs = lambda way: st("manor_slate_stairs", facing=way, half="bottom")
    for x, z in sorted(rect(-1, 46, 0, 29)):
        h, way = gable(x, z)
        if way is None:
            continue
        if z in (2, 27) and (0 <= x <= 14 or 31 <= x <= 45):
            for y in range(CE + 1, h):
                p.put(x, y, z, "manor_stone")
        if (x, z) not in GONE:
            p.put(x, h, z, "manor_slate_slab[type=bottom]" if way == "ridge" else "manor_slate" if way == "flat" else stairs(way))
    for z in (18, 20, 22):                                               # rafters where the slates are gone
        for x in range(1, 14):
            h = gable(x, z)[0]
            if h - 1 > CE and x != 7 and not p.at(x, h - 1, z):
                p.put(x, h - 1, z, "timber_post[axis=x]")
    for x in range(3, 12):
        for z in (16, 24):
            p.put(x, CE + 4, z, "timber_post[axis=x]")
    for x in (7, 38):
        p.big("manor_finial", x, CE + 9, 27, "south"), p.big("manor_sash", x + 1, CE + 3, 27, "south", condition="broken")
    for x, z in sorted(rect(2, 12, 28, 32)):                             # the bay's own flat top
        if (x, z) not in ROOMS:
            p.put(x, CE, z, "manor_trim")
        p.put(x, CE + 1, z, st("manor_balustrade", facing="south" if z == 32 else "east", variant=int((x, z) == (9, 32))) if x in (2, 12) or z == 32 else "manor_trim_slab[type=bottom]")
    for x, z in sorted(rect(21, 24, 17, 19)):                            # a dormer over the balcony
        for y in (CE + 2, CE + 3):
            if z < 19 or x in (21, 24):
                p.put(x, y, z, "manor_stone")
    p.big("manor_sash", 23, CE + 2, 19, "south", condition="broken")
    for z in range(15, 21):
        for x, y, way in ((20, 3, "east"), (21, 4, "east"), (22, 5, "east"), (23, 5, "west"), (24, 4, "west"), (25, 3, "west")):
            p.put(x, CE + y, z, stairs(way))
    for x0, z0 in ((17, 9), (28, 12)):
        for x, z in sorted(rect(x0, x0 + 1, z0, z0 + 1)):
            for y in range(CE + 1, CE + 11):
                p.put(x, y, z, "manor_stone")
            p.put(x, CE + 11, z, "manor_trim"), p.put(x, CE + 12, z, "manor_chimney_pots[facing=north]")


# ---------------------------------------------------------------- the garden

def garden(p: Plan) -> None:
    q = p.rnd.random
    for x, z in sorted(rect(-1, 46, 26, T)):                             # the terrace
        if (x, z) in HOUSE or 15 <= x <= 30 and z <= 26:
            continue
        for y in range(0, F1):
            p.put(x, y, z, "manor_stone")
        p.put(x, F1, z, "manor_trim" if z == T or x in (-1, 46) else "flagstone_path")
        if z == T - 1 and not 19 <= x <= 26:
            p.put(x, G, z, "garden_hedge")
    for i, (y, half) in enumerate(((3, 1), (2, 0), (2, 1), (1, 0), (1, 1))):   # wide shallow steps: a slab, a block, a slab
        z = T + 1 + i
        for x in range(19, 27):
            side = x in (19, 26)
            for j in range(0, y + (side or not half)):
                p.put(x, j, z, "manor_trim")
            if side or half:
                p.put(x, y + side, z, "manor_trim_slab[type=bottom]")
        for x in [*range(1, 19), *range(27, 45)]:                        # the bank, clipped once
            top = F1 - (i + 1) // 2
            for j in range(1, top):
                p.put(x, j, z, "town_turf")
            luck = q()
            p.put(x, top, z, "garden_hedge" if luck < .9 else "weeds[facing=north,variant=0]")
            if luck < .7 and math.sin(x * .7) + math.sin(x * .31 + i) > 1.05:
                p.put(x, top + 1, z, "garden_hedge")
    p.put(20, G, T + 1, None)
    for x, z in sorted(rect(21, 24, T + 6, D - NORTH - 1) | rect(4, 41, T + 12, T + 12)):
        p.put(x, 0, z, "flagstone_path")
    for x0, x1 in ((3, 10), (12, 19), (26, 33), (35, 42)):
        for z0, z1 in ((T + 7, T + 11), (T + 13, T + 18)):
            for x, z in sorted(rect(x0, x1, z0, z1)):
                if x in (x0, x1) or z in (z0, z1):
                    if q() > .17:
                        p.put(x, 1, z, "garden_hedge")
                        if q() < .1:
                            p.put(x, 2, z, "garden_hedge")
                    else:
                        p.put(x, 1, z, st("weeds", facing="north", variant=p.rnd.randrange(3)))
                    continue
                p.put(x, 0, z, "town_soil")
                luck = q()
                if luck < .62:
                    p.put(x, 1, z, st("manor_rose", facing=p.turned(), variant=p.rnd.choices((0, 1, 2, 3), (5, 3, 3, 3))[0]))
                elif luck < .8:
                    p.put(x, 1, z, st("weeds", facing="north", variant=p.rnd.randrange(3)))
    for x, z in sorted(rect(-3, 46, T + 6, D - NORTH - 2)):
        if p.at(x, 1, z):
            continue
        if p.at(x, 0, z) == "flagstone_path":
            if q() < .1:
                p.put(x, 1, z, p.rnd.choice(("leaf_litter[facing=north]", "weeds[facing=north,variant=0]")))
        elif not p.at(x, 0, z) and q() < .42:
            if q() < .1 and not 17 <= x <= 29:
                p.big("silver_grass", x, 1, z, "north")
            else:
                p.put(x, 1, z, st("weeds", facing="north", variant=p.rnd.choice((0, 0, 1, 1, 2))))
    for x, z in sorted(rect(0, 45, 26, T - 1)):                          # what came up between the flags
        if p.at(x, F1, z) == "flagstone_path" and not p.at(x, G, z):
            luck = q()
            if luck < .31:
                p.put(x, G, z, st("weeds", facing="north", variant=p.rnd.randrange(2)) if luck < .16 else st("leaf_litter" if luck < .27 else "moss_carpet_patch", facing=p.turned()))


def ivy(p: Plan) -> None:
    """It has the east wing's front, a corner of the bay, and the west side."""
    def up(cells, side):
        for x, y, z in cells:
            if not p.at(x, y, z):
                p.put(x, y, z, st("ivy", **{side: "true"}))

    def spread(n, high, seed):
        q = random.Random(seed)
        return [max(1, int(high * (.55 + .45 * math.sin(i * .55 + seed)) + q.randrange(-1, 2))) for i in range(n)]

    east = spread(16, 13, 2)
    up([(x, G + k, 28) for i, x in enumerate(range(31, 47)) for k in range(east[i]) if not (33 <= x <= 43 and k > 9 and p.rnd.random() < .5)], "north")
    up([(x, G + k, 33) for x, n in zip(range(2, 6), (13, 11, 6, 2)) for k in range(n)], "north")
    up([(1, G + k, z) for z, n in zip(range(28, 33), (14, 12, 13, 9, 12)) for k in range(n)], "east")
    up([(-1, 1 + k, z) for z, n in zip(range(8, 17), spread(15, 15, 4)[6:]) for k in range(n)], "east")
    up([(x, F2 - 1 - k, 26) for x in (17, 18, 23, 24, 29) for k in range(p.rnd.randrange(1, 3))], "north")
    for x in (16, 17, 20, 22, 23, 28):
        if not p.at(x, F2, 26):
            p.put(x, F2, 26, "ivy[north=true]")


def doorsteps(p: Plan) -> None:
    """The front door in the north and the kitchen's in the west, each with its steps."""
    for x in (22, 23):
        for y in range(G, G + 4):
            p.put(x, y, 2, None), p.put(x, y, 3, None)
    p.big("manor_glass_door", 22, G, 2, "north", condition="broken"), p.big("manor_doorway", 23, G, 3, "south")
    for x in range(20, 26):
        for i, z in enumerate((1, 0, -1, -2)):
            for y in range(0, F1 - max(0, i - 1)):
                p.put(x, y, z, "manor_trim")
            p.put(x, F1 - max(0, i - 1), z, "manor_trim" if i == 0 else "manor_trim_stairs[facing=south,half=bottom]")
    for z in (6, 7):
        for x in (0, 1):
            for y in range(G, G + 3):
                p.put(x, y, z, None)
        for i, x in enumerate((-1, -2, -3)):
            for y in range(0, F1 - i):
                p.put(x, y, z, "manor_stone")
            p.put(x, F1 - i, z, "manor_stone_stairs[facing=east,half=bottom]")


# ---------------------------------------------------------------- below

def kitchen(p: Plan) -> None:
    """Behind the dining room, tiled; what was cooked for the last evening was not put away."""
    p.partition(2, 12, 10, 11, G), p.door(4, G, 10, "north")
    for x, z in sorted(rect(1, 13, 3, 10)):
        if (x, z) in ROOMS and z < 10:
            p.put(x, F1, z, "clinical_tile")
        for y in range(G, G + 6):
            if (x in (1, 13) or z in (3, 10)) and (p.at(x, y, z) == "manor_wallpaper" or p.at(x, y, z).startswith("manor_wainscot")):
                p.put(x, y, z, "town_tile_white")
    for x, name in ((3, "kitchen_stove"), (5, "kitchen_counter"), (6, "kitchen_sink"), (7, "kitchen_counter"), (8, "kitchen_counter")):
        p.put(x, G, 4, st(name, facing="south"))
    p.find(12, G, 4, "home_fridge[main]", "sack", 15, "west", "in the kitchen")
    p.find(11, G, 9, "cardboard_boxes", "junk", 15, "north", "in the kitchen")
    for x, z, s in ((12, 9, "paper_box_stack[facing=west]"), (10, 9, "crate_stack"), (7, 7, "low_table[facing=north]"), (2, 9, "paper_box_stack[facing=east]")):
        p.put(x, G, z, s)
    p.strew(2, 12, 4, 9, G, 5, ("leaf_litter", "manor_scraps"))


def dining(p: Plan, n: int) -> None:
    """Seven plates and a gap, on a table laid for eight; the other table bare. A chandelier over it, one hearth, the bay with a view of the roses."""
    p.big("manor_fireplace", 9, G, 12, "south"), p.big("manor_mirror", 4, G + 1, 12, "south")
    for z, variant in ((15, 1), (19, 0)):
        p.big("manor_dining_table", 7, G, z, "east", variant=variant)
    for z, v in zip((15, 16, 18, 20, 22), (0, 0, 1, 0, 3)):
        p.put(8, G, z, st("manor_chair", facing="west", variant=v))
    for z, v in zip((15, 17, 18, 21), (1, 0, 0, 2)):
        p.put(5, G, z, st("manor_chair", facing="east", variant=v))
    p.put(6, G, 14, "manor_chair[facing=south,variant=0]"), p.put(7, G, 24, "manor_chair[facing=north,variant=0]")
    p.find(12, G, 20, "manor_sideboard[main][condition=stocked]", "locker", 25, "west", "the sideboard in the dining room")
    p.big("manor_chandelier", 5, F2 - 2, 17, "north", variant=0)
    p.put(5, G, 29, "manor_armchair[facing=north,variant=0]"), p.put(9, G, 28, "manor_armchair[facing=west,variant=1]"), p.put(7, G, 29, "low_table[facing=north]")
    p.big("manor_portrait", 12, G + 2, 24, "west", variant=0), p.big("manor_clock", 12, G, 25, "west")
    for x, z, way, v in ((4, 30, "north", 1), (9, 30, "north", 2), (2, 19, "east", 0)):
        p.big("manor_curtain", x, G + 1, z, way, variant=v)
    p.carpet(4, 9, 13, 25, G)
    p.bare(9, G + 4, 11, "x", 6, 3), p.bare(1, G + 4, 16, "z", 5, 4), p.bare(13, G + 3, 17, "z", 7, 5)
    p.strew(2, 12, 12, 30, G, 12)


def hall(p: Plan, n: int) -> None:
    """The stairs up its middle, a gallery round them. The chandelier has come down before the garden door; two cases stand by the front door, packed."""
    for x, z in sorted(rect(21, 24, 7, 14)):
        p.put(x, F2, z, None)
    for i in range(7):
        z, y = 13 - i, G + i
        for x in range(21, 25):
            if x in (21, 24):
                for j in range(G, y):
                    p.put(x, j, z, st("manor_wainscot", facing="west" if x == 21 else "east"))
            p.put(x, y, z, "manor_stairs[facing=north,half=bottom]")
    for z in range(7, 15):
        for x, way in ((20, "east"), (25, "west")):
            p.put(x, U, z, st("manor_banister", facing=way, variant=2 if (x, z) == (25, 11) else 0))
    for x in range(21, 25):
        p.put(x, U, 15, "manor_banister[facing=north,variant=0]")
    if n == 1:
        p.big("manor_chandelier", 21, CE - 2, 9, "north", variant=0)
    else:
        p.big("manor_chandelier", 21, G, 15, "north", variant=1)
    # Below
    p.big("manor_clock", 15, G, 4, "east"), p.big("manor_fireplace", 15, G, 9, "east"), p.big("manor_mirror", 15, G + 3, 9, "east")
    p.big("manor_sofa", 18, G, 9, "west"), p.put(17, G, 12, "manor_armchair[facing=north,variant=1]"), p.put(16, G, 12, "low_table[facing=north]") if n == 2 else None
    p.big("manor_sideboard", 30, G, 12, "west", condition="empty"), p.big("manor_portrait", 30, G + 3, 13, "west", variant=1)
    p.put(30, G, 6, "manor_armchair[facing=west,variant=0]"), p.big("manor_sofa", 27, G, 4, "south"), p.put(29, G, 4, "manor_chair[facing=south,variant=0]")
    for x, z, v in ((15, 18, 0), (30, 18, 2), (25, 18, 0), (20, 18, 0)):
        p.put(x, G, z, st("manor_chair", facing="north", variant=v))
    p.find(20, G, 5, "left_suitcase", "suitcase", 25, "north", "packed, by the front door"), p.find(25, G, 4, "left_suitcase", "suitcase", 20, "south", "packed, by the front door")
    p.put(19, G, 4, "left_behind[facing=south,thing=travel_bag]"), p.put(26, G, 6, "left_behind[facing=west,thing=umbrella]")
    p.put(29, G, 18, "wood_debris[facing=west]"), p.put(20, G, 16, "wood_debris[facing=north]") if n != 1 else None
    p.carpet(17, 28, 15, 17, G), p.carpet(16, 19, 6, 13, G)
    p.bare(14, G + 3, 16, "z", 6, 6), p.strew(15, 30, 4, 18, G, 9)
    # Above
    p.put(16, U, 17, "manor_armchair[facing=east,variant=1]"), p.put(16, U, 15, "manor_armchair[facing=east,variant=0]") if n != 2 else None
    p.big("manor_portrait", 15, U + 2, 9, "east", variant=1), p.big("manor_portrait", 30, U + 2, 11, "west", variant=0), p.big("manor_bookcase", 15, U, 5, "east", condition="empty")
    p.big("manor_sofa", 15, U, 9, "east"), p.big("manor_clock", 30, U, 6, "west"), p.big("manor_sideboard", 30, U, 11, "west", condition="empty")
    p.put(25, U, 4, "manor_chair[facing=south,variant=0]"), p.put(20, U, 4, "manor_chair[facing=south,variant=1]"), p.put(20, U, 18, "manor_chair[facing=north,variant=0]")
    p.put(30, U, 18, "paper_box_stack[facing=west]"), p.put(29, U, 18, "crate_stack"), p.put(30, U, 17, "paper_box_stack[facing=west]")
    p.big("manor_curtain", 17, U + 1, 18, "north", variant=0)
    p.carpet(17, 19, 5, 16, U), p.carpet(26, 28, 5, 16, U), p.carpet(20, 25, 16, 17, U)
    p.bare(31, U + 3, 10, "z", 8, 7), p.bare(18, U + 4, 3, "x", 6, 8), p.strew(15, 30, 4, 18, U, 9)


def study(p: Plan) -> None:
    """Of whoever kept the accounts: the drawers pulled out, the papers on the floor."""
    p.partition(33, 43, 12, 13, G), p.door(39, G, 13, "south")
    p.find(39, G, 7, "manor_desk[main]", "locker", 25, "south", "the desk in the study")
    p.put(38, G, 6, "manor_chair[facing=south,variant=1]")
    p.find(33, G, 5, "manor_bookcase[main][condition=stocked]", "junk", 20, "east", "a bookcase in the study")
    p.big("manor_bookcase", 33, G, 7, "east", condition="empty")
    for x, condition in ((35, "empty"), (33, "empty")):
        p.big("manor_bookcase", x, G, 11, "north", condition=condition)
    p.find(43, G, 4, "commercial_safe", "safe", 35, "west", "the safe in the study")
    p.big("manor_clock", 43, G, 6, "west"), p.big("manor_sofa", 43, G, 9, "west"), p.put(41, G, 11, "manor_armchair[facing=north,variant=0]")
    p.put(42, G, 11, "paper_box_stack[facing=north]"), p.put(33, G, 4, "paper_box_stack[facing=east]")
    p.carpet(36, 41, 5, 10, G)
    for x, z in ((36, 8), (37, 8), (35, 7), (38, 8), (35, 9), (40, 7), (34, 10)):
        p.lay(x, G, z, "scattered_papers")


def billiards(p: Plan, n: int) -> None:
    p.big("manor_billiard_table", 36, G, 19, "north"), p.big("manor_cue_rack", 33, G + 1, 20, "east")
    p.big("manor_fireplace", 36, G, 14, "south"), p.big("manor_mirror", 42, G + 1, 14, "south")
    p.big("manor_sofa", 43, G, 19, "west"), p.put(42, G, 24, "manor_armchair[facing=north,variant=1]")
    p.find(33, G, 23, "manor_sideboard[main][condition=stocked]", "locker", 20, "east", "the drinks in the billiard room")
    if n == 2:
        # They lived here: the hearth drew, and there was wood in the house
        for x, z, way in ((38, 24, "north"), (40, 23, "west"), (35, 24, "north")):
            p.put(x, G, z, st("sleeping_bag", facing=way))
        p.put(38, G, 16, "burnt_drum"), p.put(36, G, 16, "wood_debris[facing=west]"), p.put(42, G, 16, "wood_debris[facing=south]"), p.put(41, G, 17, "field_stove[facing=west]")
        p.find(43, G, 22, "loot_container[look=sack]", "sack", 20, "west", "what they left when they went on")
    else:
        for x, z, way, v in ((34, 14, "south", 0), (43, 21, "west", 0), (43, 22, "west", 0), (37, 24, "north", 3), (39, 24, "north", 0), (42, 16, "west", 2)):
            p.put(x, G, z, st("manor_chair", facing=way, variant=v)) if not p.at(x, G, z) else None
        p.put(38, G, 16, "manor_armchair[facing=west,variant=0]"), p.put(37, G, 16, "low_table[facing=north]")
    p.carpet(35, 41, 17, 22, G)
    for x, v in ((34, 0), (41, 3)):
        p.big("manor_curtain", x, G + 1, 25, "north", variant=v)
    p.bare(32, G + 3, 21, "z", 7, 9), p.bare(38, G + 4, 13, "x", 6, 10), p.bare(44, G + 3, 18, "z", 4, 11), p.strew(33, 43, 14, 25, G, 8)


# ---------------------------------------------------------------- above

def before(p: Plan) -> None:
    """The room before the music room: seven chairs in two rows, and all look to its door."""
    p.find(12, U, 6, "manor_bookcase[main][condition=stocked]", "junk", 20, "west", "music, in the room before the music room")
    p.big("manor_bookcase", 12, U, 8, "west", condition="empty")
    p.big("manor_sofa", 2, U, 12, "east"), p.big("manor_sideboard", 6, U, 4, "south", condition="empty"), p.big("manor_clock", 2, U, 4, "east"), p.put(2, U, 14, "manor_armchair[facing=east,variant=0]")
    for x, z in ((6, 7), (8, 7), (10, 7), (5, 9), (7, 9), (9, 9), (11, 9)):
        p.put(x, U, z, "manor_chair[facing=south,variant=0]")
    p.carpet(5, 11, 6, 12, U)
    p.bare(1, U + 3, 13, "z", 4, 12), p.bare(7, U + 4, 3, "x", 5, 13), p.strew(2, 12, 4, 14, U, 5)


def music(p: Plan) -> None:
    """The piano where it always stood, in the light from the bay. The ceiling has come down on one side of it, ivy looks in, and the evening."""
    p.partition(2, 12, 15, 16, U), p.door(11, U, 16, "south")
    for x, y in ((6, 16), (7, 16), (5, 15), (6, 15), (7, 15), (8, 15), (5, 14), (6, 14), (7, 14), (6, 13), (3, 16), (2, 16), (2, 15), (11, 16), (12, 16), (12, 15)):
        p.put(x, y, 16, "manor_wallpaper_worn") if p.at(x, y, 16) == "manor_wallpaper" else None
    for x, z, y in ((1, 21, 16), (1, 21, 15), (1, 21, 14), (1, 25, 16), (1, 25, 15), (13, 19, 16), (13, 20, 16), (13, 19, 15), (13, 23, 13), (13, 23, 12), (13, 22, 13)):
        p.put(x, y, z, "manor_wallpaper_worn")
    for x, z in sorted(rect(5, 10, 18, 22) - {(5, 18), (10, 18), (5, 21), (5, 22), (10, 22)} | {(11, 20), (7, 17), (7, 23), (4, 19)}):
        p.put(x, CE, z, "manor_ceiling_broken[facing=north]")
    for x, z, way in [(x, 17, "south") for x in range(3, 13) if x not in (6, 7)] + [(2, z, "east") for z in range(18, 26)] + [(12, z, "west") for z in range(17, 26)]:
        p.put(x, U + 5, z, st("manor_cornice", facing=way, variant=0))
    p.put(2, U + 5, 17, "manor_cornice[facing=south,variant=1]")
    for x, z, way, v in ((2, 18, "east", 1), (2, 23, "east", 2), (4, 30, "north", 0), (9, 30, "north", 3)):
        p.big("manor_curtain", x, U + 1, z, way, variant=v)
    for z in (20, 22):
        p.put(2, U + 4, z, "ivy_hanging[facing=east]")
    p.big("manor_piano_marks", 8, U, 21, "south")
    p.big("manor_portrait", 5, U + 2, 17, "south", variant=0)
    for x, z in ((4, 18), (5, 18), (6, 18), (5, 19), (6, 17), (11, 21), (11, 18), (4, 25), (11, 24)):
        p.lay(x, U, z, "manor_scraps")
    for x, z in ((10, 19), (11, 19), (10, 18)):
        p.lay(x, U, z, "roof_debris")
    for x, z in ((4, 21), (5, 21), (5, 22), (4, 22), (6, 22), (6, 23), (5, 23), (4, 20), (10, 21), (10, 22), (9, 25), (10, 25)):
        p.lay(x, U, z, "manor_puddle", "north")
    for x, z, way in ((2, 19, "east"), (2, 22, "east"), (3, 24, "east"), (6, 30, "north"), (8, 30, "north")):
        p.lay(x, U, z, "broken_glass_debris", way)
    for x, z in ((3, 20), (3, 23), (7, 28), (5, 27), (9, 28)):
        p.lay(x, U, z, "leaf_litter")
    p.lay(12, U, 22, "scattered_papers", "west"), p.lay(9, U, 23, "scattered_papers", "west")


def family(p: Plan) -> None:
    """A board passage between painted doors, and either side a room with mats: where they sat, with the altar and the eighth meal before it; and where they slept."""
    for x, z in sorted(rect(33, 43, 4, 25)):
        if z not in (12, 13, 14, 15):
            p.put(x, F2, z, st("tatami", facing=("south", "east")[(x // 2 + z) % 2]))
        if z not in (12, 13):
            p.put(x, F2 - 1, z, "manor_ceiling")                         # of the rooms below
    for x, z in sorted(PAPER):
        if 32 <= x <= 44 and z <= 26 and z not in (13, 14):
            for y in range(U, U + 6):
                if p.at(x, y, z) == "manor_wallpaper" or p.at(x, y, z).startswith("manor_wainscot"):
                    p.put(x, y, z, "inn_wall")
    for z, way, looks in ((12, "south", (1, 0, 2, 0, 0)), (15, "north", (0, 2, 0, 1, 0))):
        p.box(33, 43, U, U + 5, z, z, "inn_wall")
        for x, v in zip((33, 35, 37, 39, 41), looks):
            p.big("manor_fusuma", x + (way == "south"), U, z, way, variant=v)
    # In front: the alcove, the altar, a table with cushions round it
    for z in (17, 18, 19):
        p.put(33, F2, z, "pier_timber_planks")
    p.box(33, 33, U, U + 3, 20, 20, "timber_post[axis=y]"), p.box(33, 33, U + 4, U + 4, 17, 20, "inn_wall")
    p.big("manor_scroll", 33, U + 1, 18, "east"), p.big("manor_altar", 33, U, 22, "east")
    p.put(34, U, 22, "offering_set[facing=east,kind=lunch]"), p.put(34, U, 24, "floor_cushion[facing=west]"), p.put(34, U, 23, "offering_set[facing=east,kind=cup]")
    p.put(38, U, 20, "low_table[facing=north]"), p.put(39, U, 20, "low_table[facing=north]")
    for x, z, way in ((37, 20, "east"), (40, 20, "west"), (38, 21, "north"), (39, 21, "north"), (38, 19, "south"), (39, 19, "south")):
        p.put(x, U, z, st("floor_cushion", facing=way))
    p.find(43, U, 17, "tansu", "locker", 20, "west", "in the family's room"), p.find(43, U, 18, "tansu", "locker", 15, "west", "in the family's room")
    p.put(43, U, 24, "tv_old[facing=west]"), p.put(43, U, 25, "paper_box_stack[facing=west]"), p.put(36, U, 25, "shoji_screen[facing=north]"), p.put(35, U, 25, "left_behind[facing=north,thing=sewing_box]")
    for x, v in ((35, 2), (41, 0)):
        p.big("manor_curtain", x, U + 1, 25, "north", variant=v)
    # Behind: the bedding still out, two cases that were too many
    for x in (36, 38, 40):
        p.big("futon", x, U, 6, "north")
    p.find(43, U, 6, "tansu", "locker", 20, "west", "in the bedroom"), p.find(33, U, 5, "tansu", "locker", 15, "east", "in the bedroom")
    p.find(38, U, 10, "left_suitcase", "suitcase", 20, "south", "a case too many, in the bedroom"), p.find(41, U, 10, "cardboard_boxes", "junk", 15, "north", "in the bedroom")
    p.put(43, U, 7, "paper_box_stack[facing=west]"), p.put(33, U, 6, "shoji_screen[facing=east]"), p.put(34, U, 4, "left_behind[facing=south,thing=doll]"), p.put(39, U, 10, "left_behind[facing=west,thing=bedding]")
    p.put(33, U, 10, "paper_box_stack[facing=east]"), p.put(33, U, 9, "left_behind[facing=east,thing=blanket]")
    p.strew(33, 43, 4, 11, U, 5, ("leaf_litter", "scattered_papers")), p.strew(33, 43, 16, 25, U, 4, ("leaf_litter",))


def outside(p: Plan) -> None:
    """Chairs that were left out, below the arches and on the balcony."""
    for x, y, z, s in ((16, G, 22, "manor_chair[facing=south,variant=0]"), (18, G, 23, "low_table[facing=north]"), (29, G, 22, "manor_chair[facing=west,variant=3]"), (30, G, 24, "planter[facing=north]"),
                       (15, G, 24, "planter[facing=north]"), (20, U, 23, "manor_chair[facing=south,variant=0]"), (26, U, 22, "manor_armchair[facing=south,variant=1]"), (15, U, 22, "planter[facing=north]")):
        p.put(x, y, z, s)
    p.strew(15, 30, 21, 24, G, 8, ("leaf_litter",)), p.strew(15, 30, 21, 24, U, 9, ("leaf_litter", "leaf_litter", "moss_carpet_patch"))


# ---------------------------------------------------------------- into the template

def plan(n: int) -> Plan:
    p = Plan(11 + 7 * n)
    walls(p), loggia(p), slates(p), garden(p), ivy(p), doorsteps(p)
    kitchen(p), dining(p, n), hall(p, n), study(p), billiards(p, n)
    music(p), before(p), family(p), outside(p)
    return p


def build(n: int) -> Wild:
    b, p = Wild(W, D, TOP_, LOW, dice=17 + 40 * n), plan(n)
    b.ground(lambda x, z: 0)
    with b.flipped(ABOUT[n]):
        tops: dict[tuple[int, int], int] = {}
        for x, y, z in p.g:
            tops[x, z] = max(y, tops.get((x, z), 0))
        for (x, z), top in tops.items():                                 # nothing of the hill or of a tree in it, nor under its eaves
            for y in range(1, top):
                b.set(x + WEST, y, z + NORTH, AIR)
        for (x, y, z), s in p.g.items():
            b.set(x + WEST, y, z + NORTH, s)
            if s.startswith("manor_slate_stairs"):
                b.trim.add((b.x(x + WEST), y - LOW, z + NORTH))
        for x, y, z, block, kind, base, facing, note, put in p.finds:
            name = block.split("[")[0]
            if F + name in BIG_SPECS:                                    # by its lower front left cell: which of them is searched the table knows
                i = BIG_MAIN[F + name] % BIG_SPECS[F + name][0]
                x, z = x + RIGHT[facing][0] * i, z + RIGHT[facing][1] * i
            else:
                b.set(x + WEST, y, z + NORTH, AIR)
            b.find(x + WEST, z + NORTH, y, block, kind, base, facing, note)
        # The orchestra's piano over its marks; two by two, its keys to the garden
        piano, bench = "starbloom_orchestra:nocturne_grand_piano", "starbloom_orchestra:nocturne_bench"
        for part in range(4):
            b._swap(8 - (part & 1) + WEST, U, 21 - (part >> 1) + NORTH, piano, {"facing": "south", "part": str(part ^ (1 if n == 1 else 0))}, {})
        b._swap(7 + WEST, U, 22 + NORTH, bench, {"facing": "north"}, {})
        for x, z, y, count, chance in ((22, 5, G, (1, 2), .5), (40, 17, G, (1, 1), .3), (37, 14, U, (1, 1), .35)) if n != 2 else ((22, 5, G, (1, 1), .4), (34, 18, G, (1, 2), .5)):
            for up in (0, 1):
                b.set(x + WEST, y + up, z + NORTH, AIR)
            b.marker(x + WEST, z + NORTH, y, count, chance, 48)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-3, -4, -3], [W + 2, 32, D + 2]]},
    "lower": {"yaw": 180, "pitch": 89, "cut": [[0, -3, 0], [W - 1, 7, D - 1]]},
    "upper": {"yaw": 180, "pitch": 89, "cut": [[0, 10, 0], [W - 1, 14, 40]]},
}
