"""音無館, an inn at a hot spring of its own, shut for the winter. 48 x 46, level; the plan's coordinates, south is where one comes from.

Was: three storeys of timber round one warm pool, a kitchen in the west, a bath house in the east, and in the season a guest in every room.
What happened: it was closed as every year when the snow came, the second storey is packed. Only one room was kept ready, the best, on the third: a guest had
telephoned that the snow would make him late. A lantern was put out for him on the gallery before its window. His suitcase stands in the snow twenty steps from the door, a glove beside it; the umbrella the wind took lies some way off in the snow.
How long ago: the roof has let itself down over the eastern room, and the snow that slid off the back lies up to the second storey.
The spring is as hot as ever.

Dressings: 0 as told. 1 mirrored: she went to look for him; the lantern stands in the snow a few steps from the suitcase, a cup stands in the window, the front door is open.
2 people came later and lived in the hall with a stove, and burned half its shoji; the room of the lantern they left alone, and set a cup of water before its door.
"""
from __future__ import annotations

from .house_kit import House, course, roof
from .wild_kit import *
from .wild_kit import dice, roll

MISSING = {
    "chests of drawers taken down for the winter": "cardboard_boxes and paper_box_stack",
}

PLACE = {
    "size": "middle",
    "weights": {"#apoc_land:snow_wood": 4, "#apoc_land:high_snow": 2, "#apoc_land:snow_field": 1},
    "site": {"type": "level", "slope": 8},
    "parts": [{}],
    "lead": [{"way": "apoc_land:snow_way", "from": [23, 45], "side": "south", "straight": 6, "turn": "east", "long": [32, 48], "beside": "apoc_land:snow_poles"}],
    "heralds": [{"piece": "apoc_land:pieces/umbrella_in_snow", "side": "south", "off": [24, 40]}],
    "quiet": True,
}
SHOTS = {"road": {"eye": (30, 2.6, 60), "look": (22, 7, 16), "wide": 30, "fov": 55},
         "yard": {"eye": (27, 2.6, 45), "look": (21, 7, 16), "fov": 70},
         "lantern": {"eye": (17.5, 11.6, 23.5), "look": (25.5, 1.4, 43.5), "fov": 60},
         "water": {"eye": (41, 2.6, 36), "look": (20, 9, 15), "fov": 70},
         "passage": {"eye": (13, 7.6, 13), "look": (31, 7, 13.2), "fov": 80},
         "best": {"eye": (15.5, 11.6, 14.6), "look": (15.5, 10.9, 24), "fov": 80},
         "back": {"eye": (34, 3.6, 0), "look": (26, 7, 9), "fov": 75}}
WAY_IN = [(23, 1, 45)]
DRESSINGS = 3
LOOK = "snow_wood"
LEAD = [[(23, z) for z in range(46, 70)]]

W, D, LOW, TOP_ = 48, 46, -4, 21
ABOUT = {0: None, 1: (W - 1) / 2, 2: None}

