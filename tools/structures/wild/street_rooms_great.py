"""The rooms of the great inn 狐火楼 (E4), the last house of onsen_street to be lived in, and the corridor over the street.

Who came up from the houses below lived here in the end, 26 of them. They kept one hall warm to sleep in and one room to sit in, and put everything else in order: what they ate from is counted out in the
kitchen, the bags stand packed for the day the plough comes, somebody always sat in the lookout and watched the road. Then they went to bathe.

What one can count: 26 pairs of slippers in the entrance hall, turned round for whoever comes back in; 26 beds, made; 25 bowls in the kitchen, and the twenty-sixth by the chair in the lookout.

``furnish`` is called by onsen_street once its walls stand and before the snow. Cells are (u, v) in the frame of the house (street_kit.Plot): u from the left end of its front, v from its back wall, its front to
the south. Between the dressings differ: what lies in the corridor, and so what is missing in its place; how the chair in the lookout stands; the seats round the stove, the game, the bags; what lies
between two beds.
"""
from __future__ import annotations

from .street_kit import Front, Plot
from .wild_kit import *

FULL = 26                                                               # so many lived here
BOARD = "town_wood_slab[type=double]"                                   # a counter of thick boards; things stand on it
SHELF = "town_wood_slab[type=top]"                                      # a board half a block thick, its upper side a block over the floor


def left(thing: str) -> str:
    return f"left_behind[thing={thing}]"


def other(art: str, *swaps: tuple[str, str]) -> str:
    """The plan of another dressing: rows for rows."""
    for was, now in swaps:
        assert art.count(was) == 1 and len(was) == len(now), f"{was!r} is {art.count(was)} times in the plan"
        art = art.replace(was, now)
    return art


def put(h: Front, u: int, y: int, v: int, what: str, facing: str | None = "south") -> None:
    """One block where nothing is yet."""
    assert h.free(u, y, v), f"狐火楼: {what} at {(u, y, v)}: {h.get(u, y, v)[0]} is there"
    h.set(u, y, v, what, {} if facing is None else {"facing": facing})


# Letters beyond house_kit's: V a pallet, P a full one, Q a rack of clothes, M a workbench, e a can; the digits are small things and differ by storey.
HALL = """
##ww##ww##w#w#####ww###D##w##w##
#'j'jj''''a%T.<<<<..p%....VVVP.#
#'~~~~~~~~a%.j<<<<...%.........#
#'~~~~~~~~'%:%%%%%...%%%%:%%%%%#
#'~~~~~~~~':................Rp.#
#'~~~~~~~~'%................R1.#
D''''''''''%%%%%%:%%%%......R.S#
#%%%::%%%%%%Fkss..ffx%........B#
#.....%....:.........%.........#
#.....%....%.........%.........#
#..m..:....%.........%.........#
#..m..%...r%.........%.._____..#
#..aaa%jj.s%.........%________.#
#wwwww#wwww#WWWWWWWWW#WWLD:DLWW#"""


