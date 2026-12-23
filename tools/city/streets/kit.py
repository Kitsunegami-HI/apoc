"""What streets are made of: the bed (asphalt, kerb, pavement, lines) for any joining of roads, wear, poles and wires, and street things.

A street part is a canvas of 16 by 16. The engine draws a straight one along x and turns it for a road along z; ends, bends and Ts it
turns all four ways (see SHAPES). So whatever crosses a chunk's edge has to lie the same from both sides: road rows, kerbs, wires."""
import random

from lib import blocks as B
from lib.canvas import AIR, Canvas, E, N, S, W, mix

# the open sides of each shape, as the engine wants it drawn
SHAPES = {"straight": "we", "end": "w", "bend": "wn", "t": "wen", "all": "wens", "none": "", "full": "wens"}
SIDE = {"w": W, "e": E, "n": N, "s": S}


class Road:
    """The section of a road: asphalt from row `a` to row 15 - a, the kerb outside it, poles on row `pole`."""
    def __init__(self, key, a, pole, kerb=True):
        self.key, self.a, self.b, self.pole, self.kerb = key, a, 15 - a, pole, kerb


# On the two narrow ones the four rows to each side are not the road's: what is beside it stands there (`frontage`), and the poles stand on the asphalt.
MAIN, MINOR, ALLEY = Road("main", 3, 1), Road("minor", 4, 4, kerb=False), Road("alley", 5, 4, kerb=False)
WIRES, LOW_WIRES = 10, 8            # how high over the ground
CARS = {"kei_car", "kei_van", "kei_truck", "sedan_wreck", "box_truck_wreck", "bus_wreck", "army_truck", "ambulance"}
FOR_A_POLE = "utility_pole_transformer"     # what stands in for a pole while the rest of a joining is drawn: nothing else puts one there


