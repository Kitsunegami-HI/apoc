"""Timber inns of the hot springs, as plans: a storey is a block of letters, a roof a few courses. The plans' north is the back, their front to the
south; ``turned`` gives a template that looks elsewhere.

Letters: ``#`` a wall, outside if there is nothing beyond it, ``%`` one inside; ``W`` ``w`` ``G`` windows two high, one high at head height, three high; ``L`` lattice;
``D`` ``d`` a sliding door shut, open; ``=`` a shoji door shut, ``-`` ``:`` the same line open; ``.`` boards, ``,`` mats, ``'`` tiles, ``_`` stone one lower;
``~`` hot water in the floor; ``<`` ``>`` ``^`` ``v`` stairs that climb that way, ``0`` the hole over them; ``q`` a bed (two cells). The rest are things (THINGS); a storey says
what else a letter is (``more``: a name, or (name, what it holds, base) for one that is searched) and which way it looks (``turn``, by letter or by cell).
"""
from __future__ import annotations

from .wild_kit import *
from .wild_kit import BIG_SPECS, dice, roll, split
from nbt_writer import _states

SIDES = {"north": (0, -1), "south": (0, 1), "west": (-1, 0), "east": (1, 0)}
THINGS = {
    "t": "tansu", "l": "low_table", "u": "floor_cushion", "n": "tv_old", "c": "cardboard_boxes", "p": "paper_box_stack", "h": "shoe_rack", "R": "reception_counter", "S": "commercial_safe",
    "B": "steel_bookshelf[condition=empty]", "k": "kitchen_counter", "s": "kitchen_sink", "f": "kitchen_stove", "F": "home_fridge", "T": "toilet_home", "a": "barracks_washbasin", "j": "bath_bucket",
    "y": "clothes_basket", "m": "mess_bench", "x": "crate_stack", "g": "laundry_rack", "z": "field_stove[state=off]", "C": "chest_freezer", "r": "washing_machine",
}
WALLS = "#%WwLDd:=-G"
SOLID = "#%WwLRG"
FLOORS = {".": "pier_timber_planks", ",": "tatami", "'": "clinical_tile", "_": "valley_stone"}
LOOSE = "luxj"                                                          # stand about, turned by chance


def rows(art: str) -> list[str]:
    out = art.strip("\n").split("\n")
    assert len({len(r) for r in out}) == 1, f"rows of {sorted({len(r) for r in out})} letters:\n{art}"
    return out


def letters(art: list[str]):
    """What letter a plan has at (i, k): a space outside it."""
    return lambda i, k: art[k][i] if 0 <= k < len(art) and 0 <= i < len(art[0]) else " "


def floor_of(at, i: int, k: int) -> str:
    """What the floor is under a thing: as the nearest cell of its room that says so."""
    seen, todo = {(i, k)}, [(i, k)]
    while todo:
        p, q = todo.pop(0)
        if at(p, q) in FLOORS:
            return at(p, q)
        for dx, dz in SIDES.values():
            n = (p + dx, q + dz)
            if n not in seen and at(*n) not in WALLS + " ":
                seen.add(n)
                todo.append(n)
    return "."