ONE = """
####w##w##w####w#w##w#
#cp<<<<.%T...a%t..xxg#
#..<<<<.%.....%.....p#
#:%%%%%.%%%:%%%%%:%%%#
#....................:
D....................:
#===--===%-----%%:%%%#
#,,,,,,,,%.....%B..zS#
#t,,,,ul,%.....R...l.#
#,lu,,,,,%.....R..u..#
#,u,,,,lu%.....R.....#
#,,,,,,,,%h___h%.....#
#,l,,,,,n%_____%B...c#
#,,,,,,,,%m___m%.....#
#WWWW:WWW#LD:DL#wwwww#"""
TWO = """
##w######w##w##w#W####
#..<<<<.%T...a%qq..qq#
#..<<<<.%.....%......#
#%.%%%%.%%%:%%%%%:%%%#
#....................W
#....................W
#==-===%==-===%==-===#
#,,,,,,%p,,,,,%,,,,,,#
#pp,,,,%pc,,,,%,,,,,,#
#pp,,,,%,,,,,,%,,,,,,#
#,,,,,,%,,lp,,%,,,,xx#
#,,,,,t%,,pp,,%,,,,,,#
W,,,,,,%,,,,,,%,,,,,,W
#......%......%......#
#WWWWWW#WWdWWW#WWWWWW#"""
THREE = """
##w##w###w##w##w##w###
#..0000.%T...a%t....p#
#..0000.%.....%......#
#%.%%%%.%%%:%%%%%:%%%#
#....................W
#....................W
#=====-=====-=%==-===#
#t,,,,,=,,,,,,%,,,,,,#
#,,qq,,=,,,,,,%,,,,,,#
#1,,,,,=,,,,,,%,,,,,,#
#,,,,,,-,,g,,,%,,,,,,#
#z,,,,,=,,,,,,%,,,,,,#
W,,,ulu=,,,,,t%,,,,,,W
#...2..%......%......#
#WWWGdW#WWWWWW#WWWWWW#"""
KITCHEN = """
##w##D####
#xx....kk#
#x.....s.#
#......f.D
#..xx..f.#
#..xx....#
#......F.#
wC.......#
wx..l.u..#
#....u..c#
##WWW#LL##"""
BATH = """
####ww####ww
#y..p.%a''a#
#m....%'''j#
:.....%''''#
:.....%''''#
#m....%''''#
#y....:''''#
#3....%''''#
#%%%%%%''''#
#ap...:''''#
#.....%''''#
#r....%''''#
######ww:ww#"""
# Where the roof has come down, through the ceiling of the eastern room.
HOLE = {(x, z) for x in range(26, 30) for z in range(14, 21) if abs(x - 27.6) + abs(z - 17.2) < 4.1}
HEAP = {2: 1, 3: 2, 4: 3, 5: 4, 6: 5, 7: 5}                              # rows behind the house: how high the snow lies that slid off, before the broken window


def heap(x: int, z: int) -> int:
    if z not in HEAP or not 13 <= x <= 32:
        return 0
    far = max(0, 27 - x) * .5 + max(0, x - 28) * .8                     # it ran out along the wall, further to the west
    if far:
        far += 2.4 * (waves(77, x, z, 3) - .4)
    return max(0, min(HEAP[z], round(HEAP[z] - far)))


def pool(b: Wild) -> tuple[set, set, set]:
    inside = {(x, z) for x in range(27, 45) for z in range(25, 38) if ((x - 36.5) / 6.3) ** 2 + ((z - 31.5) / 4.6) ** 2 + .35 * (waves(b.dice ^ 21, x, z, 3) - .5) < 1}
    round_ = lambda x, z: [(x + i, z + k) for i in (-1, 0, 1) for k in (-1, 0, 1)]
    deep = {at for at in inside if all(n in inside for n in round_(*at))}
    return inside, deep, {n for at in inside for n in round_(*at)} - inside


def ground(b: Wild) -> None:
    water, deep, rim = pool(b)

    def top(x, z, y):
        return "spring_stone" if (x, z) in water else "spring_rock" if (x, z) in rim else TOP
    b.ground(lambda x, z: -2 if (x, z) in deep else -1 if (x, z) in water else heap(x, z), top=top, under=2, air=TOP_)
    for x, z in water:
        for y in range(-1 if (x, z) in deep else 0, 1):
            b.set(x, y, z, WATER)
    for x, z in sorted(rim):
        b.set(x, -1, z, "spring_rock")
        if (z > 33 or x > 40 or x < 32) and not (z < 29 and 38 <= x <= 42) and b.roll(x, z, 7) < .5:
            b.set(x, 1, z, "spring_rock")


