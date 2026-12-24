"""地藏と木橋, six stone figures where a path crosses a brook (SPEC 5.12). 20 x 18, rises 4; the plan's coordinates.

Was: they look after who travels and after children; a god's house stands over them for whoever comes by. In July the children were
fetched first, without their parents. Before the walk down to the bus each family tied something of the child's round one of the
stones, so that it would be looked after. The mothers came back every evening. Later one of them still came, for all.

From the west: bib, cap, headless, bib, new_bib, moss; a child's cap (or its doll) at their feet, one thing and no more, or they would
be a flea market. A seventh stands apart, beside the god's house: no figure, but a stone from the brook with a doll's bib round it, that
nobody was told of. Somebody sat before the fifth and sewed. Clean: its bib. Who sews it is not told.
Thirty years: moss has closed over the seat and the flask, and the great cedar has lifted the edge of the path.

The brook is the game's own water, written as it stands once it has settled ({@link flow}): it comes out of the rock between two
boulders, falls a block at z 2, runs south one under the path and as wide as its bed, falls again at z 9, goes under the bridge and under
the log. Its banks come down to it in steps before the row and across from it.

Dressings: 0 as the plan; 1 another order of dress, the lantern by the steps broken; 2 another again, the lantern by the god's house
broken, more of the path under moss. The bridge lacks other boards in 1 and 2, the god's house the other corner of its roof in 1.
Growth and the heights of the trees go by the dice of each. None is mirrored: all have the one image.
"""
from __future__ import annotations

from .wild_kit import *

MISSING = {
    "a low stool with moss on its seat": "floor_cushion; the only stool there is, bar_stool, has a clean red seat, which would be the loudest thing here",
    "beard_lichen": "left out (batch 2)",
    "travel_bags": "raid's suitcase for the child's bag",
}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:wild_grass": 1, "#apoc_land:mist_wood": 3, "#apoc_land:cedar_hills": 4, "#apoc_land:dead_wood": 1},
    "site": {"type": "slope", "rise": [2, 6], "side": 3, "dig": 3},
    "parts": [{}],
    "trees": "under",
    "lead": [{"way": "apoc_land:flagstone", "from": [0, 11], "side": "west", "straight": 4, "turn": "south", "long": [16, 48]},
             {"way": "apoc_land:flagstone", "from": [19, 11], "side": "east", "straight": 4, "turn": "north", "long": [16, 16]}],
    "quiet": True,
}
# From the path in the east, where it comes in: the bridge on the left, six faces, over them the god's house. And from the middle of the bridge,
# which rises a block.
SHOTS = {"row": {"eye": (16.5, 2.6, 13.5), "look": (13, 1.7, 7), "wide": 14, "fans": [((6, 8, 4), 10), ((15, 9, 0), 10)], "fov": 75},
         "bridge": {"eye": (9.5, 3.6, 11.2), "look": (15, 1.9, 7), "wide": 8, "fov": 70}}
WAY_IN = [(0, 1, 11), (19, 1, 11)]
DRESSINGS = 3
LOOK = "mist_wood"
LEAD = [[(x, 11) for x in range(-1, -30, -1)], [(x, 11) for x in range(20, 48)]]

LOW, TOP_ = -5, 32
BROOK = range(8, 11)


# ---------------------------------------------------------------- water, as it comes to rest

