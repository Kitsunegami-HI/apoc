"""What homes are made of. A lot with its house and garden is drawn as a plan in letters, one a cell, north at the top, a plan for each storey.

Homes are lower than shops: a storey takes `UP` = 4, three clear and the floor over them. Letters:

  walls       #  outer wall          %  inner wall        1  window, one high at the head      2  the same, two high
              3  glass from the floor, two high           0  small frosted window (bath, kitchen)
              D d  door, shut and open       S i  sliding door, shut and open (two side by side make a pair)
              :  a gap two high in a wall    =  a paper screen, two high under a beam          -  the gap in such a line
  floors      .  boards    ,  mats    '  tiles    _  bare concrete (where one takes off the shoes)    ~  deck (a verandah)    o  a hole for stairs
  in rooms    k s v f  counter, sink, stove, fridge      b c w  tub, toilet, washing machine       t h x m B  tansu, shoe rack, boxes, magazines, books
              q q  futon, two cells      l u n  low table, cushion, television      K Z  packed papers, a crate     E G W R  papers, broken glass, wood, plaster
  outside     (space) earth    p  pavers    /  gravel of a drive    P  the pavement      H  garden wall    J  hedge    N  wire fence    I  post, to the roof
              T  tree    y Y  shrub, tall grass      A e L O F C r  air conditioner, gas meter, washing rack, drum, planter, crate, rubbish bags
              U  a step
Things stand with their back to the nearest wall; `turn` says otherwise, by letter or by cell."""
import random

from lib import blocks as B
from lib.canvas import E, N, S, W, Canvas, Place

HIGH, UP = 3, 4
STEPS = "town_wood_stairs"
BOARDS, BEAM = "pier_timber_planks", "pier_timber_planks"
EARTH = ("town_turf", "town_soil")          # what the bare earth of a garden has turned to, in patches
CHAR = "burnt_siding"

THINGS = {"k": "kitchen_counter", "s": "kitchen_sink", "v": "kitchen_stove", "f": "home_fridge", "b": "bathtub_home", "c": "toilet_home", "w": "washing_machine",
          "t": "tansu", "h": "shoe_rack", "x": "cardboard_boxes", "m": "magazine_rack", "B": "steel_bookshelf[condition=stocked]", "l": "low_table", "u": "floor_cushion",
          "n": "tv_old", "K": "paper_box_stack", "E": "scattered_papers", "G": "broken_glass_debris", "W": "wood_debris", "R": "roof_debris",
          "A": "ac_outdoor_unit", "e": "gas_meter", "L": "laundry_rack", "O": "oil_drum", "F": "planter", "C": "crate_stack", "Z": "crate_stack", "r": "trash_bags", "y": "shrub", "Y": "silver_grass"}
LOOSE = "luEGWRZC"                    # no back
WALLS = "#%1230DdSi:=-"
SOLID = "#%1230=H"                  # what a thing may stand against
OUTSIDE = " p/PHJNITyYAeLOFCrU~"
# how the people left: letters that become others ("`" is bare floor of whatever lies round it)
LEFT = {"lived": {}, "packed": {"q": "`", "n": "`", "l": "K", "B": "K", "m": "`", "u": "`", "t": "x"}, "held": {"l": "Z", "u": "`"}}
FLOORS = {".": BOARDS, ",": None, "'": "clinical_tile", "_": "weathered_concrete"}
FATE = ((5, "whole"), (4, "broken"), (1, "boarded"))


def rows(art):
    return [r for r in art.split("\n") if r]


def weed(r):
    k, f = r.random(), r.choice(B.SIDES)
    if k < .66: return f"weeds[variant={r.choice((0, 0, 0, 1, 1, 3, 3, 2))},facing={f}]"
    if k < .84: return f"moss_carpet_patch[facing={f}]"
    return f"leaf_litter[facing={f}]"