def main_house(b: Wild, n: int) -> None:
    h = House(b, 11, 8, fate=(4, 5, 1), seed=5)
    one = ONE
    if n == 1:
        one = one.replace("#WWWW:WWW#LD:DL#wwwww#", "#WWWW:WWW#Ld:dL#wwwww#")
    if n == 2:                                                          # half the shoji of the hall went into the stove
        one = one.replace("#===--===%-----%%:%%%#", "#=-=--=-=%-----%%:%%%#").replace("#,lu,,,,,%.....R..u..#", "#,lu,8,9,%.....R..u..#").replace("#t,,,,ul,%", "#t,,,,99,%")
    more = {"t": ("tansu", "locker", 15), "c": ("cardboard_boxes", "junk", 10), "h": ("shoe_rack", "junk", 10), "S": ("commercial_safe", "safe", 35, "the takings of the season"),
            "8": "field_stove[state=off]", "9": "left_behind[thing=bedding]"}
    h.storey(one, 1, base=True, more=more, turn={"m": "north", "R": "west", "B": "south", "l": "south", "9": "west", (1, 1): "south", "T": "south"})
    for x in (22, 23, 24):
        b.set(x, 1, 19, "town_wood_slab[type=bottom]")                  # up from the stone to the boards
    # Packed for the winter
    h.storey(TWO, 5, more={"q": "left_behind[thing=bedding]", "t": ("tansu", "locker", 15), "c": ("cardboard_boxes", "junk", 10)}, turn={"T": "south"}, glass={(17, 0): "broken", (21, 4): "whole", (21, 5): "whole"})
    # The third, and the room that was kept ready
    three = THREE.replace("2", "2" if n == 1 else ".")                  # her cup stands at the window; else the lantern before it, on the gallery
    if n == 1:                                                          # no hole there: what was cleared out of the best room
        three = three.replace("#1,,,,,=,,,,,,%,,,,,,#", "#1,,,,,=,,,,,,%,,,99x#")
    h.storey(three, 9, more={"1": "offering_set[kind=flowers]", "2": "offering_set[kind=cup]", "9": "left_behind[thing=bedding]", (1, 7): ("tansu", "locker", 30, "the best room"), (13, 12): ("tansu", "locker", 20), "t": ("tansu", "locker", 15)},
             turn={"2": "south", "1": "east", "T": "south", (4, 12): "east", (6, 12): "west"}, glass={(4, 14): "whole", (3, 14): "whole", (5, 14): "whole"})
    if n == 2:
        b.set(16, 10, 13, "offering_set[facing=north,kind=cup]")        # in the passage, before the room of the lantern
    for z in (9, 10):
        b.set(18, 10, z, "timber_rail[facing=east,make=wood]")
    # Its ceiling, and the wall's last row up to the roof
    gone = HOLE if n != 1 else set()
    for x in range(11, 33):
        for z in range(8, 23):
            if x in (11, 32) or z in (8, 22):
                b.set(x, 13, z, "inn_wall")
            elif (x, z) not in gone:
                b.set(x, 13, z, "town_wood_slab[type=top]")
    ridge = roof(b, 9, 34, 6, 24, 13, hip=4, gone=gone)
    assert ridge == 17, ridge
    for x in range(13, 31):                                             # boarded along the eaves, or one sees from the hole that the ceiling ends there
        course(b, x, 13, 9, 3, "south", "gable")
        course(b, x, 13, 21, 3, "north", "gable")
    for z in range(10, 21):
        course(b, 12, 13, z, 3, "east", "gable")
        course(b, 31, 13, z, 3, "west", "gable")
    for x, z in sorted(gone):
        if b.free(x, 10, z):
            b.set(x, 10, z, "snow_drift", {"layers": max(1, min(7, round(8 - 1.7 * (abs(x - 27.6) + abs(z - 17.2)) + b.roll(x, z, 11))))})
    if gone:
        b.set(28, 10, 20, "roof_debris[facing=north]")
        b.set(30, 10, 15, "wood_debris[facing=west]")


