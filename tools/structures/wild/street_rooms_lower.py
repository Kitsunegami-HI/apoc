"""The rooms of the lower reach of onsen_street, six houses given up one after the other from the tunnel upwards: swept, the bedding rolled and tied, the crockery counted, the cushions put away.

雪待館   the first at the tunnel. All its bedding lies tied in one room; on the top floor a chair stands at the window nearest to the tunnel, where they watched for the plough.
酒屋     they waited here for the bus, round a stove. What they took from the shelves they wrote down and paid: the book and the coins lie on the counter.
鶺鴒館   a hearth in its hall. On the top floor ten cushions in a ring, one for each house of the street, round a book and a lantern: here they settled to move up.
霜月楼   the merry one: a counter for noodles, two pachinko machines, a room for cards. It washed for the whole street; the last of it still hangs in the great hall.
喫茶     two chairs at the table by the window, from which one sees the ice. Upstairs a child's things for school lie in a row.
垂氷亭   the last before the weir. Rails, shelves and drawers went into the stove; what had been in the drawers lies folded where the chests stood, and one chest is still to come.

``furnish`` is called by onsen_street once its walls stand and before the snow. All goes by a house's own frame (street_kit's Front): u from the left end of its front, v from its back wall, its front to the south.
The letters are house_kit's and MORE's; what stands on another thing or hangs is put in below its plan. A list with three of a thing has one for each dressing.
"""
from __future__ import annotations

from .wild_kit import *

LEFT, OFFER = "left_behind[thing=%s]", "offering_set[kind=%s]"
BOARD, BOARDS = "town_wood_slab[type=top]", "pier_timber_planks"
MORE = {
    "b": LEFT % "bedding", "e": LEFT % "blanket", "i": OFFER % "flowers", "K": "folding_chair[mark=none]", "A": BOARD, "O": "izakaya_counter", "o": "bar_stool",
    "J": "water_jerrycan", "E": "fire_extinguisher", "Q": "food_court_table", "X": "wood_debris", "Z": "pier_timber_slab[type=bottom]",
}


