"""Narrow town houses for the shopping streets: a house is a canvas of its own, four to ten wide and 16 deep, its front to the south.

Fronts, backs and rooms are drawn as pictures in letters, a letter a cell: a front as one sees it from the street, the lowest line
the ground floor; a room as one sees it from above, the street at the bottom. What a letter means stands in PANES, HUNG and in the list each
room brings along. `row` sets houses side by side on a lot; neighbours share the wall between them."""
from lib import blocks as B, signs
from lib.canvas import E, N, S, W, Canvas, Place

# what a letter of a front stands for in the wall itself; the small ones are left to the dice of `fate`, the big ones are fixed
PANES = {
    "s": ("window_sliding", None), "S": ("window_sliding", "broken"), "Z": ("window_sliding", "boarded"), "z": ("window_sliding", "whole"),
    "r": ("window_ribbon", None), "R": ("window_ribbon", "broken"), "Q": ("window_ribbon", "boarded"), "q": ("window_ribbon", "whole"),
    "f": ("window_frosted", None), "F": ("window_frosted", "broken"),
    "g": ("shopfront_glass", None), "G": ("shopfront_glass", "broken"), "X": ("shopfront_glass", "boarded"), "x": ("shopfront_glass", "whole"),
    "=": ("roller_shutter", "closed"), "~": ("roller_shutter", "half"), "%": ("roller_shutter", "bent"), "-": ("roller_shutter", "open"),
}
# … and one cell out before it
HUNG = {
    "x": "window_box_ac", "v": "wall_vent", "d": "downpipe", "e": "electric_meter", "g": "gas_meter", "m": "mailbox_bank",
    "c": "cornice", "i": "concrete_pilaster", "!": "balcony_railing", "L": "caged_ladder", "u": "exhaust_fan[state=off]", "k": "security_camera[state=broken]",
    "p": "barber_pole[state=off]",
}
FATE = ((4, "whole"), (5, "broken"), (2, "boarded"))


def lines(art):
    return [l.rstrip("\n") for l in art.strip("\n").split("\n")]


CHARRED = "burnt_siding"