def galleries(b: Wild, n: int) -> None:
    """A gallery before each upper storey, a pent roof under it."""
    for y in (5, 9):
        gap = range(27, 29) if y == 5 else range(16, 19)
        for x in range(11, 33):
            b.set(x, y, 23, "town_wood_slab[type=top]")
            b.set(x, y + 1, 23, "timber_rail", {"facing": "north", "make": "broken" if x in gap else "wood"})
    # The lower one is two courses before the gallery, and turns the corner in the east; the upper one goes round both.
    for x in range(9, 34):
        course(b, x, 4, 25, 0, "north")
    for x in range(9, 33):
        course(b, x, 4, 24, 1, "north")
        if 11 <= x:
            b.set(x, 4, 23, "heavy_timber[axis=x]")
    course(b, 34, 4, 25, 0, "north", "outer_left")
    course(b, 33, 4, 24, 1, "north", "outer_left")
    for z in range(22, 25):                                             # as far as the bath house
        course(b, 34, 4, z, 0, "west")
    for z in range(22, 24):
        course(b, 33, 4, z, 1, "west")
    for k, (west, east, z) in enumerate(((9, 34, 24), (10, 33, 23))):
        for x in range(west + 1, east):
            if k == 0 or not 11 <= x <= 32:
                course(b, x, 8, z, k, "north")
        course(b, east, 8, z, k, "north", "outer_left")
        course(b, west, 8, z, k, "north", "outer_right")
        for side in range(8, z):
            if not 13 <= side <= 17:                                    # there the roof of the bath house runs up to the wall
                course(b, east, 8, side, k, "west")
            course(b, west, 8, side, k, "east")
    for x in range(11, 33):
        course(b, x, 8, 23, 1, "north")


def front(b: Wild, n: int) -> None:
    for x in range(12, 21):                                             # the verandah of the hall, two of its boards gone
        b.set(x, 1, 23, "halt_deck[facing=south]")
        if x not in (17, 18):
            b.set(x, 1, 24, "halt_deck[facing=south]")
    for x in (12, 16, 20):
        for y in (2, 3):
            b.set(x, y, 24, "heavy_timber[axis=y]")
    for x in range(20, 27):                                             # room for the porch
        for z in (23, 24, 25, 26):
            for y in range(1, 5):
                if z > 23 or 21 <= x <= 25:
                    b.set(x, y, z, AIR)
    for x in range(21, 26):
        for z in range(23, 28):
            b.set(x, 0, z, "valley_stone")
    b.thing("karahafu_porch", 21, 1, 24, "south", variant=0 if n != 2 else 1)
    for x in (21, 25):
        b.set(x, 3, 23, "heavy_timber[axis=z]")                          # from the wall to the porch
    for x in (22, 23, 24):                                              # up to the sill, and down from it
        b.set(x, 1, 23, "valley_stone_slab[type=bottom]")
        b.set(x, 1, 21, "valley_stone_slab[type=bottom]")
    b.thing("inn_sign", 22, 6, 24, "south", of="otonashi")              # before the rail of the gallery: over the porch its roof would hide it
    b.set(23, 3, 22, "noren[facing=south,text=1]")
    for z in (12, 13):                                                  # over both openings to the bath: one cloth
        b.set(32, 3, z, "noren[facing=west,text=3]")
    if n != 1:
        b.set(17, 10, 23, "left_behind[facing=south,thing=lantern]")    # on the gallery, where the rail is out


def kitchen(b: Wild, n: int) -> None:
    h = House(b, 2, 10, seed=8)
    h.storey(KITCHEN, 1, base=True, more={"F": ("home_fridge", "junk", 15), "C": ("chest_freezer", "junk", 10), "c": ("cardboard_boxes", "junk", 10)}, turn={"F": "west", "C": "east", "k": "south", "s": "west", "f": "west"})
    for x in range(3, 11):
        for z in range(11, 20):
            b.set(x, 5, z, "town_wood_slab[type=top]")
    for z in (10, 20):
        for x in range(2, 11):
            b.set(x, 5, z, "inn_wall")
    for z in range(11, 20):
        b.set(2, 5, z, "inn_wall")
    # Its ridge runs the other way, from the back to the yard; the last eave would lie in the wall of the house.
    roof(b, 0, 11, 8, 22, 5, gables=(10, 20), along="z", gone={(11, z) for z in range(8, 23)})


