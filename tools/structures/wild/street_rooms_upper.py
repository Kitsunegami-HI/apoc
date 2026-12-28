"""The rooms of the upper reach of onsen_street, lived in to the end: the annex of the great inn (W4), 燠火屋 (W5), the public bath (W6), the hut at the pool and the room behind the fall.
Called once the walls stand and before the snow; ``street`` is that module, its Plots say what ``p.furnish``, ``p.view`` and ``p.floors`` are.

W4, the annex: below, the boards of the house next door, sawn to one length and stacked; there was wood left. Over that a bed that was rolled up while its chair still stands there, and the umbrellas, put
up to dry; then what was left of the stores, and a school for three. On the fourth, where the corridor comes in, stand six photographs in a row, one from each house below: they brought their dead with them.
W5, 燠火屋: burned from the inside, board by board. What would burn is gone, what would not is left. One room they kept whole, and in the middle of it stands the stove.
W6, 松の湯: the water is warm, the floor is swept. 26 buckets, two on a place.
"""
from __future__ import annotations

from .house_kit import FLOORS, WALLS, floor_of, letters, rows
from .wild_kit import *

JOIST, POST, PLANK = "heavy_timber[axis=x]", "pier_piling[axis=y]", FLOORS["."]


def furnish(b: Wild, n: int, street) -> None:
    """Dressing ``n``."""
    H = street.HOUSES
    annex(b, n, H["W4"])
    okibi(b, n, H["W5"])
    bath(b, n, H["W6"])
    hut(b, n)
    behind(b, n)


# ---------------------------------------------------------------- how things are put down

def left(thing: str) -> str:
    return f"left_behind[thing={thing}]"


def storey(b: Wild, p, i: int, art: str, more: dict | None = None, turn: dict | None = None) -> None:
    """The things of a plan into storey ``i``; nothing that stands there already is written over."""
    view, y, plan = p.view(b), p.floors[i], rows(art)
    at = letters(plan)
    for v, row in enumerate(plan):
        for u, ch in enumerate(row):
            if ch not in WALLS + " 0~<>^v" and ch not in FLOORS:
                up = y if floor_of(at, u, v) == "_" else y + 1
                assert view.free(u, up, v), f"{p.name}, storey {i}, {(u, v)}: {view.get(u, up, v)[0]} is there"
    p.furnish(b, i, art, more, turn)


def other(art: str, *rows_: tuple[str, str]) -> str:
    """The plan of another dressing: each of these pieces of it is there once, and goes for the second."""
    for was, now in rows_:
        assert art.count(was) == 1 and len(was) == len(now), f"{was!r} is {art.count(was)} times in the plan"
        art = art.replace(was, now)
    return art


def put(view, u: int, y: int, v: int, what: str, facing: str | None = None) -> None:
    assert view.free(u, y, v), f"{what} at {(u, y, v)}: {view.get(u, y, v)[0]} is there"
    view.set(u, y, v, what, {"facing": facing} if facing else None)