class House(Canvas):
    """Walls from z `back` to z `front`, floors at the heights `floors`, the last of them the roof's. Every storey may be as high as it likes:
    old timber houses are low, concrete ones high."""

    def __init__(self, name, w, wall, floors=(0, 5, 10), back=4, front=14, seed=0, slab="pier_timber_planks", ground="weathered_concrete",
                 yard="road_gravel_shoulder", awning="red", fate=FATE, doors="shop_door_glass", sides=None):
        super().__init__(w, 16, f"{name}/{seed}")
        self.name_, self.seed, self.wall, self.floors, self.back_, self.front, self.slab = name, seed, wall, floors, back, front, slab
        self.awning, self.fate, self.door_kind, self.ground = awning, fate, doors, ground
        self.trades = signs.OF_HOUSE.get(name, {})
        self.fill(0, 0, 0, w - 1, 0, back, yard); self.fill(0, 0, back, w - 1, 0, front, ground); self.fill(0, 0, front + 1, w - 1, 0, 15, "sidewalk_paver")
        self.sides = sides or {"town_tile_white": "town_plaster_white", "town_tile_brown": "town_plaster_grey"}.get(wall, wall)     # tiles are for the street alone
        self.ring(0, back, w - 1, front, 1, floors[-1], self.sides); self.fill(0, 1, front, w - 1, floors[-1], front, wall)
        for y in floors[1:-1]: self.fill(1, y, back + 1, w - 2, y, front - 1, slab)

    @staticmethod
    def aged(wall): return wall + "_worn" if "plaster" in wall else wall

    lanes = ()                      # the sides of it that are open ground, see `lane`
    inside_door = "apartment_door"

    # ---- the outside -----------------------------------------------------------------------------------------------------------
    def _side(self, side, out=0):
        """x and z of the n-th cell of a wall, counted from the west or the north."""
        if side == S: return lambda n: (n, self.front + out)
        if side == N: return lambda n: (n, self.back_ - out)
        if side == W: return lambda n: (0 - out, self.back_ + n)
        return lambda n: (self.w - 1 + out, self.back_ + n)

    def face(self, side, art, level=0, y=None, door=None, open=None, more=None):
        """Draws in a wall, the lowest line at the foot of a storey (or at y): ` ` leaves it, `.` opens it, `D` is a door (two of them side by side a pair), `|` a post of timber, and see PANES."""
        at, rows, shut, y = self._side(side), lines(art), {}, y or self.floors[level] + 1
        for i, row in enumerate(rows):
            h = y + len(rows) - 1 - i
            for n, ch in enumerate(row):
                x, z = at(n)
                if ch == " ": continue
                if ch in PANES:
                    name, how = PANES[ch]
                    if how is None:
                        how = self.rng.choices([c for _, c in self.fate], [k for k, _ in self.fate])[0]
                        if name == "window_frosted" and how == "boarded": how = "whole"
                    self.put(x, h, z, f"{name}[facing={side},{'state' if name == 'roller_shutter' else 'condition'}={how}]")
                elif ch == ".": self.put(x, h, z, None)
                elif ch == "D": shut.setdefault(n, []).append(h)
                elif ch == "#": self.put(x, h, z, self.wall)
                elif ch == "w": self.put(x, h, z, self.aged(self.wall))
                elif ch == "|": self.put(x, h, z, "pier_timber_planks")
                else: self.put(x, h, z, (more or {})[ch])
        kind = door or self.door_kind
        for n, hs in sorted(shut.items()):
            for h in sorted(hs):
                if h - 1 in hs: continue
                x, z = at(n)
                is_open = self.rng.random() < .5 if open is None else open
                left = n - 1 in shut and h in shut[n - 1]
                if n + 1 in shut and h in shut[n + 1]:
                    first = at(n if side in (S, W) else n + 1)
                    self.doors(first[0], h, first[1], side, kind, is_open)
                elif not left: self.door(x, h, z, side, kind, "left", is_open)

    def hang(self, side, art, level=0, y=None, out=1, more=None):
        """Draws what is fixed to a wall, one cell out: `a` awning, `_` the slab of a balcony, `[` its railing, `(` its panels, `^` a low roof
        of tiles, `t` one of tin, `l` a lantern, `n` a curtain, both with the words of the house, `p` a barber's pole, and see HUNG."""
        at, rows, y = self._side(side, out), lines(art), y or self.floors[level] + 1
        for i, row in enumerate(rows):
            h = y + len(rows) - 1 - i
            for n, ch in enumerate(row):
                if ch == " ": continue
                x, z = at(n)
                if ch == "a": self.back(x, h, z, B.opposite(side), f"awning_{self.awning}")
                elif ch == "_": self.put(x, h, z, f"concrete_canopy[facing={side}]")
                elif ch == "[": self.back(x, h, z, side, "balcony_railing")
                elif ch == "(": self.back(x, h, z, side, "balcony_panel")
                elif ch in "^t": self.put(x, h, z, f"{'roof_tile_grey' if ch == '^' else 'roof_tin_red'}_stairs[facing={B.opposite(side)}]")
                elif ch == "l": self.put(x, h, z, B.facing(signs.lantern(self.trades.get(0)), side))
                elif ch == "n": self.put(x, h, z, B.facing(signs.curtain(self.trades.get(0)), side))
                elif ch in HUNG: self.back(x, h, z, B.opposite(side), HUNG[ch])
                else: self.put(x, h, z, B.facing((more or {})[ch], side))

    def sign(self, x, y, name, side=S, out=1):
        """The name of a trade (lib/signs.py): the board three wide that goes over its door, or, if it has none, its blade, three high; x is its west or north end."""
        px, pz = self._side(side, out)(x)
        self.big(px, y, pz, signs.front(name) or signs.blade(name), side)

    def flat(self, deck="town_roof_felt", high=1, cap="parapet_cap", rim=None):
        y = self.floors[-1]
        self.flat_roof(0, self.back_, self.w - 1, self.front, y, deck, rim or self.sides, high, cap)
        self.fill(0, y, self.front, self.w - 1, y + high, self.front, rim or self.wall)

    def gable(self, tile="roof_tile_grey", ridge="x", over=1, end=None):
        """A tiled roof; its eaves stand out by `over` before and behind. With the ridge along z the gable looks at the street."""
        y, end = self.floors[-1] + 1, end or self.sides
        if ridge == "x": top = self.gable_roof(0, self.back_ - over, self.w - 1, self.front + over, y, "x", tile, end)
        else: top = self.gable_roof(0, self.back_ - over, self.w - 1, self.front + over, y, "z", tile, end, inset=over)
        self.fill(1, y - 1, self.back_ + 1, self.w - 2, y - 1, self.front - 1, self.slab)
        self.note("closed", 0, y, self.back_, self.w - 1, top + 1, self.front)
        return top

    def shield(self, high, wall=None, cap="parapet_cap"):
        """The front carried up as a flat sheet that hides the roof behind it, as the shops of the fifties did."""
        y = self.floors[-1] + 1
        self.fill(0, y, self.front, self.w - 1, y + high - 1, self.front, wall or self.wall)
        if cap: self.fill(0, y + high, self.front, self.w - 1, y + high, self.front, f"{cap}[facing=south]")

    def flank(self, side):
        """Small windows in an outer wall, for a lot may stand at a corner: two a storey, where a room lies behind them."""
        x, inner = (0, 1) if side == W else (self.w - 1, self.w - 2)
        for level in range(len(self.floors) - 1):
            y, n = self.floors[level] + 2, 0
            for z in (self.back_ + 3, self.front - 3, self.back_ + 5, self.front - 1):
                if n == 2 or self.name(x, y, z) not in (self.sides, self.aged(self.sides)) or any(self.get(inner, y + k, z) for k in (0, 1)) \
                        or self.name(x, y, z - 1) == "window_frosted": continue
                how = self.rng.choice(("whole", "whole", "broken"))
                self.put(x, y, z, f"window_frosted[facing={side},condition={how}]"); n += 1

    def patina(self, spots=8, size=5):
        for wall in dict.fromkeys((self.wall, self.sides)):
            if self.aged(wall) != wall: self.wear(0, 1, self.back_, self.w - 1, self.floors[-1] + 3, self.front, wall, self.aged(wall), spots, size)

    def char(self, ash=10, reach=1.45):
        """After a fire: no glass, soot on the floors, and the timber black round every opening and up from it, where the flames came out."""
        holes = [c for c, l in self.cells.items() if B.short(l.state) in ("window_sliding", "window_ribbon", "window_frosted", "shopfront_glass", "shoji_screen", "noren")]
        for c in holes: self.put(*c, None)
        out = lambda x, z: x in (0, self.w - 1) and self.back_ <= z <= self.front or z in (self.back_, self.front)
        holes = [(x, y, z) for x in range(self.w) for z in range(self.back_, self.front + 1) if out(x, z) for y in range(1, self.floors[-1]) if (x, y, z) not in self.cells]
        for (x, y, z), l in list(self.cells.items()):
            if B.short(l.state) not in (self.wall, self.sides, "pier_timber_planks") or not y or not out(x, z): continue
            far = min(((abs(x - a) + abs(z - c)) * 1.15 + (y - b) * .5 if y >= b else abs(x - a) + abs(z - c) + (b - y) * 1.6 for a, b, c in holes), default=9) + self.rng.uniform(-.35, .5)
            if far < reach: self.put(x, y, z, CHARRED)
        for level in range(len(self.floors) - 1): self.litter(level, ash, ("ash_scorch_decal", "ash_scorch_decal", "wood_debris", "roof_debris"))

    def frame(self):
        """What the fire left of a wall where it is one block wide between two holes: the bare posts and beams of the house."""
        thin, on = {}, lambda *c: self.name(*c) in (CHARRED, "burnt_beam")
        for (x, y, z), l in self.cells.items():
            if B.short(l.state) != CHARRED or not (z in (self.back_, self.front) or x in (0, self.w - 1)): continue
            dx, dz = (1, 0) if z in (self.back_, self.front) else (0, 1)
            beside, over = [(x + dx * k, y, z + dz * k) in self.cells for k in (-1, 1)], [(x, y + k, z) in self.cells for k in (-1, 1)]
            if not any(beside) and over[0] and on(x, y - 1, z) | (y == 1): thin[x, y, z] = "y"
            elif not any(over) and all(beside): thin[x, y, z] = "x" if dx else "z"
        for c, axis in thin.items(): self.put(*c, f"burnt_beam[axis={axis}]")

    # ---- the inside -----------------------------------------------------------------------------------------------------------------
    def room(self, level, art, things=None, inner=None, x=1, z=None):
        """Furnishes a storey: `#` a wall inside, `+` a doorway in it, `/` one with a door, a letter what `things` says: `tansu` stands with its back to
        the nearest wall, `tansu@S` looks south, a list is a pile from the floor up. Big things have their letter in the north-west cell alone."""
        y, top = self.floors[level] + 1, self.floors[level + 1] - 1
        z = self.back_ + 1 if z is None else z
        inner = inner or self.sides
        cells = [(x + i, z + j, ch) for j, row in enumerate(lines(art)) for i, ch in enumerate(row) if ch not in " ."]
        for cx, cz, ch in cells:
            if ch == "#": self.fill(cx, y, cz, cx, top, cz, inner)
            elif ch in "+/":
                self.clear(cx, y, cz, cx, y + 1, cz); self.fill(cx, y + 2, cz, cx, top, cz, inner)
        for cx, cz, ch in cells:
            if ch == "/":
                along = self.get(cx - 1, y, cz) is not None and self.get(cx + 1, y, cz) is not None
                self.door(cx, y, cz, S if along else E, self.inside_door, "left", self.rng.random() < .6)
            elif ch not in "#+":
                pile = things[ch]
                h = y
                for t in ([pile] if isinstance(pile, str) else pile):
                    name, _, way = t.partition("@")
                    way = {"N": N, "E": E, "S": S, "W": W, "?": self.rng.choice(B.SIDES), "": None}[way] or self.from_wall(cx, h, cz)
                    short = name.split("[")[0]
                    if short in B.BIG: self.big(cx, h, cz, name, way); h += B.BIG[short][1]
                    else: self.put(cx, h, cz, B.facing(name, way)); h += 2 if short in B.TALL else 1

    def from_wall(self, x, y, z):
        """The way a thing looks that stands with its back to the nearest wall."""
        for side in (N, W, E, S):
            dx, dz = B.STEP[side]
            s = self.get(x + dx, y, z + dz)
            if s is not None and B.is_full(s): return B.opposite(side)
        return S

    def floor(self, level, what, x0=1, z0=None, x1=None, z1=None):
        """Another floor for a storey or a part of it: boards, tiles. The holes of the stairs stay holes, and mats stay mats."""
        self.swap(x0, self.floors[level], self.back_ + 1 if z0 is None else z0, self.w - 2 if x1 is None else x1, self.floors[level], self.front - 1 if z1 is None else z1,
                  self.slab if level else self.ground, what)

    def pin(self, level, things):
        """What hangs on the walls inside, at the height of a face: {(x, z): "briefing_board@S"}, the side it looks at; `@` may be left out."""
        y = self.floors[level] + 2
        for (x, z), t in things.items():
            name, _, way = t.partition("@")
            if (x, y, z) not in self.cells: self.put(x, y, z, B.facing(name, {"N": N, "E": E, "S": S, "W": W}[way] if way else self.from_wall(x, y, z)))

    def mats(self, level, x0, z0, x1, z1, way=S):
        self.fill(x0, self.floors[level], z0, x1, self.floors[level], z1, f"tatami[facing={way}]")

    def up(self, level, x, z, toward=N, block="town_wood_stairs", under="pier_timber_planks", wide=1):
        """The flight from this storey to the next, straight, starting at (x, z)."""
        n = self.floors[level + 1] - self.floors[level]
        self.stairs(x, self.floors[level] + 1, z, toward, n, wide, block, under if level == 0 else None)

    def litter(self, level, many=5, what=("scattered_papers", "scattered_papers", "broken_glass_debris", "leaf_litter")):
        """What lies about on a floor and is in nobody's way."""
        y = self.floors[level] + 1
        free = [(x, z) for x in range(1, self.w - 1) for z in range(self.back_ + 1, self.front) if (x, y, z) not in self.cells
                and (s := self.get(x, y - 1, z)) and B.is_full(s)]
        for x, z in self.rng.sample(free, min(many, len(free))): self.put(x, y, z, f"{self.rng.choice(what)}[facing={self.rng.choice(B.SIDES)}]")

    def stairhead(self, x0, z0, x1, z1, door, side=S, wall=None):
        """The little house on a flat roof over the last flight, with a door out at (x, z) in its wall on that side."""
        y = self.floors[-1]
        self.ring(x0, z0, x1, z1, y + 1, y + 3, wall or self.sides)
        self.fill(x0, y + 4, z0, x1, y + 4, z1, "town_roof_felt")
        self.door(door[0], y + 1, door[1], side, "ship_door", "left", True)

    def yard(self, gate=2, wall="town_block_wall", things=None):
        """The back: a low wall with a gap, and what stands there: {(x, z): name}, its back to the house unless told."""
        self.fill(0, 1, 0, self.w - 1, 1, 0, wall)
        if gate is not None: self.clear(gate, 1, 0, gate, 1, 0)
        for (x, z), t in (things or {}).items():
            name, _, way = t.partition("@")
            self.back(x, 1, z, B.opposite({"N": N, "E": E, "S": S, "W": W, "": N}[way]), name)


