"""The language a place is written in: a box of blocks, and words for the things a town is made of.

Axes: x runs west to east, z north to south, y up. y 0 is the ground itself (pavement, floor slab): one stands at y 1.
The front of a place looks south. A storey is 6 high: its floor slab is at y 0, 6, 12 …, one walks at 1, 7, 13 …

Every word takes blocks by short name: `town_plaster_grey`, `window_sliding[facing=south,condition=broken]`; ours win over vanilla's.
A cell may also be a `mix(...)`: the engine draws one of them for each building it sets up. `None` is air.
"""
import json, math, random
from . import blocks as B

STOREY = 6
N, E, S, W = B.SIDES
CORNERS = ("nw", "ne", "sw", "se")


class Look(tuple):
    """What may stand in a cell: ((weight, state), …) and, for a block that carries data, its data."""
    def __new__(cls, options, tag=None):
        return super().__new__(cls, (tuple(options), tag))

    options = property(lambda self: self[0])
    tag = property(lambda self: self[1])

    @property
    def state(self):
        return max(self.options)[1]

    def one(self, cell):
        """One of them, the same each time for a cell: what a picture shows and the walk goes by."""
        if len(self.options) == 1: return self.options[0][1]
        n = random.Random(f"{cell}").random() * sum(w for w, _ in self.options)
        for w, s in self.options:
            n -= w
            if n < 0: return s
        return self.options[-1][1]

    def turned(self, quarter):
        return Look([(w, B.turned(s, quarter)) for w, s in self.options], self.tag)


def look(what):
    return what if isinstance(what, Look) else Look([(1, B.clean(what))])


def mix(*options):
    """One of several for this cell, drawn afresh for each building: `mix((3, "town_plaster_grey"), (1, "town_plaster_grey_worn"))`.
    The draws of two cells know nothing of each other: use it for one-block things, never for the halves of one thing."""
    return Look([(w, AIR if s is None else B.clean(s)) for w, s in options])


AIR, KEPT = B.AIR, "minecraft:void_air"


def tagged(state, tag):
    """A block with block entity data, such as a loot container of one type."""
    return Look([(1, B.clean(state))], json.dumps(tag, separators=(",", ":"), sort_keys=True))


def turned_xz(x, z, w, d, quarter):
    """Where (x, z) of a w by d box comes to when the box is turned clockwise."""
    for _ in range(quarter % 4):
        x, z, w, d = d - 1 - z, x, d, w
    return x, z


