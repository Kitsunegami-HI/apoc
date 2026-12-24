"""山の神社, the shrine of the mountain god of three villages (SPEC 5.5). 28 x 44, rises 9; the plan's coordinates.

Was: one festival a year, a priest who came on a moped. The notice said: go to a high place. For the villages this was the high
place. They carried bedding up, slept in the hall, and each night lit four drums of oil on the terrace so that the ark would see
them. It could not come down between the trees, so they felled the oldest cedar, the god's own: two days with a hand saw. On the
third night the light went over them and on to the summit.

Six pairs of shoes stand at the foot of the steps, toes outward, as one leaves them when one goes in. Inside, six beds, and nobody.
Clean: a strip one wide from the foot of the upper steps to the hall, without leaves or moss.

Dressings: 0 as the plan; 1 stump, trunk and rack of wishes on the east side, the storehouse on the west, the hall's inside in a mirror;
2 as the plan with a corner of the hall's roof come down, other things lying about in it, and other trees. In all three the lower steps, the gate, the upper steps, the hall and the two
great cedars stand where the image wants them.
"""
from __future__ import annotations

from .wild_kit import *

# Batch 2 brings these; what there is of each until then.
MISSING = {
    "karahafu": "left out: the slope of the roof goes on over the steps",
    "eave_bracket": "left out; heavy_timber beams carry the eave",
    "shrine_railing": "left out: the veranda is open",
    "shimenawa": "left out",
    "bell_rope": "left out",
    "water_basin": "left out; its place is kept bare at (21, 12)",
    "shrine_altar": "a chest of boards two wide with offering_set and the photograph on it",
    "a child's drawing pinned to the altar (shrine_altar is to have it)": "left out",
    "travel_bags": "raid's suitcase in the hall",
    "boulder_large": "boulder",
    "felled_log": "left out",
    "shelf_fungus": "left out",
    "beard_lichen": "left out",
    "cedar_trunk": "town_trunk",
    "hand_tools[kind=saw_axes]": "left out: the second cut has only its chips",
}

PLACE = {
    "size": "middle",
    "weights": {"#apoc_land:mist_wood": 4, "#apoc_land:cedar_hills": 3, "#apoc_land:dead_wood": 3},
    "site": {"type": "slope", "rise": [8, 18], "side": 5, "dig": 4},
    "parts": [{}],
    "trees": "under",
    "lead": [{"way": "apoc_land:flagstone", "from": [13, 43], "side": "south", "straight": 4, "turn": "east", "long": [32, 64], "beside": "apoc_land:choishi"}],
    "heralds": [{"piece": "apoc_land:pieces/lantern_fallen", "side": "west", "off": [24, 40]}],
    "quiet": True,
    "air": {"atmosphere": "apoc_land:shrine", "full": 24, "none": 72},
}
# From the last bend of the way up: one stands there on ground about as high as the front edge, or one or two lower. Its fans: to the gate,
# and on behind the ridge, so that the roof stands against the sky. The second: seven blocks on, gate and hall as large as in the picture (U4).
SHOTS = {"gate": {"eye": (20, 1.6, 54), "look": (13, 14, 8), "wide": 24, "fans": [((11, 5, 40), 12), ((8, 31, -24), 18)], "fov": 70},
         "near": {"eye": (18.4, 1.6, 47.5), "look": (12.5, 7, 32), "wide": 8, "fov": 70}}
WAY_IN = [(13, 1, 43)]
DRESSINGS = 3
LOOK = "cedar_hills"
# The way there, for the pictures (Track.lead makes it in the game), and what stands beside it.
LEAD = [[(13, 44), (13, 45), (13, 46), (13, 47), (14, 48), (14, 49), (15, 50), (16, 51), (17, 52), (18, 53), (19, 54), (19, 55), (20, 56), (21, 57), (22, 58), (23, 59), (24, 60), (25, 61), (26, 62)]]
OUTSIDE = [("choishi[facing=west,says=one]", 17, None, 50), ("fern[variant=1]", 18, None, 51), ("fern[variant=0]", 23, None, 49), ("fern[variant=2]", 15, None, 52), ("fern[variant=3]", 13, None, 50)]

FLOOR = 11      # the hall's
EAVES = 16      # where its roof begins
MIDDLE = 13     # the line through gate, steps and hall


def flight(z: int) -> float | None:
    """How high the steps are at that row (one stands there), half a block a row; None where there are none."""
    if 18 <= z <= 29:
        return 4 + (30 - z) / 2
    if 33 <= z <= 38:
        return 1 + (39 - z) / 2
    return None