class Rooms:
    """One storey of a house while it is furnished: ``y`` its floor. What is asked for goes in or the build stops."""

    def __init__(self, b: Wild, plot, storey: int):
        self.b, self.plot, self.i, self.y, self.w = b, plot, storey, plot.floors[storey], plot.view(b)

    def _at(self, u: int, v: int, up: int | None = None) -> str:
        return f"{self.plot.name}, storey {self.i}, {(u, v)}" + ("" if up is None else f", {up} up")

    def plan(self, art: str, more: dict | None = None, turn: dict | None = None, other: dict | None = None) -> Rooms:
        """``other``: the letters that stand elsewhere in this dressing."""
        lines = [list(line) for line in art.strip("\n").split("\n")]
        for (u, v), ch in (other or {}).items():
            assert lines[v][u] not in "#%=-:dDwWL<>^0", f"{self._at(u, v)}: {lines[v][u]} is of the house"
            lines[v][u] = ch
        floor = lambda: [(u, v, self.w.get(u, self.y, v)[0]) for u in range(self.plot.long) for v in range(14)]
        before = floor()
        self.plot.furnish(self.b, self.i, "\n".join("".join(line) for line in lines), {**MORE, **(more or {})}, turn)
        # Only on the stone of a hall a thing stands in the floor's own row
        sunk = [(u, v) for (u, v, was), (_, _, now) in zip(before, floor()) if was not in (AIR, now)]
        assert not sunk, f"{self.plot.name}, storey {self.i}: these are taken for things on the stone of the hall: {sunk}"
        return self

    def put(self, u: int, v: int, up: int, what: str, facing: str | None = None) -> None:
        """``up``: how high over the floor, 1 on it."""
        assert self.w.free(u, self.y + up, v), f"{self._at(u, v, up)}: {self.w.get(u, self.y + up, v)[0]} is where {what} is to be"
        self.w.set(u, self.y + up, v, what, {"facing": facing} if facing else None)

    def clear(self, u: int, v: int, up: int, name: str) -> None:
        """Takes away what the house has there."""
        assert self.w.get(u, self.y + up, v)[0] == F + name, f"{self._at(u, v, up)}: no {name}"
        self.w.set(u, self.y + up, v, AIR)

    def floor(self, name: str, us, vs) -> None:
        for u in us:
            for v in vs:
                assert self.w.get(u, self.y, v)[0] in (F + "tatami", F + BOARDS), f"{self._at(u, v)}: no floor"
                self.w.set(u, self.y, v, name)

    def door(self, u: int, v: int, way: str, name: str = "sliding_door_wood") -> None:
        """A shut one, in an opening two high."""
        for half, up in (("lower", 1), ("upper", 2)):
            self.put(u, v, up, f"{name}[half={half},hinge=left,open=false,powered=false]", way)

    def open(self, u: int, v: int) -> None:
        """The door to the gallery stands open."""
        for up in (1, 2):
            name, props, _ = self.w.get(u, self.y + up, v)
            assert name == F + "sliding_door_wood", f"{self._at(u, v, up)}: no door"
            self.w.set(u, self.y + up, v, name, {**props, "open": "true"})

    def slide(self, *at: tuple[int, int]) -> None:
        """These paper doors stand open."""
        for u, v in at:
            for up in (1, 2):
                name, props, _ = self.w.get(u, self.y + up, v)
                assert name == F + "shoji_door" and props["open"] == "false", f"{self._at(u, v)}: no shut paper door"
                self.w.set(u, self.y + up, v, name, {**props, "open": "true"})

    def pane(self, u: int, v: int, how: str = "broken") -> None:
        """How the window is that somebody looked out of."""
        for up in (1, 2):
            name, props, _ = self.w.get(u, self.y + up, v)
            assert name == F + "window_ribbon", f"{self._at(u, v, up)}: no window"
            self.w.set(u, self.y + up, v, name, {**props, "condition": how})

    def cloth(self, u: int, v: int, way: str, text: int = 1) -> None:
        self.put(u, v, 2, f"noren[text={text}]", way)

    def alcove(self, u: int, vs: tuple[int, int], way: str, holds: str) -> None:
        """The alcove of a guest room, two long at the wall behind ``u``: dark boards for mats, a board over it, a lattice at its end; one thing stands in it."""
        self.floor("town_wood_slab[type=double]", (u,), range(vs[0], vs[1] + 1))
        for v in range(vs[0], vs[1] + 1):
            self.put(u, v, 3, BOARD)
        for up in (1, 2):
            self.put(u, vs[1] + 1, up, "lattice_panel[condition=whole]", "north")
        self.put(u, vs[0], 1, holds, way)

    def shelf(self, cells, things, way: str) -> None:
        """What lies on boards one high (the plan's ``A``)."""
        for (u, v), what in zip(cells, things, strict=True):
            if what:
                assert self.w.get(u, self.y + 1, v)[0] == F + "town_wood_slab", f"{self._at(u, v)}: no board"
                self.put(u, v, 2, what, way)

    def drift(self, us, vs, deep, seed: int, most: dict | None = None) -> None:
        """Snow the wind brought in: ``deep(u, v)`` layers, more or less; ``most``: no more than so many at a cell, before a door."""
        for u in us:
            for v in vs:
                layers = round(deep(u, v) + 3.2 * (waves(seed, u, v, 2) - .5))
                if layers > 0:
                    self.put(u, v, 1, f"snow_drift[layers={min(layers, (most or {}).get((u, v), 7))}]")

    def marker(self, u: int, v: int, chance: float) -> None:
        self.w.marker(u, v, self.y + 1, (1, 1), chance, 48)


# ---------------------------------------------------------------- 雪待館

