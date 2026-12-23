"""What streets are made of: the bed (asphalt, kerb, pavement, lines) for any joining of roads, wear, poles and wires, and street things.

A street part is a canvas of 16 by 16. The engine draws a straight one along x and turns it for a road along z; ends, bends and Ts it
turns all four ways (see SHAPES). So whatever crosses a chunk's edge has to lie the same from both sides: road rows, kerbs, wires."""
from lib import blocks as B
from lib.canvas import AIR, Canvas, E, N, S, W, mix

# the open sides of each shape, as the engine wants it drawn
SHAPES = {"straight": "we", "end": "w", "bend": "wn", "t": "wen", "all": "wens", "none": "", "full": "wens"}
SIDE = {"w": W, "e": E, "n": N, "s": S}


class Road:
    """The section of a road: asphalt from row `a` to row 15 - a, the kerb outside it, poles on row `pole`."""
    def __init__(self, key, a, pole, kerb=True):
        self.key, self.a, self.b, self.pole, self.kerb = key, a, 15 - a, pole, kerb


MAIN, MINOR, ALLEY = Road("main", 3, 1), Road("minor", 4, 2), Road("alley", 5, 2, kerb=False)
WIRES, LOW_WIRES = 10, 8            # how high over the ground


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

    def green(self, many=5):
        """Weeds where cars no longer sweep: along the kerb."""
        r = self.rng
        edge = [(x, z) for x in range(16) for z in range(16) if self.is_road(x, z) and (x, 1, z) not in self.cells and
                any(self.name(x + dx, 0, z + dz) == "road_curb" for dx, dz in B.STEP.values() if 0 <= x + dx < 16 and 0 <= z + dz < 16)]
        for x, z in r.sample(edge, min(many, len(edge))): self.put(x, 1, z, weed(r))

    # ---- poles and wires -------------------------------------------------------------------------------------------------------
    def pole(self, x, z, along=E, transformer=False, lamp=None, high=WIRES, arms=True):
        """A utility pole; `along` is the way its wires run, `lamp` the side a street lamp on it reaches to."""
        self.put(x, 1, z, "utility_pole_base")
        self.fill(x, 2, z, x, high - 1, z, f"utility_pole[facing={along}]")
        if arms: self.put(x, high, z, f"utility_pole_arms[facing={along}]")
        if transformer: self.put(x, high - 2, z, f"utility_pole_transformer[facing={along}]")

    def lamp_post(self, x, z, to, high=6):
        self.put(x, 1, z, "utility_pole_base")
        self.fill(x, 2, z, x, high - 1, z, "utility_pole")
        self.put(x, high, z, f"street_lamp_head[facing={to}]")

    def line(self):
        """The poles and wires of a straight street. The sag of the wires is made for poles where the world's count is a round
        sixteen, so the pole stands at x 0; and only on the north side, which on a road along z comes to the east side."""
        z = self.road.pole
        self.pole(0, z, E, self.rng.random() < .5)
        self.wires(1, z, 15, z); self.wires(1, z, 15, z, LOW_WIRES)

    def corner_lines(self):
        """The wires over a joining of roads. It is turned every way, so its wires come to all the places a neighbour's may come from,
        and end on poles at the corners; where no neighbour carries one on, a cut end is left."""
        p, q = self.road.pole, 15 - self.road.pole
        o = self.open
        if self.shape == "all":         # the one joining that is never turned: its lines are those of the roads that lead to it, a pole each
            self.pole(0, p, E, self.rng.random() < .5); self.pole(q, 0, S)
            for y in (WIRES, LOW_WIRES): self.wires(0, p, 15, p, y); self.wires(q, 0, q, 15, y)
            return
        corners = [(x, z) for x in (p, q) for z in (p, q)]
        want = [c for c in corners if ("w" in o and c[0] == p) or ("e" in o and c[0] == q) or ("n" in o and c[1] == p) or ("s" in o and c[1] == q)]
        for i, (x, z) in enumerate(want): self.pole(x, z, E if "w" in o else S, i == 1)
        for y in (WIRES, LOW_WIRES):
            for z in (p, q):
                if "w" in o: self.wires(0, z, p, z, y)
                if "e" in o: self.wires(q, z, 15, z, y)
                if (p, z) in want and (q, z) in want: self.wires(p, z, q, z, y)
            for x in (p, q):
                if "n" in o: self.wires(x, 0, x, p, y)
                if "s" in o: self.wires(x, q, x, 15, y)
                if (x, p) in want and (x, q) in want and y == WIRES: self.wires(x, p, x, q, y)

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
    if k < .62: return f"weeds[variant={r.randrange(4)},facing={f}]"
    if k < .8: return f"moss_carpet_patch[facing={f}]"
    return f"leaf_litter[facing={f}]"


def stone(r, big=.2):
    f = r.choice(B.SIDES)
    k = r.random()
    if k < big: return f"concrete_rubble[size=large,facing={f}]"
    if k < big + .1: return f"rebar_burst[facing={f}]"
    return f"concrete_rubble[size={r.choice(('small', 'medium', 'medium'))},facing={f}]"