# The hillside from the wall of the terrace down to the gate: the y of the ground, a row of each side for z 18 to 38. No row of it runs through from
# side to side: broad ledges, narrow ones, and here and there a drop of two, which is rock ({@link Wild#crags}). At the outermost columns it goes down by one at
# a time, or the land could not meet it. On the west the trunk lies in a bed of its own (3 and 4), on the east the path goes up from the landing. z 30 to 32 is
# the landing, cut out of the hill as far as its walls go.
WEST = """
    8888887777
    8888877777
    8878877777
    7778877777
    7768875556
    6667755556
    6666655555
    6666655555
    5446655555
    5446655455
    4455554444
    4444444444
    4334433333
    3334433333
    3334433333
    3333322222
    2333222222
    2211112222
    1111111111
    1111111100
    1000000000""".split()                   # x 0 to 9
EAST = """
    77777777888
    77777777888
    77777767778
    67777757777
    66777555777
    66555555667
    65555555666
    55555555556
    55555555556
    55455554555
    44444444445
    44444444444
    33333444444
    33333333344
    33333333333
    22333333333
    22223333322
    22221112222
    22211111111
    12211111111
    11100000001""".split()                  # x 17 to 27
# The path up behind the trees on the east: which columns of each row. It leaves the landing at its end and comes out beside the storehouse. Not from the gate:
# steps there would be a second flight right beside the one everything looks at.
PATH = {**{z: (25, 26) for z in range(16, 29)}, 29: (24, 25, 26), 30: (24, 25), 31: (22, 23, 24, 25), 32: (17, 18, 19, 20, 21, 22)}


def ground_at(b: Wild, x: int, z: int, mirror: bool = False) -> int:
    """The y of the ground beside the steps; ``mirror``: its two sides changed, but for the steps."""
    if z <= 17:
        return 9
    if z > 38 or 11 <= x <= 15:
        return 0 if z > 38 else 3 if 30 <= z <= 32 else max(0, int(flight(z)) - 1)
    if mirror:
        x = b.w - 1 - x
    return int(WEST[z - 18][min(x, 9)] if x < 14 else EAST[z - 18][max(x, 17) - 17])


def hillside(b: Wild, other: float | None) -> None:
    """What the ledges are held by: stone laid dry where people cut the landing out of the hill and filled it up before, rock where it is steep, roots
    where a tree stands over an edge; and the path in the east, with steps of stone set into it."""
    for x in (5, 6, 7, 8, 9, 17, 18, 19, 20, 21, 22):
        for z, h in ((29, 4), (32, 3)):
            if b.floor(x, z, 11) == h == b.floor(x, z + 1, 11) + 1 and (b.free(x, h + 1, z) or b.get(x, h + 1, z)[0] == F + "stone_rubble"):
                b.set(x, h, z, "dry_stone_wall")
    b.crags([(x, z) for x in range(b.w) for z in range(18, 39) if not 10 <= x <= 16], 11, but=(F + "dry_stone_wall", F + "flagstone_path"))
    with b.flipped(other):
        way = [(x, z) for z, row in PATH.items() for x in row]
        for x in PATH[17]:                      # through the wall
            b.set(x, 9, 17, AIR)
            b.set(x, 8, 17, "town_soil")
        for x, z in way:
            if b.get(x, b.floor(x, z, 11), z)[0] not in (F + "dry_stone_wall", F + "flagstone_path"):      # on the landing one walks on what is there
                b.lay(x, z, "town_soil", 11)
        b.climb(way, "shrine_stone_stairs", 11)     # as the lead has them: old ones from the flights, dark and mossy
        b.smooth((14, 4, 31), (25, 10, 16), way + [(x, z) for x in range(10, 19) for z in (30, 31, 32)])
    b.smooth((13, 1, 43), (13, 10, 13), [(x, z) for x in range(11, 16) for z in range(b.d)])


def roots(b: Wild, other: float | None) -> None:
    """Where one of the old trees stands over an edge its roots go over it."""
    with b.flipped(other):
        for x, z, facing, run in ((8, 21, "north", "straight"), (6, 20, "east", "straight"), (7, 27, "north", "tip"), (22, 20, "west", "straight"), (23, 20, "west", "tip"),
                                  (22, 28, "north", "tip"), (20, 27, "east", "straight"), (19, 27, "east", "tip")):
            y = b.floor(x, z, 11) + 1
            assert b.free(x, y, z), f"a root at {(x, y, z)}: {b.get(x, y, z)[0]} is there"
            b.set(x, y, z, "tree_root", {"facing": facing, "run": run})


# ---------------------------------------------------------------- what the parts are of