def yukimachi(b: Wild, n: int, p) -> None:
    r = Rooms(b, p, 0).plan("""
#w#####wD###
#T%<<<<..kk#
#.:<<<<...s#
#%:%%%%...f#
#.........J#
#E......xp.#
#=-=%...%%%#
#u,,%m..R.B#
#,l,%m..R..#
#,u,%...:.B#
#,,,%...%..#
#t,,%h__%..#
#...%___%pp#
#WWW#D:D#WW#""", {"t": ("tansu", "locker", 12, "the innkeeper's room"), "h": ("shoe_rack", "sack", 10, "in the hall")},
        {"R": "west", "T": "south", "m": "east", "J": "west", "B": "west", (8, 5): "north", (9, 5): "north", (1, 7): "south", (9, 12): "north", (10, 12): "west"},
        [{}, {(1, 7): ",", (3, 8): "u"}, {(9, 12): ".", (9, 5): "x", (8, 5): "."}][n])
    r.door(2, 3, "south"), r.cloth(8, 9, "west")
    r.put(8, 8, 2, LEFT % "notebook", "east")                           # the guests' book
    r.put(5, 8, 3, "bunker_wall_clock[state=off]", "east")
    # All the bedding of the house; beside it a guest room put to rights
    r = Rooms(b, p, 1).plan("""
##w##w###w##
#p.<<<<.%AA#
#..<<<<.:..#
#..%%%%.%%%#
#.........a#
#.........j#
#==-=%==-==#
#b,,b%,,,,,#
#b,,b%,,,,,#
#b,,b%,,,,,#
#b,,b%,,l,,#
#b,,,%,,,,u#
#....%.....#
#WWDW#WWWWW#""", None, {"b": "south", "a": "west", (10, 11): "west"}, [{}, {(4, 9): ",", (4, 10): ",", (2, 10): "b", (2, 11): "b"}, {(1, 11): ",", (4, 11): "b", (10, 11): ",", (6, 11): "u"}][n])
    r.shelf([(9, 1), (10, 1)], [LEFT % "blanket", LEFT % "blanket"], "south")
    r.alcove(10, (7, 8), "west", OFFER % "flowers")
    # The mats taken up and the tables put together on one side; on the other the chambermaid's room
    r = Rooms(b, p, 2).plan("""
##w##w###w##
#..<<<<.%J.#
#..<<<<.:.j#
#..%%%%.%%%#
#.........E#
#m.........#
#==-=%==-==#
#ll,,%b,,,,#
#ll,,%e,,,1#
#l,,,%,,,,,#
#,,,,%,,l,,#
#u,,,%,2u,,#
#....%.....#
#WWWW#WWDWW#""", {"1": LEFT % "sun_hat", "2": LEFT % "sewing_box"}, {"m": "east", (1, 11): "south", (8, 10): "south", (8, 11): "north", "2": "east", "b": "south", "e": "south", "1": "west"},
        [{}, {(2, 7): ",", (2, 8): ",", (1, 10): "l", (1, 11): "l", (4, 11): "u"}, {(6, 7): ",", (6, 8): ",", (10, 10): "b", (10, 11): "e", (10, 8): ",", (6, 11): "1"}][n])
    r.floor(BOARDS, range(1, 5), range(7, 12))
    r.slide(*[((9, 6),), ((4, 6),), ((7, 6), (9, 6))][n])
    # Where they looked out for the plough, turn by turn; what they had for it stands next door
    r = Rooms(b, p, 3).plan("""
##w##w###w##
#p.0000.%x.#
#..0000.:..#
#..%%%%.%%%#
#..........#
#..........#
#==-=%==-==#
#,,,,%x,,,,#
#b,,,%J,,,,#
#c,,z%J,,,,#
#,,,,%,,,,,#
#,,,1%,2l2,#
#..Kx%.....#
#WDWW#WWWWW#""", {"c": ("cardboard_boxes", "junk", 12, "beside the watch"), "1": LEFT % "flask", "2": "floor_cushion"},
        {"K": "south", "z": "west", "1": "west", "b": "south", "e": "south", "J": "east", (7, 11): "east", (9, 11): "west"},
        [{}, {(1, 8): ",", (3, 9): "e", (1, 9): ",", (1, 11): "c"}, {(4, 9): ",", (4, 8): "z", (9, 11): ","}][n])
    r.pane(3, 13), r.put(4, 12, 2, LEFT % "lantern", "south")
    r.put(6, 7, 2, LEFT % "lunch_box", "east")


# ---------------------------------------------------------------- 酒屋

