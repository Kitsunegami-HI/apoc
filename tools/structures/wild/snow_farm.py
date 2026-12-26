"""A dairy farm by the road, on the snow plains. 48 x 48, level; the plan's coordinates: the road runs along the south, from west to east.

Was: one family, twelve cows, each with her name on a board over her place; a barn, a silo of brick, a room for the milk, and at the gate a stand where the lorry took the cans.
What happened: that winter the lorry did not come any more. Two full cans still wait on the stand. He opened the bars, hung each halter on its nail and left the barn door wide, so that they could go; then he cut
open his hay and laid it out over the yard as far as the gate, for those who might come back. Eleven halters hang in the barn. The twelfth cow was old and would not leave: he moved in beside her, with a stove.
One day those two went as well. Her halter hangs at the gate, where he took it off her.
How long ago: the north end of the barn has come down under the snow, the dome of the silo has lost its sheets, the tractor is snowed in where it stood.

Dressings: 0 as told. 1 mirrored, the dome still whole. 2 the wind has shut the doors but for a gap, and more of the north end lies open: one climbs in over the snow.
"""
from __future__ import annotations

from .house_kit import course
from .wild_kit import *

PLACE = {
    "size": "middle",
    "weights": {"#apoc_land:snow_field": 5, "#apoc_land:snow_wood": 1},
    "site": {"type": "level", "slope": 5},
    "parts": [{}],
    "lead": [{"way": "apoc_land:snow_road", "from": [0, 42], "side": "west", "straight": 8, "turn": "west", "long": [40, 72], "beside": "apoc_land:road_poles"},
             {"way": "apoc_land:snow_road", "from": [47, 42], "side": "east", "straight": 8, "turn": "east", "long": [40, 72], "beside": "apoc_land:road_poles"}],
    "quiet": True,
}
SHOTS = {"road": {"eye": (3, 2.6, 42.5), "look": (30, 5, 26), "wide": 30, "fov": 72},
         "gate": {"eye": (32, 2.6, 45), "look": (26.5, 4.5, 22), "fov": 78},
         "aisle": {"eye": (29, 2.6, 30.5), "look": (29, 2.2, 10), "fov": 80},
         "hers": {"eye": (29.2, 2.6, 25.4), "look": (33.6, 1.2, 28.6), "fov": 80},
         "loft": {"eye": (29, 6.7, 29), "look": (29, 6.4, 8), "fov": 80},
         "silo": {"eye": (4, 2.6, 34), "look": (13, 9, 24), "fov": 80},
         "back": {"eye": (43, 2.6, 5), "look": (28, 5, 14), "fov": 75},
         "milk": {"eye": (20.6, 2.6, 28.4), "look": (18.5, 1.6, 22), "fov": 85},
         "stand": {"eye": (33, 2.6, 41), "look": (34, 1.6, 36), "fov": 70}}
WAY_IN = [(1, 1, 42), (46, 1, 42)]
DRESSINGS = 3
LOOK = "snow_field"
LEAD = [[(x, 42) for x in range(-24, 0)], [(x, 42) for x in range(48, 72)]]
ABOUT = {0: None, 1: 23.5, 2: None}

W, D, LOW, TOP_ = 48, 48, -3, 22
ROAD = 42                                                               # the row of its middle
FENCE = 36
X0, X1, Z0, Z1 = 22, 35, 7, 30                                          # the barn, with its walls
AISLE = range(27, 31)
STALLS = [(side, z) for z in range(15, 26, 2) for side in ("west", "east")]           # twelve, each two along the aisle; the last is hers
NAMES = ("hana", "momo", "yuki", "sakura", "koko", "chiyo", "fuku", "maru", "tsuki", "aki", "mimi", "granny")
SILO = (12, 25)                                                         # its middle
RINGS = (1, 2, 3, 3, 3, 2, 1)                                           # how far it goes to each side in each of its seven rows
BRICK = 12                                                              # how many courses of blocks
SHED = (17, 22, 29)                                                     # its western wall, its northern, its southern; its fourth is the barn's