def roof(b: Wild, x0: int, x1: int, z0: int, z1: int, y: int, courses: int, hipped: int, gone=()) -> None:
    """A roof of bark over the box, eaves at y, its ridge from west to east: the lowest course, stairs upside down, climbs half as steeply
    as the others, which makes the curve, and has the rafters under it. Slabs are its ridge and nothing else (kits/shrine.py). The first
    ``hipped`` courses go round all four sides; above them the gables stand, a block back under the roof's edge. ``gone``: columns that fell in."""
    def put(x, y, z, name, **props):
        if (x, z) not in gone:
            b.set(x, y, z, name, props)
    mid = (z0 + z1) // 2
    for k in range(courses):
        a, c, w, e = z0 + k, z1 - k, x0 + min(k, hipped), x1 - min(k, hipped)
        if a >= c:
            break
        for x in range(w, e + 1):
            for z, way in ((a, "south"), (c, "north")):
                put(x, y + k, z, "bark_roof_stairs", facing=way, half="bottom" if k else "top")
        if k <= hipped:
            for z in range(a + 1, c):
                for x, way in ((w, "east"), (e, "west")):
                    put(x, y + k, z, "bark_roof_stairs", facing=way, half="bottom" if k else "top")
    for x in range(x0 + min(courses, hipped), x1 - min(courses, hipped) + 1):
        put(x, y + courses, mid, "bark_roof_slab", type="bottom")


def hall(b: Wild, broken: bool) -> None:
    """Three rows of posts and boards under a roof half as high again as they are: eaves a block and more over the veranda, hipped below,
    gabled above, a small gable over the steps."""
    f, e = FLOOR, EAVES
    # What it stands on: a course of dressed stone under the walls, posts under the veranda, dark between them.
    b.fill(8, f - 1, 1, 18, f - 1, 10, AIR)
    b.fill(9, f - 1, 2, 17, f - 1, 8, "shrine_stone")
    for x in (8, 11, 15, 18):
        for z in (1, 4, 7, 10):
            if x in (8, 18) or z in (1, 10):
                b.set(x, f - 1, z, "heavy_timber[axis=y]")
    # The floor is boards, thin and dark, on their posts, with shadow under them; whole only under the walls and within.
    b.fill(8, f, 1, 18, f, 10, "town_wood_slab[type=top]")
    b.fill(9, f, 2, 17, f, 8, "town_wood_slab[type=double]")
    b.fill(8, f + 1, 1, 18, e + 1, 10, AIR)
    # Steps: a course on the ground, one before the veranda.
    for x in (12, 13, 14):
        b.set(x, f - 1, 10, "shrine_stone")
        b.set(x, f - 1, 11, "shrine_stone_stairs", {"facing": "north", "half": "bottom"})
        b.set(x, f, 10, "shrine_stone_stairs", {"facing": "north", "half": "bottom"})
    # The box and the candles stand before two of them: one goes up on the left.
    b.trim |= {(13, f - b.low, 10), (14, f - b.low, 10)}
    b.set(11, f - 1, 11, "shrine_stone_slab[type=bottom]")
    b.set(15, f - 1, 11, "shrine_stone_slab[type=bottom]")
    # Walls: boards at the sides and behind, a front of posts and lattice.
    for y in range(f + 1, e + 1):
        for x in range(9, 18):
            b.set(x, y, 2, "town_wood_siding")
        for z in range(3, 9):
            b.set(9, y, z, "town_wood_siding")
            b.set(17, y, z, "town_wood_siding")
        for x in range(10, 17):
            if y >= e:
                b.set(x, y, 8, "town_wood_siding")
            elif x in (11, 15):
                b.set(x, y, 8, "heavy_timber[axis=y]")
            elif x in (10, 16) and y == f + 1:
                b.set(x, y, 8, "town_wood_siding")
            elif x in (10, 14, 16) or y == e - 1:   # the right leaf of the door is shut
                b.set(x, y, 8, "lattice_panel", {"facing": "south", "condition": "broken" if (x, y) == (16, f + 2) else "whole"})
    for y in (f + 2, f + 3):
        for x, z, way in ((17, 5, "east"), (17, 6, "east"), (9, 7, "west")):
            b.set(x, y, z, "lattice_panel", {"facing": way, "condition": "broken" if (x, y, z) == (9, f + 3, 7) else "whole"})
    # The walls go on up behind the eaves to the slope, or one would see in between.
    for x in range(9, 18):
        for z in (2, 8) if x not in (9, 17) else range(2, 9):
            b.set(x, e + 1, z, "town_wood_siding")
    # What carries the eaves: a beam round it, and the porch's two posts.
    for x in (8, 18):
        for z in range(1, 11):
            b.set(x, e, z, "heavy_timber[axis=z]")
    for x in range(9, 18):
        b.set(x, e, 10, "heavy_timber[axis=x]")
    for x in (11, 15):
        for y in range(f + 1, e):
            b.set(x, y, 10, "heavy_timber[axis=y]")
        b.set(x, e, 9, "heavy_timber[axis=z]")
    # A ceiling of boards over the room.
    b.fill(10, e, 3, 16, e, 7, "town_wood_slab[type=top]")
    # Boards kicked in on the west side: the other way in. Three high, for right behind it one steps up on to bedding.
    b.fill(9, f + 1, 5, 9, f + 3, 5, AIR)
    b.set(8, f + 1, 6, "wood_debris[facing=west]")
    # One corner came down, the one the picture shows; its beam still sticks out.
    gone = {(x, z) for x in range(17, 21) for z in range(7, 12) if (x - 16) + (z - 6) >= 5} if broken else set()
    roof(b, 6, 20, 0, 10, e, 5, 2, gone)
    # Gables: boards, with a lattice in the middle, a block back under the edge.
    for x, way in ((9, "west"), (17, "east")):
        for y, zs in ((e + 2, range(3, 8)), (e + 3, range(4, 7))):
            for z in zs:
                if b.free(x, y, z):
                    b.set(x, y, z, "town_wood_siding")
        b.set(x, e + 3, 5, "lattice_panel", {"facing": way, "condition": "whole"})
    # The small gable on the front slope, over the steps.
    for z in (8, 7):
        for x, y, way in ((11, e + 2, "east"), (12, e + 3, "east"), (14, e + 3, "west"), (15, e + 2, "west")):
            if b.free(x, y, z) or z == 8:
                b.set(x, y, z, "bark_roof_stairs", {"facing": way, "half": "bottom"})
        b.set(MIDDLE, e + 4, z, "bark_roof_slab[type=bottom]")
    b.set(MIDDLE, e + 3, 8, "lattice_panel[facing=south,condition=whole]")
    for x in (12, 13, 14):
        b.set(x, e + 2, 8, "town_wood_siding")
    if broken:
        for x, y, z, name in ((17, f + 1, 9, "roof_debris"), (18, f + 1, 10, "roof_debris"), (18, f + 1, 8, "wood_debris"), (19, 10, 10, "roof_debris"), (19, 10, 11, "wood_debris"), (18, 10, 11, "roof_debris")):
            b.set(x, y, z, name, {"facing": HORIZONTAL[(x + z) % 4]})