def flow(b, source: tuple[int, int, int]) -> dict[tuple[int, int, int], int]:
    """Every cell the game's water has filled once it stands still, from one source, and its ``level``: it runs a block a step and
    loses one of eight, falls where it can, and from a level goes the way to the nearest fall within four (net.minecraft FlowingFluid)."""
    SRC, FALL = (8, "source"), (8, "falling")
    water = {source: SRC}
    open_ = lambda at: b.inside(at[0], at[2]) and (at in water or b.get(*at)[0] in (AIR, WATER))
    beside = lambda at: [(at[0] + dx, at[1], at[2] + dz) for dx, _, dz in DIR_VEC.values()]
    under = lambda at: (at[0], at[1] - 1, at[2])

    def new(at):
        near = [water[n] for n in beside(at) if n in water]
        if sum(1 for w in near if w is SRC or w == SRC) >= 2 and (not open_(under(at)) or water.get(under(at)) == SRC):
            return SRC
        if (at[0], at[1] + 1, at[2]) in water:
            return FALL
        most = max((w[0] for w in near), default=0) - 1
        return (most, "flowing") if most > 0 else None

    def far(at, steps, came):
        least = 1000
        for n in beside(at):
            if n == came or not open_(n) or water.get(n) == SRC:
                continue
            if open_(under(n)):
                return steps
            if steps < 4:
                least = min(least, far(n, steps + 1, at))
        return least

    for _ in range(400):
        before = dict(water)
        for at in sorted(water):
            if water.get(at) not in (None, SRC):
                now = new(at)
                if now is None:
                    del water[at]
                else:
                    water[at] = now
        for at in sorted(water):
            down = under(at)
            if open_(down) and down not in water:
                water[down] = FALL
                continue
            if water[at] != SRC and open_(down):
                continue
            to = [n for n in beside(at) if open_(n) and water.get(n) != SRC]
            ways = {n: 0 if open_(under(n)) else far(n, 1, at) for n in to}
            for n in to:
                if ways[n] == min(ways.values()) and n not in water and (now := new(n)):
                    water[n] = now
        if water == before:
            return {at: 0 if w == SRC else 8 if w == FALL else 8 - w[0] for at, w in water.items()}
    raise AssertionError("the brook does not come to rest")


class Brook(Wild):
    """Water that runs has air before it where it falls: the kit's rule for ponds would not have it. Its own rule: what is written
    is what the game makes of the one source, and none of it reaches the outermost columns."""
    source = (9, 0, 1)

    def check(self, way_in=(), walls=(), water=False, pits=(), name="", piece=False):
        there = {(self.x(x), y + self.low, z): int(props.get("level", 0)) for (x, y, z), (block, props, _) in self.cells.items() if block == WATER}
        assert there == flow(self, self.source), f"{name}: the brook would run on: {set(there.items()) ^ set(flow(self, self.source).items())}"
        assert all(0 < x < self.w - 1 and 0 < z < self.d - 1 for x, _, z in there), f"{name}: the brook reaches the rim"
        return super().check(way_in, walls, True, pits, name, piece)


# ---------------------------------------------------------------- ground

STEPS = {9: 1, 7: 2, 5: 3, 3: 4}        # rows of the flight in the west, and the y its stairs stand at; between them a landing each


# The hillside on both sides of the brook, a row for z 0 to 8; before that all is level. Ledges of different depth beside the flight in the west, where a drop of
# two is rock, and in the east the terrace of the god's house, which people cut into the hill.
WEST = "4444444 4444444 4444444 3444444 3333343 2333333 2122222 1122211 1111111".split()                              # x 0 to 6
EAST = "33333333 22222223 22222223 22222222 22222222 11111111 11111111 00000000 00000000".split()                      # x 12 to 19


def east(x: int, z: int) -> int:
    if z >= 13:
        return {11: -2, 12: -1, 13: -1}.get(x, 0) if z <= 15 else 0
    return int(EAST[z][max(x, 12) - 12]) if z < 9 else 0


# Two stones that stand in the brook, so that it is no ditch; and where its banks have come down to it.
SHELVES = {(8, 6): -1, (10, 9): -2}
SLID = {(11, 7): -1, (11, 8): -1, (11, 9): -1, (7, 8): -1, (8, 7): -1, (7, 13): -1, (7, 14): -1, (8, 3): -1}


def height(x: int, z: int) -> int:
    """The topmost ground of that column; the brook's bed under its water."""
    if (x, z) in SLID:
        return SLID[(x, z)]
    if z == 0 and 7 <= x <= 12:
        return 3
    if x <= 6:
        return int(WEST[z][x]) if z < 9 else 0      # both rows of the cedar there stand level
    if x == 7:
        return {1: 0, 2: 0, 3: 2, 4: 2, 5: 1, 6: 1}.get(z, 0) if z > 0 else 3
    if x >= 11:
        return {1: 0, 2: 0, 3: 1, 4: 1}.get(z, east(x, z)) if x == 11 and z < 13 else east(x, z)
    if z == 17:
        return 0
    if x == 10 and z >= 15:
        return 0                        # it narrows before it goes under the log
    if z <= 1:
        return -1 if (x, z) == (9, 1) else 0
    if (x, z) in ((8, 2), (10, 2)):
        return 0
    if (x, z) in SHELVES:
        return SHELVES[(x, z)]
    return -2 if z <= 8 else -3


