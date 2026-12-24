"""踏切, a level crossing with no line and no road left to it (SPEC, a later round of small ones). 24 x 18, level; the plan's coordinates.

Was: the road crosses a branch line, one track, a few trains a day. What happened: the bell rang and the bar came down. A van that was
coming up from the south stopped at the line, as one does, and put its brake on; its door is open still. Nothing came. Whoever drove it
took a chair out, sat down before the bar and went on waiting, over at least one night. The other bar is up, and there is room for a man to
walk round the end of this one. How long ago: a tree has grown up between the rails, and nothing has run it down.

The crossing still rings now and then: that is the signals' own doing (apoc-facility, ``crossing``), wherever two of them stand.

South, where one comes from: the signal on the left of the road, the bar that is down before the van. North: the other signal, its bar up,
five more blocks of road and then grass. The rails come out of high grass in the west and go into it in the east. Along them the railway's
own wire, down at both ends.

Dressings: 0 as told, the tree in the east; 1 the tree in the west, the van another, what he had with him too;
2 the tree in the east again, further on, more of the road gone. None is mirrored: people drive on the left.
"""
from __future__ import annotations

from .wild_kit import *

MISSING = {
    "a crossing's own bar, down": "barrier_gate and barrier_gate_pole, a car park's, red and white; the signal's own bar only stands upright, and there is no second look of it that lies",
    "a row of wires that hangs right wherever the poles stand": "steel_cable over the arms: overhead_wires counts its sag from the world's sixteens, and a place stands anywhere",
}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:wild_grass": 2, "#apoc_land:mist_wood": 1, "#apoc_land:cracked_flats": 1},
    "site": {"type": "level", "slope": 4},
    "parts": [{}],
    "lead": [{"way": "apoc_land:trodden", "from": [12, 17], "side": "south", "straight": 6, "turn": "south", "long": [16, 48]}],
}
# From the lead, past the van; from the verge on its left, where its door is; from the rails in the west, along them.
# Only from the lead nothing is to stand in the way, and that view goes up: behind the crossing grass and trees grow as everywhere, on a hill too.
SHOTS = {"wait": {"eye": (14.6, 2.6, 22), "look": (11.5, 2.2, 7), "fans": [((11.5, 7, 7), 14)], "fov": 70},
         "door": {"eye": (6.4, 2.6, 17.2), "look": (11.4, 1.7, 9), "fov": 70},
         "line": {"eye": (4.5, 2.7, 7.5), "look": (17, 1.7, 7.4), "fov": 70}}
WAY_IN = [(12, 1, 17)]
DRESSINGS = 3
LOOK = "wild_grass"
LEAD = [[(12, z) for z in range(18, 48)]]

W, D, LOW, TOP_ = 24, 18, -3, 11
ROAD, TRACK = range(10, 15), range(6, 9)
# Where the rails run, and the column of the tree that stands in them, of each dressing.
RAILS = {0: range(3, 20), 1: range(4, 21), 2: range(3, 19)}
TREE = {0: 20, 1: 3, 2: 20}


def road(b: Wild, x: int, z: int) -> bool:
    """Whether there still is road: whole at the crossing, gone to turf by its ends, a bite out of its edges here and there."""
    if x not in ROAD:
        return False
    left = {0: .15, 1: .5, 2: .85, 16: .85, 17: .55}.get(z, 1)
    if b.dressing == 2:
        left = {0: 0, 1: .2, 2: .6, 3: .85}.get(z, left)
    if x in (10, 14) and z not in range(4, 13):
        left -= .2
    return b.roll(x, z) < left


def ground(b: Wild) -> None:
    def top(x, z, y):
        if road(b, x, z):
            return "road_patched" if waves(b.dice ^ 3, x, z, 3) > .74 else "road_cracked"
        if z in TRACK and x in RAILS[b.dressing] or z in (5, 9) and 2 < x < 21 and b.roll(x, z, 1) < .7:
            return "road_gravel_shoulder"
        return "town_soil" if waves(b.dice ^ 9, x, z, 4) < .2 else TOP

    b.ground(lambda x, z: 0, top=top, under=2, air=8)
    for x in ROAD:
        if x != 12 or b.dressing != 1:
            b.lay(x, 11, "road_stop_line[facing=north]")