def lane(h, side=W, wide=1, ground="road_gravel_shoulder"):
    """The house with a strip of open ground beside it, for a stair up its flank or a way to the back. It shares no wall on that side."""
    out = House.__new__(House)
    out.__dict__.update({k: v for k, v in h.__dict__.items() if k not in ("cells", "notes", "w", "d", "rng")})
    Canvas.__init__(out, h.w + wide, 16, f"{h.name_}/lane/{h.seed}")
    x0, x = (wide, 0) if side == W else (0, h.w)
    out.paste(h, x0, 0, 0)
    out.fill(x, 0, 0, x + wide - 1, 0, 14, ground); out.fill(x, 0, 15, x + wide - 1, 0, 15, "sidewalk_paver")
    out.lanes = getattr(h, "lanes", ()) + (side,)
    return out


def corner(h, side, art, upper=None, sign=None):
    """The house as it stands at a street corner: a strip of pavement one wide along its `side`, a second front there (drawn as in `face`, from the back to
    the street) under its own awnings, windows over it, a sign. The lot it is on comes only where two streets meet."""
    n = max(len(l) for l in lines(art))
    h.face(side, art)
    if upper:
        for y in h.floors[1:-1]: h.face(side, upper, y=y + 2)
    c = lane(h, side, 1, "sidewalk_paver")
    x, wall = (0, E) if side == W else (c.w - 1, W)
    first = n - len(max(lines(art), key=len).lstrip())
    for z in range(h.back_ + first, h.back_ + n):
        if (x, 4, z) not in c.cells: c.back(x, 4, z, wall, f"awning_{h.awning}")
    if sign: c.big(x, 5, h.back_ + 4, sign, side)
    for y in range(1, h.floors[-1]): c.back(x, y, h.back_ + 1, wall, "downpipe")
    if len(h.floors) > 2: c.back(x, h.floors[1] + 3, h.back_ + 2, wall, "window_box_ac")
    c.put(x, 1, h.back_, "crate_stack"); c.corner = side
    return c


def row(name, houses, seed=0, about="", at=None, lots=(1, 1), fronts=True):
    """Houses side by side from the west, each sharing a wall with the next (`at` gives their places if not). The lower ones go in first, so that a
    shared wall is the higher one's. `fronts=False` for those whose own balconies and signs should be seen: the engine hangs nothing before them."""
    p = Place(name, lots=lots, seed=seed, about=about, fronts=fronts)
    p.corner = next((h.corner for h in houses if getattr(h, "corner", None)), None)
    if at is None:
        at, x = [], 0
        for h, g in zip(houses, list(houses[1:]) + [None]):
            at.append(x)
            x += h.w - (g is not None and E not in h.lanes and W not in g.lanes)
        if x != p.w: raise SystemExit(f"{name}: the houses come to {x} blocks, not {p.w}")
    for h, x in zip(houses, at):
        if x == 0 and W not in h.lanes: h.flank(W)
        if x + h.w == p.w and E not in h.lanes: h.flank(E)
    for h, x in sorted(zip(houses, at), key=lambda q: q[0].height): p.paste(h, x, 0, 0)
    p.trades = [t for h, x in zip(houses, at) for t in signs.tenants(h, x, x + h.w - 1)]
    return p