def sakaya(b: Wild, n: int, p) -> None:
    r = Rooms(b, p, 0).plan("""
##D##w##
#..%sj.#
#x.%k.^#
#x.%f.^#
#..%%.^#
#.....^#
#p.....#
#%%-%%%#
#C..AAA#
#.R....#
#$R..zK#
#..__K.#
#..__.1#
#W#dD#W#""", {"C": ("chest_freezer", "sack", 10, "in the shop"), "$": ("cash_register_counter", "file_cabinet", 10, "the till"), "1": LEFT % ("rucksack", "travel_bag", "rucksack")[n]},
        {"C": "south", "$": "south", (2, 10): "south", (2, 9): "east", "z": "west", (6, 10): "west", (5, 11): "north", (6, 11): "north", "1": "west", "s": "east", "k": "east", "f": "east", "j": "south", "p": "east"},
        [{}, {(6, 10): ".", (6, 11): "K"}, {(1, 3): ".", (2, 1): "."}][n])
    for v in (2, 3) if n != 2 else (2,):
        r.put(1, v, 2, "crate_stack")
    for u in (4, 5, 6):
        r.put(u, 8, 2, BOARD)
    r.put((5, 6, 4)[n], 8, 3, OFFER % "cup", "south")                   # one bottle is left
    r.put(2, 10, 2, OFFER % "cup", "north"), r.put(2, 9, 2, LEFT % "notebook", "west")
    r.w.thing("nobori", 1, r.y + 1, 12, "north", text=0)                # the banner that says they are open, taken in
    r.cloth(3, 7, "south")
    r.marker(4, 6, .25)
    # He lived alone over the shop
    r = Rooms(b, p, 1).plan("""
###w##w#
#......#
#A,,,%^#
#Au,,%^#
#,,,,%^#
#,,,,%^#
#b,,,%.#
#=-==%.#
#p.....#
#p,,,,,#
#,,lu,,#
#,,,,,n#
#J...m.#
#WWWWWW#""", None, {(2, 3): "west", (4, 10): "west", "n": "west", "m": "north", "p": "east", "b": "south", "J": "east", "l": "south"}, [{}, {(4, 10): ",", (3, 9): "u", (1, 12): "."}, {(1, 9): ",", (1, 6): ",", (4, 6): "b"}][n])
    r.shelf([(1, 2), (1, 3)], [OFFER % "flowers", LEFT % "photograph"], "east")
    # What was not sold
    r = Rooms(b, p, 2).plan("""
###w##w#
#xx....#
#x,,,%0#
#x,,x%0#
#,,,x%0#
#j,,,%0#
#p,,,%.#
#=-==%.#
#......#
#x,,,,x#
#xc,,,x#
#x,,,,,#
#p.J...#
#WWWWWW#""", {"c": ("pallet_cargo", "large_crate", 12, "rice, water, oranges")}, {"c": "east", "p": "east"}, [{}, {(1, 3): ",", (4, 5): "x", (6, 10): ","}, {(4, 3): ",", (6, 11): "x", (1, 11): ","}][n])
    r.floor(BOARDS, range(1, 5), range(2, 7)), r.floor(BOARDS, range(1, 7), range(9, 12))
    for u, v in ((1, 1), (1, 2), (1, 9), (1, 10), (6, 9)):
        r.put(u, v, 2, "crate_stack")


# ---------------------------------------------------------------- 鶺鴒館

RING = ((5, 7), (7, 7), (9, 7), (11, 8), (11, 10), (9, 11), (7, 11), (5, 11), (3, 10), (3, 8))