def fallen(n: int, x: int, z: int) -> bool:
    """Where the barn has come down: from the north, further on one side."""
    return z + (.32 if n != 2 else -.2) * (x - 28.5) + 1.6 * waves(3 + n, x, z, 3) < {0: 13.4, 1: 12.6, 2: 14.4}[n]


def shell(x: int) -> int:
    """How high the roof of the barn lies over that column: three courses at 45 degrees, then four at half that."""
    i = min(x - X0, X1 - x)
    return 6 + i if i < 3 else 9 + (i - 3) // 2


def road(b: Wild) -> None:
    for x in range(W):
        for z in range(ROAD - 5, D):
            off, blown = abs(z - ROAD), waves(31, x, z, 6)
            if off <= 3 and x in (0, W - 1):                            # blown across it where it leaves, for the land may lie a step lower there
                b.set(x, 0, z, "snow_ground")
            elif off <= 3:
                b.set(x, 0, z, "snowed_road" if off == 3 or off == 2 and blown > .3 or blown > .74 else "snowed_road_line[axis=x]" if off == 0 else "snowed_road_bare")
            elif not (z < ROAD and 26 <= x <= 31) and b.free(x, 1, z):
                b.set(x, 1, z, "snow_drift", {"layers": max(1, min(7, round((5.2 if off == 4 else 2.6) + 2.4 * waves(32, x, z, 4) - .8)))})
    for z, way, places in ((ROAD - 5, "south", (7, 20, 43)), (ROAD + 5, "north", (1, 14, 27, 40))):
        for x in places:
            for i in range(4):
                b.set(x, 1 + i, z, "snow_pole", {"facing": way, "part": i})


def wires(b: Wild) -> None:
    """Three poles of the line along the road; it is still up between two of them."""
    top = 8
    for x in (3, 19, 44):
        for y in range(1, top + 1):
            b.set(x, y, FENCE - 2, "telegraph_pole_arms" if y == top else "telegraph_pole", {"facing": "east"})
    for x in range(4, 19):
        b.set(x, top, FENCE - 2, "telegraph_wires[facing=east]")


def silo(b: Wild, n: int) -> None:
    cx, cz = SILO
    cells = {(cx + dx, cz - 3 + row) for row, half in enumerate(RINGS) for dx in range(-half, half + 1)}
    wall = {(x, z) for x, z in cells if any((x + dx, z + dz) not in cells for dx in (-1, 0, 1) for dz in (-1, 0, 1))}
    for x, z in cells:
        b.set(x, 0, z, "weathered_concrete")
        for y in range(1, BRICK + 1):
            b.set(x, y, z, "silo_brick" if (x, z) in wall else AIR)
    for y in (1, 2, 5, 9):                                              # hatches to the milk room's side, the lowest a way in: there the fodder came down
        b.set(cx + 3, y, cz, AIR)
    b.thing("silo_dome", cx - 3, BRICK + 1, cz - 3, "south", variant=0 if n == 1 else 1)
    for x, z in sorted(cells - wall):                                   # what is left of the fodder, and the snow that came in at the top
        far = abs(x - cx) + abs(z - cz)
        if n != 1 and far <= 1:
            b.set(x, 1, z, "snow_drift", {"layers": 5 - 2 * far})
        elif b.roll(x, z, 21) < .7:
            b.set(x, 1, z, "loose_hay")