def ground(p: Plot, b: Wild, h: Front, n: int) -> None:
    """The entrance hall with its counter, the kitchen, the laundry, the room to undress in, the bath, a store at the back door."""
    y = p.floors[0] + 1
    p.furnish(b, 0, HALL, more={"V": "supply_pallet", "P": ("pallet_cargo", "large_crate", 25, "the last of four pallets"), "F": ("home_fridge", "sack", 20), "r": ("washing_machine", "sack", 20),
                                "S": ("commercial_safe", "safe", 40, "behind the counter"), "1": "folding_chair[mark=none]"},
              turn={"R": "west", "S": "west", "B": "west", "1": "west", "k": "south", "s": "south", (10, 12): "west", (10, 11): "west", "a": "west", (3, 12): "north", (4, 12): "north", (5, 12): "north", "m": "east"})
    # The hall: places for shoes along the wall, all empty; and slippers for everybody, turned round.
    for v in range(7, 12):
        for up in (0, 1):
            put(h, 22, y + up, v, SHELF, None)
    pairs = [(u, v) for v in (10, 9, 8, 7) for u in (23, 24, 25, 27, 28, 29, 30) if v > 7 or u < 29]
    assert len(pairs) == FULL
    for u, v in pairs:
        put(h, u, y, v, left("indoor_shoes"), "north")
    for u in (22, 23):                                                  # on the stone: a bench, and the one cupboard for shoes
        put(h, u, y - 1, 12, "mess_bench", "north")
    h.find(29, 12, y - 1, "shoe_rack", "sack", 20, "west", "by the front door")
    put(h, 28, y + 1, 5, left("notebook"), "east")
    put(h, 27, y + 2, 4, "bunker_wall_clock[state=off]")
    # The kitchen: what they ate from, washed and counted out.
    table, ledge = [(u, v) for v in (9, 10) for u in range(13, 19)], [(20, v) for v in range(8, 12)] + [(u, 12) for u in range(12, 21)]
    assert len(table + ledge) == FULL - 1
    for u, v in table + ledge:
        put(h, u, y, v, BOARD, None)
        put(h, u, y + 1, v, left("bowl"), ("south", "north")[v == 9])
    # Where one undressed: a shelf for the baskets.
    for v in range(8, 12):
        put(h, 1, y, v, SHELF, None)
    h.find(1, (9, 10, 8)[n], y + 1, "clothes_basket", "suitcase", 20, "east", "in the room before the bath")
    for u, v, what, way in ((22, 1, "work_boots", "south"), (22, 2, "glove", "east")):    # at the back door, which one took to the wood and the snow
        put(h, u, y, v, left(what), way)
    # Cloths over the ways to the bath, a door before the privy.
    put(h, 11, y + 1, 4, "noren[text=1]", "east")
    for u in (4, 5):
        put(h, u, y + 1, 7, "noren[text=1]", "south")
    for half, up in (("lower", 0), ("upper", 1)):
        put(h, 12, y + up, 3, f"shoji_door[half={half},hinge=left,open=false,powered=false]", "south")
    h.marker(16, 8, y, (1, 2), .4, 48)


SECOND = """
##w##w##w###w##w###w####w##w##w#
#.aaaag%...%..<<<<..p%p36.lu.QQ#
#j.....%...%..<<<<..x%.........#
#%%%:%%%%:%%..%%%%...%%%%%:%%%%#
#.....................mm.......#
#............................1.#
#===-==%==-===%===-===%..%==-==#
#,,,,,,%,,,,,,%3,u,u,x%..%,,,,,#
#g,g,,,%tu,,,,%3u...u,%..%t,,,9#
#,,,,,,%,,,u,n%,u.z.u,%..%p,,,,#
#,,,,gj%,,ul,,%,u...u,%..%2,,lu#
#,,,,y,%,,,u,,%4,uuu,,%..%,,,,,#
#......%......%4l.....%..%....5#
#WWWDWW#WWWWWW#WWWWWWW#DW#WWWWW#"""


def second(p: Plot, b: Wild, h: Front, n: int) -> None:
    """Where they lived by day: over the bath the laundry dried; then a room with a game half played, the one with the stove and seats all round it, what the children
    had in its corner by the window; and that of the woman who ran the house. At the back they washed, and mended clothes."""
    y = p.floors[1] + 1
    art = SECOND
    if n == 1:                                                          # somebody lay down by the stove
        art = other(art, ("%,,,u,,%4,uuu,,%", "%,,,,,,%4,u,3,,%"), ("%tu,,,,%3u...u,%", "%t,u,,,%,u...u,%"))
    if n == 2:                                                          # one more had come to look on
        art = other(art, ("%3,u,u,x%", "%3,,,u,x%"), ("%tu,,,,%", "%tuu,,,%"), ("#......%......%4l.....%", "#......%......%l4.....%"))
    p.furnish(b, 1, art, more={"Q": "clothing_rack", "6": left("sewing_box"), "3": left("blanket"), "4": left("satchel"), "9": "offering_set[kind=flowers]", "1": "folding_chair[mark=none]", "2": left("photograph"),
                               "5": left("lantern"), "y": ("clothes_basket", "suitcase", 20), (8, 8): ("tansu", "locker", 20), (26, 8): ("tansu", "locker", 25, "the woman who ran the house")},
              turn={"a": "south", "Q": "south", "3": "south", "4": "east", "n": "west", "z": "south", "9": "west", "p": "south", (26, 9): "east", "x": "west", "m": "south", "1": "east", "2": "east", "5": "west"})
    for u in (17, 18, 19):                                              # boards instead of the mats under the stove
        for v in (8, 9, 10):
            h.set(u, y - 1, v, "pier_timber_planks")
    put(h, 21, y, 8, "wood_debris", "west")
    if n:                                                               # in dressing 0 it lies in the corridor
        put(h, 16, y, 11, left("doll"), "east")
    put(h, 15, y, 13, left("yellow_cap"), "east")
    put(h, 17, y, 13, left("notebook"), "north")
    put(h, 28, y, 9, left("notebook"), "east")
    for u, what in ((8, "bedding"), (9, "blanket"), (10, "bedding")):   # a closet with a board across, as they are; what was over when all had one
        put(h, u, y, 1, SHELF, None)
        if n != 1 or u != 10:                                           # there it lies in the corridor
            put(h, u, y + 1, 1, left(what))
    h.marker(20, 5, y, (1, 2), .4, 48)