def sekirei(b: Wild, n: int, p) -> None:
    r = Rooms(b, p, 0).plan("""
###w#####w#D##w#
#T%..<<<<.%.xkk#
#.:..<<<<.%...s#
#%%:%%%%%.%...f#
#.........:...F#
#m........%%%%%#
#==-=%.....%%%%#
#x,,,%A.u..:..B#
#x111%Au.u.R...#
#,111%..u..RK..#
#,111%.....%...#
#c,,,%____h%..p#
#....%_____%...#
#WWWW#LD:DL#WWW#""", {"1": LEFT % "bowl", "c": ("cardboard_boxes", "junk", 10, "the crockery, counted"), "h": ("shoe_rack", "sack", 10, "in the hall"), "F": ("home_fridge", "sack", 10, "in the kitchen")},
        {"T": "south", "F": "west", "R": "west", "K": "west", "B": "west", "m": "east", "1": "west", "c": "east", (8, 7): "south", (7, 8): "east", (9, 8): "west", (8, 9): "north", "p": "west"},
        [{}, {(4, 8): ",", (4, 9): ",", (4, 10): ",", (1, 9): "x"}, {(2, 11): "1", (3, 11): "1", (4, 11): "1", (8, 9): "."}][n])
    r.door(2, 2, "west"), r.cloth(10, 4, "west"), r.cloth(11, 7, "west")
    r.floor(AIR, (8,), (8,)), r.w.set(8, r.y - 1, 8, "ash_ground"), r.put(8, 8, 0, "ash_cover", "south")       # the hearth, and the chain for its pot
    for up in (2, 3):
        r.put(8, 8, up, M + "chain[axis=y]")
    r.shelf([(6, 7), (6, 8)], [LEFT % "photograph", OFFER % "flowers"], "east")
    # Behind the long glass: one who stayed to write, a table at the window, an umbrella put up to dry
    r = Rooms(b, p, 1).plan("""
###w##w##w##w###
#T%..<<<<.%AAAA#
#.:..<<<<.:....#
#%%..%%%%.%%%%%#
#.............a#
#E............j#
#==-=%==-=%==-=#
#p,,e%,,,,%,,,,#
#p,,,%,,,,%,,,,#
#c,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#,u2,%,,,,%,,,3#
#1l..%....%....#
#WWWW#WWWW#WWWW#""", {"c": ("cardboard_boxes", "junk", 12, "his books"), "1": LEFT % "flask", "2": LEFT % "notebook", "3": LEFT % "travel_bag"},
        {"T": "south", "a": "west", "p": "east", "c": "east", (2, 11): "south", "l": "south", "2": "north", "3": "west", "1": "east", "e": "south"},
        [{}, {(1, 8): ",", (2, 7): "p", (4, 7): ",", (4, 10): "e"}, {(14, 11): ",", (11, 11): "3"}][n])
    r.door(2, 2, "west")
    r.shelf([(u, 1) for u in (11, 12, 13, 14)], [LEFT % "bedding", LEFT % "bedding", None, LEFT % "blanket"], "south")
    r.alcove(9, (8, 9), "west", OFFER % "flowers")
    r.put(6, 13, 1, "floor_cushion", "east"), r.put(7, 13, 1, "low_table", "south"), r.put(8, 13, 1, "floor_cushion", "west"), r.pane(7, 14)
    r.put((12, 13, 12)[n], (12, 12, 11)[n], 1, LEFT % "umbrella", ("south", "west", "east")[n])
    r.slide(*[((12, 6),), ((7, 6), (14, 6)), ((1, 6),)][n])
    # Ten cushions, one for each house
    r = Rooms(b, p, 2).plan("""
###w##w##w##w###
#xp..0000.%tAA.#
#p...0000.:....#
#%%..%%%%.%%%%%#
#..............#
#............uu#
#====-====-====#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#,,,,,12,,,,,,,#
#,,,,,,,,,,,,,,#
#,,,,,,,,,,,,,,#
#..............#
#WWWWWWWWWWDWWW#""", {"t": ("tansu", "locker", 12, "the hall's linen"), "1": LEFT % "notebook", "2": LEFT % "lantern"}, {"t": "south", "u": "north"}, [{}, {(14, 5): "."}, {(6, 9): ",", (8, 9): "1", (13, 5): "."}][n])
    r.shelf([(12, 1), (13, 1)], [OFFER % "cup", LEFT % "blanket"], "south")
    ring = list(RING)
    if n == 1:
        ring[4] = (12, 12)                                              # one went to the window
    for u, v in ring:
        r.put(u, v, 1, "floor_cushion", "north" if v > 9 else "south")
    r.slide(*[((4, 6), (6, 6)), ((9, 6),), ((4, 6), (11, 6))][n])