def bath(b: Wild, n: int) -> None:
    h = House(b, 32, 9, seed=3)
    h.storey(BATH, 1, base=True, more={"y": ("clothes_basket", "suitcase", 15), "r": ("washing_machine", "junk", 10), "3": "left_behind[thing=blanket]"},
             turn={"y": "east", "m": "north", "a": "west", (1, 9): "east", (7, 1): "east", "3": "east", "r": "east"})
    for z in range(10, 21):
        b.set(43, 2, z, "town_tile_white")
    for z, how in ((13, "whole"), (14, "whole"), (16, "broken"), (17, "whole")):
        for y in (2, 3):
            b.set(43, y, z, "window_frosted", {"facing": "east", "condition": how})
    for x in (40, 41, 42):                                              # beside it a strip of tiles from both doors to the garden
        for z in range(12, 19):
            for y in (2, 3):
                b.set(x, y, z, AIR)
            b.set(x, 0, z, "spring_stone")
            b.set(x, 1, z, WATER)
    for x in range(33, 43):
        for z in range(10, 21):
            b.set(x, 5, z, "town_wood_slab[type=top]")
    for z in range(9, 22):
        b.set(43, 5, z, "inn_wall")
    for x in range(33, 44):
        for z in (9, 21):
            b.set(x, 5, z, "inn_wall")
    roof(b, 33, 45, 7, 23, 5, gables=(43,))                             # a gable in the east; in the west it dies against the house


def garden(b: Wild, n: int) -> None:
    water, _, rim = pool(b)
    for x in (39, 40, 41):                                              # boards from the bath house to the water
        for z in range(22, 29):
            if (x, z) not in water:
                b.set(x, 0, z, "halt_deck[facing=south]")                 # its open side to the water
                b.kept.add((b.x(x), z))
    for x, z in ((43, 33), (32, 35), (38, 36)):
        if all(b.free(x + i, 1, z + k) and b.get(x + i, 0, z + k)[0] != WATER for i in (0, 1) for k in (0, 1)):
            b.thing("boulder", x, 1, z, "north", make="grey")
    b.find(42, 26, 1, "clothes_basket", "suitcase", 15, "south", "left by the water")
    b.set(38, 1, 26, "bath_bucket[facing=north]") if b.free(38, 1, 26) and b.get(38, 0, 26)[0] != WATER else None
    b.thing("stone_lantern", 30, 1, 26, "south", condition="whole")
    fence = lambda x, z, way, high, broken=False: [b.set(x, y, z, "bamboo_fence", {"facing": way, "condition": "broken" if broken and y == high else "whole"}) for y in range(1, high + 1)]
    for z in range(24, 39):
        if not 30 <= z <= 33:
            fence(29, z, "west", 1 if z in (29, 34) else 2, z in (29, 34))
    for x in range(30, 46):
        if x not in (31, 32):
            fence(x, 38, "south", 1 if x in (30, 33) else 2, x in (30, 33))
    for z in range(22, 38):
        fence(45, z, "east", 2)
    # His things in the snow; and in dressing 1 her lantern
    b.find(25, 43, 1, "left_suitcase", "suitcase", 25, "north", "twenty steps from the door")
    b.set(24, 1, 44, "left_behind[facing=west,thing=glove]")
    if n == 1:
        b.set(22, 1, 40, "left_behind[facing=south,thing=lantern]")