ROCK, WALL = "rough_rock", "dry_stone_wall"


def ground(b: Wild) -> None:
    moss = lambda x, z: waves(b.dice ^ 7, x, z, 5)

    def top(x, z, y):
        if (x, z) in SLID:
            return "moss_ground" if z > 5 else ROCK
        if x == 7 or x == 11 and z < 13 or 7 <= x <= 12 and z == 0 or x in BROOK and (z <= 2 or z >= 16 or x == 10 and z >= 15):
            return ROCK if z <= 5 or z == 17 else WALL
        if x in BROOK:
            return ROCK if (x, z) in SHELVES or (x * 3 + z) % 5 < 2 else "road_gravel_shoulder"
        if (x, z) == (11, 13) or x == 11 and z >= 13:
            return "road_gravel_shoulder" if z < 16 else "moss_ground"
        if x == 6 and z <= 4 or x == 12 and 1 <= z <= 2:
            return ROCK
        # Where one sees it from the side it is moss that holds it.
        edge = any(0 <= x + dx < 20 and 0 <= z + dz < 18 and height(x + dx, z + dz) < y for dx, _, dz in DIR_VEC.values())
        if edge and x < 6 and waves(b.dice ^ 33, x, z, 4) > .74:
            return ROCK                     # or a stone comes out
        return "moss_ground" if edge or x > 11 and z < 10 or moss(x, z) > .5 else "town_soil" if moss(x, z) < .28 else TOP

    b.ground(lambda x, z: height(x, z), top=top, under=3)
    # What stands in the trench is stone all the way down.
    for z in range(b.d):
        for x in range(6, 13):
            h = height(x, z)
            for y in range(LOW, h):
                face = ROCK if z <= 5 or z == 17 or y < -1 else WALL
                if x in (7, 11) and not (x == 11 and 13 <= z <= 15) or x in BROOK or z == 0 or x in (6, 12) and y > LOW + 1 and (z <= 4 or y < 0) and not (x == 12 and z >= 13):
                    b.set(x, y, z, face)
    b.crags([(x, z) for x in (*range(0, 7), *range(12, 20)) for z in range(0, 9)], 4)


def paths(b: Wild, n: int) -> None:
    """The path along the slope, the flight up to the west, the terrace of the god's house."""
    for z in (10, 11, 12):
        for x in (*range(0, 7), *range(12, 20)):
            if z == 11 or b.roll(x, z) < (.62 if n == 2 else .82):
                b.lay(x, z, "flagstone_path")
    for x in range(12, 18):
        for z in (8, 9):
            if b.roll(x, z) < .4:
                b.lay(x, z, "flagstone_path")
    for z, y in STEPS.items():
        for x in (2, 3, 4):
            b.set(x, y - 1, z, "shrine_stone")
            b.set(x, y, z, "shrine_stone_stairs", {"facing": "north", "half": "bottom"})
            b.lay(x, z - 1, "flagstone_path", y)
    for z in (0, 1):
        for x in (2, 3, 4):
            b.lay(x, z, "flagstone_path")
    # Behind the figures the slope as it was cut, a block of bare earth under moss: grey stone stands out before it. Over it the terrace.
    for x in range(12, 20):
        if x != 18:
            b.set(x, 1, 6, WALL if x == 19 else "slip_earth")
        b.set(x, 2, 4, WALL) if not 14 <= x <= 16 else None
    b.set(18, 0, 7, WALL)
    b.set(18, 1, 7, "dry_stone_wall_stairs", {"facing": "north", "half": "bottom"})
    b.lay(18, 6, "flagstone_path")
    for x in (14, 15, 16):
        b.set(x, 1, 5, "shrine_stone")
        b.set(x, 2, 5, "shrine_stone_stairs", {"facing": "north", "half": "bottom"})
        b.trim.add((x, 2 - b.low, 5))       # the god's house stands at their top
        for z in (1, 2, 3, 4):
            b.set(x, 2, z, "shrine_stone")
        b.lay(x, 6, "flagstone_path") if x != 14 else None
    for x in range(12, 18):
        b.set(x, 0, 7, "shrine_stone")
    b.smooth((0, 1, 11), (19, 1, 11))
    b.smooth((3, 1, 10), (3, 5, 0), [(x, z) for x in (2, 3, 4) for z in range(11)])