# What they had with them, where it lies in each dressing: (x, z, what, the side it faces).
LEFT = [
    [(11, 7, "bowl", "north"), (12, 6, "flask", "west"), (14, 6, "notebook", "south"), (16, 6, "doll", "west"), (10, 6, "blanket", "east"), (12, 3, "photograph", "south"), (15, 7, "lantern", "north"), (15, 3, "rucksack", "south")],
    [(11, 7, "lantern", "east"), (12, 7, "bowl", "west"), (14, 7, "notebook", "north"), (10, 6, "doll", "north"), (16, 6, "blanket", "west"), (11, 3, "rucksack", "south"), (12, 3, "photograph", "south"), (15, 6, "flask", "east")],
    [(12, 6, "bowl", "east"), (11, 6, "bowl", "south"), (14, 7, "flask", "south"), (12, 3, "photograph", "south"), (16, 6, "lantern", "west"), (10, 6, "notebook", "west"), (11, 3, "sun_hat", "south"), (15, 3, "bedding", "south")],
]


def inside(b: Wild, n: int) -> None:
    """Bedding for six side by side, its pillows to the god; what they were given to eat; what they had with them. The second is the first in a mirror."""
    y = FLOOR + 1
    with b.flipped(MIDDLE if n == 1 else None):
        for x in (10, 11, 12, 14, 15, 16):
            b.thing("futon", x, y, 4, "south")
        b.fill(12, y, 3, 13, y, 3, "town_wood_slab[type=double]")
        b.set(13, y + 1, 3, "offering_set[facing=south,kind=flowers]")
        b.find(14, 3, y, "commercial_safe", "safe", 20, "south", "the shrine's own chest, beside the altar")
        b.find(10, 3, y, "tansu", "locker", 20, "south")
        b.find(16, 7, y, "loot_container[look=suitcase]", "suitcase", 20, "west")
        b.find(10, 7, y, "cardboard_boxes", "junk", 20, "east", "food they were given")
        for x, z, what, facing in LEFT[n]:
            up = y + (what == "photograph" and z == 3)      # that stands on the altar
            assert b.free(x, up, z), f"{what} at {(x, up, z)}: {b.get(x, up, z)[0]} is there"
            b.set(x, up, z, "left_behind", {"facing": facing, "thing": what})
    # In the middle, before the door; one goes past it on the left, into the open leaf.
    b.find(13, 9, y, "offering_box", "junk", 15, "south", "under the bell rope, the candles beside it")
    b.candle(14, y, 9, 4, .25)
    b.set(16, y, 9, "leaf_litter[facing=north]")
    b.set(9, y, 9, "leaf_litter[facing=east]")