def snow(b: Wild, n: int) -> None:
    """Under every eave but at the doors, and ice along them; loose on what slid off the roof, and trodden thin before the porch: nothing grows through either."""
    water, _, rim = pool(b)
    for x in range(13, 33):
        for z in HEAP:
            if heap(x, z):
                b.set(x, heap(x, z) + 1, z, "snow_drift", {"layers": 1 + int(3 * waves(b.dice ^ 35, x, z, 3))})
    for z in range(28, D - 1):
        for x in range(18 + int(4 * waves(b.dice ^ 36, 0, z, 4)), 29):  # its edge runs in and out
            if b.free(x, 1, z) and b.get(x, 0, z)[0] == TOP and (x, z) not in water | rim:
                b.set(x, 1, z, "snow_drift[layers=1]")
    warm = {(x + i, z + k) for x, z in water | rim for i in range(-3, 4) for k in range(-3, 4)}
    eaves = [(x, z) for z in (25, 26) for x in range(9, 35) if not 20 <= x <= 26] + [(x, z) for x in (0, 1) for z in range(9, 22)] + [(x, z) for x in range(2, 11) for z in (21, 22) if x not in (7, 8)] \
        + [(x, z) for x in range(34, 45) for z in (6, 7) if x > 33] + [(x, z) for x in (44,) for z in range(8, 22)]
    for x, z in eaves:
        if (x, z) not in warm and b.free(x, 1, z) and b.floor(x, z, 1) == 0:
            b.set(x, 1, z, "snow_drift", {"layers": 2 + int(5 * waves(b.dice ^ 33, x, z, 3))})
    ice = lambda x, y, z, often, out="south": b.free(x, y, z) and b.roll(x + 7 * y, z, 13) < often and b.set(x, y, z, "icicles", {"facing": out, "size": ("large", "medium", "medium", "small", "small", "small", "small")[int(7 * b.roll(x + 5 * y, z, 14))]})
    for x in range(9, 35):
        ice(x, 12, 24, .75), ice(x, 12, 6, .6, "north")
        ice(x, 7, 24, .5)
        if not 20 <= x <= 26:
            ice(x, 3, 25, .5)
    for z in range(8, 23):
        ice(9, 12, z, .5, "west"), ice(34, 12, z, .5, "east"), ice(0, 4, z, .4, "west")
    for x in range(35, 46):
        ice(x, 4, 23, .5)


def trees(b: Wild, n: int) -> None:
    for x, z, low, high in ((4, 4, 8, 12), (12, 3, 7, 10), (5, 29, 8, 12), (10, 37, 7, 11), (41, 42, 7, 11)):
        b.tree(x, 1, z, "cedar", low, high, leaf="snowy_leaves")
    for x in range(1, W - 1):
        for z in range(24, D - 1):
            if b.free(x, 1, z) and b.get(x, 0, z)[0] == TOP and not 21 <= x <= 27 and (b.x(x), z) not in b.kept and b.roll(x, z, 15) < .05:
                b.strew("dwarf_bamboo" if b.roll(x, z, 16) < .6 else "dry_grass", x, z, 0)


def build(n: int) -> Wild:
    b = Wild(W, D, TOP_, LOW, dice=11 + 40 * n)
    with b.flipped(ABOUT[n]):
        ground(b)
        kitchen(b, n)
        bath(b, n)
        main_house(b, n)
        galleries(b, n)
        front(b, n)
        garden(b, n)
        if n == 2:
            b.marker(15, 18, 2, (1, 2), .6, 48)
        else:
            b.marker(28, 13, 6, (1, 1), .2, 48)
            b.marker(8, 17, 2, (1, 1), .2, 48)
        snow(b, n)
        trees(b, n)
    return b


MORE = {
    "air": {"yaw": 180 - 35, "pitch": 32, "cut": [[-3, -4, -3], [50, 24, 48]]},
    "one": {"yaw": 180, "pitch": 89, "cut": [[0, -3, 0], [47, 3, 45]]},
    "three": {"yaw": 180, "pitch": 89, "cut": [[0, 9, 0], [47, 12, 30]]},
}