# ---------------------------------------------------------------- the rest

DRESS = {0: ("bib", "cap", "headless", "bib", "new_bib", "moss"), 1: ("moss", "bib", "bib", "cap", "new_bib", "headless"), 2: ("cap", "headless", "bib", "moss", "new_bib", "bib")}
FEET = ("yellow_cap", "yellow_cap", "doll")


def figures(b: Wild, n: int) -> None:
    for k, figure in enumerate(DRESS[n]):
        b.thing("jizo", 12 + k, 1, 7, "south", figure=figure)
    b.set(13, 1, 8, "left_behind", {"facing": "south", "thing": FEET[n]})
    b.thing("jizo", 18, 3, 4, "south", figure="river_stone")
    # Who sat here: right before the fifth, all within reach
    b.set(16, 1, 8, "floor_cushion[facing=north]")
    b.set(17, 1, 8, "left_behind[facing=west,thing=sewing_box]")
    b.set(17, 1, 9, "left_behind[facing=north,thing=flask]")
    b.candle(15, 1, 8, 1, .25)


def growth(b: Wild, n: int) -> None:
    """Thirty years: moss on every level edge, fern where two things meet, leaves where nobody walks."""
    clean = {(x, 7) for x in range(12, 18)} | {(x, z) for x in range(12, 19) for z in (8, 9)} | {(x, z) for x in (17, 18, 19) for z in (4, 5, 6)}     # nothing high before the seventh
    for z in range(b.d):
        for x in range(b.w):
            if (x, z) in clean or x in BROOK and 1 <= z < 17 and (x, z) not in SHELVES:
                continue
            try:
                y = b.floor(x, z, 4)
            except ValueError:
                continue
            under, luck = b.get(x, y, z)[0], b.roll(x, z)
            if not b.free(x, y + 1, z) or bumps(*b.get(x, y, z)[:2]) != WHOLE:
                continue
            beside = sum(1 for dx, _, dz in DIR_VEC.values() if b.inside(x + dx, z + dz) and bumps(*b.get(x + dx, y + 1, z + dz)[:2]))
            drop = any(b.inside(x + dx, z + dz) and not bumps(*b.get(x + dx, y, z + dz)[:2]) for dx, _, dz in DIR_VEC.values())
            path = under == F + "flagstone_path"
            if path:
                if luck < .16:
                    b.strew("leaf_litter" if luck < .1 else "moss_carpet_patch", x, z, 4)
                continue
            if beside and luck < .42 or drop and luck < .34 or luck < .13:
                b.strew("fern", x, z, 4, variant=int(4 * b.roll(x, z, 2)))
            elif luck < .7 and (beside or drop):
                b.strew("moss_carpet_patch", x, z, 4)
            elif luck < .30:
                b.strew("leaf_litter", x, z, 4)
            elif luck < .36:
                b.strew("weeds", x, z, 4, variant=int(4 * b.roll(x, z, 3)))
            elif luck < .41:
                b.strew("shrub", x, z, 4)
            elif luck < .46:
                b.strew("twigs", x, z, 4)