class Canvas:
    """A box of blocks, w wide and d deep, as high as what is put in it."""

    def __init__(self, w, d, seed=0):
        self.w, self.d = w, d
        self.cells = {}
        self.notes = []      # things the checker is told: (kind, box)
        self.rng = random.Random(str(seed))

    # ---- one cell, boxes ------------------------------------------------------------------------------------------------
    def put(self, x, y, z, what, over=True):
        if not (0 <= x < self.w and 0 <= z < self.d and y >= 0):
            raise ValueError(f"({x}, {y}, {z}) is outside the {self.w} by {self.d} canvas: {what}")
        if what is None:
            self.cells.pop((x, y, z), None)
        elif over or (x, y, z) not in self.cells:
            self.cells[x, y, z] = look(what)
            if isinstance(what, str) and (top := B.upper(what)): self.put(x, y + 1, z, top, over)

    def get(self, x, y, z):
        c = self.cells.get((x, y, z))
        return None if c is None else c.state

    def name(self, x, y, z):
        s = self.get(x, y, z)
        return None if s is None else B.short(s)

    def _box(self, a, b):
        return [range(min(p, q), max(p, q) + 1) for p, q in zip(a, b)]

    def fill(self, x0, y0, z0, x1, y1, z1, what, over=True):
        xs, ys, zs = self._box((x0, y0, z0), (x1, y1, z1))
        for y in ys:
            for z in zs:
                for x in xs:
                    self.put(x, y, z, what, over)

    def clear(self, x0, y0, z0, x1, y1, z1):
        self.fill(x0, y0, z0, x1, y1, z1, None)

    def ring(self, x0, z0, x1, z1, y0, y1, what):
        """Four walls."""
        for z in (z0, z1): self.fill(x0, y0, z, x1, y1, z, what)
        for x in (x0, x1): self.fill(x, y0, z0, x, y1, z1, what)

    def swap(self, x0, y0, z0, x1, y1, z1, old, new):
        """Every `old` in the box becomes `new`."""
        old = B.clean(old)
        for y in self._box((x0, y0, z0), (x1, y1, z1))[1]:
            for z in range(min(z0, z1), max(z0, z1) + 1):
                for x in range(min(x0, x1), max(x0, x1) + 1):
                    if self.get(x, y, z) == old: self.put(x, y, z, new)

    def paste(self, other, x, y, z, turn=0):
        """Another canvas laid in with its north-west corner here, turned clockwise by `turn` quarters."""
        for (cx, cy, cz), c in sorted(other.cells.items()):
            nx, nz = turned_xz(cx, cz, other.w, other.d, turn)
            self.put(x + nx, y + cy, z + nz, c.turned(turn))
        for kind, (a, b) in other.notes:
            p, q = turned_xz(a[0], a[2], other.w, other.d, turn), turned_xz(b[0], b[2], other.w, other.d, turn)
            if kind[0] == "hang": kind = (*kind[:2], B.turn_side(kind[2], turn))
            self.note(kind, x + p[0], y + a[1], z + p[1], x + q[0], y + b[1], z + q[1])

    def cut(self, x0, z0, x1, z1):
        """A piece of it as a canvas of its own: a house without its yard, a flat out of a row."""
        out = Canvas(x1 - x0 + 1, z1 - z0 + 1)
        out.cells = {(x - x0, y, z - z0): l for (x, y, z), l in self.cells.items() if x0 <= x <= x1 and z0 <= z <= z1}
        out.notes = [(k, ((a[0] - x0, a[1], a[2] - z0), (b[0] - x0, b[1], b[2] - z0))) for k, (a, b) in self.notes]
        return out

    def mirrored(self):
        """The same, left for right. Only for canvases without big things, signs with writing excepted: those keep their hand."""
        out = Canvas(self.w, self.d)
        flip = {E: W, W: E}
        for (x, y, z), c in self.cells.items():
            opts = []
            for w, s in c.options:
                b, p = B.split(s)
                if b.split(":")[1] in B.BIG:
                    raise ValueError(f"{b} cannot be mirrored: place it after")
                q = {flip.get(k, k): v for k, v in p.items()}
                if q.get("facing") in flip: q["facing"] = flip[q["facing"]]
                if q.get("hinge"): q["hinge"] = {"left": "right", "right": "left"}[q["hinge"]]
                opts.append((w, B.join(b, q)))
            out.cells[self.w - 1 - x, y, z] = Look(opts, c.tag)
        return out

    def note(self, kind, x0, y0, z0, x1, y1, z1):
        """Tell the checker something of a box: 'closed' (no one is meant to get in: a duct, a loft), 'float' (hangs on purpose)."""
        self.notes.append((kind, ((min(x0, x1), min(y0, y1), min(z0, z1)), (max(x0, x1), max(y0, y1), max(z0, z1)))))

    # ---- signs and dice ------------------------------------------------------------------------------------------------------
    # All that crumbles, is strewn and grows is drawn from one row of dice, a cell at a time: one thing more or less, and what comes after it falls otherwise.
    # With these two a sign goes or comes and the rest of the place stays as it was.
    def keep(self, x, y, z):
        """Nothing is strewn and nothing grows here: the cell is taken while the place is made, and empty when it is `done`."""
        self.put(x, y, z, KEPT)

    def later(self, x, y, z, name, side=S):
        """A sign, as for `big`, that is hung when the place is `done`; if its wall has not come down by then."""
        w, h, _ = B.BIG[B.short(name)]
        self.note(("hang", name, side), x, y, z, x + (w - 1) * (side in (N, S)), y + h - 1, z + (w - 1) * (side in (E, W)))

    def done(self):
        for c in [c for c, l in self.cells.items() if l.state == KEPT]: del self.cells[c]
        for (_, name, side), (a, b) in [n for n in self.notes if n[0][0] == "hang"]:
            dx, dz = B.STEP[side]
            if all((x - dx, y, z - dz) in self.cells for x in range(a[0], b[0] + 1) for y in range(a[1], b[1] + 1) for z in range(a[2], b[2] + 1)): self.big(*a, name, side)
        self.notes = [n for n in self.notes if n[0][0] != "hang"]

    # ---- things that are more than a cell ------------------------------------------------------------------------------------
    def big(self, x, y, z, name, facing=S, over=True):
        """A thing of several cells, whole, with the north-west corner of what it stands on here: a kei_car, a shop sign, a bed.
        One that is hollow (a gate) leaves what is under it."""
        block = B.full_name(name.split("[")[0])
        w, h, d = B.BIG[block.split(":")[1]]
        props = B.split(name)[1]
        if "paint" not in props and "paint" in B.states_of(block):       # its coat: of a dozen cars five have the usual one, five another, one is overgrown, one stripped
            props = {**props, "paint": random.Random(f"{getattr(self, 'id', '')}/{x}/{y}/{z}").choice("000001111123")}
        k = B.SIDES.index(facing)
        for n in B.parts_of(block.split(":")[1]):
            nx, nz = turned_xz(n % w, n // w // h, w, d, k)
            part = {"part": str(n)} if w * h * d > 1 else {}
            self.put(x + nx, y + n // w % h, z + nz, B.join(block, {**props, "facing": facing, **part}), over)

    def door(self, x, y, z, facing=S, name="apartment_door", hinge="left", open=False):
        for half, dy in (("lower", 0), ("upper", 1)):
            self.put(x, y + dy, z, f"{name}[facing={facing},half={half},hinge={hinge},open={'true' if open else 'false'}]")

    def doors(self, x, y, z, facing=S, name="shop_door_glass", open=False):
        """A pair of doors, this cell and the next to its right as one looks at the front from outside (east for a south front)."""
        rx, rz = B.STEP[B.turn_side(facing, 3)]
        self.door(x, y, z, facing, name, "right", open)
        self.door(x + rx, y, z + rz, facing, name, "left", open)

    def back(self, x, y, z, wall, name):
        """A thing with its back to the side `wall`: furniture against a wall, and all that hangs on one (railings, meters, downpipes).
        For one of several cells (x, z) is still the north-west corner of its place."""
        block, props = B.split(name)
        facing = B.opposite(wall)
        if block.split(":")[1] in B.BIG:
            return self.big(x, y, z, name, facing)
        self.put(x, y, z, B.facing(name, facing))

    def window(self, x, y, z, facing=S, wide=2, high=1, name="window_sliding", condition="whole"):
        """Panes in a row, all of one look; for a mixed one give `condition` as a list, one for each pane, left to right in x or z."""
        dx, dz = (1, 0) if facing in (N, S) else (0, 1)
        for i in range(wide):
            c = condition if isinstance(condition, str) else condition[i % len(condition)]
            for j in range(high):
                self.put(x + dx * i, y + j, z + dz * i, f"{name}[facing={facing},condition={c}]")

    def shutter(self, x, y, z, facing=S, wide=3, high=3, down=1, state="closed"):
        """A roller shutter over an opening, let down by so many rows from the top; `state` is how its lowest row looks
        (closed, half: its foot hangs in that row, bent)."""
        dx, dz = (1, 0) if facing in (N, S) else (0, 1)
        for i in range(wide):
            for j in range(high):
                row = high - 1 - j          # 0 is the top one
                s = "closed" if row < down - 1 else state if row == down - 1 else None
                if row == 0 and down == 0: s = "open"
                if s: self.put(x + dx * i, y + j, z + dz * i, f"roller_shutter[facing={facing},state={s}]")

    def row(self, x0, y, z0, x1, z1, what):
        self.fill(x0, y, z0, x1, y, z1, what)

    # ---- ways up ------------------------------------------------------------------------------------------------------------------
    def stairs(self, x, y, z, toward=N, steps=6, wide=1, block="town_wood_stairs", under=None, head=3):
        """A straight flight from the cell (x, y, z), rising `toward`, one up for each one on. What is over it is cleared.
        `wide` runs to the right of who goes up. From a floor to the next it takes 6 steps: from y 1 to 6."""
        dx, dz = B.STEP[toward]
        rx, rz = B.STEP[B.turn_side(toward, 1)]
        for i in range(steps):
            for j in range(wide):
                cx, cz, cy = x + dx * i + rx * j, z + dz * i + rz * j, y + i
                for k in range(1, head + 1): self.put(cx, cy + k, cz, None)
                self.put(cx, cy, cz, f"{block}[facing={toward}]")
                if under:
                    for k in range(y, cy): self.put(cx, k, cz, under)

    def stairs_u(self, x, y, z, toward=N, turn=E, block="town_wood_stairs", landing="town_wood_siding", under=None, wide=1):
        """A flight that turns: 3 up `toward`, a landing, 3 up back beside it on the side `turn`. It takes 4 cells on by 2 across
        (times `wide`), and comes out where it began, one floor up."""
        dx, dz = B.STEP[toward]
        tx, tz = B.STEP[turn]
        right = B.turn_side(toward, 1) == turn
        for j in range(wide):
            ox, oz = x + tx * j, z + tz * j
            self.stairs(ox, y, oz, toward, 3, 1, block, under)
            self.stairs(ox + dx * 2 + tx * wide, y + 3, oz + dz * 2 + tz * wide, B.opposite(toward), 3, 1, block, under and None)
        for j in range(2 * wide):
            cx, cz = x + dx * 3 + tx * j, z + dz * 3 + tz * j
            for k in range(1, 5): self.put(cx, y + 2 + k, cz, None)
            self.put(cx, y + 2, cz, landing)
        return right

    def ladder(self, x, y0, z, y1, wall, name="caged_ladder"):
        for y in range(y0, y1 + 1): self.back(x, y, z, wall, name)

    # ---- roofs --------------------------------------------------------------------------------------------------------------------
    def flat_roof(self, x0, z0, x1, z1, y, deck="town_roof_felt", rim="town_plaster_grey", high=1, cap="parapet_cap"):
        """A deck, an upstand round it, and a cap on that."""
        self.fill(x0, y, z0, x1, y, z1, deck)
        if rim and high: self.ring(x0, z0, x1, z1, y + 1, y + high, rim)
        if cap:
            for x in range(x0, x1 + 1):
                self.put(x, y + high + 1, z0, f"{cap}[facing=north]"); self.put(x, y + high + 1, z1, f"{cap}[facing=south]")
            for z in range(z0 + 1, z1):
                self.put(x0, y + high + 1, z, f"{cap}[facing=west]"); self.put(x1, y + high + 1, z, f"{cap}[facing=east]")

    def gable_roof(self, x0, z0, x1, z1, y, ridge="x", tile="roof_tile_grey", end=None, inset=0):
        """Two slopes of tile from the eaves (the box's long edges, at y) to a ridge along x or z. `end` fills the gables,
        `inset` cells in from the ends, so the tiles stand out over them."""
        if ridge == "z":
            lo, hi, a, b, up, down = x0, x1, z0, z1, E, W
        else:
            lo, hi, a, b, up, down = z0, z1, x0, x1, S, N
        put = (lambda c, l, yy, w: self.put(c, yy, l, w)) if ridge == "z" else (lambda c, l, yy, w: self.put(l, yy, c, w))
        n = hi - lo + 1
        for i in range((n + 1) // 2):
            for l in range(a, b + 1):
                one = lo + i == hi - i
                if one:
                    put(lo + i, l, y + i, f"{tile}_slab")
                else:
                    put(lo + i, l, y + i, f"{tile}_stairs[facing={up}]")
                    put(hi - i, l, y + i, f"{tile}_stairs[facing={down}]")
                if end and (l == a + inset or l == b - inset):
                    for c in range(lo + i + 1, hi - i): put(c, l, y + i, end)
        return y + (n + 1) // 2 - 1

    def shed_roof(self, x0, z0, x1, z1, y, up=N, tile="roof_tin_red", side=None):
        """One slope, rising toward `up`, one for one; `side` fills under it at its two ends."""
        n = (z1 - z0 if up in (N, S) else x1 - x0) + 1
        for i in range(n):
            if up in (N, S):
                z = z1 - i if up == N else z0 + i
                self.fill(x0, y + i, z, x1, y + i, z, f"{tile}_stairs[facing={up}]")
                if side:
                    for x in (x0, x1): self.fill(x, y, z, x, y + i - 1, z, side) if i else None
            else:
                x = x1 - i if up == W else x0 + i
                self.fill(x, y + i, z0, x, y + i, z1, f"{tile}_stairs[facing={up}]")
                if side:
                    for z in (z0, z1): self.fill(x, y, z, x, y + i - 1, z, side) if i else None
        return y + n - 1

    # ---- age ----------------------------------------------------------------------------------------------------------------------
    def wear(self, x0, y0, z0, x1, y1, z1, old, new, spots=3, size=4):
        """Patches of a worn look, each `size` cells or so in one shape: age comes in patches, not in single blocks."""
        old, rng = B.clean(old), self.rng
        cells = [(x, y, z) for x in range(x0, x1 + 1) for y in range(y0, y1 + 1) for z in range(z0, z1 + 1) if self.get(x, y, z) == old]
        for _ in range(spots):
            if not cells: return
            grow, done = [rng.choice(cells)], []
            while grow and len(done) < size:
                c = grow.pop(rng.randrange(len(grow)))
                if c in done or self.get(*c) != old: continue
                done.append(c)
                self.put(*c, new)
                x, y, z = c
                grow += [n for n in ((x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1)) if n in self.cells]

    def crumble(self, x, y, z, r, keep=(), rag=.35):
        """A ragged bite out of the building: all within `r` of the point goes, with a broken edge, and what then hangs in the air
        with it. Choose the point so that the floors people need stay, and heap `rubble` where it all came down."""
        gone = []
        for (cx, cy, cz) in list(self.cells):
            if cy == 0 or self.name(cx, cy, cz) in keep: continue
            far = math.dist((cx, cy * .9, cz), (x, y * .9, z)) + self.rng.uniform(-rag, rag) * 2
            if far < r: gone.append((cx, cy, cz))
        whole = {}
        for c in list(self.cells):
            s = self.cells[c].state
            if B.short(s) in B.BIG or "half=upper" in s or "half=lower" in s: whole.setdefault(self._thing(c), []).append(c)
        gone = set(gone)
        for cells in whole.values():
            if gone & set(cells): gone |= set(cells)
        for c in gone: self.cells.pop(c, None)
        self.settle()

    def beside(self, x, y, z):
        """The cells one hangs together with: its six neighbours, and along a flight of stairs the next step."""
        yield from ((x - 1, y, z), (x + 1, y, z), (x, y - 1, z), (x, y + 1, z), (x, y, z - 1), (x, y, z + 1))
        s = self.get(x, y, z)
        if s and B.kind(s) == "stairs":
            dx, dz = B.STEP[B.split(s)[1]["facing"]]
            yield from ((x + dx, y + 1, z + dz), (x - dx, y - 1, z - dz))

    def settle(self):
        """After `crumble`: what now hangs in the air falls away, and what has lost its floor, its wall or its ceiling."""
        while True:
            gone = set()
            for (x, y, z), l in self.cells.items():
                name, p = B.short(l.state), B.split(l.state)[1]
                w, h, d = B.BIG.get(name, (1, 1, 1))
                part = int(p.get("part", 0))
                if y == 0: continue
                if B.needs_floor(name, p) and part // w % h == 0 and (x, y - 1, z) not in self.cells: gone.add((x, y, z))
                if B.needs_ceiling(name, p) and (x, y + 1, z) not in self.cells: gone.add((x, y, z))
                if (name in B.WALL or name in ("balcony_railing", "balcony_panel", "concrete_canopy")) and not (name in B.BIG and part != 1):
                    dx, dz = B.STEP[B.opposite(p["facing"])] if name in B.WALL else (0, 0)
                    if name in B.WALL and 0 <= x + dx < self.w and 0 <= z + dz < self.d and (x + dx, y, z + dz) not in self.cells: gone.add((x, y, z))
                if p.get("half") == "lower" and (x, y - 1, z) not in self.cells: gone.add((x, y, z))
            seen = {c for c in self.cells if c[1] == 0}
            q = list(seen)
            while q:
                for n in self.beside(*q.pop()):
                    if n in self.cells and n not in seen: seen.add(n); q.append(n)
            gone |= set(self.cells) - seen
            if not gone: return
            hit = {self._thing(c) for c in gone if c in self.cells}
            for c in list(self.cells):
                if c in gone or self._thing(c) in hit: del self.cells[c]

    def repeat(self, storey, times=1):
        """The storey (0 the lowest) once more or oftener on top of itself; what was over it goes up. It needs a flight of its own
        that comes out where it began (`stairs_u`)."""
        a, b, up = storey * STOREY, (storey + 1) * STOREY, times * STOREY
        old = dict(self.cells)
        for (x, y, z) in old:
            if y >= b: self.cells.pop((x, y, z))
        for (x, y, z), l in old.items():
            if y >= b: self.cells[x, y + up, z] = l
            elif y >= a:
                for i in range(1, times + 1): self.cells[x, y + i * STOREY, z] = l
        self.notes = [(k, ((p[0], p[1] + (up if p[1] >= b else 0), p[2]), (q[0], q[1] + (up if q[1] >= b else 0), q[2]))) for k, (p, q) in self.notes]

    def _thing(self, c):
        """The first cell of the big thing or door a cell belongs to."""
        x, y, z = c
        s = self.cells[c].state
        block, p = B.split(s)
        name = block.split(":")[1]
        if name in B.BIG:
            w, h, d = B.BIG[name]
            part, k = int(p.get("part", 0)), B.SIDES.index(p["facing"])
            px, py, pz = part % w, part // w % h, part // w // h
            nx, nz = turned_xz(px, pz, w, d, k)
            return name, p["facing"], x - nx, y - py, z - nz
        return name, p.get("facing"), x, y - (p.get("half") == "upper"), z

    def rubble(self, x0, z0, x1, z1, y=1, much=.5, big=.2):
        """A heap: concrete rubble in all sizes, a few bars. It can be walked over; big pieces are cover."""
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                if (x, y, z) in self.cells or (x, y - 1, z) not in self.cells or self.rng.random() > much: continue
                r = self.rng.random()
                f = self.rng.choice(B.SIDES)
                if r < big: self.put(x, y, z, f"concrete_rubble[size=large,facing={f}]")
                elif r < big + .12: self.put(x, y, z, f"rebar_burst[facing={f}]")
                else: self.put(x, y, z, f"concrete_rubble[size={self.rng.choice(('small', 'medium'))},facing={f}]")

    # ---- the game ------------------------------------------------------------------------------------------------------------------
    def box(self, x, y, z, type="apoc_raid:junk", look="crate", facing=S):
        """A loot container of apoc-raid, for what no furniture of ours is."""
        self.put(x, y, z, tagged(f"apoc_raid:loot_container[look={look},facing={facing}]", {"type": type}))

    def marker(self, x, y, z, pool="apoc_mobs:infected", chance=.25, count=1):
        """Where monsters may stand up, once each epoch: one a building at most, low chance."""
        self.put(x, y, z, tagged("apoc_raid:spawn_marker", {"pool": pool, "count": count, "chance": chance}))


    # ---- last ---------------------------------------------------------------------------------------------------------------------
    @property
    def height(self):
        return max((y for _, y, _ in self.cells), default=-1) + 1

    def joined(self):
        """The cells with stairs, fences, panes and walls shaped by their neighbours, by the engine's own rules, for pictures and for the walk."""
        out = {c: s for c, l in self.cells.items() if (s := l.one(c)) not in B.NOTHING}
        done = dict(out)
        for (x, y, z), s in out.items():
            k = B.kind(s)
            if k is None: continue
            block, p = B.split(s)
            p = dict(p)
            if k == "stairs":
                p["shape"] = _stair_shape(out, x, y, z, p)
            else:
                for side in B.SIDES:
                    dx, dz = B.STEP[side]
                    on = _attaches(out.get((x + dx, y, z + dz)))
                    p[side] = ("low" if on else "none") if k == "wall" else ("true" if on else "false")
                if k == "wall": p.setdefault("up", "true")
            done[x, y, z] = B.join(block, p)
        return done


def _attaches(state):
    """Whether a fence reaches out to it: to all but air, leaves and a few more, whatever its shape."""
    if state is None: return False
    n = B.short(state)
    return not (n.endswith("_leaves") or n in B.LEAVES or n in ("pumpkin", "carved_pumpkin", "jack_o_lantern", "melon", "barrier") or n.endswith("shulker_box"))


def _stair_shape(cells, x, y, z, p):
    def stair(side):
        dx, dz = B.STEP[side]
        s = cells.get((x + dx, y, z + dz))
        if s is None or not s.split("[")[0].endswith("_stairs"): return None
        q = B.split(s)[1]
        return q if q.get("half") == p.get("half") else None

    def other(side):
        q = stair(side)
        return q is None or q["facing"] != p["facing"]
    f = p["facing"]
    left = B.turn_side(f, 3)
    q = stair(f)
    if q and B.SIDES.index(q["facing"]) % 2 != B.SIDES.index(f) % 2 and other(B.opposite(q["facing"])):
        return "outer_left" if q["facing"] == left else "outer_right"
    q = stair(B.opposite(f))
    if q and B.SIDES.index(q["facing"]) % 2 != B.SIDES.index(f) % 2 and other(q["facing"]):
        return "inner_left" if q["facing"] == left else "inner_right"
    return "straight"


class Place(Canvas):
    """A building on one lot or several, front to the south, with its yard and the strip of pavement before its door.

    `lots` is (wide, deep) in lots of 16. `towns` says how often it comes in which kind of town (see town.py), as weights:
    {"shops": 4, "homes": 1}. The whole of y 0 is given ground at once (`ground`): nothing under a building may be open.
    `fronts` False: the engine hangs nothing out before it (streets/fronts.py), as for a house behind a garden.
    `corner`: the side its second front is on, if it is a house for a street corner: it comes nowhere else."""

    corner = None
    trades = ()         # who is in it, where the beginning of its name does not say so (lib/signs.py)

    def __init__(self, name, lots=(1, 1), towns=None, seed=0, ground="sidewalk_paver", about="", fronts=True):
        super().__init__(16 * lots[0], 16 * lots[1], f"{name}/{seed}")
        self.id, self.lots, self.towns, self.about, self.fronts = name, lots, towns or {}, about, fronts
        self.fill(0, 0, 0, self.w - 1, 0, self.d - 1, ground)
