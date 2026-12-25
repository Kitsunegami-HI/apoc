"""What a street of hot spring inns needs beyond house_kit: houses that look at the street from either bank, their pents and galleries, gables, side windows, icicles.

A house of the street is drawn from its front, once, whichever bank it stands on. **Its own frame**: ``u`` along the front from the left end to the right as one sees
it from the street, ``v`` from its back wall (0) to its front wall (13), y as in the whole; its front looks south, the street lies at v 14 and on. ``Plot.view(b)`` is the
whole seen that way: what is set there comes out turned, and so does which way it looks.

``Plot``   what is known of a house without building it: where it stands, its storeys as letters (house_kit's), the heights of its floors.
``Lot``    builds one by itself, in a template with two blocks round it and four before it, and puts it into the street.
``Front``  the whole from before one house.
"""
from __future__ import annotations

from dataclasses import dataclass, field

from .house_kit import FLOORS, WALLS, House, course, letters, roof, rows, turned
from .wild_kit import *
from .wild_kit import BIG_SPECS, bumps, dice, roll, split

VB, FR, DEEP_ = 2, 15, 14                                               # in a Lot's own template: the row of its back wall, of its front wall; how deep a house is
STAIRS = "<>^v0"
DOORS = "Dd:"
WINDOW = F + "window_ribbon"
PLAIN = {F + n for n in ("inn_wall", "inn_wall_worn", "town_wood_siding")}
OPEN = {AIR, VOID}


def luck(seed: int, *at: int) -> float:
    return roll(dice(seed, *at, *(0,) * (3 - len(at))))


# ---------------------------------------------------------------- where a house stands

class Front:
    """The whole from before one house, in the frame of that house: set, get, thing, find and the rest as Wild has them, and all of it lands turned."""

    def __init__(self, b: Wild, plot: Plot):
        self.b, self.plot, self.dice, self.low, self.top = b, plot, b.dice, b.low, b.top
        self.out = CCW if plot.bank == "west" else CW                   # which way in the whole a way in here is
        self.back = CW if plot.bank == "west" else CCW

    def _props(self, props: dict[str, str], ways: dict[str, str]) -> dict[str, str]:
        p = dict(props)
        if p.get("facing") in ways:
            p["facing"] = ways[p["facing"]]
        if p.get("axis") in ("x", "z"):
            p["axis"] = "z" if p["axis"] == "x" else "x"
        return p

    def set(self, u, y, v, name, props=None, nbt=None):
        if "[" in name or ":" not in name:
            name, more = split(name)
            props = {**more, **(props or {})}
        x, z = self.plot.at(u, v)
        self.b.set(x, y, z, name, self._props({str(k): str(w) for k, w in (props or {}).items()}, self.out), nbt)

    def get(self, u, y, v):
        x, z = self.plot.at(u, v)
        name, props, nbt = self.b.get(x, y, z)
        return name, self._props(props, self.back), nbt

    def free(self, u, y, v) -> bool:
        return self.b.free(*self._at(u, y, v))

    def inside(self, u, v) -> bool:
        return self.b.inside(*self.plot.at(u, v))

    def roll(self, u, v, n=0) -> float:
        return self.b.roll(*self.plot.at(u, v), n)

    def _at(self, u, y, v):
        x, z = self.plot.at(u, v)
        return x, y, z

    def thing(self, name, u, y, v, facing, loot=None, over=False, hangs=False, **props):
        """By the least u and the least v of its box."""
        w, _, d = BIG_SPECS[name if ":" in name else F + name]
        long, deep = (w, d) if facing in ("north", "south") else (d, w)
        corners = [self.plot.at(u + i, v + k) for i in (0, long - 1) for k in (0, deep - 1)]
        self.b.thing(name, min(c[0] for c in corners), y, min(c[1] for c in corners), self.out[facing], loot, over, hangs, **props)

    def find(self, u, v, y, block, kind, base, facing="south", note="", by=None, put=True):
        x, z = self.plot.at(u, v)
        self.b.find(x, z, y, block, kind, base, self.out[facing], note, by, put)

    def marker(self, u, v, y, count=(1, 1), chance=1.0, reach=96, radius=4, **nbt):
        x, z = self.plot.at(u, v)
        self.b.marker(x, z, y, count, chance, reach, radius, **nbt)

    def candle(self, u, y, v, many, lit):
        self.b.candle(*self._at(u, y, v), many, lit)

    def smooth(self, one, other):
        """Between these two cells (u, y, v) one is to get without a jump."""
        self.b.smooth(self._at(*one), self._at(*other))


