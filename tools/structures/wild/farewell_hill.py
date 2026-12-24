"""見送りの丘, the hill they watched from (SPEC 5.18). 23 x 19, the top of a rise that falls away to the north; the plan's coordinates.

Was: nothing. What happened: on a clear night in November a village came up here to see the ark leave. They carried the chairs up from the
village hall, three rows of them, all to one side, put straw mats before them for the children, lit a fire in a drum behind, for it was cold,
and waited. How long ago: a bush has come up through three of the chairs and holds them off the ground, and grass stands between the rows.

One chair stands the other way round. It is where the aisle meets the front row, by itself, and it looks at whoever comes up. The grass has not
closed in before it: there the earth is bare, as before a chair somebody sits in. Nothing says who, and nobody is there.

South, where one comes from, behind them all: one sees twenty backs with the hall's name on them, then the sky. North, the edge.

Dressings: 0 as told; 1 mirrored, the bush in the second row; 2 the rows further apart in one place, the bush at the edge, other chairs gone.
"""
from __future__ import annotations

from .wild_kit import *

MISSING = {
    "a thin mat of straw to roll out on the grass": "tatami in the ground, the turf grows in over its edges",
}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:wild_grass": 3, "#apoc_land:dead_wood": 1},
    "site": {"type": "level", "slope": 4, "high": True, "open": {"side": "north", "from": 16, "to": 96, "below": 7}},
    "parts": [{"at": [0, 2, 0]}],                                       # its edges, two under the chairs, lie level with the land
    "lead": [{"way": "apoc_land:trodden", "from": [11, 18], "side": "south", "straight": 6, "turn": "south", "long": [16, 48]}],
    "quiet": True,
}
# Coming up behind them; the aisle, at the end of which that one looks back; from the mats, at all who are not there.
SHOTS = {"behind": {"eye": (11.5, 2.6, 21), "look": (11.3, 2.0, 5), "wide": 22, "fans": [((11.5, 8, 5), 22)], "fov": 65},
         "aisle": {"eye": (11.6, 2.6, 12.8), "look": (11.5, 1.6, 5), "fov": 65},
         "front": {"eye": (8.6, 2.6, 2.6), "look": (12, 1.4, 9), "fov": 75}}
WAY_IN = [(11, -1, 18)]
DRESSINGS = 3
LOOK = "wild_grass"
LEAD = [[(11, z) for z in range(19, 48)]]

W, D, LOW, TOP_ = 23, 19, -5, 7
MID = 11                                                                # the aisle's middle
ROWS = (6, 8, 10)
AISLE = (10, 11, 12)
ABOUT = {0: None, 1: MID, 2: None}
SEATS = (5, 6, 7, 8, 9, 13, 14, 15, 16, 17)
# Who took his chair home, or never had one: gaps in the rows; and where the bush is.
GONE = {0: {(5, 6), (17, 6), (16, 8), (5, 10), (13, 10), (17, 10), (9, 8), (15, 6)}, 1: {(5, 6), (16, 6), (17, 8), (5, 8), (8, 10), (17, 10), (14, 10), (7, 6)}, 2: {(17, 6), (14, 6), (5, 8), (9, 8), (16, 10), (17, 10), (6, 10), (8, 6)}}
GROWN = {0: ((6, 8), (7, 8), (7, 10)), 1: ((6, 8), (7, 8), (6, 10)), 2: ((15, 8), (16, 8), (15, 10))}
TURNED = (11, 6)                                                        # in the front row, across the aisle's end


def height(b: Wild, x: int, z: int) -> int:
    """The rise: flat on top, down by two on all sides to the land (PLACE lifts it by as much), so that who comes up has the chairs before the sky; to the north the land goes on falling."""
    ragged = waves(b.dice ^ 7, x, z, 3) * 1.8 - .9
    out = min(z, D - 1 - z, x, W - 1 - x)
    if out == 0:
        return -2
    if out == 1:
        return -1
    return -1 if z < 2.2 + ragged or z - 14.4 + ragged > 0 or abs(x - MID) - 9.2 + ragged > 0 else 0


def ground(b: Wild) -> None:
    levels = {(x, z): height(b, x, z) for x in range(W) for z in range(D)}
    mats = {(x, z) for x in (*range(6, 9), *range(14, 17)) for z in (3, 4)}

    def top(x, z, y):
        if (x, z) in mats:
            return "tatami[facing=east]" if x > MID else "tatami[facing=north]"
        if (x, z) in BARE or x == MID and z > 11 and b.roll(x, z) < .8:
            return "town_soil"
        return "town_soil" if waves(b.dice ^ 9, x, z, 4) < .22 else TOP

    b.ground(lambda x, z: levels[(x, z)], top=top, under=2, air=7)