THIRD = """
###w##w##w###w##w###w##w####w###
#......%pcx%..<<<<...%.........#
#.....e%...%..<<<<...%......9..#
#%%%:%%%%:%%..%%%%...%%%%%:%%%%#
#.....xp.......................#
#..............................#
#===-==%==-===%===-===%..%==-==#
#,,,,,4%,,,,xx%,,,,,,,%..%,,,,,#
#1,,,34%M,,,,,%,u,u,u,%..%B,,,,#
#1,,,,2%6,,V,,%,l,l,l,%..%7,,,u#
#5,,3,,%,,,,9,%,u,u,u,%..%B,,,,#
#5,,,,,%8,,,,,%,,,,,,,%..%p,,u,#
#......%......%.......%..%.....#
#WWWDWW#WWWWWW#WWWWWWW#DW#WWWWW#"""


def third(p: Plot, b: Wild, h: Front, n: int) -> None:
    """What was not used every day: the bags, packed for the plough; a workshop; a room laid for the new year; the books of all the houses; lamps, crockery, and the wood that was left."""
    y = p.floors[2] + 1
    art = THIRD
    if n == 1:
        art = other(art, ("#1,,,34%", "#1,,3,4%"), ("#5,,3,,%", "#5,,,,3%"))
    if n == 2:
        art = other(art, ("#1,,,,2%", "#1,,,3,%"), ("#5,,3,,%", "#5,,,,2%"))
    p.furnish(b, 2, art, more={"1": left("travel_bag"), "2": ("loot_container[look=suitcase]", "suitcase", 25, "packed"), "4": left("rucksack"), "3": left("travel_bag"), "5": left("bedding"),
                               "c": ("cardboard_boxes", "junk", 20), "e": "fuel_jerrycan", "M": "workbench_vise", "6": ("industrial_toolbox", "wreckage", 25), "V": "supply_pallet", "8": "folding_chair[mark=none]", "7": ("steel_bookshelf[condition=stocked]", "junk", 20), "9": "wood_debris"},
              turn={"1": "east", "2": "west", "3": "west", "4": "west", "5": "east", "M": "east", "6": "east", "8": "east", "B": "east", "7": "east", "e": "west", "9": "south"})
    # Five lamps in a row, cleaned, and a can.
    for u in range(1, 6):
        put(h, u, y, 1, BOARD, None)
        if n != 2 or u != 4:                                            # there it lies in the corridor
            put(h, u, y + 1, 1, left("lantern"))
    for u, thing in ((11, "tangerines"), (12, "cup")):                  # for the new year
        put(h, 15, y, u, BOARD, None)
        put(h, 15, y + 1, u, f"offering_set[kind={thing}]", "east")
    # What was not burned: boards, and beams of the house across the way.
    for u in (22, 23, 24):
        put(h, u, y, 1, BOARD, None)
    for u in (22, 23):
        put(h, u, y + 1, 1, "town_wood_slab[type=bottom]", None)
    for u, up in ((28, 0), (29, 0), (30, 0), (29, 1), (30, 1)):
        put(h, u, y + up, 1, "heavy_timber[axis=x]", None)
    put(h, 28, y, 11, left("notebook"), "west")


FOURTH = """
##w##w##w###w##w###w####w##w##w#
#ee.kk.%QQQ%..<<<<...%.f...S31g#
#.....j%...%..<<<<...%......j..#
#%%%:%%%%:%%..%%%%...%%%%%:%%%%#
#.....................j........#
#..........j...................#
#=====-=======....=======-=====#
#t,,,,,,,,,,,,,,,,,,,,,,,,,,,,t#
#,q,q,q,q,q,q,q,,q,q,q,q,q,q,q,#
#,q,q,q,q,q,q,qz,q,q,q,q,q,q,q,#
#,,,,,,,,,,,,,,,,,,,,,,,,,,,,,,#
#q,q,,,q,q,q,q,q,q,q,q,q,q,,,,,#
#q.q...q.q.q.q.q.q.q.q.q.q.....#
#WWWWDWWWWWWWWWWWWWWWWWWWW#::#W#"""


