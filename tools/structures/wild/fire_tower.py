"""火の見櫓, a village's fire watch tower with no village left round it (SPEC 5.19). 17 x 14, level, 18 high; the plan's coordinates.

Was: a small village's fire brigade. Four iron legs, a platform at 12 with a rail, a pointed hat of tin and the bell under it; beside it
the shed for what they had. What happened: somebody went on watching for fire when there was nobody left to wake. He had a cushion up there,
something warm, and a slat on the rail to count the days on, by fives; the last five is not full. How long ago: ivy has gone up one leg to the
platform, and the shed's roof has come in, with a young tree standing in the hole.

The bell rings (apoc-facility, ``fire_bell``): by hand, by a bullet, and seldom by itself.

From the south, where one comes from: the path to the arch between the two front legs, the ladder in the middle, with its back to the north. Up there
one comes out between the cushion and a suitcase, the slat with the days before one. Nobody is here, and none need come up.

Dressings: 0 the shed in the west, ivy on the leg next to it; 1 the shed in the east, ivy beside that; 2 in the west again, with one gable
left standing and little more, ivy on a leg behind. What he had with him is another each time.
"""
from __future__ import annotations

from .wild_kit import *
from .wild_kit import Tree

MISSING = {}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:wild_grass": 2},
    # Tried on 144 landings: as seldom as on ground level by 3 with the land 4 lower on a side, but it stands five blocks over the land round it, not one.
    "site": {"type": "level", "slope": 6, "high": True, "open": {"side": "any", "from": 24, "to": 72, "below": 8}},
    "parts": [{}],
    "lead": [{"way": "apoc_land:trodden", "from": [8, 13], "side": "south", "straight": 6, "turn": "south", "long": [16, 40]}],
}
# From the path, as one comes; and from the platform over the land, all round: what would stand higher than the line down from there does not grow within ninety blocks.
SHOTS = {"below": {"eye": (11.6, 2.6, 21), "look": (8.4, 9.5, 7.5), "fans": [((8.5, 14, 7.5), 8)], "fov": 78},
         "out": {"eye": (8.5, 14.6, 8.4), "look": (4, 13.2, 31), "fov": 78, "fans": [((8.5, 13.6, 34), 52), ((34, 13.6, 7.5), 52), ((8.5, 13.6, -18), 52), ((-18, 13.6, 7.5), 52)]}}
WAY_IN = [(8, 1, 13)]
DRESSINGS = 3
LOOK = "wild_grass"
LEAD = [[(8, z) for z in range(14, 40)]]

W, D, LOW, TOP_ = 17, 14, -3, 19
# The tower's north-western corner; its middle, where the ladder is.
TX, TZ = 6, 5
MX, MZ = TX + 2, TZ + 2
FLOOR = 12
# The shed's.
SX, SZ = 1, 1


# From the ladder's foot to the shed's door, the shed in the west.
TO_SHED = {(x, 8) for x in range(4, MX)} | {(3, z) for z in range(5, 9)}


def on_path(b: Wild, x: int, z: int) -> bool:
    """Trodden to the ladder, and a little to the shed's door."""
    if x == MX and z > MZ - 2 or x == MX + (1 if z % 3 else -1) and z > MZ + 3 and b.roll(x, z) < .6:
        return True
    return (x, z) in TO_SHED and b.roll(x, z, 1) < .85


def ground(b: Wild) -> None:
    b.ground(lambda x, z: 0, top=lambda x, z, y: "town_soil" if on_path(b, x, z) or waves(b.dice ^ 9, x, z, 4) < .16 else TOP, under=2, air=8)


def tower(b: Wild, n: int) -> None:
    b.fill(TX, 1, TZ, TX + 4, TOP_, TZ + 4, AIR)
    # Ivy is on the leg that the drawing has in its north-western corner
    b.thing("fire_tower_legs", TX, 1, TZ, ("west", "south", "east")[n])
    b.thing("fire_tower_top", TX, FLOOR, TZ, "south")
    for y in range(1, FLOOR + 1):
        b.set(MX, y, MZ, "caged_ladder[facing=south]")
    b.set(MX, FLOOR + 3, MZ, "fire_bell[facing=%s]" % ("south", "west", "south")[n])


# What he sat on, and what he had with him.
HAD = {0: ("floor_cushion", "flask"), 1: ("left_behind[thing=blanket]", "lantern"), 2: ("floor_cushion", "paper_cup")}


def watched(b: Wild, n: int) -> None:
    y, (seat, thing) = FLOOR + 1, HAD[n]
    b.set(MX + (1, -1, 1)[n], 1, MZ - 1, "burnt_drum", {"facing": HORIZONTAL[n]})      # at the foot of it he had a fire
    b.set(MX - 1, y, MZ, seat, {"facing": "east"})
    b.set(MX, y, MZ - 1, "left_behind", {"facing": ("west", "south", "east")[n], "thing": thing})
    b.find(MX + 1, MZ, y, "loot_container[look=suitcase]", "suitcase", 30, "west", "on the platform: the climb is paid", by="ladder")


# ---------------------------------------------------------------- the brigade's shed

# Of its roof, by row from the back: which columns are still up.
ROOF = {0: ("111.1", "1...1", "1...1", "111.1"), 1: ("11.11", "1..11", "1...1", "11.11"), 2: ("1....", "1....", "1....", "11...")}