BARE = {TURNED, (11, 7), (11, 8)}                                       # where its feet would be: he who looks south has the south before him


def chairs(b: Wild, n: int) -> None:
    for z in ROWS:
        for x in SEATS:
            if (x, z) not in GONE[n] | set(GROWN[n]):
                b.set(x, 1, z, "folding_chair[facing=north,mark=hall]")
    for x, z in GROWN[n]:
        b.set(x, 1, z, "folding_chair[facing=north,mark=grown]")
    b.set(*(TURNED[0], 1, TURNED[1]), "folding_chair[facing=south,mark=hall]")


# What they had with them, two or three things to a dressing: on the mats, between the rows, by the fire.
def things(b: Wild, n: int) -> None:
    b.set(7, 1, 3, "floor_cushion[facing=north]")
    b.set(15, 1, 4, "left_behind[facing=east,thing=blanket]")
    b.set(*((8, 1, 4) if n != 2 else (14, 1, 3)), "left_behind[facing=north,thing=yellow_cap]")
    b.set(9, 1, 11, "left_behind[facing=west,thing=flask]")
    b.set(14, 1, 9, "left_behind[facing=north,thing=paper_cup]")
    b.set(8, 1, 7, "left_behind[facing=south,thing=blanket]")
    b.set(18, 1, 13, "burnt_drum[facing=north]")
    b.set(16, 1, 13, "folding_chair[facing=east,mark=hall]")
    b.thing("bicycle", 3, 1, 12, "west")
    b.find(18, 11, 1, "cardboard_boxes", "junk", 15, "west", "what they brought to eat")
    b.find(5, 13, 1, "loot_container[look=sack]", "sack", 15, "east", "a rucksack by the bicycle")


def growth(b: Wild, n: int) -> None:
    """Grass between the rows and round every chair but one; the bush goes on beside the chairs it holds; high grass where the hill ends and by the way up."""
    for x, z in GROWN[n]:
        for dx, dz in ((-1, 0), (0, 1), (0, -1)):
            if b.free(x + dx, 1, z + dz) and b.roll(x + dx, z + dz, 8) < .55:
                b.strew("shrub", x + dx, z + dz, 0)
    for z in range(D):
        for x in range(W):
            y = b.floor(x, z, 1)
            if (x, z) in BARE or not b.free(x, y + 1, z) or b.get(x, y, z)[0] == F + "tatami":
                continue
            luck, edge = b.roll(x, z, 4), x < 4 or x > 18
            tall = z > 14 and 5 < abs(x - MID) or edge
            if x in AISLE and 5 < z < 13:                               # nothing stands between that one and who comes up
                if luck < .45 + .4 * (x != MID):
                    b.strew("leaf_litter" if luck < .4 else "moss_carpet_patch", x, z, 1)
            elif tall and luck < .42:
                if b.roll(x, z, 7) < .6:
                    b.thing("silver_grass", x, y + 1, z, HORIZONTAL[int(4 * b.roll(x, z, 6))])
                else:
                    for up, half in ((1, "lower"), (2, "upper")):
                        b.set(x, y + up, z, "tall_dry_grass", {"half": half})
            elif z > 10 and abs(x - MID) < 7 + (z > 15):                # what one looks over as one comes up stays low
                if luck < .8:                                           # and leaves lie where the land would put its own high grass
                    b.strew("leaf_litter" if luck < .4 else "moss_carpet_patch" if luck < .65 else "weeds", x, z, 1, **({} if luck < .65 else {"variant": 0}))
            elif luck < (.42 if z < 13 else .55):
                name = "dry_grass" if luck < .32 else "weeds"
                b.strew(name, x, z, 1, **({"variant": int(4 * b.roll(x, z, 3))} if name == "weeds" else {}))
            elif luck < .6 and z > 11 and abs(x - MID) > 5:
                b.strew("shrub", x, z, 1)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=577 + 83 * n)
    with b.flipped(ABOUT[n]):
        ground(b)
        chairs(b, n)
        things(b, n)
        x, z = 19, 9
        b.dead(x, b.floor(x, z) + 1, z, 3, ((1, 2, 0), (1, 3, 0), (0, 4, 0), (-1, 4, 0)))
        growth(b, n)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-4, -6, -4], [26, 9, 22]]},
    "plan": {"yaw": 180, "pitch": 89, "cut": [[-4, -6, -4], [26, 5, 22]]},
    "lead": {"eye": (11.5, 2.6, 32), "look": (11.5, 2, 9), "fov": 60},
    "turned": {"eye": (12.0, 2.4, 9.4), "look": (11.5, 1.6, 6.4), "fov": 60},
}