def storehouse(b: Wild) -> None:
    """Boards on a course of field stones: poles, drums and lanterns of the festival."""
    b.fill(22, 9, 2, 26, 9, 6, "dry_stone_wall")
    b.fill(23, 9, 3, 25, 9, 5, "town_wood_slab[type=double]")
    for y in range(10, 13):
        for x in range(22, 27):
            for z in range(2, 7):
                edge = x in (22, 26) or z in (2, 6)
                corner = x in (22, 26) and z in (2, 6)
                b.set(x, y, z, "town_wood_siding" if edge else AIR)
    b.set(22, 10, 4, AIR)
    b.set(22, 11, 4, AIR)
    b.set(21, 10, 5, "fallen_door", {"facing": "west"}) if b.free(21, 10, 5) else None
    b.set(24, 12, 6, "lattice_panel[facing=south,condition=whole]")
    b.set(24, 12, 2, "lattice_panel[facing=north,condition=broken]")
    # Its roof: the ridge from north to south.
    for z in range(1, 8):
        for x, y, way in ((21, 12, "east"), (22, 13, "east"), (23, 14, "east"), (25, 14, "west"), (26, 13, "west"), (27, 12, "west")):
            b.set(x, y, z, "bark_roof_stairs", {"facing": way, "half": "top" if y == 12 else "bottom"})
        b.set(24, 15, z, "bark_roof_slab[type=bottom]")
    for z in (2, 6):
        for x in (23, 24, 25):
            b.set(x, 13, z, "town_wood_siding")
        b.set(24, 14, z, "town_wood_siding")
    b.find(25, 3, 10, "shipping_crate", "large_crate", 15, "west", "storehouse: poles, drums and lanterns of the festival")
    b.find(25, 5, 10, "cardboard_boxes", "junk", 15, "west", "storehouse: paper lanterns")
    b.set(23, 10, 3, "crate_stack")
    b.set(24, 10, 3, "paper_box_stack[facing=south]")
    # The one festival a year: its lanterns, still on the pole they were carried in with.
    for x in (23, 24, 25):
        b.set(x, 12, 3, "heavy_timber[axis=x]")
        b.set(x, 11, 3, "lantern_red[facing=south]")


def steps(b: Wild) -> None:
    """Both flights, half a block a row: a whole block, then a slab on the next. Curbs at their sides stand half a block over them."""
    def tread(x, z, t):
        for y in range(b.low, int(t)):
            b.set(x, y, z, "shrine_stone")
        if t != int(t):
            b.set(x, int(t), z, "shrine_stone_slab[type=bottom]")
        for y in range(int(t) + (t != int(t)), b.top + 1):
            if not b.free(x, y, z):
                break
            b.set(x, y, z, AIR)
    for z in range(18, 39):
        t = flight(z)
        if t is None:
            continue
        for x in range(11, 16):
            tread(x, z, t)
        for x in (10, 16):
            tread(x, z, t + (.5 if z > 18 else 0))      # the last lies level with the terrace
    # A root as thick as a leg comes over the curb from the cedar in the west and has lifted four steps of the upper flight out of line.
    for x in (11, 12, 13, 14):
        tread(x, 21, 9)
    for x in (10, 11, 12, 13):
        b.set(x, 9, 21, "tree_root[facing=east,run=straight]")
    b.set(14, 9, 21, "tree_root[facing=west,run=tip]")
    # One of the great cedar's has gone over the curb and down on to the lower ones.
    for z, x1 in ((35, 13),):
        tread(16, z, 3)
        b.set(x1, 3, z, "tree_root[facing=east,run=tip]")
        for x in range(x1 + 1, 20):
            b.set(x, 3, z, "tree_root", {"facing": "east", "run": "fork" if x == 17 else "straight"})


# The trunk, sawn into three lengths: where each begins, how high it lies, its pieces. The first is the foot of the tree, with the rope.
TRUNK = ((15, 9, ("roped", "sawn")), (24, 7, ("sawn",)), (29, 5, ("butt",)))