@dataclass(frozen=True)
class Plot:
    """One house of the street. ``z0`` to ``z1``: what it takes along it, ``front``: the x of its front wall, ``ground``: the y of the street before it. ``drawn``: its storeys
    from the ground up: walls, floors, water and stairs in house_kit's letters, and ``h`` for stone of the hall where shoes stand and no half step lies before the boards;
    ``plans``: the same with plain stone there."""
    name: str
    called: str
    bank: str
    z0: int
    z1: int
    front: int
    ground: int
    drawn: tuple[str, ...]
    plans: tuple[str, ...] = field(init=False)

    def __post_init__(self):
        object.__setattr__(self, "plans", tuple(art.replace("h", "_") for art in self.drawn))
        for art in self.plans:
            assert (len(rows(art)), len(rows(art)[0])) == (DEEP_, self.long), f"{self.name}: a storey of {len(rows(art)[0])} x {len(rows(art))}, not {self.long} x {DEEP_}"

    @property
    def long(self) -> int:
        return self.z1 - self.z0 + 1

    @property
    def floors(self) -> tuple[int, ...]:
        """The y of each storey's floor; one's feet are a block higher. Three are clear over it."""
        return tuple(self.ground + 4 * i + 1 for i in range(len(self.drawn)))

    def at(self, u: int, v: int) -> tuple[int, int]:
        """The column (x, z) of the whole."""
        return (self.front - 13 + v, self.z1 - u) if self.bank == "west" else (self.front + 13 - v, self.z0 + u)

    def way(self, way: str) -> str:
        """What a way in its own frame is in the whole: its front looks ``way("south")``."""
        return (CCW if self.bank == "west" else CW)[way]

    def view(self, b: Wild) -> Front:
        return Front(b, self)

    def furnish(self, b: Wild, storey: int, art: str, more: dict | None = None, turn: dict | None = None, seed: int = 1) -> None:
        """Puts the things of ``art`` into a storey (0: at the street). Its walls, doors, water, stairs and wells must be the letters that stand (``plans``); the others are house_kit's, ``more`` and
        ``turn`` as in House.storey, by letter or by (u, v). What lies on the floor there is not touched: for bare boards instead of mats, or a door slid open, set it by ``view``."""
        plan, mine = rows(self.plans[storey]), rows(art)
        built = WALLS + STAIRS + "~ "
        wrong = [(u, v, a, c) for v, (row, own) in enumerate(zip(plan, mine)) for u, (a, c) in enumerate(zip(row, own)) if a != c and (a in built or c in built)]
        assert (len(plan), len(plan[0])) == (len(mine), len(mine[0])) and not wrong, f"{self.name}, storey {storey}: not as it is built (u, v, built, asked): {wrong[:6]}"
        House(self.view(b), 0, 0, seed=seed).things(art, self.floors[storey], more, turn)

    def told(self, b: Wild, storey: int) -> str:
        """The storey as it stands, for whoever furnishes it: u over v, what its floor cells hold told by a letter: ``o`` something stands there."""
        view, y = self.view(b), self.floors[storey]
        out = ["     " + "".join(str(u % 10) for u in range(self.long))]
        for v, row in enumerate(rows(self.plans[storey])):
            out.append(f"{v:3}  " + "".join(ch if ch in WALLS + STAIRS + "~ " or view.free(u, y + (ch != "_"), v) else "o" for u, ch in enumerate(row)))
        return "\n".join(out)


# ---------------------------------------------------------------- one house

class StreetHouse(House):
    """As House, but a street door stands on the stone before it: where the hall behind it is stone too, door and stone are level, and over the door is a lattice up to the
    height of the windows; an opening is three high, for the cloth in it."""

    def _wall(self, at, i, k, x, y, z, ch, base, glass) -> None:
        super()._wall(at, i, k, x, y, z, ch, base, glass)
        if base and ch in DOORS and at(i, k + 1) == " " and at(i, k - 1) == "_":
            b = self.b
            b.set(x, y - 1, z, "valley_stone")
            for up in (0, 1):
                b.set(x, y + up, z, *b.get(x, y + up + 1, z)[:2])
            b.set(x, y + 2, z, *((AIR,) if ch == ":" else ("lattice_panel", {"facing": "south", "condition": "whole"})))