def fourth(p: Plot, b: Wild, h: Front, n: int) -> None:
    """The hall of beds; behind it their coats, water for the night, and where somebody sat with whoever was ill."""
    y = p.floors[3] + 1
    assert sum(ch == "q" for ch in FOURTH) == 2 * FULL
    p.furnish(b, 3, FOURTH, more={"e": "water_jerrycan", "Q": "clothing_rack", "S": "shoji_screen", "1": "folding_chair[mark=none]", "3": left("blanket"), "f": ("first_aid_kit", "medical_cabinet", 25), "t": ("tansu", "locker", 25)},
              turn={"Q": "south", "S": "west", "1": "west", (1, 7): "east", (30, 7): "west", "z": "south", "g": "south"})
    put(h, 15, y, 8, left("lantern"), "north")
    u, thing = ((22, "photograph"), (11, "flask"), (24, "notebook"))[n]
    put(h, u, y, 8, left(thing), "south")


ATTIC = """
#########
#..0000.#
#..0000.#
#.......#
#..<<<<.#
#..<<<<.#
#.......#
#.......#
#x......#
#xc...xx#
#p.....x#
#########"""
LOOKOUT = """
#wwwwwww#
W..0000.W
W..0000.W
W.......W
W.......W
W.......W
W.......W
W.......W
#WWWWWWW#"""


def above(p: Plot, b: Wild, h: Front, n: int, over) -> None:
    """The attic, where the summer is put away; and the lookout."""
    y = p.floors[4] + 1
    p.furnish(b, 4, over(ATTIC, 11, 0), more={"c": ("cardboard_boxes", "junk", 20)})
    put(h, 12, y + 1, 8, left("sun_hat"), "east")
    put(h, 14, y, 10, left("umbrella"), "north")
    for u in (13, 15, 17):
        put(h, u, y + 2, 7, "lantern_red[text=1]")
    y = p.floors[5] + 1
    p.furnish(b, 5, over(LOOKOUT, 11, 3))
    # The chair looks down the street, to where the plough would come out; in dressing 1 it stands as whoever got up last left it.
    u, v, way, bowl, blanket = ((18, 8, "east", (18, 9), (17, 7)), (17, 8, "south", (18, 9), (18, 8)), (18, 9, "east", (18, 8), (16, 8)))[n]
    put(h, u, y, v, "folding_chair[mark=none]", way)
    for (u, v), thing, way in ((bowl, "bowl", "east"), (blanket, "blanket", "south"), ((18, 7), "flask", "east"), ((18, 10), "notebook", "east")):
        put(h, u, y, v, left(thing), way)
    h.find(18, 6, y, "loot_container[look=suitcase]", "suitcase", 35, "west", "in the lookout")


def corridor(b: Wild, n: int, street) -> None:
    """From the hall of beds over the street to the annex. Somebody dropped a thing half way: it is missing in its place in the house. Snow lies where panes are out."""
    assert street.CORRIDOR == (52, 55)
    y = 18
    b.set(33, y, 53, left(("doll", "bedding", "lantern")[n]), {"facing": ("west", "south", "north")[n]})
    for x, z, layers in ((29, 53, 1), (30, 53, 2), (31, 53, 1), (30, 54, 1), (31, 54, 2), (32, 54, 2), (33, 54, 1), (36, 54, 1)):
        assert b.free(x, y, z)
        b.set(x, y, z, "snow_drift", {"layers": layers})


def open_bath(b: Wild) -> None:
    """Their own bath among the rocks behind the house: a flask and a cup on the edge of it."""
    assert b.free(47, 5, 23) and b.get(47, 4, 23)[0] == F + "spring_rock"
    b.set(47, 5, 23, "offering_set[kind=cup]", {"facing": "south"})


def furnish(b: Wild, n: int, street) -> None:
    """Dressing ``n``."""
    p = street.HOUSES["E4"]
    h = p.view(b)
    ground(p, b, h, n), second(p, b, h, n), third(p, b, h, n), fourth(p, b, h, n), above(p, b, h, n, street._over), corridor(b, n, street), open_bath(b)