def felled(b: Wild) -> None:
    """The god's own cedar: the stump on the terrace, the trunk through the gap it tore in the wall and down the bank, the rope still round its foot, beside
    the stump on which it stood. They sawed on for a while: two more cuts, each length a little lower down; only the last still ends as it broke."""
    b.thing("great_stump", 3, 10, 11, "south")

    def level(x: int, z: int, h: int, stone: bool = False) -> None:
        for up in range(b.low, b.top + 1):
            there = b.get(x, up, z)[0]
            if up <= h and (there == AIR or up == h):
                b.set(x, up, z, UNDER if up < h else ROCK if stone else "moss_ground")      # thirty years: moss has gone over the earth it pushed up
            elif up > h and there in (TOP, UNDER, DEEP, F + "town_soil", F + "moss_ground", F + "dry_stone_wall"):
                b.set(x, up, z, AIR)
    for x in (3, 4):                                                # where it lay before it slid
        level(x, 14, 8)
    for x, z, h in ((2, 17, 8), (5, 17, 7), (5, 16, 8), (5, 18, 8), (2, 18, 8), (2, 19, 8), (5, 19, 7), (3, 23, 7), (4, 23, 7), (2, 28, 5), (5, 28, 5)):     # the wall gave way; earth it pushed up
        level(x, z, h)
    for first, y, kinds in TRUNK:
        for k, kind in enumerate(kinds):
            for z in range(first + 4 * k, first + 4 * k + 4):
                for x in (3, 4):
                    level(x, z, y - 1, (x + z) % 5 == 3)    # on the earth it pushed up before it; here and there a stone comes out at the side, never at an open end
            b.thing("great_log", 3, y, first + 4 * k, "north", over=True, hangs=k > 0, kind=kind)
    for x, z, size in ((2, 20, "large"), (5, 19, "large"), (6, 18, "medium"), (5, 21, "small"), (1, 19, "medium"), (6, 21, "small"), (5, 32, "medium")):     # stones of the wall
        b.set(x, b.floor(x, z, 12) + 1, z, "stone_rubble", {"size": size, "facing": HORIZONTAL[(x + z) % 4]})
    for x, z in ((4, 33), (2, 33)):         # at the end of the last length, or its bed is a box
        b.set(x, b.floor(x, z, 12) + 1, z, "fern", {"facing": HORIZONTAL[x % 4], "variant": x % 4})


def strips(b: Wild, other: float | None) -> None:
    """White cloth at breast height: this way up. One where one comes in, one where the way behind the trees leaves the landing, two further up."""
    assert b.tree(5, 1, 42, "cedar", 6, 6, own=61), "no room for the young tree"
    b.set(5, 2, 43, "white_strip[facing=south]")
    with b.flipped(other):
        for x, z in ((8, 27), (21, 28), (21, 21)):
            b.set(x, b.floor(x, z, 12) + 2, z, "white_strip[facing=south]")


def growth(b: Wild, n: int) -> None:
    """Thirty years: moss on what is level, fern in the corners, leaves where nobody sweeps."""
    way = {(b.w - 1 - x if n == 1 else x, z) for z, row in PATH.items() for x in row}
    clear = {(17, 37), (9, 31), (18, 30), (19, 30), (10, 15), (16, 15), (19, 41), (20, 42), (19, 43), (17, 42), (5, 42), (5, 43)}
    # Beside the foot of the trunk, which has the rope: one is to see it from the terrace. And before the rack of wishes, which one reads from the stump.
    clear |= {(27 - x if n == 1 else x, z) for x, z in [*((x, z) for x in (2, 5, 6) for z in range(14, 20)), *((x, z) for x in range(2, 8) for z in (8, 9))]}
    stone = {F + "shrine_stone", F + "dry_stone_wall", F + "flagstone_path"}
    for z in range(b.d):
        for x in range(b.w):
            try:
                y = b.floor(x, z, 11 if z > 11 else 9)
            except ValueError:
                continue
            under, luck = b.get(x, y, z)[0], b.roll(x, z)
            if not b.free(x, y + 1, z) or bumps(*b.get(x, y, z)[:2]) != WHOLE:
                continue
            clean = x == MIDDLE and 11 <= z <= 30     # somebody sweeps
            if clean or 8 <= x <= 18 and z <= 10 or (x, z) == (21, 12):
                continue
            beside = sum(1 for dx, _, dz in DIR_VEC.values() if b.inside(x + dx, z + dz) and collides(b, x + dx, y + 1, z + dz))
            if (x, z) in way:                       # trodden: nothing high on it, or one would not see it
                if luck < .3:
                    b.strew("leaf_litter" if luck < .2 else "moss_carpet_patch", x, z)
                continue
            if under in stone:
                # It lies to the very edge of what is swept, thin elsewhere.
                much = 1 if 11 <= x <= 15 and 12 <= z <= 30 else .75 if under == F + "dry_stone_wall" and z >= 17 else .3
                if luck < much:
                    b.strew("leaf_litter" if luck < .6 * much else "moss_carpet_patch", x, z)
                continue
            near = any((x + dx, z + dz) in clear for dx in (-1, 0, 1) for dz in (-1, 0, 1))
            if under == ROCK and luck < .75:        # bare stone is what is lightest on the hillside
                b.strew("fern" if luck < .12 and not near else "moss_carpet_patch", x, z)
                continue
            if near:
                luck, beside = .2 + luck * .16, 0   # low things only round the lanterns
            if beside and luck < .5 or luck < .13:
                b.strew("fern", x, z, variant=int(4 * b.roll(x, z, 2)))
            elif luck < .26:
                b.strew("leaf_litter", x, z)
            elif luck < .36:
                b.strew("moss_carpet_patch", x, z)
            elif luck < .40 and z > 17:
                b.strew("shrub", x, z)
            elif luck < .43:
                b.strew("twigs", x, z)
            elif luck < (.56 if z > 17 else .47):
                b.strew("weeds", x, z, variant=int(4 * b.roll(x, z, 3)))


