"""家の墓, a family's graves (SPEC 5.17). 21 x 18, level; the plan's coordinates.

Was: three stones of one family on a rise by their fields, a low dry stone wall round them, one tree. What happened: in August somebody came
for the festival of the dead as every year, with two new posts, the second shorter, and a horse of cucumber for the dead to ride home on.
Nobody has come since. How long ago: the tree has grown so thick that it has pushed the wall's corner over.

And the middle stone has been washed. It is still wet, the ladle lies on its step, the green in its two tubes was cut not long ago, a cup
before it is full to the brim. Nobody explains it; there is nobody here. Red lilies stand along the wall, which flower in the week of the dead.

South, where one comes from: two steps through a gap in the wall. North of the stones only the wall and the sky.

Dressings: 0 as told, the tree in brown leaves; 1 mirrored, the tree green, one stone broken; 2 an old pine, boards for the dead behind one stone.
"""
from __future__ import annotations

from .wild_kit import *
from .wild_kit import Tree, dice as dice_

MISSING = {
    "a bucket for the water": "water_jerrycan: up here one brings it along",
}

PLACE = {
    "size": "small",
    "weights": {"#apoc_land:wild_grass": 2, "#apoc_land:mist_wood": 1, "#apoc_land:cedar_hills": 1, "#apoc_land:dead_wood": 2},
    "site": {"type": "level", "slope": 3, "high": True},
    "parts": [{}],
    "lead": [{"way": "apoc_land:trodden", "from": [10, 17], "side": "south", "straight": 4, "turn": "south", "long": [16, 32]}],
    "quiet": True,
}
# From the way in, below the rise; from the gap in the wall, where all of it is said; from the tree over the fallen corner.
SHOTS = {"rise": {"eye": (10.5, 2.6, 23), "look": (10.6, 3.4, 7), "fans": [((10.5, 9, 7), 20)], "fov": 60},
         "gap": {"eye": (10.4, 3.6, 15.4), "look": (10.7, 3.6, 7), "fov": 70},
         "corner": {"eye": (18.6, 4, 10.6), "look": (12, 3.2, 8), "fov": 70}}
WAY_IN = [(10, 1, 17)]
DRESSINGS = 3
LOOK = "wild_grass"
LEAD = [[(10, z) for z in range(18, 44)]]

W, D, LOW, TOP_ = 21, 18, -3, 14
WEST, EAST, NORTH, SOUTH = 5, 15, 6, 12                                 # the wall
GAP = 10
FLOOR = 2                                                               # the top block within it
ABOUT = {0: None, 1: (W - 1) / 2, 2: None}                              # what is mirrored goes about the middle of the template
STONES = {0: ("worn", "washed", "leaning"), 1: ("leaning", "washed", "broken"), 2: ("tablets", "washed", "worn")}


def ring(x: int, z: int) -> bool:
    return WEST <= x <= EAST and NORTH <= z <= SOUTH and (x in (WEST, EAST) or z in (NORTH, SOUTH))


def within(x: int, z: int) -> bool:
    return WEST < x < EAST and NORTH < z < SOUTH


def mound(b: Wild, x: int, z: int) -> bool:
    """The rise it stands on, a block over the land, two or three beyond the wall."""
    dx, dz = max(WEST - x, x - (EAST + 2), 0), max(NORTH - 1 - z, z - SOUTH, 0)
    return dx + dz < 1.6 + 1.7 * waves(b.dice ^ 5, x, z, 3) and 0 < x < W - 1 and 0 < z < D - 2


def ground(b: Wild) -> None:
    height = lambda x, z: FLOOR if ring(x, z) or within(x, z) else 1 if mound(b, x, z) else 0

    def top(x, z, y):
        if (x, z) in TRUNK:
            return "moss_ground"
        if ring(x, z):
            return "dry_stone_wall"
        if within(x, z):
            if x == GAP and z > 8:
                return "flagstone_path"
            # Before the stones it was gravelled, and there the land grows nothing of its own that would stand in front of them
            return "moss_ground" if z <= 8 or x > 12 and waves(b.dice ^ 3, x, z, 3) > .42 else "road_gravel_shoulder"
        if x == GAP and z > SOUTH:
            return "town_soil"
        return "moss_ground" if y and waves(b.dice ^ 9, x, z, 3) > .62 else TOP

    b.ground(height, top=top, under=2, air=TOP_)
    for z, y in ((SOUTH, 2), (15, 1)):                                  # up from the land on to the rise, and through the wall
        if y == 1:
            z = next(z for z in range(D - 3, SOUTH, -1) if b.floor(GAP, z) == 1)
        b.set(GAP, y, z, "dry_stone_wall_stairs[half=bottom]", {"facing": "north"})
    b.smooth((GAP, 1, D - 1), (GAP, 3, 10))