# ---------------------------------------------------------------- 霜月楼

def shimotsuki(b: Wild, n: int, p) -> None:
    r = Rooms(b, p, 0).plan("""
###w#####w#D##w#
#T%..<<<<.%..jr#
#.:..<<<<.%...s#
#%%:%%%%%.%...g#
#.........:..AA#
#xx.......%%%%%#
#==-=%.....%%%%#
#,,,,%.o...:..k#
#u,,u%.o..oO..s#
#,u,,%....oO..f#
#u,uu%.....%..k#
#,,,,%____h%...#
#.n..%_____%x.J#
#WWWW#LD:DL#WWW#""", {"r": ("washing_machine", "sack", 10, "it washed for the whole street"), "h": ("shoe_rack", "sack", 10, "in the hall")},
        {"T": "south", "r": "south", "s": "west", "k": "west", "f": "west", "g": "west", "O": "west", "n": "north", "u": "south", "J": "west", "j": "south"},
        [{}, {(4, 8): ",", (2, 9): ",", (3, 9): "u", (4, 9): "u"}, {(7, 8): ".", (1, 8): ",", (2, 8): "u"}][n])
    r.door(2, 2, "west"), r.cloth(10, 4, "west"), r.cloth(11, 7, "west", 0)
    r.shelf([(13, 4), (14, 4)], [LEFT % "blanket", LEFT % "blanket"], "north")
    for v in (7, 8):
        for half, up in (("lower", 1), ("upper", 2)):
            r.put(6, v, up, f"pachinko_machine[half={half},state=off]", "east")
    # Cards, a dressing room, and one with a door to the gallery
    r = Rooms(b, p, 1).plan("""
###w##w##w##w###
#j%..<<<<.%AAAA#
#.:..<<<<.:....#
#%%..%%%%.%%%%%#
#.............E#
#m.............#
#==-=%==-=%==-=#
#,,,,%t,,g%,,,,#
#,u,,%,,,,%,,,,#
#ulu,%,u1,%,,,,#
#,u,,%,,,,%e,,,#
#,,,x%,,,,%,,,,#
#....%....%....#
#WWWW#WWWW#WDWW#""", {"t": ("tansu", "locker", 12, "where they dressed"), "1": LEFT % "sewing_box"},
        {"m": "east", (2, 8): "south", (1, 9): "east", (3, 9): "west", (2, 10): "north", (7, 9): "west", "t": "east", "g": "west", "1": "west", "e": "east", "l": "south"},
        [{}, {(3, 9): ",", (4, 9): "u", (11, 10): ",", (11, 11): "e"}, {(9, 7): ",", (9, 10): "g", (2, 8): ",", (1, 8): "u"}][n])
    r.door(2, 2, "west")
    r.shelf([(u, 1) for u in (11, 12, 13, 14)], ["floor_cushion", "floor_cushion", None, "floor_cushion"], "south")
    r.put(4, 11, 2, OFFER % "cup", "west")
    r.alcove(14, (8, 9), "west", OFFER % "tangerines")
    r.slide(*[((7, 6),), ((2, 6), (12, 6)), ((9, 6),)][n])
    # Two who came every winter; the room the winter came into; one who meant to walk
    r = Rooms(b, p, 2).plan("""
###w##w##w##w###
#a%..<<<<.%AAAA#
#.:..<<<<.:....#
#%%..%%%%.%%%%%#
#..............#
#..........xx..#
#==-=%==-=%==-=#
#,,,J%,,,,%,,,,#
#z,,,%,,,,%,,,,#
#,,,,%,,,,%,,,,#
#,lu,%,,,,%,,,,#
#1,u,%,,,,%,,,,#
#....%....%.234#
#WWWW#WWWW#WWWW#""", {"1": LEFT % "lunch_box", "2": LEFT % "rucksack", "3": LEFT % "work_boots", "4": LEFT % "lantern"},
        {"a": "south", (1, 8): "east", (4, 7): "west", "l": "south", (3, 10): "west", (3, 11): "west", "1": "east", "2": "north", "3": "south", "4": "west"},
        [{}, {(12, 12): "3", (13, 12): "2"}, {(1, 8): ",", (4, 7): "z", (1, 7): "J", (11, 5): ".", (11, 12): "2", (12, 12): "3", (13, 12): "4", (14, 12): "."}][n])
    r.shelf([(u, 1) for u in (11, 12, 13, 14)], [LEFT % thing for thing in ("sun_hat", "glove", "photograph", "flask")], "south")       # what guests forgot
    r.alcove(6, (7, 8), "east", OFFER % "flowers")
    r.drift(range(6, 10), range(9, 14), lambda u, v: 1.4 * (v - 9.9) + .4 * abs(u - 7.5), (61, 64, 67)[n])
    for u in (7, 9):
        r.put(u, 8, 1, "broken_glass_debris", "south")
    # The last of the washing
    r = Rooms(b, p, 3).plan("""
###w##w##w##w###
#x...0000.%AAAA#
#....0000.:....#
#%%..%%%%.%%%%%#
#..............#
#.............x#
#====-====-====#
#,,,,,,,,,,,,,,#
#,,g,,g,,g,,g,,#
#,,,,,,,,,,,,,,#
#,g,,g,,g,,g,,,#
#,,,,,,,,,,,,y,#
#..............#
#WWDWWWWWWWWWWW#""", {"y": ("clothes_basket", "suitcase", 12, "washing nobody took in")}, {"g": "south", "y": "west"},
        [{}, {(3, 8): ",", (13, 11): ",", (1, 8): "g", (13, 10): "g", (3, 11): "y"}, {(9, 8): ",", (8, 10): ",", (13, 11): ",", (9, 9): "y"}][n])
    r.shelf([(u, 1) for u in (11, 12, 13, 14)], [LEFT % "blanket", None, LEFT % "blanket", LEFT % "blanket"], "south")
    r.put(14, 5, 2, LEFT % "blanket", "west")
    r.slide(*[((9, 6),), ((4, 6), (12, 6)), ((6, 6), (7, 6))][n])
    r.marker(7, 9, .3)