class Street(Canvas):
    def __init__(self, name, road, shape):
        super().__init__(16, 16, name)
        self.id, self.road, self.shape, self.open = name, road, shape, SHAPES.get(shape, "we")
        self.meta = {}
        self.level = 1          # where one walks
        self.counted = True     # whether a test counts what stands on it (roads, not highways, steps or lots)
        self.climbs = False     # whether it leads from one level to another

    # ---- the bed ---------------------------------------------------------------------------------------------------------------
    def is_road(self, x, z):
        a, b = self.road.a, self.road.b
        if self.shape == "full": return True
        if self.shape == "none": return False
        mid = lambda v: a <= v <= b
        return mid(x) and mid(z) or mid(z) and ("w" in self.open and x < a or "e" in self.open and x > b) \
            or mid(x) and ("n" in self.open and z < a or "s" in self.open and z > b)

    def bed(self, asphalt="asphalt_road", pavement="sidewalk_paver"):
        for x in range(16):
            for z in range(16):
                if self.is_road(x, z): self.put(x, 0, z, asphalt); continue
                near = [s for s in B.SIDES if 0 <= x + B.STEP[s][0] < 16 and 0 <= z + B.STEP[s][1] < 16 and self.is_road(x + B.STEP[s][0], z + B.STEP[s][1])]
                self.put(x, 0, z, f"road_curb[facing={near[0]}]" if near and self.road.kerb else pavement)
        return self

    def drop_kerb(self, x0, z0, x1, z1, what="sidewalk_paver"):
        """Level ways down to the road, at crossings and gates."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if self.name(x, 0, z) == "road_curb": self.put(x, 0, z, what)

    # ---- age -------------------------------------------------------------------------------------------------------------------
    def blot(self, x, z, size, what, of=("asphalt_road",), on=None):
        """One patch of `size` cells in one shape round (x, z), of what may be replaced; `on` puts something on some of them."""
        grow, done = [(x, z)], []
        while grow and len(done) < size:
            c = grow.pop(self.rng.randrange(len(grow)))
            if c in done or not (0 <= c[0] < 16 and 0 <= c[1] < 16) or self.name(c[0], 0, c[1]) not in of: continue
            done.append(c)
            self.put(c[0], 0, c[1], what)
            if on and (c[0], 1, c[1]) not in self.cells:
                t = on(self.rng)
                if t: self.put(c[0], 1, c[1], t)
            grow += [(c[0] + 1, c[1]), (c[0] - 1, c[1]), (c[0], c[1] + 1), (c[0], c[1] - 1)]
        return done

    def age(self, cracks=4, holes=1, patches=1, manholes=1):
        r, road = self.rng, ("asphalt_road",)
        spot = lambda: r.choice([(x, z) for x in range(16) for z in range(16) if self.name(x, 0, z) == "asphalt_road"] or [(8, 8)])
        for _ in range(patches):
            x, z = spot(); w, d = r.choice(((2, 3), (3, 2), (4, 2), (2, 2)))
            for i in range(w):
                for j in range(d):
                    if x + i < 16 and z + j < 16 and self.name(x + i, 0, z + j) in road: self.put(x + i, 0, z + j, "road_patched")
        for _ in range(cracks): self.blot(*spot(), r.randint(5, 13), "road_cracked")
        for _ in range(holes): self.blot(*spot(), r.randint(2, 5), "road_gravel_shoulder", road + ("road_cracked",), lambda q: weed(q) if q.random() < .75 else None)
        for _ in range(manholes): self.put(*(lambda p: (p[0], 0, p[1]))(spot()), "road_manhole")

    def broken_paving(self, spots=2):
        r = self.rng
        cells = [(x, z) for x in range(16) for z in range(16) if self.name(x, 0, z) == "sidewalk_paver"]
        for _ in range(spots if cells else 0):
            self.blot(*r.choice(cells), r.randint(1, 4), "road_gravel_shoulder", ("sidewalk_paver",), lambda q: weed(q) if q.random() < .8 else None)

    def green(self, many=3, thick=.75):
        """What grows where cars no longer sweep: in bands along the edges of the road, round cars, out of its worst cracks; hardly any elsewhere."""
        r = self.rng
        road = {(x, z) for x in range(16) for z in range(16) if self.is_road(x, z)}
        free = lambda x, z: (x, z) in road and (x, 1, z) not in self.cells
        out = lambda x, z, n: any(0 <= x + dx * n < 16 and 0 <= z + dz * n < 16 and (x + dx * n, z + dz * n) not in road for dx, dz in B.STEP.values())
        edge = sorted(c for c in road if out(*c, 1))
        for _ in range(many if edge else 0):
            x0, z0 = r.choice(edge); long, deep = r.randint(2, 5), r.choice((1, 1, 2, 2, 3))
            for x, z in sorted(road):
                if abs(x - x0) + abs(z - z0) > long: continue
                near = next((n for n in (1, 2, 3) if out(x, z, n)), 9)
                if near <= deep and free(x, z) and r.random() < thick / near ** .6: self.put(x, 1, z, weed(r))
        cars = {(x, z) for (x, y, z), l in self.cells.items() if y == 1 and B.short(l.state) in CARS}
        for x, z in sorted({(x + dx, z + dz) for x, z in cars for dx in (-1, 0, 1) for dz in (-1, 0, 1)} - cars):
            if free(x, z) and r.random() < .3: self.put(x, 1, z, weed(r))
        for x, z in sorted(road):
            if free(x, z) and self.name(x, 0, z) == "road_gravel_shoulder" and r.random() < .5: self.put(x, 1, z, weed(r))

    # ---- poles and wires -------------------------------------------------------------------------------------------------------
    def pole(self, x, z, along=E, transformer=False, high=WIRES, arms=True, corner=False, y0=1):
        """A utility pole; `along` is the way its wires run. One in five carries an advert, at one height or another; one at a corner is banded against cars."""
        q = random.Random(f"{self.id}/{x}/{z}")
        self.put(x, y0, z, f"utility_pole_base[band={'true' if corner else 'false'}]")
        self.fill(x, y0 + 1, z, x, high - 1, z, f"utility_pole[facing={along},sheet=0]")
        if q.random() < .22: self.put(x, y0 + q.choice((1, 2, 2, 3)), z, f"utility_pole[facing={q.choice(B.SIDES)},sheet={q.randint(1, 5)}]")
        if arms: self.put(x, high, z, f"utility_pole_arms[facing={along}]")
        if transformer: self.put(x, high - 2, z, f"utility_pole_transformer[facing={along}]")

    def lamp_post(self, x, z, to, high=6):
        self.put(x, 1, z, "utility_pole_base[band=false]")
        self.fill(x, 2, z, x, high - 1, z, "utility_pole[sheet=0]")
        self.put(x, high, z, f"street_lamp_head[facing={to}]")

    def lamp(self, side="s", high=6):
        """A lamp at the edge of a narrow street, where nothing else came to stand; nowhere if there is no such place."""
        z = self.road.b if side == "s" else self.road.a
        for x in (9, 6, 11, 4, 13, 7, 3):
            if all((x, y, z) not in self.cells for y in range(1, high + 1)): self.lamp_post(x, z, N if side == "s" else S, high); return

    def line(self):
        """The poles and wires of a straight street. The sag of the wires is made for poles where the world's count is a round
        sixteen, so the pole stands at x 0; and only on the north side, which on a road along z comes to the east side."""
        z = self.road.pole
        self.pole(0, z, E, self.rng.random() < .5)
        self.wires(1, z, 15, z); self.wires(1, z, 15, z, LOW_WIRES)

    def corner_lines(self):
        """The one joining that is never turned has its wires: those of the two roads that cross, a pole for each. Of the others the engine
        turns the part, but the wires of the roads round it always come on the north and the east side: theirs are parts of their own
        (`lines`), which apoc-city lays over them. Where these may put a pole nothing else is to stand."""
        p, q = self.road.pole, 15 - self.road.pole
        if self.shape == "all":
            self.pole(0, p, E, self.rng.random() < .5, corner=True); self.pole(q, 0, S, corner=True)
            for y in (WIRES, LOW_WIRES): self.wires(0, p, 15, p, y); self.wires(q, 0, q, 15, y)
            return
        self.meta = {**self.meta, "lines": f"{p}_{self.open}"}
        self.for_poles = {(x, z) for x, z in ((0, p), (q, 0), (15, q), (p, 15))} | ({(x, z) for x in (p, q) for z in (p, q)} if self.shape == "bend" else set())
        for x, z in self.for_poles: self.fill(x, 1, z, x, WIRES, z, FOR_A_POLE)

    def leave_poles(self):
        """Once all else stands: what was kept free is free."""
        for (x, y, z), l in list(self.cells.items()):
            if (x, z) in getattr(self, "for_poles", ()) and y > 0 and self.name(x, y, z) == FOR_A_POLE: del self.cells[x, y, z]

    def wires(self, x0, z0, x1, z1, y=WIRES):
        """Wires along a line, but for the cells poles stand in."""
        along = E if z0 == z1 else S
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                if (x, y, z) not in self.cells: self.put(x, y, z, f"overhead_wires[facing={along}]")
        self.note("float", x0, y, z0, x1, y, z1)

    # ---- things --------------------------------------------------------------------------------------------------------------------
    def at(self, side, x, deep):
        """A cell of a straight street by its depth from the houses on one side ('n' or 's'): 0 at their walls."""
        return (x, deep) if side == "n" else (x, 15 - deep)

    def set(self, side, x, deep, what, face="road", y=1):
        """Something beside a straight street, facing the road, the houses, or along it (east, west)."""
        x, z = self.at(side, x, deep)
        road = S if side == "n" else N
        f = {"road": road, "house": B.opposite(road)}.get(face, face)
        self.put(x, y, z, B.facing(what, f))

    def big_at(self, side, x, deep, what, face="road", over=False):
        """A big thing beside a straight street, whose nearest row to the houses is `deep`."""
        road = S if side == "n" else N
        f = {"road": road, "house": B.opposite(road)}.get(face, face)
        w, h, d = B.BIG[B.split(what)[0].split(":")[1]]
        dz = w if f in (E, W) else d
        self.big(x, 1, deep if side == "n" else 16 - deep - dz, what, f)

    def car(self, side, x, model="kei_car", to=None, deep=None):
        """At the kerb, 4 long from x. Cars keep left, so they look east on the north side... of the north kerb west; `to` says otherwise."""
        self.big_at(side, x, self.road.a if deep is None else deep, model, to or (E if side == "n" else W))

    def heap(self, x, z, r=2, big=.3):
        """Rubble one has to walk round or climb."""
        for dx in range(-r, r + 1):
            for dz in range(-r, r + 1):
                far = (dx * dx + dz * dz) ** .5
                cx, cz = x + dx, z + dz
                if far > r + .3 or not (0 <= cx < 16 and 0 <= cz < 16) or (cx, 1, cz) in self.cells: continue
                if self.rng.random() < 1.15 - far / (r + 1): self.put(cx, 1, cz, stone(self.rng, big if far < r * .7 else .05))


def weed(r):
    k = r.random()
    f = r.choice(B.SIDES)
    if k < .58: return f"weeds[variant={r.choice((0, 0, 1, 1, 3, 2))},facing={f}]"
    if k < .85: return f"moss_carpet_patch[facing={f}]"
    return f"leaf_litter[facing={f}]"


def stone(r, big=.2):
    f = r.choice(B.SIDES)
    k = r.random()
    if k < big: return f"concrete_rubble[size=large,facing={f}]"
    if k < big + .1: return f"rebar_burst[facing={f}]"
    return f"concrete_rubble[size={r.choice(('small', 'medium', 'medium'))},facing={f}]"


def lines(p, sides):
    """The poles and wires over a joining of roads that lie to `sides` of it, whose poles stand in the row `p`: as the world has them, not to be
    turned. A road that goes on west or north has its last pole here, one that goes on east or south in the next chunk."""
    q = 15 - p
    s = Street(f"lines/{p}_{sides}", MINOR, "none")
    s.no_ground, s.counted = True, False
    on = sides.__contains__
    if on("w"): s.pole(0, p, E, len(sides) == 3)
    if on("n") and len(sides) != 2: s.pole(q, 0, S)
    if len(sides) == 2: s.pole(q, p, E if on("w") else S, corner=True)       # the wires turn there
    if len(sides) > 1:
        for y in (WIRES, LOW_WIRES):
            if on("w") or on("e"): s.wires(0 if on("w") else q, p, 15 if on("e") else q, p, y)
            if on("n") or on("s"): s.wires(q, 0 if on("n") else p, q, 15 if on("s") else p, y)
    return s


def branch(side):
    """The wires of a smaller road that comes into a main one, over to those of that."""
    p, q, far = MINOR.pole, 15 - MINOR.pole, 15 - MAIN.pole
    s = Street(f"lines/branch_{side}", MINOR, "none")
    s.no_ground, s.counted = True, False
    if side == "w": s.pole(0, p, E)
    if side == "n": s.pole(q, 0, S)
    for y in (WIRES, LOW_WIRES):
        if side in "we": s.wires(0 if side == "w" else far, p, far if side == "w" else 15, p, y)
        else: s.wires(q, 0 if side == "n" else MAIN.pole, q, MAIN.pole if side == "n" else 15, y)
    return s


def climb(p, up):
    """The wires over a road that rises to the side `up`: as the world has them, over the ground of its lower end. The pole at its west or north end stands
    on the ground there; if that is the upper end it is as high as those of the next road need it."""
    q = 15 - p
    s = Street(f"lines/{p}s_{up}", MINOR, "none")
    s.no_ground, s.counted = True, False
    x, z, along = (0, p, E) if up in "we" else (q, 0, S)
    if up in "wn": s.pole(x, z, along, y0=7 if p > 2 else 1, high=WIRES + 6)      # beside a wide road the houses keep their pavement, down below
    else: s.pole(x, z, along, True)
    if up in "we": s.wires(1, p, 15, p); s.wires(1, p, 7, p, LOW_WIRES) if up == "e" else s.wires(8, p, 15, p, LOW_WIRES)
    else: s.wires(q, 1, q, 15); s.wires(q, 1, q, 7, LOW_WIRES) if up == "s" else s.wires(q, 8, q, 15, LOW_WIRES)
    return s


def all_lines():
    """For every joining there is; at the end of a road to the east or south there is nothing to do."""
    return [climb(p, k) for p in sorted({r.pole for r in (MAIN, MINOR, ALLEY)}) for k in "wens"] + [lines(p, o) for p in sorted({r.pole for r in (MAIN, MINOR, ALLEY)}) for o in ("w", "n", "wn", "ws", "en", "es", "wen", "wes", "wns", "ens")] + [branch(k) for k in "wens"]