class House:
    """One house; (x0, z0) the plans' north-western corner. ``wall``: outside, ``low``: its lowest row (None: as the rest); ``inner``: walls inside; ``fate``: of its windows how
    many are whole, broken, boarded up."""

    def __init__(self, b: Wild, x0: int, z0: int, wall: str = "inn_wall", low: str | None = "town_wood_siding", inner: str = "inn_wall", fate: tuple[int, int, int] = (5, 4, 1), seed: int = 1):
        self.b, self.x0, self.z0, self.wall, self.low, self.inner, self.fate, self.seed = b, x0, z0, wall, low, inner, fate, seed

    def _luck(self, x: int, y: int, z: int) -> float:
        return roll(dice(self.seed ^ self.b.dice, x, y, z))

    def _glass(self, x: int, y: int, z: int) -> str:
        r = self._luck(x // 2, y, z // 2) * sum(self.fate)
        return "whole" if r < self.fate[0] else "broken" if r < self.fate[0] + self.fate[1] else "boarded"

    def storey(self, art: str, y: int, base: bool = False, more: dict | None = None, turn: dict | None = None, glass: dict | None = None) -> None:
        """A storey whose floor lies at ``y``, three high. ``base``: it stands on the ground, on a footing of stone. ``glass``: how a window at a cell is, whatever chance says."""
        b, art, more, turn, glass = self.b, rows(art), more or {}, turn or {}, glass or {}
        at = letters(art)

        for k, row in enumerate(art):
            for i, ch in enumerate(row):
                if ch != " ":
                    # Over a flight the floor stays open: its last step lies in it.
                    for up in range(1 if ch == "0" or ch in "<>^v" and not base else 0, 4):
                        b.set(self.x0 + i, y + up, self.z0 + k, AIR)
        beds = set()
        for k, row in enumerate(art):
            for i, ch in enumerate(row):
                if ch in " 0":
                    continue
                x, z = self.x0 + i, self.z0 + k
                if ch in WALLS:
                    self._wall(at, i, k, x, y, z, ch, base, glass)
                    continue
                floor = floor_of(at, i, k)
                if base:
                    b.set(x, y - 1, z, "valley_stone")
                if ch in "<>^v":
                    way = {"<": "west", ">": "east", "^": "north", "v": "south"}[ch]
                    dx, dz = SIDES[way]
                    n = 0
                    while at(i - (n + 1) * dx, k - (n + 1) * dz) == ch:
                        n += 1
                    b.set(x, y + 1 + n, z, "town_wood_stairs", {"facing": way, "half": "bottom"})
                    if base:                                            # the lowest is boarded up below
                        b.set(x, y, z, FLOORS["."])
                        for under in range(1, n + 1):
                            b.set(x, y + under, z, "town_wood_siding")
                    continue
                if ch == "~":
                    b.set(x, y - 1, z, "spring_stone")
                    b.set(x, y, z, WATER)
                    continue
                if floor == "_":
                    b.set(x, y - 1, z, "valley_stone")
                    b.set(x, y, z, AIR)
                else:
                    b.set(x, y, z, FLOORS[floor], {"facing": ("south", "east")[(i // 2 + k) % 2]} if floor == "," else None)
                if ch not in FLOORS:
                    self._thing(at, i, k, ch, floor, y, beds, more, turn)

    def things(self, art: str, y: int, more: dict | None = None, turn: dict | None = None) -> None:
        """Only the things of a plan, into a storey that stands: its walls, floors and stairs are left as they are."""
        art, beds = rows(art), set()
        at = letters(art)
        for k, row in enumerate(art):
            for i, ch in enumerate(row):
                if ch not in WALLS + " 0~<>^v" and ch not in FLOORS:
                    self._thing(at, i, k, ch, floor_of(at, i, k), y, beds, more or {}, turn or {})

    def _thing(self, at, i, k, ch, floor, y, beds, more, turn) -> None:
        b, x, z, up = self.b, self.x0 + i, self.z0 + k, y if floor == "_" else y + 1
        if ch == "q" and "q" not in more:
            if (i, k) not in beds:
                deep = at(i, k + 1) == "q"
                beds |= {(i, k), (i, k + 1) if deep else (i + 1, k)}
                b.thing("futon", x, up, z, turn.get((i, k)) or ("south" if deep else "east"))
            return
        what = more.get((i, k)) or more.get(ch) or THINGS.get(ch)
        assert what, f"no such letter: {ch!r} at {(i, k)}"
        name, *find = what if isinstance(what, tuple) else (what,)
        near = [s for s, (dx, dz) in SIDES.items() if at(i + dx, k + dz) in SOLID]
        way = turn.get((i, k)) or turn.get(ch) or (list(SIDES)[int(4 * self._luck(x, y, z))] if ch in LOOSE else OPP[near[0]] if near else "south")
        plain, props = split(name)
        if find:
            b.find(x, z, up, name, find[0], find[1], way, find[2] if len(find) > 2 else "")
        elif plain in BIG_SPECS:
            b.thing(plain, x, up, z, way, **props)
        else:
            b.set(x, up, z, plain, {**props, **({"facing": way} if "facing" in (_states(plain) or {}) else {})})

    def _wall(self, at, i, k, x, y, z, ch, base, glass) -> None:
        b = self.b
        outside = [s for s, (dx, dz) in SIDES.items() if at(i + dx, k + dz) == " "]
        mine = self.wall if outside else self.inner
        if outside:
            way = outside[0]
        else:                                                           # the side that is a room, not the wall going on
            free = [s for s in ("south", "north", "west", "east") if at(i + SIDES[s][0], k + SIDES[s][1]) not in WALLS]
            way = ("south" if "south" in free or "north" in free else "west") if ch in "=-Dd:" else (free or ["south"])[0]
        door = ch in "Dd:=-"
        if base:
            b.set(x, y - 1, z, "valley_stone")
        b.set(x, y, z, FLOORS["."] if door else "valley_stone" if base else mine)
        for up in (1, 2, 3):
            b.set(x, y + up, z, self.low if up == 1 and outside and self.low and ch in "#w" else mine)
        if ch in "WG":
            for up in (1, 2) if ch == "W" else (1, 2, 3):
                b.set(x, y + up, z, "window_ribbon", {"facing": way, "condition": glass.get((i, k)) or self._glass(x, y, z)})
        elif ch == "w":
            b.set(x, y + 2, z, "window_ribbon", {"facing": way, "condition": glass.get((i, k)) or self._glass(x, y, z)})
        elif ch == "L":
            for up in (1, 2):
                b.set(x, y + up, z, "lattice_panel", {"facing": way, "condition": "whole"})
        elif ch in "Dd=":
            # Two beside each other part in the middle; in a row the hinges take turns.
            along = {"north": (1, 0), "south": (-1, 0), "west": (0, -1), "east": (0, 1)}[way]
            n = 0
            while at(i - (n + 1) * along[0], k - (n + 1) * along[1]) in ("Dd" if ch in "Dd" else "="):
                n += 1
            name = "shoji_door" if ch == "=" else "sliding_door_wood"
            for half, up in (("lower", 1), ("upper", 2)):
                b.set(x, y + up, z, name, {"facing": way, "half": half, "hinge": "left" if n % 2 == 0 else "right", "open": "true" if ch == "d" else "false", "powered": "false"})
        elif ch in ":-":
            for up in (1, 2):
                b.set(x, y + up, z, AIR)


# ---------------------------------------------------------------- roofs: courses of roof_snow_slope, counted from the eave

def course(b: Wild, x: int, y: int, z: int, k: int, way: str, piece: str = "", gone=()) -> None:
    """A piece of course ``k`` of a roof with its eave at ``y`` that climbs to ``way``. ``piece``: ``edge``, ``ridge``, ``outer_left`` …"""
    if (x, z) not in gone:
        b.set(x, y + k // 2, z, "roof_snow_slope", {"facing": way, "slope": ("high" if k % 2 else "low") + (f"_{piece}" if piece else "")})


def ring(b: Wild, x0: int, x1: int, z0: int, z1: int, y: int, k: int, gone=()) -> None:
    """A course that goes round, its hips with it."""
    for x in range(x0 + 1, x1):
        course(b, x, y, z0, k, "south", gone=gone)
        course(b, x, y, z1, k, "north", gone=gone)
    for z in range(z0 + 1, z1):
        course(b, x0, y, z, k, "east", gone=gone)
        course(b, x1, y, z, k, "west", gone=gone)
    for x, z, way, piece in ((x0, z0, "south", "outer_left"), (x1, z0, "south", "outer_right"), (x1, z1, "north", "outer_left"), (x0, z1, "north", "outer_right")):
        course(b, x, y, z, k, way, piece, gone)


def roof(b: Wild, x0: int, x1: int, z0: int, z1: int, y: int, hip: int = 0, wall: str = "inn_wall", gone=(), gables: tuple[int, ...] | None = None, along: str = "x") -> int:
    """A roof over the box of its eaves (inclusive), its ridge ``along`` x or z: the first ``hip`` courses go round, above them, or from the eave on, it has gables of ``wall`` at
    these places along it (None: one in from each end of the ridge, which lies over the last course that goes round). Gives back the ridge's y."""
    assert along == "x" or not hip, "hips only round a ridge along x"
    side = along == "z"
    a0, a1, c0, c1 = (z0, z1, x0, x1) if side else (x0, x1, z0, z1)      # along it, and across
    up, down = ("east", "west") if side else ("south", "north")
    cell = lambda a, c: (c, a) if side else (a, c)
    out, k = max(hip - 1, 0), 0
    ends = gables if gables is not None else (a0 + out + 1, a1 - out - 1)
    while 2 * k < c1 - c0 + 1:
        lo, hi, high = c0 + k, c1 - k, y + k // 2
        if k < hip:
            ring(b, x0 + k, x1 - k, z0 + k, z1 - k, y, k, gone)
        else:
            for a in range(a0 + out, a1 - out + 1):
                for c, way in ((lo, up),) if lo == hi else ((lo, up), (hi, down)):
                    x, z = cell(a, c)
                    piece = "ridge" if lo == hi else "edge" if hi - lo == 1 else ""
                    if a in ends and (hip or not b.free(x, high - 1, z)):     # closed where it stands on the gable
                        piece = f"{piece}_gable".lstrip("_")
                    course(b, x, y, z, k, way, piece, gone)
            for a in ends:
                for c in range(lo + 1, hi):
                    x, z = cell(a, c)
                    if b.free(x, high, z) and (x, z) not in gone:
                        b.set(x, high, z, wall)
        k += 1
    return y + (k - 1) // 2


def turned(b: Wild, quarter: int) -> Wild:
    """The template turned: by 1 its south front looks west, by 3 east."""
    for _ in range(quarter % 4):
        c = Wild(b.d, b.w, b.top, b.low, b.dice)
        spin = lambda x, y, z: (b.d - 1 - z, y, x)
        flat = lambda at: (b.d - 1 - at[1], at[0], *at[2:])
        c.cells = {spin(*at): (n, _spun(p), t) for at, (n, p, t) in b.cells.items()}
        c.swaps = [(spin(*at), n, _spun(p), t) for at, n, p, t in b.swaps]
        c.rules, c.hung, c.trim = list(b.rules), {spin(*at) for at in b.hung}, {spin(*at) for at in b.trim}
        told = lambda at: {"at": spin(*at), "plan": (b.d - 1 - at[2], at[1] + b.low, at[0])}
        c.finds = [{**f, **told(f["at"])} for f in b.finds]
        c.markers = [{**m, **told(m["at"])} for m in b.markers]
        c.ways = [(flat(one), flat(other), None if within is None else {flat(at) for at in within}) for one, other, within in b.ways]
        c.kept, c.hollows = {(b.d - 1 - z, x) for x, z in b.kept}, {(b.d - 1 - z, x) for x, z in b.hollows}
        b = c
    return b


def _spun(props: dict[str, str]) -> dict[str, str]:
    p = dict(props)
    for key in ("facing", "root"):
        if p.get(key) in CW:
            p[key] = CW[p[key]]
    if p.get("axis") in ("x", "z"):
        p["axis"] = "z" if p["axis"] == "x" else "x"
    if "north" in p:
        p["east"], p["south"], p["west"], p["north"] = p["north"], p["east"], p["south"], p["west"]
    return p