def collides(b, x, y, z) -> bool:
    return bool(bumps(*b.get(x, y, z)[:2]))


def build(n: int) -> Wild:
    b = Wild(28, 44, 32, -1, dice=1207 + 31 * n)
    other = 13.5 if n == 1 else None      # stump and storehouse change sides

    high = lambda x, z: ground_at(b, x, z, n == 1)

    def top(x, z, y):
        moss = waves(b.dice ^ 7, x, z, 6)
        if z < 18:
            return "moss_ground" if moss > .46 else "town_soil"
        # Where it falls off it is moss that holds it and hangs over, or a stone comes out; bare earth here and there. Towards the sides it is the land's own.
        if any(b.inside(x + dx, z + dz) and high(x + dx, z + dz) < y for dx, _, dz in DIR_VEC.values()):
            stone = waves(b.dice ^ 33, x, z, 4)
            return ROCK if stone > .72 and 1 <= x <= b.w - 2 else "town_soil" if stone < .14 else "moss_ground"
        return TOP if min(x, b.w - 1 - x) < 2 + 2 * b.roll(x, z, 6) else "moss_ground" if moss > .5 else "town_soil"

    b.ground(high, top=top)
    # The terrace, and the wall that holds it.
    for x in range(28):
        for y in range(6, 10):
            if y > high(x, 18) - 2:
                b.set(x, y, 17, "dry_stone_wall")
    # The way: flagstones before and under the gate, on the landing, over the terrace.
    for z in [*range(39, 44), 30, 31, 32]:
        for x in range(9, 18):
            if 10 <= x <= 16 or b.roll(x, z) < .55:
                b.lay(x, z, "flagstone_path")
    for z in range(12, 18):
        for x in range(11, 16):
            if 12 <= x <= 14 or b.roll(x, z) < .6 or z == 17:
                b.lay(x, z, "flagstone_path")
    for x in range(11, 16):
        b.set(x, 9, 17, "shrine_stone")
    for z in range(12, 17):
        b.set(MIDDLE, 9, z, "shrine_stone")     # the one line somebody sweeps
    steps(b)
    with b.flipped(other):
        felled(b)
    hillside(b, other)

    hall(b, n == 2)
    with b.flipped(other):
        storehouse(b)
    inside(b, n)

    # Gate and stones
    b.thing("torii", 10, 1, 40, "south", make="red")
    for x, z, y, facing, whole in ((10, 15, 10, "south", True), (16, 15, 10, "south", n != 2), (17, 37, 2, "south", True), (9, 31, 4, "east", n != 1)):
        y = b.floor(x, z, 12) + 1
        b.thing("stone_lantern", x, y, z, facing, over=not b.free(x, y, z), condition="whole" if whole else "broken")
    with b.flipped(None):
        b.thing("stone_lantern", 18, b.floor(18, 30, 12) + 1, 30, "south", over=True, condition="broken")
        y = b.floor(20, 30, 12) + 1
        b.thing("stone_lantern_fallen", 19, y, 30, "south", over=True)

    # The two great cedars of the image
    b.great(3, 1, 37, bodies=3, crown=9, own=1, facing="south", bare=12, before=("south", "east"))
    b.great(22, 1, 37, bodies=3, crown=9, own=2, facing="east", bare=12, before=("south", "west"))

    # In front, near the eye: a tree that fell since, and what the frost broke off the lowest curb
    b.thing("great_log", 23, 1, 42, "east", over=True, kind="mossy")
    b.thing("stone_lantern_fallen", 19, 1, 41, "west", over=True)
    for x, z, size in ((8, 39, "large"), (7, 40, "medium"), (18, 40, "medium"), (8, 41, "small"), (17, 39, "small")):
        b.set(x, 1, z, "stone_rubble", {"size": size, "facing": HORIZONTAL[(x + z) % 4]})
    b.thing("boulder", 5, b.floor(6, 34, 12) + 1, 33, "south", over=True, make="mossy")

    # Four drums in a square: every night a fire in each
    with b.flipped(None):
        for x, z in ((8, 15), (18, 15), (7, 12), (19, 12)):
            if n == 1 and x == 19:
                x = 20
            b.lay(x, z, "burnt_soil", 12)
            for dx, dz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                # Not beside the stump, whose roots lie as flat as it does.
                if b.roll(x + dx, z + dz) < .6 and b.get(x + dx, 9, z + dz)[0] in (F + "town_soil", F + "moss_ground") and not any("great_stump" in b.get(x + dx + i, 10, z + dz)[0] for i in (-1, 1)):
                    b.lay(x + dx, z + dz, "burnt_soil", 12)
            y = b.floor(x, z, 12) + 1
            b.set(x, y, z, "burnt_drum", {"facing": HORIZONTAL[int(4 * b.roll(x, z, 1))]})
            out = 1 if x > MIDDLE else -1
            # Where it was tipped out one can see it still at one of them; rain and moss have had the rest.
            for name, dx, dz in (("ash_cover" if x == 7 else "ash_scorch_decal", out, 0), ("ash_scorch_decal", 0, 1), ("ash_scorch_decal", 0, -1)):
                b.strew(name, x + dx, z + dz, 12)
    with b.flipped(other):
        b.thing("ema_rack", 4, 10, 7, "south")
        b.marker(6, 9, 10, (1, 2), .2)
        # Chips of the two days' work
        for x, z in ((6, 12), (6, 14), (5, 14), (6, 11), (2, 12)):
            b.strew("twigs", x, z, 12)

    b.find(11, 42, 1, "trash_bags", "sack", 10, "south", "at the foot: too heavy to carry up")
    # Six pairs at the lowest step, toes outward, as six people came: in no order
    for x, thing in ((10, "work_boots"), (11, "sandals"), (12, "trainers"), (14, "work_boots"), (15, "trainers"), (16, "sandals")):
        b.set(x, 10, 12, "left_behind", {"facing": "south", "thing": thing})

    # Trees two thick, then young ones
    with b.flipped(other):
        for k, (x, z, high) in enumerate(((7, 25, 17), (21, 26, 18), (20, 19, 16), (7, 19, 16))):
            b.pillar(x, z, b.floor(x, z, 12) + 1, high, own=20 + k)
        for k, (x, z) in enumerate(((3, 2), (23, 11), (25, 9), (21, 22), (8, 32), (23, 30), (6, 31))):
            if n == 1 and x == 8:
                continue        # on the other side it would stand before the hall
            assert b.tree(x, b.floor(x, z, 12) + 1, z, "cedar", 9, 17, own=40 + k), f"no room for the tree at {(x, z)}"
    b.earthed()
    strips(b, other)
    roots(b, other)
    growth(b, n)

    return b