class Lot:
    """Builds the house of a plot. ``walls``: what each storey is walled with, from the ground up; ``low``: the lowest row of a plastered one; ``fate``: how many of its windows are whole, broken,
    boarded; ``open_``: how many of the doors in its front stand open; ``n``: the dressing, by which these come out otherwise; ``high``: how many of its storeys go over the whole house, if not all."""

    def __init__(self, plot: Plot, n: int, seed: int, walls: tuple[str, ...] | str = "inn_wall", low: str | None = "town_wood_siding", fate: tuple[int, int, int] = (5, 4, 1), open_: float = 0, high: int | None = None):
        storeys = high or len(plot.plans)
        self.plot, self.L, self.seed = plot, plot.long, seed
        walls = (walls,) * storeys if isinstance(walls, str) else walls
        assert len(walls) == storeys, plot.name
        self.walls, self.wall, self.T = walls, walls[-1], 4 * storeys + 1
        b = self.b = Wild(self.L + 4, 20, self.T + 22, -1, dice=seed)
        self.h = StreetHouse(b, 2, VB, low=low, fate=fate, seed=seed + 1000 * n)
        for i, art in enumerate(plot.plans[:storeys]):
            self.h.wall, self.h.low = walls[i], None if walls[i] == "town_wood_siding" else low
            *back, front = rows(art)                                    # a door stood open when they went, or was opened since
            front = "".join("d" if ch == "D" and luck(seed + 1000 * n, u, 3, i) < open_ else ch for u, ch in enumerate(front))
            self.h.storey("\n".join([*back, front]), 4 * i + 1, base=i == 0)
        last = rows(plot.plans[storeys - 1])
        for u in range(self.L):                                         # the ceiling, and the wall's last row
            for k in range(DEEP_):
                edge = u in (0, self.L - 1) or k in (0, DEEP_ - 1)
                if edge or last[k][u] not in "<^>v":
                    b.set(2 + u, self.T, VB + k, self.wall if edge else "town_wood_slab[type=top]")
        self._halls()

    def _halls(self) -> None:
        """Half a step from the stone of a hall up to the boards, but where shoes are to stand; and outside a back door."""
        b, art, drawn = self.b, rows(self.plot.plans[0]), rows(self.plot.drawn[0])
        for v, row in enumerate(art):
            for u, ch in enumerate(row):
                if ch == "_" and art[v - 1][u] not in WALLS + "_" and drawn[v][u] != "h":
                    b.set(2 + u, 1, VB + v, "town_wood_slab[type=bottom]")
                out = (0, -1) if v == 0 else (-1, 0) if u == 0 else (1, 0) if u == self.L - 1 else None
                if ch in "Dd" and out:
                    b.set(2 + u + out[0], 1, VB + v + out[1], "valley_stone_slab[type=bottom]")

    def _wells(self) -> None:
        """A rail along each open side of a well that stairs come up through, but where they arrive."""
        for i, art in enumerate(self.plot.plans):
            plan = rows(art)
            at = letters(plan)
            if "0" not in art:
                continue
            below = letters(rows(self.plot.plans[i - 1]))
            for v, row in enumerate(plan):
                for u, ch in enumerate(row):
                    if ch != "0":
                        continue
                    up = {"<": (-1, 0), ">": (1, 0), "^": (0, -1), "v": (0, 1)}[below(u, v)]
                    for way, (du, dv) in (("west", (-1, 0)), ("east", (1, 0)), ("north", (0, -1)), ("south", (0, 1))):
                        if (du, dv) != up and at(u + du, v + dv) in FLOORS:
                            self.b.set(2 + u + du, 4 * i + 2, VB + v + dv, "timber_rail", {"facing": way, "make": "bare"})

    # ---- before the front
    def pent(self, i: int, u0: int = 0, u1: int | None = None) -> None:
        """The narrow roof under storey ``i`` (1: the second), from u0 to u1."""
        for u in range(2 + u0, 3 + (self.L - 1 if u1 is None else u1)):
            course(self.b, u, 4 * i, FR + 2, 0, "north")
            course(self.b, u, 4 * i, FR + 1, 1, "north")

    def gallery(self, i: int, gone: float = .06, u0: int = 0, u1: int | None = None) -> None:
        """One in the open on the pent under storey ``i``; a ``D`` in the front of that storey's plan leads on to it. ``gone``: how much of its rail is broken; of a longer piece only the stumps at its ends are left."""
        span = range(2 + u0, 3 + (self.L - 1 if u1 is None else u1))
        out = [luck(self.seed, u // 2, i, 7) < gone for u in span]
        for k, u in enumerate(span):
            self.b.set(u, 4 * i + 1, FR + 1, "town_wood_slab[type=top]")
            if not all(out[max(0, k - 1):k + 2]):
                self.b.set(u, 4 * i + 2, FR + 1, "timber_rail", {"facing": "north", "make": "broken" if out[k] else "wood"})

    def glazed(self, i: int, u0: int = 0, u1: int | None = None, fate: tuple[str, ...] | None = None) -> None:
        """A gallery with sliding windows all along, a block before the wall: behind them the old front is gone but for its posts. ``fate``: how each bay of them is."""
        b, y, a, e = self.b, 4 * i + 1, 2 + u0, 2 + (self.L - 1 if u1 is None else u1)
        for u in range(a, e + 1):
            post = u in (a, e) or (u - a) % 5 == 0
            b.set(u, y, FR + 1, "inn_wall" if post else "pier_timber_planks")
            for up in (1, 2, 3):
                if post or up == 3:
                    b.set(u, y + up, FR + 1, self.walls[i])
                    if up < 3 and b.get(u, y + up, FR)[0] == WINDOW:
                        b.set(u, y + up, FR, self.walls[i] if u in (a, e) else AIR)
                else:
                    b.set(u, y + up, FR + 1, "window_ribbon", {"facing": "south", "condition": self.h._glass(u, y, FR + 1) if fate is None else fate[(u - a) // 5 % len(fate)]})
                    if b.get(u, y + up, FR)[0] == WINDOW:
                        b.set(u, y + up, FR, AIR)

    # ---- over it
    def roofed(self, kind: str, left: int = 1, right: int = 1, hip: int = 4, gone=()) -> None:
        """``left`` and ``right``: how far it goes over the sides, as one sees it from the street. ``eaves``: its ridge along the street; ``front``: a gable to the street; ``hip``: hips below, gables at its ends
        over them; ``hipfront``: the same with its gable to the street; ``steep``: a steep one, its gable to the street."""
        b, T, L = self.b, self.T, self.L
        x0, x1 = 2 - left, L + 1 + right
        if kind == "eaves":
            roof(b, x0, x1, 0, 17, T, wall=self.wall, gables=(2, L + 1), gone=gone)
        elif kind == "hip":
            roof(b, x0, x1, 0, 17, T, hip=hip, wall=self.wall, gone=gone)
        elif kind == "front":
            roof(b, x0, x1, 0, 17, T, wall="town_wood_siding", gables=(VB, FR), along="z", gone=gone)
        elif kind == "hipfront":
            d = x1 - x0 + 1
            t = Wild(18, d, 12, -2, dice=self.seed)
            roof(t, 0, 17, 0, d - 1, 0, hip=hip, wall=self.wall)
            for (x, y, z), (name, props, _) in turned(t, 1).cells.items():
                if name != VOID and (x0 + x, z) not in gone:
                    b.set(x0 + x, T + y - 2, z, name, props)
        else:
            assert kind == "steep" and L % 2 == 0, kind
            for v in range(1, 17):                                      # a block over the wall: the outermost course is the one with boards under it
                for k in range(L // 2):
                    for u, way in ((2 + k, "east"), (L + 1 - k, "west")):
                        b.set(u, T + k, v, "roof_snow_stairs", {"facing": way, "half": "bottom"})
                for u, way, on in ((1, "east", left), (L + 2, "west", right)):
                    if on:
                        b.set(u, T - 1, v, "roof_snow_stairs", {"facing": way, "half": "top"})
            for v in (VB, FR):
                for k in range(L // 2):
                    for u in range(3 + k, L + 1 - k):
                        b.set(u, T + k, v, "town_wood_siding")
        cornice(b, self.L, T)

    def gable(self, u0: int, u1: int, broken: bool = True) -> None:
        """A steep gable on the slope to the street, as wide as u0 to u1, a window of three in it; ``broken``: the middle one. Its wall stands on a beam a block before the
        front, over the edge of the gallery there; the roof goes a block over that."""
        b, T, u0, u1 = self.b, self.T, u0 + 2, u1 + 2
        for u in range(u0, u1 + 1):
            j, top = min(u - u0, u1 - u), u - u0 == u1 - u
            way = "east" if u - u0 < u1 - u else "west"
            for v in range(FR + 2, 8, -1):
                k = FR + 2 - v
                if 2 * j + 1 <= k or b.get(u, T + j, v)[0] not in OPEN | {F + "roof_snow_slope"}:
                    break                                               # under the slope from here on, or at what stands behind it
                for y in range(T, T + k // 2 + 1):
                    if "roof_snow" in b.get(u, y, v)[0]:
                        b.set(u, y, v, AIR)
                if top:
                    b.set(u, T + j, v, "roof_snow_slope", {"facing": "east", "slope": "low_ridge"})
                else:
                    b.set(u, T + j, v, "roof_snow_stairs", {"facing": way, "half": "bottom"})
                if v == FR + 1:
                    for y in range(T, T + j):
                        b.set(u, y, v, "town_wood_siding" if y > T else "town_wood_slab[type=double]")
        m = (u0 + u1) // 2
        for u in (m - 1, m, m + 1):
            b.set(u, T + 1, FR + 1, "window_ribbon", {"facing": "south", "condition": "broken" if u == m and broken else "whole"})

    # ---- the door
    def porch(self, u: int, sign: str, variant: int = 0) -> None:
        """Over the street door, ``u`` its left column; the pent is cut out for it and a block more on both sides, and the board with the name hangs over its ridge."""
        b, u = self.b, u + 2
        for a in range(u - 1, u + 6):
            for v in (FR + 1, FR + 2):
                for y in range(1, 5):
                    b.set(a, y, v, AIR)
        b.thing("karahafu_porch", u, 1, FR + 1, "south", variant=variant)
        b.thing("inn_sign", u + 1, 6, FR + 2, "south", of=sign)

    def board(self, name: str, u: int, y: int, v: int, **props) -> None:
        """A sign before the front; ``v``: 1 right before the wall, 2 at the edge of the pent. It takes the place of what is there."""
        for a in range(3):
            there = self.b.get(2 + u + a, y, FR + v)[0]
            assert there in OPEN | {F + "roof_snow_slope", F + "timber_rail"}, f"{self.plot.name}: {there} is where its sign is to hang"
        self.b.thing(name, 2 + u, y, FR + v, "south", over=True, **props)

    def cloth(self, u: int, text: int = 1) -> None:
        """A curtain in the upper cell of an open door."""
        assert self.b.get(2 + u, 3, FR)[0] == AIR, f"{self.plot.name}: no open door at u {u}"
        self.b.set(2 + u, 3, FR, "noren", {"facing": "south", "text": text})

    # ---- its sides
    def windows(self, which: str, storeys: tuple[int, ...], spans: tuple[tuple[int, int], ...] = ((3, 4), (6, 7), (10, 13)), high: int = 2, same: bool = False) -> None:
        """Windows where a side stands free: ``left`` or ``right`` as one sees it from the street; ``spans``: from which row to which, as the template counts them (its back wall is VB); ``high``: one or two; ``same``: alike in all dressings, for a side that lies on a cut."""
        b, u, way = self.b, {"left": 2, "right": self.L + 1}[which], {"left": "west", "right": "east"}[which]
        seed, self.h.seed = self.h.seed, self.seed if same else self.h.seed
        for i in storeys:
            plan = rows(self.plot.plans[i])
            for a, e in spans:
                for v in range(a, e + 1):
                    inner = plan[v - VB][1 if which == "left" else -2]
                    if inner in WALLS + "<>^v":
                        continue                                        # a wall inside meets it there, or a flight goes up along it
                    for y in (4 * i + 3,) if high == 1 else (4 * i + 2, 4 * i + 3):
                        assert b.get(u, y, v)[0] in PLAIN, f"{self.plot.name}: {b.get(u, y, v)[0]} where a side window is to be, storey {i}, v {v - VB}"
                        b.set(u, y, v, "window_ribbon", {"facing": way, "condition": self.h._glass(u + 31 * i, y, v)})
        self.h.seed = seed

    def trimmed(self) -> None:
        """A wall of boards has no frame of its own: timber over and under each opening in it."""
        b = self.b
        hole = lambda name, props: not bumps(name, props) or name.endswith(("window_ribbon", "_door", "lattice_panel"))
        for (x, cy, z), (name, _, _) in list(b.cells.items()):
            if name == F + "town_wood_siding" and (x in (2, self.L + 1) or z in (VB, FR)) and cy + b.low < self.T:
                near = [b.cells.get((x, cy + d, z), (F + "inn_wall", {}, None))[:2] for d in (-1, 1)]
                if any(hole(*cell) for cell in near):
                    b.set(x, cy + b.low, z, "town_wood_slab[type=double]")

    def worn(self, patches) -> None:
        """Plaster come off in whole panels of the front: (u0, u1, y0, y1), y from the street up."""
        for u0, u1, y0, y1 in patches:
            for u in range(u0 + 2, u1 + 3):
                for y in range(y0, y1 + 1):
                    if self.b.get(u, y, FR)[0] == F + "inn_wall":
                        self.b.set(u, y, FR, "inn_wall_worn")

    # ---- into the street
    def paste(self, w: Wild) -> None:
        """Puts it where its plot is. Between its side walls the lot is its own; what goes over them, eaves, only where nothing stands."""
        self._wells()
        plot = self.plot
        for (x, y, z), (name, props, nbt) in turned(self.b, 3 if plot.bank == "west" else 1).cells.items():
            if name == VOID:
                continue
            v = x - VB if plot.bank == "west" else self.b.d - 1 - x - VB
            at = plot.at(0, v)[0], y - 1 + plot.ground, z + plot.z0 - 2
            if name == AIR and not (plot.z0 <= at[2] <= plot.z1 and 0 <= v < DEEP_):
                continue
            if not plot.z0 <= at[2] <= plot.z1 and w.get(*at)[0] != AIR:
                assert "roof" in name, f"{plot.name}: {name} at {at} runs into {w.get(*at)[0]}"
                continue
            w.set(*at, name, props, nbt)


def cornice(b: Wild, long: int, y: int) -> None:
    """Where a roof lies on the last row of a side wall, at ``y``, the ceiling comes down half a block along it: else one would see the rafters over the wall."""
    for u, inner in ((2, 3), (long + 1, long)):
        for v in range(VB + 1, FR):
            if "roof_snow" in b.get(u, y, v)[0] and b.get(inner, y, v)[:2] == (F + "town_wood_slab", {"type": "top"}):
                b.set(inner, y, v, "town_wood_slab[type=double]")


def clear(w: Wild, plot: Plot) -> None:
    """Asks that every room is as high as it was drawn, whatever has been built beside it since: no roof of a neighbour goes through it."""
    view = plot.view(w)
    for i, y in enumerate(plot.floors):
        for v, row in enumerate(rows(plot.plans[i])):
            for u, ch in enumerate(row):
                for up in (1, 2, 3) if ch in FLOORS else ():
                    there = view.get(u, y + up, v)[0]
                    assert there in (AIR, F + "timber_rail", F + "roof_debris", F + "wood_debris"), f"{plot.name}, storey {i}, (u, v) {(u, v)}: {there} in the room"


def wrapped(w: Wild, plot: Plot, storeys: tuple[int, ...], long: int = 15) -> None:
    """The pents under these storeys go round the southern corner of a house and along its free side."""
    west = plot.bank == "west"
    step, toward, piece = (1, "west", "outer_left") if west else (-1, "east", "outer_right")
    for i in storeys:
        y, z = plot.ground + 4 * i, plot.z1
        def put(x, z, k, way, piece=""):
            if w.get(x, y, z)[0] in (AIR, F + "roof_snow_slope"):
                course(w, x, y, z, k, way, piece)
        for n in range(long):
            put(plot.front - step * n, z + 1, 1, "north"), put(plot.front - step * n, z + 2, 0, "north")
        put(plot.front + step, z + 1, 1, "north", piece), put(plot.front + 2 * step, z + 2, 0, "north", piece)
        put(plot.front + 2 * step, z + 1, 0, toward), put(plot.front + step, z + 2, 0, "north")


# ---------------------------------------------------------------- ice

def ice(w: Wild, seed: int, often, but=()) -> int:
    """Icicles along every eave there is: under the lowest course of a roof where nothing goes on below it, hanging on the side it looks out to. ``often(x, y, z)``: how likely there."""
    put = 0
    for (x, cy, z), (name, props, _) in sorted(w.cells.items()):
        y = cy + w.low
        if name != F + "roof_snow_slope" or props["slope"] != "low" or y - 2 < w.low:
            continue
        out = OPP[props["facing"]]
        dx, _, dz = DIR_VEC[out]
        if not w.inside(x + dx, z + dz) or w.get(x, y - 1, z)[0] != AIR or w.get(x, y - 2, z)[0] != AIR or w.get(x + dx, y, z + dz)[0] != AIR or w.get(x + dx, y - 1, z + dz)[0] != AIR or (x, y - 1, z) in but:
            continue
        if luck(seed, x, y, z) < often(x, y, z):
            r = luck(seed ^ 9, x, y, z)
            w.set(x, y - 1, z, "icicles", {"facing": out, "size": "large" if r < .14 else "medium" if r < .45 else "small"})
            put += 1
    return put