def stack(view, y: int, piles: dict) -> None:
    """Sawn boards, laid on each other: ``piles`` (u, v) to how many halves of a block they are high; short ends lie on those that end with a whole one."""
    for (u, v), halves in piles.items():
        kind = "pier_timber_slab" if v % 3 else "town_wood_slab"
        for k in range(halves // 2):
            put(view, u, y + k, v, f"{kind}[type=double]")
        put(view, u, y + halves // 2, v, f"{kind}[type=bottom]" if halves % 2 else "wood_debris", None if halves % 2 else HORIZONTAL[(u + v) % 4])


def lift(view, y: int, open_=(), joists=(), bare=()) -> None:
    """A floor taken up: nothing on ``open_``, the joist alone on ``joists``, boards without mats on ``bare``."""
    for cells_, what in ((open_, AIR), (joists, JOIST), (bare, PLANK)):
        for u, v in cells_:
            there = view.get(u, y, v)[0]
            assert there in (F + PLANK, F + FLOORS[","]), f"no floor at {(u, y, v)}, but {there}"
            view.set(u, y, v, what)


def cells(us, vs) -> list[tuple[int, int]]:
    return [(u, v) for u in us for v in vs]


# ---------------------------------------------------------------- W4, the annex

A1 = """
#w#####wD###
#a%<<<<..JJ#
#.:<<<<...s#
#%:%%%%...k#
#..........#
#........mm#
#=-=%...%%%#
#,,,%...R.r#
#,,,%...R..#
#,,,%...:.h#
#,,,%...%..#
#,,,%.__%.z#
#...%___%12#
#WWW#D:D#WW#"""
A2 = """
##w##w###w##
#..<<<<.%5p#
#..<<<<.:..#
#..%%%%.%%%#
#..........#
#..........#
#==-=%==-==#
#,,,M%,,,,8#
#j6K,%8,,,,#
#,,,,%,,,8,#
#4,,,%,8,,,#
#,,,,%t,,,8#
#..7.%.....#
#WWWW#WWDWW#"""
A3 = """
##w##w###w##
#..<<<<.%..#
#..<<<<.:.p#
#..%%%%.%%%#
#..........#
#..........#
#==-=%==-==#
#,,,,%,,,,,#
#p,,E%,,mu,#
#,,,S%,6mu,#
#x,,E%,,mu,#
#x,,E%,,,,,#
#.J..%.....#
#WWWW#WWWWW#"""
A4 = """
##w##w###w##
#..0000.%J.#
#..0000.:.8#
#..%%%%.%%%#
#.........K#
#..........#
#==-==%..%:#
#t,,1,%..%.#
#,,,,,%..%7#
#,,u2,%..%7#
#,,,,,%..%.#
#,,,3,%..%c#
#.....%..%p#
#WWWWW#::#w#"""


def annex(b: Wild, n: int, p) -> None:
    view, floors = p.view(b), p.floors
    # The ground: the wood of the house next door, and the stove where the boots dried of those who fetched it; in a storm they went on a rope
    storey(b, p, 0, A1, more={"a": "bath_bucket", "J": "water_jerrycan", "r": "coiled_mooring_rope", "h": ("shoe_rack", "sack", 15, "boots of those who went out"), "1": left("work_boots"), "2": left("glove")},
           turn={"R": "west", "J": "south", "m": "north", "r": "west", "a": "east", "1": "east", "2": "north"})
    stack(view, floors[0] + 1, ({(3, 7): 2, (3, 8): 4, (3, 9): 5, (3, 11): 5, (3, 12): 3, (1, 12): 2}, {(3, 8): 3, (3, 9): 4, (3, 10): 5, (3, 12): 4, (1, 11): 2, (1, 12): 3}, {(3, 7): 3, (3, 9): 2, (3, 10): 4, (3, 11): 5, (2, 12): 3, (1, 12): 2})[n])
    put(view, 2, floors[0] + 1, (9, 9, 10)[n], "wood_debris", "east")
    # The second: whoever lay here does not any more; the chair stands beside the bed, at the window, or at its foot. On the other side the umbrellas
    two, way = ((A2, "west"), (other(A2, ("#j6K,%", "#j6,,%"), ("#,,,,%t", "#,,K,%t")), "south"), (other(A2, ("#j6K,%", "#j6,,%"), ("#4,,,%", "#4K,,%")), "north"))[n]
    storey(b, p, 1, two, more={"M": ("medicine_cabinet", "medical_cabinet", 15, "for the one who lay here"), "K": "folding_chair[mark=none]", "4": left("bowl"), "7": "offering_set[kind=flowers]", "5": left("blanket"),
                               "6": left("bedding"), "8": left("umbrella"), "t": ("tansu", "locker", 15)},
           turn={"K": way, "4": "east", "7": "south", "5": "south", "6": "east", "j": "east", "t": "east", "p": "south", (10, 7): "south", (6, 8): "east", (9, 9): "west", (7, 10): "north", (10, 11): "west"})
    # The third: the stores, and three places before a board
    three = A3 if n != 1 else other(A3, ("#,,,S%", "#,,,E%"), ("#x,,E%,,mu", "#,,,S%,,mu"))
    storey(b, p, 2, three, more={"E": "industrial_shelf[condition=empty]", "S": ("industrial_shelf[condition=stocked]", "junk", 15, "what was left"), "J": "water_jerrycan", "6": left("notebook")},
           turn={"6": "east", "u": "west", "m": "west", "p": "east", (10, 2): "south", "J": "north"})
    lift(view, floors[2], bare=cells(range(1, 5), range(7, 12)))         # its mats lie under the beds in the hall
    put(view, 6, floors[2] + 2, 9, "military_bulletin_board", "east")
    put(view, 5, floors[2] + 2, 4, "bunker_wall_clock[state=off]", "south")
    view.marker(2, 9, floors[2] + 1, (1, 1), .3, 48)
    # The fourth: the dead of the six houses below, and what was set before them
    gifts = (("flowers", "cup", "tangerines"), ("cup", "tangerines", "flowers"), ("tangerines", "flowers", "cup"))[n]
    storey(b, p, 3, A4 if n != 2 else other(A4, ("#,,u2,%", "#,,,2,%"), ("#,,,3,%", "#,,u3,%")), more={**{str(k + 1): f"offering_set[kind={gift}]" for k, gift in enumerate(gifts)}, "7": left("bedding"), "8": left("lantern"), "J": "water_jerrycan",
                              "K": "folding_chair[mark=none]", "t": ("tansu", "locker", 15, "beside the photographs"), "c": ("cardboard_boxes", "junk", 15, "what they carried up")},
           turn={"1": "west", "2": "west", "3": "west", "u": "east", "7": "south", "8": "west", "J": "south", "K": "west", "c": "north", "p": "north", "t": "east"})
    for v in range(7, 13):
        put(view, 5, floors[3] + 1, v, "town_wood_slab[type=double]")
        put(view, 5, floors[3] + 2, v, left("photograph"), "west")


# ---------------------------------------------------------------- W5, the house they burned

O1 = """
#w#####wD###
#T%<<<<..F.#
#.:<<<<...s#
#%:%%%%...f#
#..........#
#..........#
#=-=%...%%%#
#,,,%.....B#
#,,,%..V..B#
#,,,%..1:..#
#,,,%...%..#
#,,,%.__%.K#
#...%___%..#
#WWW#:::#WW#"""
O2 = """
##w##w###w##
#..<<<<.%..#
#..<<<<.:..#
#..%%%%.%%%#
#..........#
#..........#
#----%==-==#
#,,,,%t,,,,#
#,,,,%,,,u,#
#,,,,%,uZ,,#
#,,,,%,,,2,#
#,,,,%,,u3,#
#....%.....#
#WWWW#WWDWW#"""
O3 = """
##w##w###w##
#..0000.%..#
#..0000.:..#
#..%%%%.%%%#
#..........#
#.......X..#
#----%-----#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#,,,,%,,,,,#
#....%.....#
#WWWW#WWWWW#"""


def okibi(b: Wild, n: int, p) -> None:
    view, (one, two, three) = p.view(b), p.floors
    # The ground: what will not burn, and the bench at which they sawed the rest
    storey(b, p, 0, O1, more={"F": ("home_fridge", "sack", 15, "it does not burn"), "V": "workbench_vise", "K": "folding_chair[mark=none]", "1": "wood_debris"}, turn={"F": "south", "V": "west", "B": "west", "K": "north", "1": "west"})
    for u in (1, 3):                                                    # its screens
        for up in (1, 2):
            view.set(u, one + up, 6, AIR)
    out, joists = (((8, 10), (9, 11)), ((9, 11), (8, 10)), ((8, 10), (9,)))[n]
    bare = [v for v in range(7, 12) if v not in out + joists]
    lift(view, one, cells((1, 2, 3), out), cells((1, 2, 3), joists), cells((1, 2, 3), bare))
    for u, v in ((8, 1), (8, 2)):                                       # what came out of the stove, on the way to the back door
        put(view, u, one + 1, v, "ash_cover", "south")
    # The second: over the bare joists of one side, the room they kept
    storey(b, p, 1, O2 if n != 1 else other(O2, ("#,,,,%,,,u,#", "#,,,,%,u,,,#"), ("#,,,,%,,u3,#", "#,,,,%,,3u,#")), more={"Z": "field_stove[state=broken]", "2": left("blanket"), "3": left("bowl"), "t": ("tansu", "locker", 15, "it would have been next")}, turn={"Z": "south", "2": "west", "3": "north", "t": "east"})
    lift(view, two, cells((1, 2, 3), out), cells((1, 2, 3), joists), cells((1, 2, 3), bare) + cells((4,), range(7, 12)))
    stack(view, two + 1, {(10, 7): 2 if n != 2 else 3, (9, 1): 3, (10, 1): 4})
    for u, v in ((10, 4), (10, 5), (9, 5)):                             # the last screens, brought here from the other rooms
        put(view, u, two + 1, v, "shoji_screen", "east")
    # The third: posts, joists, and snow through the hole
    storey(b, p, 2, O3, more={"X": ("industrial_toolbox", "wreckage", 15, "where they stopped")}, turn={"X": "west"})
    lift(view, three, cells((9, 10), (4,)), cells((9, 10), (5,)), cells(range(1, 5), range(7, 12)) + cells(range(6, 11), range(7, 12)))
    posts = {(5, 8), (5, 11), (8, 3)}                                   # the walls inside, down to these
    for u, v in cells((5,), range(7, 12)) + [(8, 1), (8, 3), (9, 3), (10, 3)]:
        for up in (1, 2):
            view.set(u, three + up, v, POST if (u, v) in posts else AIR)
    # Of each flight the half along the wall, with what bore it, and every rail
    for floor in (one, two):
        for u in range(3, 7):
            step = floor + 1 + (6 - u)
            assert view.get(u, step, 1)[0] == F + "town_wood_stairs", f"no step at {(u, step, 1)}"
            for y in range(floor + 1, step + 1) if floor == one else (step,):
                view.set(u, y, 1, AIR)
    put(view, 4, one + 1, 1, "wood_debris", "south")
    for u, v in cells(range(1, 11), range(1, 4)):
        if view.get(u, three + 1, v)[0] == F + "timber_rail":
            view.set(u, three + 1, v, AIR)
    view.marker(8, 9, three + 1, (1, 1), .3, 48)


# ---------------------------------------------------------------- W6, the public bath

B1 = """
###ww###
#~~~~~~#
#~~~~~~#
#~~~~~~#
#''''''#
#''''''#
#'''aa'#
#%%:%%%#
#y.....#
#K..mm.#
#%%.%%%#
#N.__.R#
#..__.R#
#W#dD#W#"""


def bath(b: Wild, n: int, p) -> None:
    view, y = p.view(b), p.floors[0] + 1
    storey(b, p, 0, B1 if n != 1 else other(B1, ("#K..mm.#", "#...mmK#")), more={"y": ("clothes_basket", "suitcase", 15), "N": ("crew_locker", "locker", 15, "for shoes"), "K": "folding_chair[mark=none]"}, turn={"y": "east", "K": "east" if n != 1 else "west", "m": "north", "R": "west", "N": "east", "a": "north"})
    # Two on a place: on the floor along both sides and on a board over it, and the last by the water
    places = [(u, up, v) for u in (1, 6) for v in (4, 5, 6) for up in (0, 2)] + [((4, 0, 4), (2, 0, 4), (5, 0, 4))[n]]
    assert 2 * len(places) == 26
    for u in (1, 6):
        for v in (4, 5, 6):
            put(view, u, y + 1, v, "pier_timber_slab[type=top]")
    for u, up, v in places:
        put(view, u, y + up, v, "bath_bucket", "east" if u == 1 else "west" if u == 6 else "north")
    # Milk for afterwards
    view.find(6, 8, y, "display_cooler[half=lower,state=off]", "sack", 15, "west", "milk for afterwards")
    put(view, 6, y + 1, 8, "display_cooler[half=upper,state=off]", "west")
    put(view, 5, y + 1, 8, "bunker_wall_clock[state=off]", "south")


# ---------------------------------------------------------------- the head of the valley

def hut(b: Wild, n: int) -> None:
    """A board over the baskets, and a bench."""
    for z in range(21, 25):
        put(b, 17, 6, z, "town_wood_slab[type=top]")
    for z, thing in ((21, "blanket"), (22, "blanket"), (24, ("yellow_cap", "sun_hat", "flask")[n])):
        put(b, 17, 7, z, left(thing), "east")
    for x in (18, 19):
        put(b, x, 5, 21, "mess_bench", "south")


def behind(b: Wild, n: int) -> None:
    """The house of whoever looks after the spring, in the warm behind the ice; a lantern was put down where one goes in, and is seen from the pool."""
    put(b, 29, 5, 12, left("lantern"), "south")
    b.find(34, 9, 6, f"hokora[main][variant={n % 2}]", "junk", 30, "west", "behind the fall")
    put(b, 33, 5, 9, f"offering_set[kind={('tangerines', 'flowers', 'cup')[n]}]", "west")
    for (x, z), many in zip(((33, 8), (33, 10), (32, 8)), ((3, 4, 1), (4, 2, 2), (2, 3, 4))[n]):
        put(b, x, 5, z, M + f"candle[candles={many},lit=false,waterlogged=false]")
