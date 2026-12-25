"""What the blank walls of a house show to a street that runs past them: pipes, vents, machines, meters, an old painted advert, the shape of the
house that stood next to it, sheets of tin over a hole, ivy, some windows that belong to no storey.

It is done to every finished place, by dice of its own. What changes the wall itself goes into the place. What hangs on it needs a block of room before
the wall: where the wall stands back from the edge of the lot that is in the place too, else it goes into `place.hung`, a strip one deep for each lot
of a side. The engine lays that in the street beside the house, as it does what stands before it (`streets/frontage.py`)."""
import random

from lib import blocks as B, signs as trades
from lib.canvas import E, N, S, W, Canvas

WALLS = ("town_plaster", "town_tile", "town_wood_siding", "town_block_wall", "town_corrugated", "weathered_concrete", "quay_concrete", "clinical_tile", "mall_cladding", "burnt_siding")
RAW = ("weathered_concrete", "quay_concrete", "town_corrugated_rust", "town_corrugated_blue", "town_wood_siding", "town_block_wall")
DEEPEST = 5             # how far behind the edge of the lot a wall may stand and still be one of its sides


class Face:
    """One side of a place, looked at from outside: cell i from the left, y up."""
    def __init__(self, p, side):
        self.p, self.side, self.long = p, side, p.d if side in (E, W) else p.w
        self.r = random.Random(f"{p.id}/flank/{side}")
        self.deep, self.used = {}, set()
        for i in range(self.long):
            for y in range(1, p.height):
                for k in range(DEEPEST):
                    s = p.get(*self.at(i, y, k))
                    if s is None or not B.boxes(s) and B.short(s) != "wall_number": continue
                    if B.is_full(s) and B.short(s).startswith(WALLS): self.deep[i, y] = k
                    break
        self.blank = {(i, y) for (i, y), k in self.deep.items() if all(self.deep.get((i + a, y + b), k) == k and ((i + a, y + b) in self.deep or not 0 <= i + a < self.long or y + b in (0, p.height) or b > 0)
                                                                       for a in (-1, 0, 1) for b in (-1, 0, 1))}

    def at(self, i, y, k):
        p = self.p
        return {W: (k, y, i), E: (p.w - 1 - k, y, p.d - 1 - i), N: (p.w - 1 - i, y, k), S: (i, y, p.d - 1 - k)}[self.side]

    def strip(self, lot):
        """What hangs beside the lot on this side."""
        key = self.side, lot
        if key not in self.p.hung:
            name = f"front/on/{self.p.id}_{self.side}_{lot}"
            self.p.hung[key] = s = Canvas(1, 16, name); s.id = name
        return self.p.hung[key]

    def wall(self, i, y): return self.p.name(*self.at(i, y, self.deep[i, y]))

    def paint(self, i, y, what):
        self.p.put(*self.at(i, y, self.deep[i, y]), what)

    def free(self, i, y, flat=False):
        """Whether something can hang before the wall there; low down in a way one block wide only what is `flat`."""
        k = self.deep.get((i, y))
        if k == 1 and y < 3 and not flat: return False
        return k is not None and (i, y) not in self.used and (k == 0 or self.p.get(*self.at(i, y, k - 1)) is None)

    def hang(self, i, y, what):
        k = self.deep[i, y]
        self.used.add((i, y))
        if k: return self.p.back(*self.at(i, y, k - 1), B.opposite(self.side), what)
        # the strip is drawn like a frontage: the wall in the west of it, and seen from there its south is on the left
        s = self.strip(i // 16)
        s.back(0, y, 15 - i % 16, W, what)

    def sheet(self, i, y, name):
        """A thing of several cells; (i, y) is its lower left corner."""
        w, h, _ = B.BIG[name]
        k = self.deep[i, y]
        self.used |= {(i + a, y + b) for a in range(w) for b in range(h)}
        if k:
            a, b = self.at(i, y, k - 1), self.at(i + w - 1, y, k - 1)
            self.p.big(min(a[0], b[0]), y, min(a[2], b[2]), name, self.side)
        else:
            s = self.strip(i // 16)
            s.big(0, y, 15 - i % 16 - (w - 1), name, E)

    def room(self, w, h, low=1, high=99, inside=False):
        """Where a blank piece of wall of that size is, in one plane and on one lot, with nothing on it yet; None if nowhere."""
        got = []
        for i, y in self.blank:
            cells = [(i + a, y + b) for a in range(w) for b in range(h)]
            if y < low or y + h - 1 > high or i // 16 != (i + w - 1) // 16 or any(c not in self.blank or not self.free(*c) for c in cells) or len({self.deep[c] for c in cells}) > 1: continue
            if inside and any((x, yy, z) in self.p.cells or not (0 <= x < self.p.w and 0 <= z < self.p.d) for c in cells for x, yy, z in [self.at(*c, self.deep[c] + 1)]): continue
            got.append((i, y))
        return self.r.choice(sorted(got)) if got else None


# ---- what comes on one ---------------------------------------------------------------------------------------------------------------------------
def pipe(f):
    """A pipe from the roof to the ground, nearer to a corner than to the middle."""
    runs = {}
    for i in range(f.long):
        y = 1
        while (i, y) in f.blank and (f.free(i, y) or y < 3 and f.free(i, y, True)): y += 1
        if y > 6: runs[i] = y - 1
    if not runs: return False
    i = f.r.choices(sorted(runs), [3 if min(i, f.long - 1 - i) < 4 else 1 for i in sorted(runs)])[0]
    gone = f.r.randrange(3, 40)
    for y in range(1, runs[i] + 1):
        if y != gone and f.free(i, y): f.hang(i, y, "downpipe")
    return True


def machines(f):
    """What cooled the rooms: one over the other, each with a bit of pipe."""
    got = f.room(1, 3, 3)
    if not got: return False
    i, n = got[0], 0
    for y in range(4 + f.r.randrange(2), f.p.height, f.r.choice((6, 6, 12))):
        if not all((i, y - k) in f.blank and f.free(i, y - k) for k in range(3)): continue
        f.hang(i, y, "window_box_ac"); n += 1
        for k in range(1, f.r.choice((2, 3))): f.hang(i, y - k, "downpipe")
    return n > 0


def vents(f):
    got = f.room(1, 2, 3)
    if not got: return False
    i, n = got[0], 0
    for y in range(5, f.p.height, 6):
        if (i, y) in f.blank and f.free(i, y): f.hang(i, y, f.r.choice(("wall_vent", "wall_vent", "exhaust_fan[state=broken]"))); n += 1
    return n > 0


def meters(f):
    got = f.room(3, 1, 2, 2)
    if not got: return False
    i, y = got
    f.hang(i, y, "electric_meter"); f.hang(i + 1, y, "gas_meter" if f.r.random() < .6 else "electric_meter")
    if f.r.random() < .5: f.hang(i + 2, y, "electric_breaker[state=broken]")
    return True


def duct(f):
    """The flue of a kitchen, up the wall and over the roof."""
    runs = {}
    for i in range(1, f.long - 1):
        y = 5
        while (i, y) in f.blank and f.free(i, y): y += 1
        if y > 10: runs[i] = y - 1
    if not runs: return False
    i = f.r.choice(sorted(runs))
    for y in range(4 if f.free(i, 4) else 5, runs[i] + 1): f.hang(i, y, "vent_duct")
    return True


def advert(f):
    names = ["wall_advert_soy", "wall_advert_ramune"]
    f.r.shuffle(names)
    for name in names:
        w, h, _ = B.BIG[name]
        got = f.room(w, h, 5, 22)
        if got: f.sheet(*got, name); return True
    return False


def ivy(f):
    """From the ground up, wide at the foot and in tongues above."""
    got = f.room(2, 2, 1, 3)
    if not got: return False
    i0, long, high = got[0], f.r.randint(3, 8), f.r.randint(3, 11)
    for i in range(i0 - long // 2, i0 + long // 2 + 1):
        far = abs(i - i0) / (long / 2 + .5)
        for y in range(1, 2 + int(high * (1 - far ** 1.6) + f.r.uniform(-1, 1.5))):
            if f.free(i, y, True) and f.r.random() < .9: f.hang(i, y, "ivy[west=true]")
    return True


def ghost(f):
    """The shape of a house that stood against this one: its wall was never finished there."""
    w, h = f.r.choice((5, 6, 7)), f.r.choice((4, 5, 5, 6))
    got = f.room(w, h, 1, h + 1)
    if not got: return False
    i, y0 = got
    wall = f.wall(i, y0)
    bare = {"town_plaster": wall.removesuffix("_worn") + "_worn", "town_tile": "town_plaster_grey_worn", "clinical_ti": "town_plaster_grey_worn"}.get(wall[:12].rstrip("_"), None) or ("town_block_wall" if wall.startswith(("weathered", "quay", "mall")) else None)
    if not bare or bare == wall: return False
    for a in range(w):
        for b in range(h + 3):
            c = (i + a, y0 + b)
            if c in f.deep and b < h - 1 + min(a, w - 1 - a) and f.wall(*c).startswith(WALLS) and f.free(*c): f.paint(*c, bare); f.used.add(c)
    return True


def tin(f):
    """Sheets over a hole."""
    w, h = f.r.choice((2, 3, 3, 4)), f.r.choice((2, 2, 3))
    got = f.room(w, h, 2)
    if not got or f.wall(*got).startswith("town_corrugated"): return False
    what = f.r.choice(("town_corrugated_rust", "town_corrugated_rust", "town_corrugated_blue", "town_wood_siding"))
    if f.wall(*got) == what: return False
    odd = f.r.randrange(w * h)
    for n in range(w * h):
        c = (got[0] + n % w, got[1] + n // w)
        if n != odd: f.paint(*c, what)
        f.used.add(c)
    return True


def stains(f):
    """Where the water runs from the roof."""
    n = 0
    for _ in range(3):
        got = f.room(1, 4, 5)
        if not got: continue
        i, y = got[0], got[1] + 3
        wall = f.wall(i, y)
        wet = "quay_concrete" if wall == "weathered_concrete" else wall + "_worn" if wall in ("town_plaster_white", "town_plaster_grey", "town_plaster_ochre") else None
        if not wet: continue
        while (i, y + 1) in f.blank: y += 1
        for k in range(f.r.randint(2, 6)):
            if (i, y - k) in f.blank and f.free(i, y - k): f.paint(i, y - k, wet); f.used.add((i, y - k)); n += 1
    return n > 0


def window(f):
    """One or two that somebody broke through later, of any size."""
    n = 0
    for _ in range(f.r.choice((1, 1, 2))):
        w, h = f.r.choice(((1, 1), (1, 2), (2, 1), (3, 1), (2, 2)))
        got = f.room(w, h, 3, inside=True)
        if not got: continue
        how = f.r.choice(("whole", "whole", "broken", "boarded"))
        name = "window_frosted" if how != "boarded" and f.r.random() < .5 else "window_sliding"
        for a in range(w):
            for b in range(h): f.paint(got[0] + a, got[1] + b, f"{name}[facing={f.side},condition={how}]"); f.used.add((got[0] + a, got[1] + b))
        n += 1
    return n > 0


WHAT = {window: 4, pipe: 6, ivy: 5, machines: 4, vents: 3, meters: 3, stains: 4, tin: 3, ghost: 2, advert: 3, duct: .8}
A_FEW = 38              # blank cells to one of these


def dress(p, sides=(W, E, N)):
    p.hung = {}
    for side in sides:
        f = Face(p, side)
        many, left = min(9, round(len(f.blank) / A_FEW)), dict(WHAT)
        if len(f.blank) < 14: continue
        for _ in range(max(1, many)):
            while left:
                what = f.r.choices(list(left), list(left.values()))[0]
                left[what] *= .35 if what in (pipe, ivy, machines, stains) else 0
                left = {k: v for k, v in left.items() if v > .3}
                if what(f): break


# ---- signs on the front --------------------------------------------------------------------------------------------------------------------------------
SHOPS = ("shop", "yokocho", "offices", "outskirts")         # places with more than homes in them, by the beginning of their names
LOW, HIGH = 7, 11           # a blade begins between these: under them the sheds and roofs before the houses hide it, over them nobody looks


def signs(p, a_lot=4):
    """The blades of who is in the house (lib/signs.py), for one who comes along the street, each on the wall of its own house and near its own storey: first of those that
    have no board over a door, then, by dice, of one of the others on a lot; the rest have theirs at the road (`streets/frontage.py`). With the boards a lot has `a_lot`
    signs at most: more is a hedge of them."""
    f, who = Face(p, S), [t for t in trades.of(p) if trades.blade(t.trade)]
    ours = [(*q, name, B.short(l.state).startswith("blade")) for q, l in sorted(p.cells.items()) if B.split(l.state)[1].get("part") == "0" and (name := trades.named(l.state))]
    shows = lambda t, blade: any(name == t.trade and t.has(x, z) and is_blade >= blade for x, _, z, name, is_blade in ours)
    full, twice = lambda lot: sum(x // 16 == lot for x, *_ in ours) >= a_lot, set()           # the lots where one has both, a board and a blade
    for t in sorted(who, key=lambda t: (shows(t, False), f.r.random())):
        if shows(t, True): continue
        both, near = shows(t, False), min(max(t.y0, LOW), HIGH)
        spots = [(i, y) for i, y in sorted(f.deep) if t.has(i, p.d - 1 - f.deep[i, y]) and LOW <= y <= HIGH and f.deep[i, y] and not full(i // 16) and not (both and i // 16 in twice)
                 and all(f.deep.get((i, y + h)) == f.deep[i, y] and f.free(i, y + h) for h in range(3)) and all(abs(i - x) > 2 or abs(y - h) > 3 for x, h, *_, is_blade in ours if is_blade)]
        if not spots: continue
        i, y = f.r.choices(spots, [1 / (abs(y - near) + 1) ** 2 for _, y in spots])[0]
        x, _, z = f.at(i, y, f.deep[i, y] - 1)
        p.big(x, y, z, trades.blade(t.trade), S); f.used |= {(i, y + h) for h in range(3)}; ours.append((x, y, z, t.trade, True))
        if both: twice.add(i // 16)


def outside(p):
    """What hangs beyond the edges of a place, by cells counted from its corner: for a picture."""
    out = {}
    for (side, n), s in p.hung.items():
        turn = {W: 2, E: 0, N: 3}[side]
        for (_, y, z), l in s.cells.items():
            i = 16 * n + 15 - z
            x, zz = {W: (-1, i), E: (p.w, p.d - 1 - i), N: (p.w - 1 - i, -1)}[side]
            out[x, y, zz] = l.turned(turn).state
    return out