def barn(b: Wild, n: int) -> None:
    gone = {(x, z) for x in range(X0 - 1, X1 + 2) for z in range(Z0 - 1, Z1 + 2) if fallen(n, x, z)}
    boards = lambda x, y, z: "barn_boards_gaps" if b.roll(7 * x + 3 * y, z + 5 * y, 22) < (.2 if z < 17 else .06) else "barn_boards"
    stump = lambda x, z: 1 + int(4.4 * waves(9 + n, x, z, 2))            # how high the wall still stands where the roof is down
    for x in range(X0, X1 + 1):
        for z in range(Z0, Z1 + 1):
            b.set(x, 0, z, "weathered_concrete")
            wall = x in (X0, X1) or z in (Z0, Z1)
            high = 5 if z not in (Z0, Z1) or not wall else shell(x) - 1  # a gable goes up to the roof
            for y in range(1, 6 if not wall else high + 1):
                b.set(x, y, z, boards(x, y, z) if wall and not ((x, z) in gone and y > stump(x, z)) else AIR)
    for z in range(Z0 - 1, Z1 + 2):
        for out, x0, way in ((-1, X0, "east"), (1, X1, "west")):
            if (x0 + out, z) not in gone and not (out < 0 and SHED[1] - 1 <= z <= SHED[2] + 1):
                b.set(x0 + out, 5, z, "roof_snow_stairs", {"facing": way, "half": "top"})
            for k in range(7):
                x = x0 - out * k
                if (x, z) in gone:
                    continue
                if k < 3:
                    b.set(x, 6 + k, z, "roof_snow_stairs", {"facing": way, "half": "bottom"})
                else:
                    course(b, x, 9, z, k - 3, way, "_".join(p for p in ("edge" if k == 6 else "", "gable" if z in (Z0, Z1) else "") if p))
    # A loft over the stalls; in the middle it is open, so that one throws the hay down
    for x in range(X0 + 1, X1):
        for z in range(Z0 + 1, Z1):
            if (x, z) not in gone and (x not in AISLE or z > 26) and not (z == Z1 - 1 and x <= 26):
                b.set(x, 4, z, "town_wood_slab[type=top]")
    for i, x in enumerate((26, 25, 24, 23)):                            # the stairs up to it, along the front
        b.set(x, 1 + i, Z1 - 1, "town_wood_stairs[facing=west,half=bottom]")
        if i:
            b.set(x, i, Z1 - 1, "town_wood_slab[type=double]")
    b.trim.add((b.x(23), 4 - LOW, Z1 - 1))                              # from its last step one turns to the loft
    b.smooth((28, 1, Z1 - 2), (24, 5, Z1 - 3))
    for z in (9, 12):                                                   # two beams that held
        for x in range(X0 + 1, X1):
            if all(b.get(s, 5, z)[0].endswith(("barn_boards", "gaps")) for s in (X0, X1)) and b.free(x, 5, z):
                b.set(x, 5, z, "heavy_timber[axis=x]")
    # Its front: a wide door in two leaves that hang outside, and over it the hatch the hay went up through
    for x in AISLE:
        for y in range(1, 5):
            b.set(x, y, Z1, AIR)
    for x, variant in ((24, 0), (31, 1)) if n != 2 else ((25, 1), (29, 0)):
        b.thing("barn_door", x, 1, Z1 + 1, "south", variant=variant)
    for x in (28, 29):
        for y in (6, 7):
            b.set(x, y, Z1, AIR)


def stalls(b: Wild, n: int) -> None:
    for i, (side, z) in enumerate(STALLS):
        x, way, inner, bay = (26, "east", 27, range(X0 + 1, 26)) if side == "west" else (31, "west", 30, range(32, X1))
        for k in (0, 1):
            b.set(x, 3, z + k, "town_wood_slab[type=double]")
            for u in bay:
                if b.free(u, 1, z + k) and b.roll(u, z + k, 23) < (1 if i == 11 else .45):
                    b.set(u, 1, z + k, "loose_hay")
        b.thing("cattle_stall", x, 1, z, way, bars="open")
        b.set(inner, 2, z, "cow_name", {"facing": way, "of": NAMES[i]})      # on the bars themselves
        if NAMES[i] != "granny":
            b.set(inner, 3, z + 1, "halter", {"facing": way})
    for x in (26, 31):                                                  # posts at both ends of each row
        for z in (14, 27):
            for y in range(1, 4):
                b.set(x, y, z, "heavy_timber[axis=y]")


