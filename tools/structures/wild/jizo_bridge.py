"""地藏と木橋, six stone figures where a path crosses a brook (SPEC 5.12). 20 x 18, rises 4; the plan's coordinates.

Was: they look after who travels and after children; a god's house stands over them for whoever comes by. In July the children were
fetched first, without their parents. Before the walk down to the bus each family tied something of the child's round one of the
stones, so that it would be looked after. The mothers came back every evening. Later one of them still came, for all.

From the west: bib, cap, headless, bib, new_bib, moss; a cap, a glove, a doll at their feet. A seventh stands apart, behind the
god's house. Somebody sat before them and sewed. Clean: the fifth bib. Who sews it is not told.
Thirty years: moss has closed over the seat and the flask, and the great cedar has lifted the edge of the path.

The brook is the game's own water, written as it stands once it has settled ({@link flow}): it comes out of the rock between two
boulders, falls a block at z 2, runs south two under the path, falls again at z 9, goes under the bridge and under the log.

Dressings: 0 as the plan; 1 the figures in another order of dress, the lantern by the steps broken, other trees; 2 the same again,
the lantern by the god's house down as well and its candle out for good, more of the path under moss.
"""
from __future__ import annotations

from .wild_kit import *

MISSING = {
    "jizo[figure=river_stone]": "the seventh: a river stone as high as a knee with a doll's bib round it; stone_rubble[size=small] until then, without a bib",
    "a low stool with moss on its seat": "floor_cushion; the only stool there is, bar_stool, has a clean red seat, which would be the loudest thing here",
    "wooden_footbridge with a plank gone": "all dressings have the same bridge",
    "beard_lichen": "left out (batch 2)",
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
# One stands on the middle of the bridge, which rises a block.
SHOTS = {"bridge": {"eye": (9.5, 3.6, 11.2), "look": (15, 1.9, 7), "wide": 8, "fov": 70}}
WAY_IN = [(0, 1, 11), (19, 1, 11)]
DRESSINGS = 3
LOOK = "mist_wood"
LEAD = [(x, z) for z in (10, 11, 12) for x in (*range(-18, 0, 2), *range(20, 36, 2))]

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
    source = (9, -1, 1)

    def check(self, way_in=(), walls=(), water=False, pits=(), name="", piece=False):
        there = {(self.x(x), y + self.low, z): int(props.get("level", 0)) for (x, y, z), (block, props, _) in self.cells.items() if block == WATER}
        assert there == flow(self, self.source), f"{name}: the brook would run on: {set(there.items()) ^ set(flow(self, self.source).items())}"
        assert all(0 < x < self.w - 1 and 0 < z < self.d - 1 for x, _, z in there), f"{name}: the brook reaches the rim"
        return super().check(way_in, walls, True, pits, name, piece)


# ---------------------------------------------------------------- ground

STEPS = {9: 1, 7: 2, 5: 3, 3: 4}        # rows of the flight in the west, and the y its stairs stand at; between them a landing each


def west(z: int) -> int:
    return 4 if z <= 3 else 3 if z <= 5 else 2 if z <= 7 else 1 if z == 8 else 0


def east(x: int, z: int) -> int:
    if z >= 13:
        return {11: -3, 12: -2, 13: -1}.get(x, 0) if z <= 15 else 0
    return 0 if z >= 7 else 1 if z >= 5 else 2 if z >= 1 else 3


# Ledges and stones that stand in the brook, so that it is no ditch.
SHELVES = {(8, 5): -2, (8, 6): -2, (10, 8): -2, (10, 9): -2, (8, 13): -3, (8, 14): -3, (10, 3): -1}


def height(x: int, z: int) -> int:
    """The topmost ground of that column; the brook's bed under its water."""
    if z == 0 and 7 <= x <= 12:
        return 3
    if x <= 6:
        return 1 if x >= 5 and z == 7 else west(z)      # both rows of the cedar there stand level
    if x == 7:
        return {1: 0, 2: 0, 3: 2, 4: 2, 5: 1, 6: 1}.get(z, 0) if z > 0 else 3
    if x >= 11:
        return {1: 0, 2: 0, 3: 1, 4: 1}.get(z, east(x, z)) if x == 11 and z < 13 else east(x, z)
    if z == 17:
        return 0
    if x == 10 and z >= 15:
        return 0                        # it narrows before it goes under the log
    if z <= 1:
        return -2 if (x, z) == (9, 1) else 0
    if (x, z) in ((8, 2), (10, 2)):
        return -1
    if (x, z) in SHELVES:
        return SHELVES[(x, z)]
    return -3 if z <= 8 else -4


ROCK, WALL = "rough_rock", "dry_stone_wall"


def ground(b: Wild) -> None:
    moss = lambda x, z: waves(b.dice ^ 7, x, z, 5)

    def top(x, z, y):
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
        return "moss_ground" if edge or x > 11 and z < 10 or moss(x, z) > .5 else "town_soil" if moss(x, z) < .28 else TOP

    b.ground(lambda x, z: height(x, z), top=top, under=3)
    # What stands in the trench is stone all the way down.
    for z in range(b.d):
        for x in range(6, 13):
            h = height(x, z)
            for y in range(LOW, h):
                face = ROCK if z <= 5 or z == 17 or y < -2 else WALL
                if x in (7, 11) and not (x == 11 and 13 <= z <= 15) or x in BROOK or z == 0 or x in (6, 12) and y > LOW + 1 and (z <= 4 or y < 0) and not (x == 12 and z >= 13):
                    b.set(x, y, z, face)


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
    # Curbs of field stone hold the earth beside it, the higher side one more.
    # Behind the figures a wall one high, over it a strip of moss, then the terrace.
    for x in range(12, 20):
        if x != 18:
            b.set(x, 1, 6, WALL)
        b.set(x, 2, 4, WALL) if not 14 <= x <= 16 else None
    b.set(18, 0, 7, "shrine_stone")
    b.set(18, 1, 7, "shrine_stone_stairs", {"facing": "north", "half": "bottom"})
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


# ---------------------------------------------------------------- the rest

DRESS = {0: ("bib", "cap", "headless", "bib", "new_bib", "moss"), 1: ("moss", "bib", "bib", "cap", "new_bib", "headless"), 2: ("cap", "headless", "bib", "moss", "new_bib", "bib")}
FEET = {0: {13: "yellow_cap", 15: "glove", 17: "doll"}, 1: {12: "doll", 14: "yellow_cap", 17: "glove"}, 2: {12: "glove", 13: "doll", 17: "yellow_cap"}}


def figures(b: Wild, n: int) -> None:
    for k, figure in enumerate(DRESS[n]):
        b.thing("jizo", 12 + k, 1, 7, "south", figure=figure)
    for x, thing in FEET[n].items():
        b.set(x, 1, 8, "left_behind", {"facing": "south", "thing": thing})
    b.set(16, 1, 8, "offering_set[facing=south,kind=cup]")
    b.set((14, 13, 15)[n], 1, 8, "offering_set[facing=south,kind=flowers]")
    b.set(18, 3, 4, "stone_rubble[facing=south,size=small]")
    # Who sat here
    b.set(16, 1, 9, "floor_cushion[facing=north]")
    b.set(17, 1, 9, "left_behind[facing=west,thing=sewing_box]")
    b.set(15, 1, 9, "left_behind[facing=north,thing=flask]")
    b.candle(18, 1, 9, 1, .25)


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
    b.thing("wooden_footbridge", 6, 1, 10, "east")
    b.thing("great_log", 7, 1, 15, "east", kind="mossy")
    b.find(15, 4, 4, "hokora[main]", "junk", 20, "south", "the god's house: candles, cloth, rice")
    b.thing("stone_lantern", 13, 3, 3, "south", condition="broken" if n == 2 else "whole")
    b.thing("stone_lantern_fallen", 12, 2, 5, "west", over=True)
    b.thing("stone_lantern", 1, b.floor(1, 9) + 1, 9, "south", condition="broken" if n == 1 else "whole")
    figures(b, n)

    # Trees: the great one that lifts the path, three two blocks thick, young ones behind
    b.great(3, 1, 14, bodies=3, crown=9, own=1, facing="south")
    for x, z, run, facing in ((4, 12, "straight", "south"), (4, 11, "fork", "south"), (3, 11, "tip", "east"), (5, 11, "bend", "west"), (5, 10, "tip", "south")):
        b.set(x, 1, z, "tree_root", {"facing": facing, "run": run})
    for k, (x, z, high) in enumerate(((5, 7, 19), (17, 14, 20), (17, 1, 18))):
        b.pillar(x, z, b.floor(x, z) + 1, high, own=20 + k)

    # This way up; the other strip is on the far side, where the path goes on
    for x, z, sx, way in ((6, 2, 5, "west"), (14, 13, 13, "west")):
        y = b.floor(x, z, 4)
        for up in range(1, 5):
            b.set(x, y + up, z, "town_trunk[axis=y]" if up < 4 else "town_branch")
        for at in ((x + 1, y + 3, z), (x + 2, y + 3, z), (x + 2, y + 4, z), (x, y + 5, z), (x, y + 5, z - 1), (x, y + 2, z + 1)):
            if b.inside(at[0], at[2]) and b.free(*at):
                b.set(*at, "town_branch")
        join(b, [(x + dx, y + up, z + dz) for dx in range(-1, 3) for up in range(1, 7) for dz in (-1, 0, 1)])
        b.set(sx, y + 2, z, "white_strip", {"facing": way})

    b.find(13, 14, 0, "loot_container[look=suitcase]", "suitcase", 20, "west", "a child's bag among the ferns, seen from the bridge only")
    b.set(13, 0, 15, "left_behind[facing=west,thing=satchel]")
    b.find(19, 9, 1, "loot_container[look=sack]", "sack", 10, "south", "what the mothers brought")
    b.marker(1, 13, 1, (1, 1), .1)

    b.banks(but={(x, z) for x in range(6, 13) for z in range(18)} | {(x, z) for x in range(20) for z in range(7, 13)} | {(x, z) for x in (2, 3, 4) for z in range(18)} | {(x, z) for x in range(12, 20) for z in range(1, 7)})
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
    "row": {"eye": (14.5, 2.6, 11.5), "look": (15, 2.2, 5), "fov": 75},
    "steps": {"eye": (4.5, 2.6, 12.5), "look": (3.4, 4, 3), "fov": 75},
    "spring": {"eye": (9.5, 3.6, 10.4), "look": (9.3, 0, 1), "fov": 75},
    "under": {"eye": (12.5, .6, 15.5), "look": (8, 0, 8), "fov": 80},
    "above": {"eye": (12.6, 4.6, 1.2), "look": (12, 1, 9), "fov": 80},
    "bag": {"eye": (10.5, 3.4, 12.3), "look": (13.5, 0, 15), "fov": 75},
    "log": {"eye": (11.5, 3, 21), "look": (9.5, 1, 14), "fov": 75},
    "second": {"eye": (9.5, 3.6, 11.2), "look": (17.5, 3, 5), "fov": 30},
}