class Home(Canvas):
    """A lot, or a piece of one, with a house on it."""

    def __init__(self, w=16, d=16, seed=0, wall="town_plaster_grey", inner="town_plaster_white", base=0, fate=FATE, earth="road_gravel_shoulder", fence=("town_block_wall",), hedge="garden_hedge", left="lived", boards=BOARDS):
        super().__init__(w, d, seed)
        self.wall, self.inner, self.base, self.fate, self.earth, self.fence, self.hedge, self.left = wall, inner, base, fate, earth, fence, hedge, left
        self.boards, self.trees = boards, []

    worn = property(lambda self: self.wall + "_worn" if "plaster" in self.wall else self.wall)

    # ---- plans ------------------------------------------------------------------------------------------------------------------
    def plan(self, art, y=0, turn=None, wall=None, inner=None, fate=None, x0=0, z0=0):
        """One storey, its floor at `y`. On the ground (y at `base`) the lot round the house is laid as well."""
        turn, wall, inner, fate = turn or {}, wall or self.wall, inner or self.inner, fate or self.fate
        art, r = [row.translate(str.maketrans(LEFT[self.left])) for row in rows(art)], self.rng
        for row in art:
            if len(row) != len(art[0]): raise ValueError(f"a row of {len(row)} letters among rows of {len(art[0])}: {row!r}")
        at = lambda x, z: art[z][x] if 0 <= z < len(art) and 0 <= x < len(art[0]) else " "
        near = lambda x, z: [(s, at(x + B.STEP[s][0], z + B.STEP[s][1])) for s in B.SIDES]
        ground = y == self.base
        run, beds = {}, set()
        # floors and walls first, then all that leans on them
        for z, row in enumerate(art):
            for x, ch in enumerate(row):
                cx, cz = x + x0, z + z0
                if ch in WALLS:
                    out = [s for s, c in near(x, z) if c in OUTSIDE]
                    outer = bool(out) or ch in "#1230"
                    mine = wall if outer else inner
                    if y: self.fill(cx, 1 if ground else y, cz, cx, y, cz, ("weathered_concrete" if ground else wall) if outer else self.boards)
                    else: self.put(cx, 0, cz, "weathered_concrete")
                    if ch in ":Dd-Si" and y == self.base and not y: self.put(cx, 0, cz, "weathered_concrete")
                    top = BEAM if ch in "=-" else mine
                    side = self._out(at, x, z, out)
                    if ch in "#%": self.fill(cx, y + 1, cz, cx, y + 3, cz, mine)
                    elif ch in "1230":
                        self.fill(cx, y + 1, cz, cx, y + 3, cz, mine)
                        name = "window_frosted" if ch == "0" else "window_sliding"
                        how = run.get((x - 1, z)) or run.get((x, z - 1))
                        if how != "boarded" or r.random() < .2: how = r.choices([c for _, c in fate], [k for k, _ in fate])[0]
                        run[x, z] = how
                        if ch == "0" and how == "boarded": how = "whole"
                        for h in {"1": (2,), "2": (2, 3), "3": (1, 2), "0": (2,)}[ch]: self.put(cx, y + h, cz, f"{name}[facing={side},condition={how}]")
                    else:
                        self.put(cx, y + 3, cz, top)
                        if ch == "=":
                            for h in (1, 2): self.put(cx, y + h, cz, f"shoji_screen[facing={side}]")
                elif ch in OUTSIDE:
                    if ch == "~": self.put(cx, y, cz, BOARDS) if y else self.put(cx, 0, cz, BOARDS)
                    elif ground: self.put(cx, 0, cz, "sidewalk_paver" if ch in "pPU" else "weathered_concrete" if ch == "/" else self.earth)
                elif ch == "o": self.put(cx, y, cz, None)
                else:
                    self.floor(cx, y, cz, ch if ch in FLOORS else self._under(at, x, z))
        for z, row in enumerate(art):
            for x, ch in enumerate(row):
                cx, cz = x + x0, z + z0
                if ch in "DdSi":
                    side = self._out(at, x, z, [s for s, c in near(x, z) if c in OUTSIDE])
                    along = (1, 0) if side in (N, S) else (0, 1)
                    if at(x - along[0], z - along[1]) == ch: continue
                    name, open_ = ("apartment_door" if ch in "Dd" else "sliding_door_wood"), ch in "di"
                    if at(x + along[0], z + along[1]) == ch: self.doors(cx + (along[0] if side in (N,) else 0), y + 1, cz + (along[1] if side == E else 0), side, name, open_)
                    else: self.door(cx, y + 1, cz, side, name, "left", open_)
                elif ch == "H":
                    for i, b in enumerate(self.fence): self.put(cx, 1 + i, cz, b)
                    self.note("closed", cx, 1 + len(self.fence), cz, cx, 3 + len(self.fence), cz)       # no one is meant to walk on it
                elif ch == "J": self.put(cx, 1, cz, self.hedge)
                elif ch == "N": self.put(cx, 1, cz, "wire_mesh_fence")
                elif ch == "I": self.fill(cx, self.base + 1, cz, cx, self.base + 3, cz, "timber_post")
                elif ch == "U": self.put(cx, 1, cz, "sidewalk_paver_slab")
                elif ch == "T": self.trees.append((cx, cz))
                elif ch == "q":
                    if (x, z) in beds: continue
                    deep = at(x, z + 1) == "q"
                    beds |= {(x, z), (x, z + 1) if deep else (x + 1, z)}
                    self.big(cx, y + 1, cz, "futon", turn.get("q") or (S if deep else E))
                elif ch in THINGS:
                    gy = 1 if ch in OUTSIDE else y + 1
                    name = THINGS[ch]
                    if ch in LOOSE or ch in "yY": way = r.choice(B.SIDES)
                    else: way = turn.get((x, z)) or turn.get(ch) or B.opposite(self._wall(at, x, z))
                    if B.short(B.full_name(name.split("[")[0])) in B.BIG: self.big(cx, gy, cz, name, way)
                    else: self.put(cx, gy, cz, B.facing(name, way))
        return self

    def floor(self, x, y, z, ch):
        if ch == ",": what = f"tatami[facing={(S, E)[(x // 2 + z) % 2]}]"
        else: what = self.boards if ch == "." else FLOORS[ch]
        for h in range(1 if y == self.base else y, y): self.put(x, h, z, "weathered_concrete")
        self.put(x, y, z, what)

    def _under(self, at, x, z):
        """The floor under a thing: what lies round it."""
        seen = {}
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                c = at(x + dx, z + dz)
                if c in FLOORS: seen[c] = seen.get(c, 0) + (1 if dx and dz else 2)
        if not seen:
            for dx in (-2, 2):
                if at(x + dx, z) in FLOORS: return at(x + dx, z)
        return max(sorted(seen), key=seen.get) if seen else "."

    def _out(self, at, x, z, out):
        """The side a window or door looks to: out of the house if it can, else across its wall."""
        if out:
            inward = [s for s in out if at(x - B.STEP[s][0], z - B.STEP[s][1]) not in OUTSIDE + WALLS]
            return (inward or out)[0]
        return S if at(x - 1, z) in WALLS or at(x + 1, z) in WALLS else E

    def _wall(self, at, x, z):
        """The side with the wall behind a thing: where it has room before it, and its neighbours the same wall."""
        best, most = N, -1
        for s in (N, W, E, S):
            dx, dz = B.STEP[s]
            if at(x + dx, z + dz) not in SOLID: continue
            n = 2 if at(x - dx, z - dz) not in WALLS + "H" and at(x - dx, z - dz) not in THINGS else 0
            n += sum(1 for k in (-1, 1) if at(x + dz * k, z + dx * k) in THINGS and at(x + dz * k + dx, z + dx * k + dz) in SOLID)
            if n > most: best, most = s, n
        return best

    def lid(self, art, y, what=None, x0=0, z0=0, wall=None):
        """The ceiling over a storey, and the top course of its walls."""
        art = rows(art)
        at = lambda x, z: art[z][x] if 0 <= z < len(art) and 0 <= x < len(art[0]) else " "
        for z, row in enumerate(art):
            for x, ch in enumerate(row):
                if ch in OUTSIDE or ch == "o": continue
                edge = ch in WALLS and any(at(x + dx, z + dz) in OUTSIDE for dx in (-1, 0, 1) for dz in (-1, 0, 1))
                self.put(x + x0, y, z + z0, (wall or self.wall) if edge else what or self.boards)

    def up(self, x, z, toward=N, y=None, n=UP, under=BOARDS, block=None):
        """A flight from the floor at y to the next."""
        self.stairs(x, (self.base if y is None else y) + 1, z, toward, n, 1, block or STEPS, under)

    # ---- roofs ---------------------------------------------------------------------------------------------------------------------
    def rings(self, x0, z0, x1, z1, y, n, sides=(N, E, S, W), tile="roof_tile_grey"):
        """Slopes that rise from the edges of a box on some of its sides, n courses, hipped where two meet. Gives the box that is left."""
        for i in range(n):
            a, b = x0 + (i if W in sides else 0), x1 - (i if E in sides else 0)
            c, d = z0 + (i if N in sides else 0), z1 - (i if S in sides else 0)
            if a > b or c > d: return None
            if a == b or c == d:
                self.fill(a, y + i, c, b, y + i, d, f"{tile}_slab"); return None
            if W in sides: self.fill(a, y + i, c, a, y + i, d, f"{tile}_stairs[facing=east]")
            if E in sides: self.fill(b, y + i, c, b, y + i, d, f"{tile}_stairs[facing=west]")
            if N in sides: self.fill(a, y + i, c, b, y + i, c, f"{tile}_stairs[facing=south]")
            if S in sides: self.fill(a, y + i, d, b, y + i, d, f"{tile}_stairs[facing=north]")
        k = lambda s: n if s in sides else 0
        return x0 + k(W), z0 + k(N), x1 - k(E), z1 - k(S), y + n

    def roof(self, x0, z0, x1, z1, y, kind="hip", tile="roof_tile_grey", ridge="x", over=1, end=None, courses=2, ends=None):
        """A roof over the walls x0..x1, z0..z1, its eaves `over` out from them at y (the height of the ceiling), its gables `ends`.
        hip: four slopes; gable: two, with the wall carried up; half: hips below, a small gable over them; low: two courses and a flat top."""
        ends = over if ends is None else ends
        ox, oz = (over, over) if kind in ("hip", "half") else (ends, over) if ridge == "x" else (over, ends)
        a, c, b, d = x0 - ox, z0 - oz, x1 + ox, z1 + oz
        end = end or self.wall
        span = (d - c if ridge == "x" else b - a) + 1
        top = y + (span + 1) // 2
        if kind == "hip": self.rings(a, c, b, d, y, 99, tile=tile)
        elif kind == "gable": self._gable(a, c, b, d, y, ridge, tile, end, ends)
        elif kind == "half":
            a, c, b, d, h = self.rings(a, c, b, d, y, courses, tile=tile)
            self._gable(a - 1 if ridge == "x" else a, c, b + 1 if ridge == "x" else b, d, h, ridge, tile, end, 1) if ridge == "x" else self._gable(a, c - 1, b, d + 1, h, ridge, tile, end, 1)
        elif kind == "low":
            sides = (N, S) if ridge == "x" else (W, E)
            got = self.rings(a, c, b, d, y, courses, sides, tile)
            self.fill(got[0], got[4], got[1], got[2], got[4], got[3], f"{tile}_slab")
            for i in range(1, courses + 1):         # the gables
                for q in ((x0, x1) if ridge == "x" else (z0, z1)):
                    if ridge == "x": self.fill(q, y + i - 1, c + i, q, y + i - 1, d - i, end)
                    else: self.fill(a + i, y + i - 1, q, b - i, y + i - 1, q, end)
            top = y + courses
        self.note("closed", x0, y + 1, z0, x1, top, z1)
        return top

    def _gable(self, a, c, b, d, y, ridge, tile, end, inset):
        self.gable_roof(a, c, b, d, y, ridge, tile, end, inset)

    def lean(self, x0, z0, x1, z1, y, up=N, tile="roof_tin_red", posts=None):
        """A lean-to: one slope that rises toward `up`; `posts` hold its low edge up."""
        n = self.shed_roof(x0, z0, x1, z1, y, up, tile)
        for x, z in posts or (): self.fill(x, 1, z, x, y - 1, z, "timber_post")
        return n

    def carport(self, x0, z0, x1, z1, y=4, tile="roof_tin_red", posts=(), gone=()):
        """A flat roof of sheets on thin posts; `gone` are cells whose sheet came off."""
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x, z) not in gone and (x, y, z) not in self.cells: self.put(x, y, z, f"{tile}_slab")
        for x, z in posts: self.fill(x, 1, z, x, y - 1, z, "steel_post")

    # ---- fixed to walls --------------------------------------------------------------------------------------------------------------
    def rail(self, x0, z0, x1, z1, y, side, name="balcony_railing", gone=()):
        for x in range(min(x0, x1), max(x0, x1) + 1):
            for z in range(min(z0, z1), max(z0, z1) + 1):
                if (x, z) not in gone: self.back(x, y, z, side, name)

    def pipe(self, x, z, y0, y1, wall=N):
        for y in range(y0, y1 + 1):
            if (x, y, z) not in self.cells: self.back(x, y, z, wall, "downpipe")

    def pent(self, x0, x1, y, z, tile="roof_tin_red", wall=N):
        """A small roof over a window or a door."""
        for x in range(x0, x1 + 1): self.put(x, y, z, f"{tile}_stairs[facing={wall}]")

    # ---- what grows, what fell ---------------------------------------------------------------------------------------------------
    def tree(self, x, z, high=5, r=2, leaf=None, log="town_trunk"):
        """A garden tree nobody cut: leaves go where nothing stands. Some are pines, one in eight is dying."""
        q = self.rng
        leaf = leaf or q.choice(("town_leaves", "town_leaves", "town_leaves", "town_leaves", "town_leaves_pine", "town_leaves_pine", "town_leaves_pine", "town_leaves_withered"))
        if self.name(x, 0, z) == self.earth: self.put(x, 0, z, "town_soil")
        for y in range(1, high + 1): self.put(x, y, z, log)
        # a crown of several rounds, one over the stem, the rest pushed out from it
        rounds = [(x, high, z, r + .35)] + [(x + q.choice((-1, 1)) * q.uniform(.6, r * .8), high + q.uniform(-1.4, .8), z + q.choice((-1, 1)) * q.uniform(.6, r * .8), r * q.uniform(.6, .85)) for _ in range(r)]
        # by the edge of the lot it leans in, where it would else be cut off flat
        rounds = [(min(max(a, size - .4), self.w - .6 - size), b, min(max(c, size - .4), self.d - .6 - size), size) for a, b, c, size in rounds]
        crown = set()
        for px in range(x - 2 * r - 1, x + 2 * r + 2):
            for pz in range(z - 2 * r - 1, z + 2 * r + 2):
                if not (0 <= px < self.w and 0 <= pz < self.d): continue
                for py in range(max(2, high - r - 1), high + r + 2):
                    if (px, py, pz) in self.cells: continue
                    if min(((px - a) ** 2 + (pz - c) ** 2 + ((py - b) * 1.3) ** 2) ** .5 - size for a, b, c, size in rounds) < q.uniform(-.35, .2): crown.add((px, py, pz))
        edge, done = [(x, y, z) for y in range(1, high + 1)], set()             # only what holds on to the stem
        while edge:
            px, py, pz = edge.pop()
            for n in ((px + 1, py, pz), (px - 1, py, pz), (px, py + 1, pz), (px, py - 1, pz), (px, py, pz + 1), (px, py, pz - 1)):
                if n in crown and n not in done: done.add(n); edge.append(n)
        for n in sorted(done): self.put(*n, leaf)

    def grow(self, much=.45, tall=.12, patches=6, z1=99):
        """Greens the bare earth: thick in patches and along walls, thin between."""
        q = self.rng
        self.sod()
        free = [(x, z) for x in range(self.w) for z in range(min(self.d, z1 + 1)) if self.name(x, 0, z) in (self.earth, *EARTH) and (x, 1, z) not in self.cells]
        if not free: return
        middle = [q.choice(free) for _ in range(patches)]
        for x, z in free:
            wall = any((x + dx, 1, z + dz) in self.cells and B.is_full(self.get(x + dx, 1, z + dz)) for dx, dz in B.STEP.values())
            near = min(abs(x - a) + abs(z - b) for a, b in middle)
            p = much * (1.5 if near < 2 else 1 if near < 4 else .5) + (.15 if wall else 0)
            if q.random() > p: continue
            if q.random() < tall and (x, 2, z) not in self.cells: self.big(x, 1, z, "silver_grass", q.choice(B.SIDES))
            elif q.random() < tall: self.put(x, 1, z, "shrub")
            else: self.put(x, 1, z, weed(q))

    def sod(self, bare=.28, stony=.2):
        """The earth of a garden after some years: grass over most of it, bare soil under trees and by the walls, in places the old gravel. Its own dice."""
        q = random.Random(f"sod/{self.w}/{self.d}/{len(self.cells)}")
        free = [(x, z) for x in range(self.w) for z in range(self.d) if self.name(x, 0, z) == self.earth]
        spots = [(q.uniform(0, self.w), q.uniform(0, self.d), q.random()) for _ in range(max(4, self.w * self.d // 22))]
        for x, z in free:
            *_, luck = min(spots, key=lambda s: (s[0] - x) ** 2 + (s[1] - z) ** 2 + q.uniform(0, 3))
            shade = any((x + dx, y, z + dz) in self.cells and self.name(x + dx, y, z + dz) == "town_trunk" for dx in (-1, 0, 1) for dz in (-1, 0, 1) for y in (1,))
            if shade or luck < bare: self.put(x, 0, z, "town_soil")
            elif luck < 1 - stony: self.put(x, 0, z, "town_turf")

    def creep(self, x0, z0, x1, z1, side, y1, many=2, size=14, y0=1):
        """Ivy on one side of a box of walls, from the foot upward, in climbing patches."""
        q = self.rng
        dx, dz = B.STEP[side]
        cells = {}
        for x in (range(x0, x1 + 1) if side in (N, S) else [x1 if side == E else x0]):
            for z in (range(z0, z1 + 1) if side in (E, W) else [z1 if side == S else z0]):
                for y in range(y0, y1 + 1):
                    a, b = self.get(x, y, z), (x + dx, y, z + dz)
                    if a and B.is_full(a) and 0 <= b[0] < self.w and 0 <= b[2] < self.d and b not in self.cells: cells[(x if side in (N, S) else z), y] = b
        if not cells: return
        back = B.opposite(side)
        for _ in range(many):
            foot = [c for c in cells if c[1] <= y0 + 1] or list(cells)
            grow, done = [q.choice(foot)], set()
            while grow and len(done) < size:
                c = grow.pop(q.randrange(len(grow)))
                if c in done or c not in cells: continue
                done.add(c)
                u, y = c
                grow += [(u, y + 1)] * 3 + [(u - 1, y), (u + 1, y)]
            for c in done:
                if cells[c] not in self.cells: self.put(*cells[c], "ivy[" + ",".join(f"{s}={'true' if s == back else 'false'}" for s in B.SIDES) + ",up=false]")

    def litter(self, levels=(0,), papers=.05, glass=.55):
        """Glass under the broken windows, papers and leaves on the floors: `levels` are the heights of the floors."""
        q = self.rng
        for y in levels:
            for x in range(self.w):
                for z in range(min(self.d, 15)):
                    if (x, y + 1, z) in self.cells or self.name(x, y, z) not in (BOARDS, "tatami", "weathered_concrete", "clinical_tile") or not any((x, k, z) in self.cells for k in range(y + 3, y + 7)): continue
                    by = [self.get(x + dx, y + 2, z + dz) or self.get(x + dx, y + 1, z + dz) for dx, dz in B.STEP.values()]
                    if any(s and "condition=broken" in s for s in by) and q.random() < glass: self.put(x, y + 1, z, f"broken_glass_debris[facing={q.choice(B.SIDES)}]")
                    elif q.random() < papers: self.put(x, y + 1, z, f"{q.choice(('scattered_papers', 'scattered_papers', 'leaf_litter'))}[facing={q.choice(B.SIDES)}]")

    def fall(self, x0, z0, x1, z1, y=1, much=.5, what=("wood_debris", "wood_debris", "roof_debris", "concrete_rubble[size=small]", "concrete_rubble[size=medium]")):
        """What came down of a timber house: boards, tiles, a little stone."""
        q = self.rng
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                if (x, y, z) in self.cells or not B.is_full(self.get(x, y - 1, z) or "air") or q.random() > much: continue
                self.put(x, y, z, B.facing(q.choice(what), q.choice(B.SIDES)))

    def burn(self, x0, z0, x1, z1, at, top, r=7.5):
        """A house that burned from (x, y, z) `at`: black near it and above, the roof gone, the upper walls broken off, nothing of cloth or paper left.
        `top` is the height of the last ceiling. What is of metal or stone still stands, and can be searched."""
        q, (ax, ay, az) = self.rng, at
        timber = {self.wall, self.worn, self.inner, BOARDS}
        soft = {"tansu", "futon", "low_table", "floor_cushion", "cardboard_boxes", "paper_box_stack", "scattered_papers", "shoe_rack", "shoji_screen", "tv_old", "steel_bookshelf",
                "magazine_rack", "crate_stack", "sliding_door_wood", "laundry_rack", "ivy", "timber_post", "wood_debris"}
        ragged = {(x, z): q.uniform(-1.2, 1.2) for x in range(self.w) for z in range(self.d)}
        whole, patch, studs = {}, {}, {}
        for (x, y, z) in list(self.cells):
            if not (x0 - 1 <= x <= x1 + 1 and z0 - 1 <= z <= z1 + 1) or y == 0: continue
            name = self.name(x, y, z)
            far = ((x - ax) ** 2 + (z - az) ** 2 + (.6 * max(0, ay - y)) ** 2) ** .5 + ragged[x, z]
            near = far < r
            if name in soft and (near or q.random() < .5): whole[self._thing((x, y, z))] = 1; continue
            if y > top or y == top and far < r + 2:                       # the roof, and the ceiling under it
                if far < r + 1 or q.random() < .5: self.cells.pop((x, y, z)); continue
            if y > top - 3 and near and far < r * .62 + (top - y) * 1.1 and name in timber:
                self.cells.pop((x, y, z)); studs.setdefault((x, z), []).append(y); continue
            if name.startswith("window") and near: self.cells.pop((x, y, z)); continue
            spot = ((x + z // 2) // 3, (y + 1) // 2, (z + x // 2) // 3)          # char comes in patches, as large as a man
            if spot not in patch: patch[spot] = q.random()
            if name in timber and patch[spot] < 1.3 - far / (r + 2): self.put(x, y, z, CHAR)
        for c in list(self.cells):
            if self._thing(c) in whole: self.cells.pop(c, None)
        for (x, y, z) in list(self.cells):          # the floor over the fire
            if y == UP and self.base == 0 and ((x - ax) ** 2 + (z - az) ** 2) ** .5 + ragged[x, z] < r * .36 and self.name(x, y, z) in (CHAR, BOARDS, "tatami"): self.cells.pop((x, y, z))
        self.settle()
        for (x, z), ys in studs.items():            # what stands of the frame: a stud here and there over the broken wall
            y = min(ys)
            if (x + 2 * z) % 3 or q.random() < .3 or not B.is_full(self.get(x, y - 1, z) or "air"): continue
            for h in range(y, y + q.choice((1, 2, 2, 3))):
                if (x, h, z) in self.cells: break
                self.put(x, h, z, "burnt_beam")
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                for y in (1, UP + 1):
                    if (x, y, z) in self.cells or not B.is_full(self.get(x, y - 1, z) or "air"): continue
                    k = q.random()
                    if k < .3: self.put(x, y, z, f"ash_scorch_decal[facing={q.choice(B.SIDES)}]")
                    elif k < .4: self.put(x, y, z, f"wood_debris[facing={q.choice(B.SIDES)}]")
                    elif k < .46 and y == 1: self.put(x, y, z, f"roof_debris[facing={q.choice(B.SIDES)}]")

    def flanks(self, levels=(0, UP, 2 * UP), sides=(E, W), much=.85, long=4):
        """Windows in the long blank stretches of the side walls: on a corner lot the street sees them. Its own dice, so that nothing else moves."""
        q, own = random.Random(self.w * 31 + self.d * 7 + len(self.cells)), {self.wall, self.worn}
        for side in sides:
            dx = B.STEP[side][0]
            for y in levels:
                run = []
                for z in range(self.d + 1):
                    x = next((i for i in (range(self.w) if side == W else range(self.w - 1, -1, -1)) if (i, y + 2, z) in self.cells and B.is_full(self.get(i, y + 2, z))), None) if z < self.d else None
                    good = x is not None and all(self.name(x, h, z) in own for h in (y + 1, y + 2, y + 3)) and (x + dx, y + 2, z) not in self.cells
                    good = good and not self.cells.get((x - dx, y + 2, z)) and bool(self.get(x - dx, y, z)) and any((x - dx, h, z) in self.cells for h in range(y + 3, y + 6))
                    if good and (not run or run[-1][0] == x): run.append((x, z)); continue
                    for a in range(0, len(run) - long + 1, long + 1):
                        if q.random() > much: continue
                        wx, wz = run[min(len(run) - 2, a + q.randint(1, max(1, long - 3)))]
                        wet = self.name(wx - dx, y, wz) == "clinical_tile"
                        how = q.choices([c for _, c in self.fate], [k for k, _ in self.fate])[0]
                        for k in range(1 if wet or q.random() < .4 else 2): self.put(wx, y + 2, wz + k, f"{'window_frosted' if wet else 'window_sliding'}[facing={side},condition={how}]")
                    run = [(x, z)] if good else []

    def age(self, spots=8, size=5, y1=9):
        """Patches of plaster off the walls."""
        if self.worn != self.wall: self.wear(0, 1, 0, self.w - 1, y1, self.d - 1, self.wall, self.worn, spots, size)


def place(name, home, seed=0, about="", lots=(1, 1), foe=None, chance=.2):
    """A lot that is one home, as the engine wants it. Nothing is hung out over the street before it. `foe`: where one of the dead may be."""
    p = Place(name, lots, seed=seed, about=" ".join(about.split())[:120], fronts=False)
    p.paste(home, 0, 0, 0)
    if foe: p.marker(*foe, chance=chance)
    return p