# More looks at it, for whoever builds (--look; not images of the place).
MORE = {
    "air": {"yaw": -35, "pitch": 32, "cut": [[-3, -3, -3], [31, 40, 47]]},
    "front": {"eye": (13.5, 12.6, 24), "look": (13, 14, 6), "fov": 75},
    "steps": {"eye": (13.5, 5.6, 34), "look": (13, 11, 14), "fov": 75},
    "terrace": {"eye": (24, 12, 16), "look": (8, 11, 6), "fov": 80},
    "west": {"eye": (1.5, 12, 8), "look": (12, 13, 5), "fov": 80},
    "bank": {"eye": (9.5, 6.6, 32.5), "look": (4, 8, 18), "fov": 80},
    "hall_door": {"eye": (13.5, 13.6, 8.6), "look": (12.5, 12, 3), "fov": 90},
    "hall_corner": {"eye": (16.6, 14, 7.6), "look": (10, 12, 3), "fov": 95},
    "gate_up": {"eye": (13.5, 2.6, 46), "look": (13, 8, 20), "fov": 75},
    "eaves": {"eye": (5.5, 11.6, 12.5), "look": (9, 16, 7), "fov": 70},
    "eaves_back": {"eye": (4, 11.6, 0.5), "look": (10, 16, 3), "fov": 70},
    "trunk": {"eye": (7.4, 11.6, 15.2), "look": (3.4, 8.6, 17.6), "fov": 75},
    "trunk_top": {"eye": (7.5, 11.6, 16.5), "look": (4, 8, 20), "fov": 75},
    "trunk_west": {"eye": (0.6, 10, 26), "look": (4, 8, 19), "fov": 80},
    "store": {"eye": (19.5, 12.6, 12), "look": (24, 13, 5), "fov": 70},
    "front_near": {"eye": (15.5, 11.6, 16.5), "look": (12.5, 14, 8), "fov": 75},
    "stump": {"eye": (8.5, 11.6, 9.5), "look": (3, 9.5, 14), "fov": 75},
    "store_in": {"eye": (22.6, 11.7, 4.6), "look": (25.5, 10.8, 4), "fov": 95},
    "path": {"eye": (19.5, 4.2, 39), "look": (23, 6, 26), "fov": 75},
    "wall": {"eye": (20.5, 9, 24), "look": (22, 9, 16), "fov": 75},
    "corner": {"eye": (21.5, 11.6, 14.5), "look": (17, 15, 8), "fov": 80},
    "down": {"eye": (13.5, 11.6, 17), "look": (13, 3, 44), "fov": 80},
}