def hers(b: Wild, n: int) -> None:
    """His corner before the door, an arm's length from the last of them."""
    b.thing("futon", 33, 1, 27, "east")
    b.set(32, 1, 29, "field_stove[facing=west,state=off]")
    b.set(33, 1, 29, "left_behind[facing=north,thing=lantern]")
    b.set(32, 1, 27, "left_behind[facing=west,thing=flask]")
    b.find(34, 29, 1, "tansu", "locker", 20, "north", "what he had carried over from the house")
    b.set(34, 2, 29, "left_behind[facing=north,thing=photograph]")
    b.find(32, 28, 1, "left_suitcase", "suitcase", 20, "west", "packed, and not taken along")
    b.set(24, 1, 27, "milk_can[facing=south,lies=standing]")
    b.set(23, 1, 27, "milk_can[facing=east,lies=lying]")
    # up in the loft: what hay there still is
    for x, z, wrap in ((23, 24, "open"), (33, 22, "open"), (33, 19, "white"), (23, 20, "black"), (33, 26, "open")):
        if all(b.free(x + dx, 5 + dy, z + dz) and not b.free(x + dx, 4, z + dz) for dx in (0, 1) for dy in (0, 1) for dz in (0, 1)):
            b.thing("hay_roll", x, 5, z, "south" if x < 28 else "north", wrap=wrap)
    b.find(30, 28, 5, "industrial_toolbox", "junk", 15, "north", "by the hatch")
    for x in range(X0 + 1, X1):
        for z in range(14, Z1):
            if b.free(x, 5, z) and b.get(x, 4, z)[0].endswith("wood_slab") and b.roll(x, z, 24) < .4:
                b.set(x, 5, z, "loose_hay")


def shed(b: Wild, n: int) -> None:
    """The room for the milk, between the silo and the barn, with a roof of its own that leans on the barn."""
    west, north, south = SHED
    for x in range(west, X0):
        for z in range(north, south + 1):
            b.set(x, 0, z, "weathered_concrete")
            roofed = 3 + (x - west + 1) // 2
            wall = x == west or z in (north, south)
            for y in range(1, roofed):
                b.set(x, y, z, "barn_boards" if wall else AIR)
    for z in range(north - 1, south + 2):
        for k in range(6):
            x = west - 1 + k
            course(b, x, 3, z, k, "east", "gable" if z in (north, south) and k else "")
    for y in (1, 2):
        b.set(west, y, SILO[1], AIR)                                    # to the silo
        b.set(X0, y, south - 1, AIR)                                    # to the barn
        b.set(19, y, south, AIR)                                        # and out
    b.set(20, 2, north, "window_ribbon[facing=north,condition=broken]")
    b.find(18, 23, 1, "chest_freezer", "sack", 15, "east", "the cooler for the milk")
    b.set(20, 1, 23, "scrub_sink[facing=south]")
    b.set(21, 1, 23, "milk_can[facing=south,lies=standing]")
    b.set(21, 1, 24, "milk_can[facing=west,lies=standing]")
    b.set(21, 1, 25, "milk_can[facing=west,lies=standing]")
    b.find(18, 27, 1, "cardboard_boxes", "junk", 10, "east", "in the milk room")


def yard(b: Wild, n: int) -> None:
    """Hay for whoever comes back, from the door to the gate; the rolls he did not get to, the tractor, the fence, and the stand by the road."""
    for z in range(Z1 + 1, ROAD - 4):
        for x in range(25, 33):
            near = abs(x - 28.5 - 1.2 * (waves(41, 0, z, 4) - .5))
            if b.free(x, 1, z) and b.roll(x, z, 25) < .95 - .28 * near - .05 * (z - Z1):
                b.set(x, 1, z, "loose_hay")
    b.thing("hay_roll", 23, 1, 33, "east", wrap="open")
    for i, (x, z) in enumerate((x, z) for x in (39, 42, 45) for z in range(9, 28, 3)):
        if not (x == 45 and z > 20) and b.roll(x, z, 26) < .9:
            b.thing("hay_roll", x, 1, z, "east", wrap="black" if b.roll(x, z, 27) < .3 else "white")
    b.thing("farm_tractor", 38, 1, 31, "south")
    for x in range(1, W - 1):                                           # the fence: a post every third block; the gate is out
        if 26 <= x <= 31 or x in (33, 34, 35, 36):
            continue
        b.set(x, 1, FENCE, "pasture_fence", {"facing": "south", "piece": "post" if x % 3 == 1 or x in (25, 32) else "wire"})
    for x in (33, 34, 35):                                              # where the lorry took the cans
        b.set(x, 1, FENCE, "barn_boards"), b.set(x, 2, FENCE, "barn_boards")
        b.set(x, 1, FENCE + 1, "town_wood_slab[type=double]")
        b.set(x, 3, FENCE, "town_wood_slab[type=bottom]")
    b.set(33, 2, FENCE + 1, "milk_can[facing=south,lies=standing]")
    b.set(34, 2, FENCE + 1, "milk_can[facing=west,lies=standing]")
    b.set(35, 2, FENCE + 1, "halter[facing=south]")                     # hers