# Its foot, two by two, where the wall's corner was; and what that corner is now.
TRUNK = {(15, 5), (16, 5), (15, 6), (16, 6)}
FALLEN = {(14, 6): 0, (15, 7): 0, (13, 6): 1, (15, 8): 1}               # how much of the wall is left there: nothing, or no coping


def wall(b: Wild, n: int) -> None:
    for z in range(NORTH, SOUTH + 1):
        for x in range(WEST, EAST + 1):
            if not ring(x, z) or (x, z) in TRUNK or x == GAP and z == SOUTH:
                continue
            # In front it only holds the earth, but at its two ends: so one sees the stones whole from below, over the lilies
            left = FALLEN.get((x, z), 1 if z == SOUTH and WEST + 1 < x < EAST - 1 else 2)
            if not left:
                b.set(x, 2, z, "moss_ground")
                b.set(x, 3, z, "stone_rubble", {"size": "small", "facing": HORIZONTAL[(x + z) % 4]})
            elif left == 2 and b.roll(x, z, 2) > .06:
                b.set(x, 3, z, "dry_stone_wall_slab[type=bottom]")
    # What came down lies below it, on the outside
    for x, z, size in ((17, 7, "large"), (16, 8, "medium"), (14, 5, "medium"), (17, 8, "small")):
        b.set(x, b.floor(x, z) + 1, z, "stone_rubble", {"size": size, "facing": HORIZONTAL[(x + 2 * z) % 4]})
    for x, z, facing, run in ((17, 5, "west", "fork"), (18, 5, "west", "tip"), (15, 4, "south", "bend"), (16, 7, "north", "tip")):
        y = b.floor(x, z) + 1
        if b.free(x, y, z):
            b.set(x, y, z, "tree_root", {"facing": facing, "run": run})


def old_tree(b: Wild, n: int) -> None:
    """One trunk of four, four or five blocks high, then its limbs: a crown wider than it is high, that leans out over the stones."""
    leaf = ("town_leaves_withered", "town_leaves", "town_leaves_pine")[n]
    x, y, z = 15, FLOOR + 1, 5
    grown = Tree(b, (x, y, z), F + "town_trunk", F + "town_branch", F + leaf, None, 0, 0, dice_(b.dice, b.x(x), 4, z), start=False)
    high = 7
    for fx, fz in TRUNK:
        for up in range(b.floor(fx, fz) + 1 - y, high - (fx + fz) % 2):
            grown.put((fx, y + up, fz), grown.trunk_)
    for fx, fz in ((15, 6),):
        for up in range(high - 1, high + (2 if n != 2 else 3)):
            grown.put((fx, y + up, fz), grown.trunk_)
    if n != 2:
        for k, (lx, ly, lz, r) in enumerate(((15, 8, 6, 3), (11, 7, 7, 2), (12, 7, 10, 2), (17, 6, 8, 2), (17, 7, 4, 2), (12, 8, 4, 2), (15, 7, 10, 2))):
            grown.lump((lx, y + ly, lz), r, .7, dice_(grown.luck, k, 1, 0))
        for k, end in enumerate(((11, 6, 7), (12, 6, 10), (17, 5, 8), (12, 7, 4))):
            grown.hold((15, y + 4 + k % 2, 6) if end[0] < 16 else (16, y + 3, 6), (end[0], y + end[1], end[2]))
    else:                                                               # a pine: few limbs, each with its flat cloud
        for k, (lx, ly, lz, r) in enumerate(((11, 5, 8, 2.6), (17, 4, 8, 2.0), (14, 7, 10, 2.4), (16, 8, 5, 2.6), (12, 8, 5, 2.2), (15, 10, 6, 2.6))):
            grown.hold((15, y + min(ly - 1, 9), 6) if lx < 16 else (16, y + min(ly - 1, 4), 6) if ly < 6 else (15, y + ly - 1, 6), (lx, y + ly - 1, lz))
            grown.pad((lx, y + ly, lz), r, dice_(grown.luck, k, 2, 0))
    grown.stand()