# ---------------------------------------------------------------- 喫茶

def kissa(b: Wild, n: int, p) -> None:
    r = Rooms(b, p, 0).plan("""
##D##w##
#..%k..#
#p.%s.^#
#x.%f.^#
#..%%.^#
#.....^#
#F.....#
#%%-%%%#
#sO..KQ#
#.Oo...#
#.O...K#
#..__KQ#
#M.__..#
#W#dD#W#""", {"M": ("magazine_rack", "sack", 10, "in the tea room"), "F": ("home_fridge", "sack", 10, "in the back"), "O": "reception_counter"},
        {"k": "east", (4, 2): "east", "f": "east", "F": "east", "O": "east", (1, 8): "south", "M": "north", (5, 8): "east", (5, 11): "east", (6, 10): "south", (6, 9): "north", "p": "east", "Q": "south"},
        [{}, {(5, 8): ".", (6, 9): "K"}, {(1, 2): "."}][n])
    r.put(3, 10, 1, "bar_stool", "west"), r.cloth(3, 7, "south"), r.pane(6, 13)
    # The family's rooms: first the child's
    r = Rooms(b, p, 1).plan("""
###w##w#
#......#
#t,,,%0#
#,,,1%0#
#ul,2%0#
#,,,3%0#
#b,,,%.#
#=-==%.#
#x.....#
#,,,u,,#
#,,ul,,#
#e,,,,4#
#......#
#WWWWWW#""", {"t": ("tansu", "locker", 12, "a child's clothes"), "1": LEFT % "satchel", "2": LEFT % "yellow_cap", "3": LEFT % "notebook", "4": LEFT % "sewing_box"},
        {"t": "east", "1": "west", "2": "west", "3": "west", (1, 4): "east", (2, 4): "south", (4, 9): "south", (3, 10): "east", (5, 10): "west", "4": "west", "b": "south", "e": "east"},
        [{}, {(4, 9): ",", (5, 10): "u", (1, 6): ",", (1, 5): "b"}, {(1, 11): ",", (1, 9): "e", (6, 11): ",", (6, 9): "4"}][n])
    r.slide(*[((3, 7),), ((1, 7),), ((4, 7),)][n])