def snow(b: Wild, n: int) -> None:
    """Heaps along the walls and over what has come down."""
    gone = {(x, z) for x in range(X0, X1 + 1) for z in range(Z0, Z1 + 1) if fallen(n, x, z)}
    for x, z in sorted(gone):
        if not b.free(x, 1, z):
            continue
        high = max(0, 2.3 * waves(50, x, z, 5) + 1.1 - .26 * max(0, z - 9))
        whole = int(high)
        for y in range(1, whole + 1):
            b.set(x, y, z, "snow_ground")
        left = int(8 * (high - whole))
        if b.free(x, whole + 1, z) and left:
            b.set(x, whole + 1, z, "snow_drift", {"layers": min(7, left)})
    for x in range(X0 - 3, X1 + 4):
        for z in range(Z0 - 3, Z1 + 4):
            off = max(X0 - x, x - X1, Z0 - z, z - Z1)
            if off < 1 or not b.free(x, 1, z) or z > Z1 and 25 <= x <= 32 or x < X0 and z >= SHED[1] - 1:
                continue
            layers = round((7.2 if z < Z0 else 5) - 2 * off + 3 * waves(51, x, z, 4))
            if layers > 0:
                b.set(x, 1, z, "snow_drift", {"layers": min(7, layers)})
    for x, z, what in ((25, 10, "roof_debris"), (31, 9, "roof_debris"), (29, 13, "wood_debris"), (33, 12, "wood_debris")):
        y = b.floor(x, z, 4)
        if b.free(x, y + 1, z) or b.get(x, y + 1, z)[0].endswith("snow_drift"):
            b.set(x, y + 1, z, what, {"facing": "north" if x < 28 else "west"})
    ice = lambda x, y, z, often, out: b.free(x, y, z) and b.roll(x + 7 * y, z, 13) < often and b.set(x, y, z, "icicles", {"facing": out, "size": ("large", "medium", "medium", "small", "small", "small", "small")[int(7 * b.roll(x + 5 * y, z, 14))]})
    for z in range(SHED[1] - 1, SHED[2] + 2):
        ice(SHED[0] - 1, 2, z, .5, "west")


def trees(b: Wild, n: int) -> None:
    """A row somebody planted against the wind, two of them gone; and what comes through the snow."""
    for x in range(3, W - 2, 6):
        if x not in (21, 39):
            b.tree(x, 1, 3, "cedar", 8, 13, leaf="snowy_leaves", own=x)
    for x in range(W):
        for z in range(ROAD - 5):
            if b.free(x, 1, z) and b.get(x, 0, z)[0] == TOP and not (24 <= x <= 33 and z > Z1) and (b.x(x), z) not in b.kept and b.roll(x, z, 15) < .05:
                b.strew("dry_grass" if b.roll(x, z, 16) < .7 else "dwarf_bamboo", x, z, 0)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=17 + 40 * n)
    with b.flipped(ABOUT[n]):
        b.ground(lambda x, z: 0, air=10)
        barn(b, n), shed(b, n), silo(b, n), stalls(b, n), hers(b, n), yard(b, n)
        b.marker(29, 20, 1, (1, 2), .35, 48)
        wires(b), snow(b, n), road(b), trees(b, n)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-3, -4, -3], [51, 24, 51]]},
    "one": {"yaw": 180, "pitch": 89, "cut": [[0, -3, 0], [47, 3, 47]]},
}