def graves(b: Wild, n: int) -> None:
    for x, kind in zip((8, 10, 12), STONES[n]):
        b.thing("gravestone", x, 3, 8, "south", kind=kind)
    b.set(14, 3, 9, "water_jerrycan[facing=west]")
    b.set(12, 3, 9, "offering_set[facing=south,kind=flowers]")
    # The two of that August, at the side where there was room yet, and where one sees them before the sky and not before the tree
    b.set(6, 3, 9, "grave_post[facing=south,kind=tall]")
    b.set(7, 3, 9, "grave_post[facing=south,kind=short]")
    b.set(6, 3, 10, "offering_set[facing=east,kind=cucumber]")
    b.find(14, 10, 3, "loot_container[look=sack]", "sack", 15, "north", "what whoever came last had with him, set down by the wall")


def growth(b: Wild, n: int) -> None:
    """Lilies all along the wall, thick by the gap; else moss, fern and leaves, and grass where the rise ends."""
    lilies = [(x, SOUTH + 1) for x in range(WEST - 1, EAST + 2) if x != GAP] + [(x, SOUTH + 2) for x in (6, 7, 12, 13, 15)] + [(WEST - 1, z) for z in (8, 9, 10, 11, 12)] + [(EAST + 1, z) for z in (9, 10, 12)] + [(13, 11)]
    for x, z in lilies:
        if b.floor(x, z) >= 1 and b.roll(x, z, 5) < .9:
            b.strew("spider_lily", x, z, variant=int(4 * b.roll(x, z, 6)))
    for z in range(D):
        for x in range(W):
            y = b.floor(x, z, 3)
            if not b.free(x, y + 1, z) or b.get(x, y, z)[0].endswith(("_stairs", "_slab")):
                continue
            luck = b.roll(x, z, 4)
            if x == GAP and z > 8:
                if luck < .3:
                    b.strew("leaf_litter" if luck < .2 else "moss_carpet_patch", x, z, 3)
            elif within(x, z) or z in (SOUTH, SOUTH + 1, SOUTH + 2) and abs(x - GAP) < 5:       # what is low: over it one sees the stones
                if luck < .58:
                    b.strew("leaf_litter" if luck < .24 else "moss_carpet_patch", x, z, 3)
                elif luck < .66 and (z < 8 or z > SOUTH):               # not before the stones and the posts
                    b.strew("weeds", x, z, 3, variant=0)
                elif luck < .72 and z < 8:
                    b.strew("fern", x, z, 3, variant=int(4 * b.roll(x, z, 3)))
            elif y:
                if luck < .3:
                    b.strew("weeds", x, z, 3, variant=int(4 * b.roll(x, z, 3)))
                elif luck < .6:
                    b.strew("dry_grass", x, z, 3)
                elif luck < .7:
                    b.strew("leaf_litter", x, z, 3)
            elif luck < .28:
                b.strew("dry_grass", x, z, 3)
            elif luck < .42:
                b.strew("weeds", x, z, 3, variant=int(4 * b.roll(x, z, 3)))
            elif luck < .5 and abs(x - GAP) > 3:
                b.strew("shrub", x, z, 3) if luck < .45 else [b.set(x, up, z, "tall_dry_grass", {"half": half}) for up, half in ((1, "lower"), (2, "upper"))]


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=911 + 57 * n)
    with b.flipped(ABOUT[n]):
        ground(b)
        wall(b, n)
        graves(b, n)
        old_tree(b, n)
        growth(b, n)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-4, -4, -4], [24, 15, 21]]},
    "plan": {"yaw": 180, "pitch": 89, "cut": [[-4, -4, -4], [24, 5, 21]]},
    "lead": {"eye": (10.5, 2.6, 34), "look": (10.6, 4, 8), "fov": 60},
    "stone": {"eye": (10.5, 4.6, 11.4), "look": (10.4, 3.7, 8), "fov": 70},
}