# ---------------------------------------------------------------- 垂氷亭

def tsurara(b: Wild, n: int, p) -> None:
    # The one room they kept warm: the mats up round the stove, boards sawn to its length
    r = Rooms(b, p, 0).plan("""
#w#####wD###
#T%<<<<..Fk#
#.:<<<<...s#
#%:%%%%...f#
#..........#
#x.......X.#
#=-=%...%%%#
#b,b%...R..#
#,,,%...X..#
#,z,%...:..#
#,,X%...%.J#
#Zuy%___%..#
#Z..%___%..#
#WWW#D:D#WW#""", {"F": ("home_fridge", "sack", 10, "in the kitchen"), "y": ("clothes_basket", "suitcase", 12, "by the stove")},
        {"T": "south", "F": "south", "R": "west", "z": "north", "X": "west", "b": "south", "y": "west", "u": "north", "k": "south", "J": "west", "e": "south"},
        [{}, {(3, 7): ",", (1, 9): "e", (3, 10): ",", (1, 10): "X"}, {(1, 12): ".", (9, 5): ".", (2, 11): ",", (1, 9): "u"}][n])
    r.floor(BOARDS, range(1, 4), range(8, 11))
    r.door(2, 3, "south")
    # Where the chests stood; where they sawed
    r = Rooms(b, p, 1).plan("""
##w##w###w##
#..<<<<.%X.#
#..<<<<.:..#
#..%%%%.%%%#
#..........#
#.........X#
#==-=%==-==#
#,,,,%,,,ZZ#
#e,,,%,,,Z,#
#e,,,%,x,,,#
#1,,,%,X,,,#
#3,,,%,,,,,#
#....%..2..#
#WWWW#WWWWW#""", {"1": LEFT % "sewing_box", "2": LEFT % "work_boots", "3": LEFT % "sun_hat"}, {"e": "east", "1": "east", "2": "east", "3": "east", "X": "west"},
        [{}, {(1, 8): "1", (1, 10): "e", (9, 8): ",", (10, 8): "Z", (8, 12): ".", (9, 12): "2"}, {(4, 8): "e", (4, 9): "e", (1, 8): ",", (7, 10): ",", (8, 9): "X"}][n])
    # The last chest, and the rails of the gallery brought in
    r = Rooms(b, p, 2).plan("""
##w##w###w##
#..0000.%..#
#..0000.:.X#
#..%%%%.%%%#
#..........#
#..........#
#==-=%==-==#
#,,,,%,,,,,#
#,,1,%,,,,,#
#,t,,%,,,,,#
#,X2,%,,,,,#
#,,,,%,,,,,#
#....%.....#
#WWWW#WDWWW#""", {"t": ("tansu", "locker", 12, "the last chest"), "1": LEFT % "blanket", "2": LEFT % "photograph"}, {"t": "east", "1": "east", "2": "west", "X": "west"},
        [{}, {(3, 8): ",", (3, 11): "1", (2, 10): ",", (1, 11): "X"}, {(2, 9): ",", (3, 9): "t", (3, 8): ",", (4, 8): "1", (3, 10): ",", (4, 10): "2"}][n])
    for v in (1, 2):
        r.clear(7, v, 1, "timber_rail")
    for v in (7, 8, 9) if n != 1 else (8, 9):
        r.put(10, v, 1, "timber_rail[make=wood]", "west")
    r.drift(range(6, 11), range(9, 13), lambda u, v: 1.5 * (v - 9.7) - .8 * abs(u - 7.3), (62, 65, 68)[n], {(7, 12): 1, (7, 11): 2})
    r.open(7, 13)
    r.marker(*((3, 5), (8, 5), (2, 5))[n], .35)


def furnish(b: Wild, n: int, street) -> None:
    """Dressing ``n``."""
    H = street.HOUSES
    for make, name in ((yukimachi, "W1"), (sakaya, "E1"), (sekirei, "W2"), (shimotsuki, "E2"), (kissa, "W3"), (tsurara, "E3")):
        make(b, n, H[name])