def shed(b: Wild, n: int) -> None:
    """5 x 4 in the north-west, its door to the south: boards on a floor of concrete, a gable at either end, red tin on it."""
    wall, gone = "town_wood_siding", {2: {(4, 2, 0), (4, 2, 1), (4, 3, 1), (4, 3, 2), (3, 2, 0), (4, 2, 2), (4, 1, 1), (4, 2, 3)}}.get(n, set())
    for z in range(4):
        for x in range(5):
            b.set(SX + x, 0, SZ + z, "weathered_concrete")
            side = x in (0, 4) or z in (0, 3)
            for y in range(1, 4):
                if side and (y < 3 or x in (0, 4) and z in (1, 2)) and not (z == 3 and x == 2) and (x, y, z) not in gone:
                    b.set(SX + x, y, SZ + z, wall)
    for z, row in enumerate(ROOF[n]):
        for x, there in enumerate(row):
            if there == "1":
                b.set(SX + x, 3 if z in (0, 3) else 4, SZ + z, "roof_tin_red_stairs", {"facing": "south" if z < 2 else "north", "half": "bottom"})
    b.find(SX + 1, SZ + 1, 1, "tall_locker_bottom", "locker", 15, "south", "the brigade's locker")
    b.set(SX + 1, 2, SZ + 1, "tall_locker_top[facing=south]")
    b.set(SX + 2, 1, SZ + 1, "roof_debris[facing=south]")
    b.set(SX + 3, 1, SZ + 2, "wood_debris[facing=west]")
    b.set(SX + (3 if n != 1 else 4), 1, SZ + 4, "corrugated_sheet[facing=north]")
    b.set(SX + 1, 1, SZ + 4, "fire_extinguisher[facing=south]")
    # The young tree in it, up through the hole
    x, z = b.x(SX + 3), SZ + 1
    with b.flipped(None):
        grown = Tree(b, (x, 1, z), F + "town_trunk", F + "town_branch", F + "town_leaves", None, 0, 0, dice(b.dice, x, 4, z), start=False)
        for y in range(1, 5):
            grown.put((x, y, z), grown.trunk_)
        for dx, y, dz in ((0, 5, 0), (0, 6, 0), (1, 5, 0), (-1, 5, 0), (0, 5, 1), (0, 5, -1), (1, 5, 1), (-1, 5, 1), (0, 4, 1), (-1, 4, 0), (1, 6, 0), (0, 6, 1)):
            grown.leaf((x + dx, y, z + dz))
        grown.stand()


# ---------------------------------------------------------------- growth

def tall(b: Wild, x: int, z: int, name: str) -> None:
    if b.free(x, 1, z) and b.free(x, 2, z) and (x, z) not in b.kept:
        if name == "silver_grass":
            b.thing(name, x, 1, z, HORIZONTAL[int(4 * b.roll(x, z, 6))])
        else:
            for y, half in ((1, "lower"), (2, "upper")):
                b.set(x, y, z, name, {"half": half})


def growth(b: Wild) -> None:
    """Grass as high as a man wherever nobody walked, up to the concrete the legs stand in; within them, in the shade, what stays low."""
    trod = {(x, z) for z in range(MZ, D) for x in range(MX - 1, MX + 2)} | {(b.w - 1 - x if b.east else x, z) for x, z in TO_SHED}
    low = {(x + dx, z + dz) for x, z in trod for dx, dz in ((0, 0), (1, 0), (-1, 0), (0, 1), (0, -1)) if (x, z) not in ((MX - 1, z), (MX + 1, z))} | trod
    for z in range(D):
        for x in range(W):
            if not b.free(x, 1, z) or b.get(x, 0, z)[0] == F + "weathered_concrete":
                continue
            luck, within = b.roll(x, z, 4), TX <= x <= TX + 4 and TZ <= z <= TZ + 4
            if b.get(x, 0, z)[0] == F + "town_soil":
                if luck < .3:
                    b.strew("weeds" if luck < .16 else "leaf_litter", x, z, 0, **({"variant": int(4 * b.roll(x, z, 3))} if luck < .16 else {}))
            elif within or (x, z) in low:
                if luck < .75:
                    b.strew("dry_grass" if luck < .5 else "weeds", x, z, 0, **({} if luck < .5 else {"variant": int(4 * b.roll(x, z, 3))}))
            elif luck < .80:
                tall(b, x, z, "silver_grass" if b.roll(x, z, 7) < .3 else "tall_dry_grass")
            elif luck < .9:
                b.strew("dry_grass", x, z, 0)
            elif luck < .94:
                b.strew("shrub", x, z, 0)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=919 + 83 * n)
    b.dressing, b.east = n, n == 1
    with b.flipped(MX if b.east else None):
        ground(b)
        shed(b, n)
    tower(b, n)
    watched(b, n)
    growth(b)
    return b


MORE = {
    "air": {"yaw": -35, "pitch": 30, "cut": [[-4, -4, -4], [20, 20, 16]]},
    "air2": {"yaw": 145, "pitch": 30, "cut": [[-4, -4, -4], [20, 20, 16]]},
    "plan": {"yaw": 180, "pitch": 89, "cut": [[-4, -4, -4], [20, 9, 16]]},
    "deck": {"eye": (8.5, 14.62, 9.2), "look": (8.4, 12.9, 5.6), "fov": 80},
    "shed": {"eye": (5.8, 2.6, 9.6), "look": (3.2, 2.4, 2.5), "fov": 80},
    "lead": {"eye": (8.5, 2.6, 30), "look": (8.5, 8.5, 6), "fov": 70},
}