def build(n: int) -> Wild:
    b = Brook(20, 18, TOP_, LOW, dice=511 + 77 * n)
    ground(b)
    paths(b, n)

    # The spring: two boulders, and rock over it
    b.thing("boulder", 7, 1, 1, "south", make="mossy")
    b.thing("boulder", 10, 1, 1, "west", make="mossy")
    b.thing("wooden_footbridge", 6, 1, 10, "east", variant=(0, 1, 1)[n])
    b.thing("great_log", 7, 1, 15, "east", kind="mossy")
    b.find(15, 4, 4, f"hokora[main][variant={(0, 1, 0)[n]}]", "junk", 20, "south", "the god's house: candles, cloth, rice")
    b.thing("stone_lantern", 13, 3, 3, "south", condition="broken" if n == 2 else "whole")
    b.thing("stone_lantern_fallen", 15, 1, 15, "west", over=True)       # not behind the figures: grey stones there would be more heads
    b.thing("stone_lantern", 1, b.floor(1, 9) + 1, 9, "south", condition="broken" if n == 1 else "whole")
    figures(b, n)

    # Trees: the great one that lifts the path, three two blocks thick, young ones behind
    b.great(3, 1, 14, bodies=3, crown=9, own=1, facing="south")
    for x, z, run, facing in ((4, 12, "straight", "south"), (4, 11, "fork", "south"), (3, 11, "tip", "east"), (5, 11, "bend", "west"), (5, 10, "tip", "south")):
        b.set(x, 1, z, "tree_root", {"facing": facing, "run": run})
    for x, y, z in ((6, 1, 9), (17, 3, 3)):         # of two others, over the edge they stand on
        b.set(x, y, z, "tree_root", {"facing": "north", "run": "tip"})
    for k, (x, z, high) in enumerate(((5, 7, 19), (17, 14, 20), (17, 1, 18))):
        b.pillar(x, z, b.floor(x, z) + 1, high, own=20 + k)

    # This way up: round a dead tree beside the steps; the other strip round the cedar where the path goes on in the east
    y = b.floor(6, 2, 4)
    b.dead(6, y + 1, 2, 4, ((1, 2, 0), (0, 5, 0), (-1, 5, 0)))
    b.set(5, y + 2, 2, "white_strip[facing=west]")
    b.set(17, 2, 13, "white_strip[facing=north]")

    # A child's bags among the ferns where the bank comes down, the smaller in front
    b.find(13, 15, 0, "loot_container[look=suitcase]", "suitcase", 20, "west", "a child's bag among the ferns, seen from the bridge only")
    b.set(12, 0, 14, "left_behind[facing=west,thing=satchel]")
    for k, (x, z) in enumerate(((13, 13), (12, 13), (14, 15))):
        b.strew("fern", x, z, 4, variant=k)
    # And where it has come down to the water: stones that came with it
    for x, z, size in ((11, 9, "medium"), (7, 14, "medium"), (8, 6, "medium"), (10, 9, "small"), (11, 13, "small"), (7, 8, "small")):
        b.set(x, b.floor(x, z, 0) + 1, z, "stone_rubble", {"size": size, "facing": HORIZONTAL[(x + z) % 4]})
    b.find(19, 8, 1, "offering_box", "junk", 10, "south", "what the mothers brought")
    b.marker(1, 13, 1, (1, 1), .1)

    b.earthed()
    growth(b, n)
    for at, level in flow(b, Brook.source).items():
        b.set(*at, WATER, {"level": level})
    return b


MORE = {
    "air": {"yaw": -35, "pitch": 34, "cut": [[-4, -6, -4], [23, 9, 21]]},
    "air2": {"yaw": 35, "pitch": 34, "cut": [[-4, -6, -4], [23, 9, 21]]},
    "plan": {"yaw": 0, "pitch": 90, "cut": [[-4, -6, -4], [23, 8, 21]]},
    "path": {"eye": (-3.5, 2.6, 11.5), "look": (9, 2, 9), "fov": 75},
    "east": {"eye": (20.5, 2.6, 12.5), "look": (9, 1.6, 8.5), "fov": 75},
    "faces": {"eye": (14.5, 2.6, 11.5), "look": (15, 2.2, 5), "fov": 75},
    "steps": {"eye": (4.5, 2.6, 12.5), "look": (3.4, 4, 3), "fov": 75},
    "spring": {"eye": (9.5, 3.6, 10.4), "look": (9.3, 0, 1), "fov": 75},
    "under": {"eye": (12.5, .6, 15.5), "look": (8, 0, 8), "fov": 80},
    "above": {"eye": (12.6, 4.6, 1.2), "look": (12, 1, 9), "fov": 80},
    "bag": {"eye": (10.4, 3.6, 12.2), "look": (13, 0, 14.8), "fov": 60},
    "log": {"eye": (11.5, 3, 21), "look": (9.5, 1, 14), "fov": 75},
    "second": {"eye": (9.5, 3.6, 11.2), "look": (17.5, 3, 5), "fov": 30},
}