# ---------------------------------------------------------------- the wire

def wire(b: Wild, at: tuple[int, int, int], way: str, heights: list[int], down: int = 0) -> None:
    """A cable of ``steel_cable`` from that cell on (Rope in apoc-land, whose reckoning this is): ``heights`` at each border between two cells, in
    eighths over the floor of the first; from its end, there at the floor of a cell, it hangs ``down`` eighths."""
    dx, _, dz = DIR_VEC[way]
    x, y, z = at
    for i, (a, c) in enumerate(zip(heights, heights[1:])):
        low = min(a, c)
        b.set(x + i * dx, y + low // 8, z + i * dz, "steel_cable", {"facing": way if c >= a else OPP[way], "height": low % 8, "rise": abs(a - c)})
    n, y = len(heights) - 1, y + heights[-1] // 8
    while down > 0:
        y -= 1
        b.set(x + n * dx, y, z + n * dz, "steel_cable", {"facing": OPP[way], "height": max(0, 8 - down), "rise": 9})
        down -= 8


POLES, ARMS = (4, 18), 6


def line(b: Wild) -> None:
    """The railway's own line, along it: two poles, two cables that lie on their arms, and beyond both poles what is left of them."""
    (one, other), z = POLES, 2
    for k, x in enumerate(POLES):
        b.set(x, 1, z, "utility_pole_base[band=false]", {"facing": "south"})
        for y in range(2, ARMS):
            b.set(x, y, z, "utility_pole[sheet=0]", {"facing": HORIZONTAL[(x + y) % 4]})
        if k == (b.dressing + 1) % 2:
            b.set(x, ARMS - 1, z, "utility_pole_transformer", {"facing": "south"})
        b.set(x, ARMS, z, "utility_pole_arms", {"facing": "east"})
    middle, half, on = (one + other + 1) / 2, (other - one) / 2, 6
    for side, sag in ((1, 1.0), (3, 1.25)):
        hang = [on - round(8 * sag * (1 - ((x - middle) / half) ** 2)) for x in range(one + 1, other + 1)]
        wire(b, (one + 1, ARMS, side), "east", hang)
        # Over each arm; behind it one of the two is torn close by and hangs, the other came down long ago.
        torn = (side // 2 + b.dressing) % 2
        wire(b, (one, ARMS, side), "west", [hang[0], 0], 19) if torn else wire(b, (one, ARMS, side), "west", [hang[0], on])
        wire(b, (other, ARMS, side), "east", [hang[-1], on]) if torn else wire(b, (other, ARMS, side), "east", [hang[-1], 0], 28)


# ---------------------------------------------------------------- what people left

# What whoever waited had with him, beside the chair; two things, no more.
HAD = {0: ("flask", "lantern"), 1: ("lunch_box", "umbrella"), 2: ("blanket", "paper_cup")}
VAN = {0: 1, 1: 0, 2: 2}


def crossing(b: Wild, n: int) -> None:
    for x in RAILS[n]:
        b.thing("rail_track", x, 1, 6, "east")
    b.thing("level_crossing_signal", 7, 1, 10, "south")
    b.thing("level_crossing_signal", 15, 1, 4, "north")
    b.set(15, 1, 10, "barrier_gate[facing=south,open=false,powered=false]")
    for x in range(11, 15):
        b.set(x, 1, 10, "barrier_gate_pole[facing=south,open=false]")
    # Pipes keep people off the line on both sides, where some still stand
    for x, z, facing in ((4, 10, "south"), (5, 10, "south"), (6, 10, "south"), (16, 10, "south"), (17, 10, "south"), (18, 4, "north"), (19, 4, "north"), (8, 4, "north"), (9, 4, "north")):
        if (n, x) not in ((0, 8), (0, 9), (1, 4), (1, 18), (1, 19), (2, 16), (2, 17)):
            b.set(x, 1, z, "guard_pipe", {"facing": facing})
    b.set(8, 1, 14, "road_sign[facing=south,kind=stop]") if n != 2 else b.set(16, 1, 1, "road_sign[facing=north,kind=stop]")


def waited(b: Wild, n: int) -> None:
    b.find(11, 15, 1, f"kei_van[main][paint={VAN[n]}]", "vehicle", 20, "north", "the van that waits")
    b.set(13, 1, 12, "folding_chair", {"facing": "north"})
    one, other = HAD[n]
    b.set(14, 1, 12, "left_behind", {"facing": "west", "thing": one})
    b.set(13 if other != "umbrella" else 14, 1, 11 if other != "umbrella" else 13, "left_behind", {"facing": "north", "thing": other})


# ---------------------------------------------------------------- growth

def tall(b: Wild, x: int, z: int, name: str) -> None:
    if b.free(x, 1, z) and b.free(x, 2, z) and (x, z) not in b.kept:
        if name == "silver_grass":
            b.thing(name, x, 1, z, HORIZONTAL[int(4 * b.roll(x, z, 6))])
        else:
            for y, half in ((1, "lower"), (2, "upper")):
                b.set(x, y, z, name, {"half": half})


def growth(b: Wild, n: int) -> None:
    """Thirty years: the line goes under in grass higher than a man, and it stands along the pipes and round what nobody moved."""
    rails = RAILS[n]
    for z in range(D):
        for x in range(W):
            if not b.free(x, 1, z):
                continue
            under, luck = b.get(x, 0, z)[0], b.roll(x, z, 4)
            ends = z in range(5, 10) and x not in rails
            beyond = z <= 1 and 8 <= x <= 16
            if ends and luck < (.9 if z in TRACK else .6) or beyond and luck < .5:
                tall(b, x, z, "silver_grass" if b.roll(x, z, 7) < .55 else "tall_dry_grass")
            elif under.startswith(F + "road_") and "gravel" not in under:
                if luck < .1:
                    b.strew("weeds", x, z, 0, variant=int(4 * b.roll(x, z, 3)))
                elif luck < .16:
                    b.strew("leaf_litter", x, z, 0)
            elif under == F + "road_gravel_shoulder":
                if luck < .45:
                    b.strew("weeds" if luck < .25 else "dry_grass", x, z, 0, **({"variant": int(4 * b.roll(x, z, 3))} if luck < .25 else {}))
            elif (x < 3 or x > 20 or z < 3) and luck < .3:
                tall(b, x, z, "tall_dry_grass" if luck < .22 else "silver_grass")
            elif z > 10 and 8 < x < 19 and luck < .5:
                b.strew("moss_carpet_patch" if luck < .12 else "leaf_litter", x, z, 0) if luck < .2 else None      # before the line one still sees who sat there
            elif luck < .62:
                name = "dry_grass" if luck < .4 else "weeds"
                b.strew(name, x, z, 0, **({"variant": int(4 * b.roll(x, z, 3))} if name == "weeds" else {}))
            elif luck < .67:
                b.strew("shrub", x, z, 0)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=733 + 91 * n)
    b.dressing = n
    ground(b)
    line(b)
    crossing(b, n)
    waited(b, n)
    # The tree in the rails
    assert b.tree(TREE[n], 1, 7, "broadleaf", 5, 6, "town_leaves", own=OWN[n])
    b.marker(17, 2, 1, (1, 1), .25)
    growth(b, n)
    return b


OWN = {0: 5, 1: 5, 2: 5}
MORE = {
    "air": {"yaw": -35, "pitch": 34, "cut": [[-4, -4, -4], [27, 11, 21]]},
    "air2": {"yaw": 145, "pitch": 34, "cut": [[-4, -4, -4], [27, 11, 21]]},
    "plan": {"yaw": 180, "pitch": 89, "cut": [[-4, -4, -4], [27, 11, 21]]},
    "north": {"eye": (12.5, 2.6, .4), "look": (12.2, 1.8, 10), "fov": 75},
    "chair": {"eye": (15.6, 2.6, 14.6), "look": (12.6, 1.2, 9.6), "fov": 70},
    "east": {"eye": (17.4, 2.7, 7.6), "look": (5, 1.8, 7.4), "fov": 70},
    "lead": {"eye": (12.5, 2.6, 30), "look": (12, 2.4, 9), "fov": 70},
}
