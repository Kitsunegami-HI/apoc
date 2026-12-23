"""The elevated highway, and the bridges of streets.

The engine puts the deck 12 over the lowest streets. A deck part starts with its underside (y 0), the road is on y 1, one drives at y 2.
What carries it comes from `piers()`: a part for all shapes, set under the deck and repeated downwards until it meets something.
A straight one runs along x, a bend opens west and south, a T west, east and south; the engine turns them. In the part a cell left
empty is cut free, so a deck through a hillside has its room.

A deck may have something of its own on the street under it (`below`): what fell, a stair, somebody's camp. It is laid instead of the
piers, and of all that stood in that piece of street (apoc-city's change UNDER to the engine), but only in a town and with the deck
UP over the street; elsewhere it stands on piers, or on columns at its corners if its middle is gone. Such a one is drawn in the street's own heights, `at` puts each
block where it belongs.

A deck with a hole or a fall in it says so (`tear`): the engine is made to lay such a one only every ten chunks or so (apoc-city's BREAKS),
one of the whole ones elsewhere. A deck names its own piers: one with a hatch those with the ladder.

Kinds: `bridge` in the air, `open` level with a town's streets, `tunnel` under them; each straight, bi (a crossing), bend, t."""
import random

from lib import blocks as B
from lib.canvas import Canvas, E, N, S, W, mix
from kits.outskirts import mound
from .kit import Road, Street, stone, weed

DECK = Road("highway", 1, 0, kerb=False)
UP = 12             # a deck's underside over the street
HIGHWAY = []
OPEN = {"": "we", "_bi": "wens", "_bend": "ws", "_t": "wes"}


def highway(kind, shape="", weight=1, times=1):
    def take(f):
        for i in range(times): HIGHWAY.append((kind, shape, weight, f.__name__ + (f"_{i + 1}" if times > 1 else ""), f, i))
        return f
    return take


def decks():
    """[(key of the world style, weight, Street)]"""
    out = []
    for kind, shape, weight, name, f, i in HIGHWAY:
        s = Street(f"highway/{kind}{shape}_{name}", DECK, "straight")
        s.open, s.shape, s.level, s.counted = OPEN[shape], "straight" if not shape else "joined", 2, False
        f(s, i)
        out.append((kind + shape, weight, s))
    return out


def deck(s, edge="parapet", cracks=5, holes=1, lamps=True, hatch=False):
    """Underside, road, lines, and what stands along the closed sides; `hatch` is a hole over the ladder on the pier, the way up from the street."""
    r, o = s.rng, s.open
    s.fill(0, 0, 0, 15, 0, 15, "highway_soffit"); s.fill(0, 1, 0, 15, 1, 15, "asphalt_road")
    if s.shape == "straight":
        for x in range(16):
            s.put(x, 1, 1, "road_line_edge[facing=north]"); s.put(x, 1, 14, "road_line_edge[facing=south]")
            s.put(x, 1, 7, "road_line_yellow[facing=east]")
            if x % 8 < 4: s.put(x, 1, 4, "road_line_dashed[facing=east]"); s.put(x, 1, 11, "road_line_dashed[facing=east]")
    for _ in range(cracks): blot(s, r.randint(6, 14), "road_cracked")
    for _ in range(holes): blot(s, r.randint(2, 6), "road_gravel_shoulder", True)
    blot(s, 6, "road_patched")
    for side, cells in (("n", [(i, 0) for i in range(16)]), ("s", [(i, 15) for i in range(16)]), ("w", [(0, i) for i in range(16)]), ("e", [(15, i) for i in range(16)])):
        if side in o: continue
        face = {"n": N, "s": S, "w": W, "e": E}[side]
        for x, z in cells:
            if edge in ("parapet", "noise"): s.put(x, 0, z, "highway_girder"); s.put(x, 1, z, "weathered_concrete"); s.put(x, 2, z, f"highway_parapet[facing={face}]")
            elif edge == "ramp": s.put(x, 1, z, "sidewalk_paver_slab")
            elif edge == "wall": s.fill(x, 0, z, x, 5, z, "highway_soffit")
    if edge == "noise": noise(s)
    if lamps and edge == "parapet" and "n" not in o: lamp(s, 12, 0, S)
    if lamps and edge == "parapet" and "s" not in o: lamp(s, 4, 15, N)
    if hatch:
        s.fill(9, 0, 2, 9, 1, 2, "caged_ladder[facing=east]")
        s.put(9, 2, 1, "traffic_cone"); s.put(r.choice((8, 10)), 2, 1, r.choice(("caution_a_frame[facing=south]", "traffic_cone")))
    s.meta["piers"] = f"apoc_city:{PIERS}_{'ladder' if hatch else 'plain'}_{r.randint(1, 3)}"
    return r


def noise(s):
    """Walls against the noise on both sides: posts, two sheets over the parapet, clear panes on them. Some are gone."""
    r = s.rng
    for z, f in ((0, S), (15, N)):
        for x in range(16):
            if x % 8 == 3: s.fill(x, 3, z, x, 6, z, "highway_girder"); continue
            gone = r.random()
            for y in (3, 4): s.put(x, y, z, f"corrugated_sheet[facing={f}]") if gone > .1 else None
            if gone > .35: s.put(x, 5, z, f"balcony_panel[facing={f}]")


def blot(s, size, what, green=False):
    """A patch in the road of the deck."""
    r = s.rng
    of = ("asphalt_road", "road_cracked", "road_line_edge", "road_line_dashed", "road_line_yellow")
    grow, done = [(r.randrange(16), r.randrange(1, 15))], []
    while grow and len(done) < size:
        x, z = grow.pop(r.randrange(len(grow)))
        if (x, z) in done or not (0 <= x < 16 and 0 <= z < 16) or s.name(x, 1, z) not in of: continue
        done.append((x, z)); s.put(x, 1, z, what)
        if green and (x, 2, z) not in s.cells and r.random() < .7: s.put(x, 2, z, weed(r))
        grow += [(x + 1, z), (x - 1, z), (x, z + 1), (x, z - 1)]


def lamp(s, x, z, to):
    """A lamp. One in three has lost its head, or its upper half with it."""
    high = s.rng.choice((7, 7, 7, 7, 5, 3))
    s.fill(x, 2, z, x, high, z, "utility_pole[sheet=0]")
    if high == 7: s.put(x, 8, z, f"street_lamp_head[facing={to}]")


def litter(s, many=8):
    r = s.rng
    for _ in range(many):
        x, z = r.randrange(16), r.choice((1, 1, 2, 7, 8, 13, 14, 14))
        if (x, 2, z) not in s.cells and (x, 1, z) in s.cells: s.put(x, 2, z, weed(r))


def heap(s, x, z, r=1):
    for dx in range(-r, r + 1):
        for dz in range(-r, r + 1):
            if 0 <= x + dx < 16 and 0 < z + dz < 15 and (x + dx, 2, z + dz) not in s.cells and s.rng.random() < .8: s.put(x + dx, 2, z + dz, stone(s.rng, .4 if not (dx or dz) else .1))


def pier(c, y0, y1, ladder=True):
    """A cross beam on two columns, and what the deck lies on."""
    for x in (7, 8):
        for z in (2, 3, 12, 13): c.fill(x, y0, z, x, y1, z, "weathered_concrete")
        c.fill(x, y1 - 1, 1, x, y1, 14, "weathered_concrete")
        for z in (4, 11): c.put(x, y1 - 2, z, "weathered_concrete")
    for z in (1, 6, 9, 14):
        for x in list(range(0, 7)) + list(range(9, 16)): c.put(x, y1, z, "highway_girder")
    if ladder: c.fill(9, y0, 2, 9, y1, 2, "caged_ladder[facing=east]")
    # ivy up the columns, thinner the higher, and hanging from the rims of the deck
    for x, z, f in [(6, z, E) for z in (2, 3, 12, 13)] + [(9, z, W) for z in (3, 12, 13)] + [(x, z, f) for x in (7, 8) for z, f in ((1, S), (4, N), (11, S), (14, N))]:
        for y in range(9): c.put(x, y1 - 10 + y, z, mix((2 + y, None), (max(1, 7 - y), f"ivy[{f}=true]")), over=False)
    curtains(c, y1)


def curtains(c, y1):
    """What grew over the parapets and hangs from the rims, here and there a good deal of it."""
    r = random.Random(f"{getattr(c, 'id', '')}/curtains")
    for z in (0, 15):
        if r.random() < .5: continue
        long = 0
        for x in range(16):
            long = max(0, long + r.choice((-3, -2, -1, 0, 1, 2, 3))) if long else r.choice((0, 0, 0, 0, 0, 1, 3))
            for k in range(min(long, 5)): c.put(x, y1 - k, z, f"ivy_hanging[facing={r.choice((N, E))}]", over=False)


PIERS = "highway/piers"


def piers():
    """What a deck names as its piers: forty high and more than any stands over ground, with a ladder up the northern column or without, each
    with other things hanging from the rims."""
    out = []
    for what in ("plain", "ladder"):
        for i in (1, 2, 3):
            c = Canvas(16, 16, "piers"); c.id = f"{PIERS}_{what}_{i}"; pier(c, 0, 39, ladder=what == "ladder"); out.append(c)
    return out


# ---- on the street under it ---------------------------------------------------------------------------------------------------------------
def below(s):
    """The piece of street under this deck, to put things on: y 1 is where one walks."""
    s.below = b = Street(s.id.replace("highway/", "under/"), DECK, "all")
    b.meta = {}; b.counted = False
    return b


def at(s, x, y, z, what):
    """A block at a height over the street, in the deck's part or in the street's."""
    if y >= UP: s.put(x, y - UP, z, what)
    else: s.below.put(x, y, z, what)


def whole(s):
    """The deck over its piece of street, for the check and for pictures."""
    w = Street(s.id.replace("highway/", "span/"), DECK, "all")
    w.fill(0, 0, 0, 15, 0, 15, "asphalt_road"); w.paste(s.below, 0, 0, 0); w.paste(s, 0, UP, 0)
    w.note("float", 0, UP, 0, 15, UP + 15, 15); w.counted = False; w.up_to = UP + 2 if getattr(s, "leads", False) else None
    return w


GIRDERS = (1, 6, 9, 14)


def ragged(r, tongues=1):
    """How far a broken edge reaches, row by row: in and out by a block or two, and a long tongue or two."""
    out, at_ = [], 1
    for _ in range(16): at_ = max(0, min(2, at_ + r.choice((-1, 0, 0, 1)))); out.append(at_)
    for _ in range(tongues):
        z, wide, long = r.randrange(1, 12), r.choice((2, 2, 3)), r.choice((2, 3))
        for k in range(wide): out[z + k] += long - (k == wide - 1)
    return out


def tear(s, a, b, rows=range(16)):
    """The deck is gone from column a to column b, more or less. The slab breaks lower than the road; the girders stick out, their iron and the slab's hangs down."""
    r = s.rng
    west, east = ragged(r), ragged(r)
    for z in rows:
        x0, x1 = a + west[z], b - east[z]
        if x0 > x1: continue
        s.clear(x0, 0, z, x1, 8, z)
        for x, to in ((x0, E), (x1, W)):
            if r.random() < .45: s.put(x, 0, z, "highway_soffit")
            if z in GIRDERS:
                s.put(x, 0, z, "highway_girder")
                n = x + B.STEP[to][0]
                if x0 < n < x1: s.put(n, 0, z, f"rebar_burst[facing={to}]")
                for d in (-1, 1):
                    if z + d in rows and (x, 0, z + d) not in s.cells and r.random() < .6: s.put(x, 0, z + d, "rebar_burst[facing=down]")
    s.torn = True
    s.meta = {**s.meta, "support": "$", "broken": True}


def pier_at(b, x, columns=((2, 3), (12, 13)), high=11):
    """What is left to carry a broken deck: a beam on its columns, two cells from x on."""
    for i in (x, x + 1):
        for z in (z for two in columns for z in two): b.fill(i, 1, z, i, high, z, "weathered_concrete", over=False)
        b.fill(i, high - 1, 1, i, high, 14, "weathered_concrete", over=False)
    for z, f in ((1, S), (4, N), (11, S), (14, N)):
        for y in range(1, 7): b.put(x, y, z, mix((1 + y, None), (max(1, 6 - y), f"ivy[{f}=true]")), over=False)


def plate(s, xs, rows, top, rim=None, girders=(3, 7, 11), under=False):
    """A piece of the road that lies askew. `top(x, z)` is how high its surface is over the street, to half a block; `rows(x)` which rows are
    left of it there. It keeps its lines, its slab and its girders, and on row `rim` its parapet. `under`: it lies on what it crushed."""
    r = s.rng
    dull = {(x, z) for _ in range(3) for x0, z0 in [(r.choice(list(xs)), r.randrange(3, 13))] for x in (x0, x0 + 1) for z in (z0, z0 + 1, z0 - 1)}
    for x in xs:
        for z in rows(x):
            h = round(top(x, z) * 2); y, half = h // 2, h % 2
            if half: what = "asphalt_slab[type=bottom]"
            elif z == 7: what = "road_line_yellow[facing=east]"
            elif z in (4, 11) and x % 8 < 4: what = "road_line_dashed[facing=east]"
            else: what = "road_cracked" if (x, z) in dull else "asphalt_road"
            over = y if half else y - 1
            at(s, x, over, z, "weathered_concrete" if z == rim else what)
            if z == rim and r.random() < .85: at(s, x, over + 1, z, f"highway_parapet[facing={N if z < 8 else S}]")
            for k in range(1, over):
                deep = over - k
                if k == 1: at(s, x, deep, z, "highway_soffit")
                elif under: at(s, x, deep, z, "highway_girder" if z in girders else "weathered_concrete")
                elif z in girders and (k == 2 or k == 3 and half): at(s, x, deep, z, "highway_girder")


def fan(b, x, z, r, high=2):
    """The rubble at the foot of what fell, spread wide, and what came up through it."""
    mound(b, x, z, r, high)
    q = b.rng
    for _ in range(r * 5):
        i, k = x + q.randint(-r - 2, r + 2), z + q.randint(-r - 2, r + 2)
        if 0 <= i < 16 and 0 <= k < 16 and all((i, y, k) not in b.cells for y in (1, 2)): b.put(i, 1, k, q.choice((stone(q, .1), weed(q), weed(q), weed(q))))
    for _ in range(3):
        i, k = x + q.randint(-r - 1, r + 1), z + q.randint(-r - 1, r + 1)
        if 0 <= i < 16 and 0 <= k < 16 and all((i, y, k) not in b.cells for y in (1, 2)): b.big(i, 1, k, "silver_grass", q.choice(B.SIDES)) if q.random() < .6 else b.put(i, 1, k, "shrub")


# ---- in the air ---------------------------------------------------------------------------------------------------------------------------
@highway("bridge", "", 2, 2)
def left_behind(s, i):
    """Cars that got this far."""
    deck(s, hatch=i == 1)
    s.big((1, 9)[i], 2, 2, ("kei_car", "sedan_wreck")[i], E); s.big((7, 2)[i], 2, 4 + i, ("sedan_wreck", "kei_van")[i], E); s.big((10, 5)[i], 2, 9, ("kei_van", "kei_truck")[i], W)
    s.big((3, 11)[i], 2, 11, ("kei_truck", "kei_car")[i], W); heap(s, (13, 2)[i], (5, 12)[i]); litter(s)


@highway("bridge", "", 2, 2)
def way_up(s, i):
    """The hatch over the ladder, and nothing much else."""
    deck(s, hatch=True)
    s.big((2, 11)[i], 2, (9, 10)[i], ("kei_van", "sedan_wreck")[i], W); s.big((11, 2)[i], 2, 3, "kei_car", E)
    s.put((4, 6)[i], 2, 5, "crate_stack"); s.put((5, 5)[i], 2, 5, "oil_drum"); litter(s)


@highway("bridge", "", 2, 2)
def jam(s, i):
    """Bumper to bumper, on both sides of the line: nobody was going to the town any more."""
    deck(s, cracks=6, hatch=i == 1)
    if i == 0:
        s.big(1, 2, 8, "bus_wreck", E)
        for x, what in ((1, "kei_van"), (5, "sedan_wreck"), (10, "kei_car")): s.big(x, 2, 2 + (x == 5), what, E)
        s.big(9, 2, 11, "kei_truck", E)
    else:
        for x, z, what in ((1, 5, "kei_car"), (5, 4, "kei_van"), (11, 4, "sedan_wreck"), (0, 10, "sedan_wreck"), (5, 9, "kei_truck"), (10, 10, "kei_van")): s.big(x, 2, z, what, E)
    litter(s, 12)


@highway("bridge", "", 1)
def roadblock(s, i):
    """Closed by somebody with a uniform, and then by somebody without."""
    deck(s, cracks=6, hatch=True)
    for z in range(1, 15):
        if z not in (6, 7): s.put(6 if z < 6 else 8, 2, z, "jersey_barrier[facing=east]" if z % 5 else "sandbag[facing=west,layers=3]", over=False)
    for z in (4, 5): s.put(7, 2, z, "razor_wire[facing=east]", over=False)
    s.big(10, 2, 10, "box_truck_wreck", W)
    s.put(4, 2, 9, "traffic_cone"); s.put(3, 2, 12, "caution_a_frame[facing=west]"); s.put(12, 2, 4, "oil_drum"); s.put(12, 2, 5, "crate_stack"); litter(s, 10)


@highway("bridge", "", 1)
def camp(s, i):
    """Somebody lived up here, where only one way leads."""
    deck(s)
    for z in range(3, 7): s.put(3, 2, z, "sandbag[facing=west,layers=3]")
    for z in range(9, 13): s.put(13, 2, z, "jersey_barrier[facing=east]")
    s.big(5, 2, 1, "box_truck_wreck", E)
    s.big(8, 2, 9, "futon", E); s.put(10, 2, 11, "low_table"); s.put(8, 2, 12, "crate_stack"); s.put(6, 2, 12, "cardboard_boxes[facing=north]"); s.put(5, 2, 9, "oil_drum"); litter(s, 5)


@highway("bridge", "", 1)
def exit_sign(s, i):
    deck(s, lamps=False, hatch=True)
    for z in (0, 15): s.fill(11, 2, z, 11, 8, z, "highway_girder")
    s.fill(11, 9, 0, 11, 9, 15, "highway_girder")
    s.big(10, 8, 2, "gantry_sign_green", W); s.big(12, 8, 10, "gantry_sign_blue", E); s.note("float", 10, 8, 0, 12, 9, 15)
    s.big(2, 2, 9, "sedan_wreck", W); s.big(5, 2, 2, "kei_truck", E); heap(s, 13, 12); litter(s)


@highway("bridge", "", 1, 2)
def green_deck(s, i):
    deck(s, cracks=9, holes=6, hatch=i == 1)
    r = s.rng
    for _ in range(9):
        x, z = r.randrange(16), r.randrange(1, 15)
        if (x, 2, z) not in s.cells and (x, 3, z) not in s.cells: s.big(x, 2, z, "silver_grass", r.choice(B.SIDES))
    for x, z in (((3, 1), (12, 14)), ((8, 1), (2, 13)))[i]: s.put(x, 2, z, "shrub", over=False)
    s.big((9, 4)[i], 2, (4, 9)[i], ("kei_car", "kei_van")[i], (E, W)[i], over=True); litter(s, 12)


@highway("bridge", "", 2, 2)
def noise_walls(s, i):
    deck(s, "noise", cracks=6, hatch=i == 0)
    s.big((2, 9)[i], 2, 2, ("kei_van", "sedan_wreck")[i], E); s.big((8, 3)[i], 2, 10, ("kei_truck", "kei_car")[i], W)
    heap(s, (13, 6)[i], (6, 5)[i]); s.put((6, 12)[i], 2, 7, "traffic_cone"); litter(s)


@highway("bridge", "", 1)
def strip(s, i):
    """The span is gone but for a strip on one side."""
    deck(s, cracks=8, lamps=False)
    tear(s, 5, 12, range(12))
    s.put(1, 2, 7, "traffic_barrier[facing=west]"); s.put(15, 2, 7, "traffic_barrier[facing=east]"); s.put(15, 2, 5, "traffic_cone")


@highway("bridge", "", 1, 4)
def fallen(s, i):
    """The span slid off its bearing and leans on the pier, its foot in the street; a piece of the deck's edge hangs down to it. The way up for whoever
    does not mind walking on a wreck."""
    deck(s, cracks=8, lamps=False)
    s.leads = True
    other, low = i % 2, i > 1           # falls to the west; the lip is on the south side, and the span broke in two
    X, away = (lambda x: 15 - x if other else x), (E, W)[other]
    tear(s, *((3, 14) if not other else (1, 12)))
    b, r = below(s), s.rng
    pier_at(b, 14 if other else 0)
    rim, edge = (13, 2) if low else (2, 13)
    a, z = ragged(r), ragged(r, 2)
    rows = lambda x: [k for k in range(2, 14) if k == rim or (k - 2 >= a[x] - 1 if edge == 2 else 13 - k >= a[x] - 1)]
    if low:                             # two plates, the lower one a block further down and to the side, and tipped
        plate(s, [X(x) for x in range(2, 9)], rows, lambda x, k: 9 - (X(x) - 2) * .5, rim)
        plate(s, [X(x) for x in range(9, 16)], lambda x: [k - 1 for k in rows(x) if k > 2 and (x, k) not in ((X(9), 6), (X(9), 7), (X(15), 4))], lambda x, k: 5 - (X(x) - 9) * .5 + (k > 8) * .5, None, (2, 6, 10))
    else: plate(s, [X(x) for x in range(2, 16)], lambda x: [k for k in rows(x) if X(x) < 14 or k % 5], lambda x, k: 8.5 - (X(x) - 2) * .5, rim)
    side = (lambda k: 15 - k) if low else (lambda k: k)          # the piece that hangs: from the deck's edge at one side down along the pier
    s.clear(X(3), 0, side(3), X(6), 6, side(9))
    for k in range(3, 9):
        for x in range(3, 6 if k > 4 else 5):
            y = 16 - k
            at(s, X(x), y, side(k), "asphalt_slab[type=bottom]"); at(s, X(x), y - 1, side(k), "highway_soffit")
        if k in (5, 8): at(s, X(6), 15 - k, side(k), f"rebar_burst[facing={away}]")
    s.clear(X(3), 1, side(3), X(4), 6, side(3)); at(s, X(3), 13, side(3), "asphalt_slab[type=bottom]"); at(s, X(4), 13, side(3), "asphalt_slab[type=bottom]")
    s.put(X(1), 2, 7, "traffic_cone"); s.put(X(0), 2, 10, f"traffic_barrier[facing={away}]"); s.put(X(1), 2, 12, "traffic_cone")
    fan(b, X(14), 8 if low else 5, 4); fan(b, X(12), 13 if not low else 2, 2, 2); fan(b, X(8), 14 if not low else 1, 1, 1)
    b.big((3, 9, 3, 9)[i], 1, (7, 6, 5, 9)[i], ("kei_car", "kei_van", "sedan_wreck", "kei_car")[i], (W, E)[other])
    b.put(X(2), 1, 5, "crate_stack"); b.put(X(2), 1, 11, "trash_bags[facing=south]"); b.put(X(3), 1, 11, "oil_drum")


@highway("bridge", "", 1)
def sagging(s, i):
    """The pier sank: the span hangs in its middle, and what drives over it would roll to there."""
    deck(s, cracks=4, lamps=False)
    s.clear(1, 0, 0, 14, 6, 15); s.meta = {**s.meta, "support": "$", "broken": True}; s.torn = True
    b, r = below(s), s.rng
    gap = {5: {0, 1}, 6: {0, 1, 2}, 7: {0, 1, 2, 3}, 8: {0, 1, 2}, 9: {0}, 10: {15}, 11: {14, 15}}
    all_ = lambda x: [z for z in range(16) if z not in gap.get(x, ())]
    for z in (0, 15):
        plate(s, range(1, 8), lambda x: [z] if z in all_(x) else [], lambda x, k: 13.5 - (x - 1) * .5, z, (0, 15)); plate(s, range(8, 15), lambda x: [z] if z in all_(x) else [], lambda x, k: 13.5 - (14 - x) * .5, z, (0, 15))
    plate(s, range(1, 8), lambda x: [z for z in all_(x) if 0 < z < 15], lambda x, k: 13.5 - (x - 1) * .5, None, GIRDERS); plate(s, range(8, 15), lambda x: [z for z in all_(x) if 0 < z < 15], lambda x, k: 13.5 - (14 - x) * .5, None, GIRDERS)
    pier_at(b, 7, high=7)
    for x, z in ((6, 2), (9, 3), (6, 12), (9, 13), (7, 4), (8, 11)): b.put(x, 1, z, stone(r, .5), over=False)
    at(s, 7, 11, 9, stone(r, .4)); at(s, 8, 11, 6, stone(r, .4)); at(s, 8, 11, 10, weed(r)); at(s, 7, 11, 13, stone(r, .3))
    b.big(1, 1, 9, "kei_truck", E); b.big(10, 1, 5, "sedan_wreck", W); b.put(12, 1, 12, "crate_stack"); b.put(13, 1, 12, "oil_drum"); b.put(3, 1, 3, "trash_bags[facing=south]"); b.put(2, 1, 3, "jersey_barrier[facing=south]"); fan(b, 8, 2, 2, 1)


@highway("bridge", "", 1, 2)
def hanging(s, i):
    """Broken off in the middle: one end hangs by its iron, the road on it still, the rest is a heap in the street with the sign that was over it."""
    deck(s, cracks=8, lamps=False)
    X, to = (lambda x: 15 - x if i else x), (E, W)[i]
    tear(s, 5, 11)
    b, r = below(s), s.rng
    for k in range(5, 8): s.clear(X(k), 0, 0, X(k), 6, 15)
    foot = 6
    for z in range(1, 15):
        foot = max(3, min(8, foot + r.choice((-1, 0, 0, 1)))) if z != 10 else 9
        if z in (5, 6): continue
        for y in range(foot, UP + 1):
            if y > foot or r.random() < .5: at(s, X(6), y, z, "road_cracked" if r.random() < .25 else "asphalt_road")
            at(s, X(5), y, z, "highway_girder" if z in GIRDERS else "highway_soffit")
        if z in GIRDERS or r.random() < .2: at(s, X(5), foot - 1, z, "rebar_burst[facing=down]")
        s.put(X(5), 1, z, "road_cracked")
    b.note("float", X(4), 1, 0, X(7), 11, 15)
    fan(b, X(11), 7, 4, 3); fan(b, X(9), 3, 2, 2); b.big((8, 5)[i], 1, 12, "broken_slab", E)
    b.big(X(1), 1, 4, "gantry_sign_green", (W, E)[i]); b.note("float", X(1), 1, 4, X(1), 3, 9); b.big((0, 12)[i], 1, 11, "kei_car", E); b.put(X(3), 1, 2, "traffic_cone"); b.put(X(14), 1, 2, f"trash_cage[facing={(W, E)[i]}]"); b.put(X(4), 1, 9, "wood_debris[facing=south]")


@highway("bridge", "", 1, 2)
def flat(s, i):
    """It dropped as one piece, broke its back and lies on the street with the van still on it."""
    deck(s, cracks=8, lamps=False)
    X = lambda x: 15 - x if i else x
    tear(s, 2, 13)
    b, r = below(s), s.rng
    a = ragged(r, 2)
    plate(s, [X(x) for x in range(3, 8)], lambda x: [z for z in range(2, 14) if 13 - z >= a[x] - 1], lambda x, z: 5 - (X(x) == 7) * .5, 2, (3, 7, 11), under=True)
    plate(s, [X(x) for x in range(8, 14)], lambda x: [z for z in range(3, 15) if z - 3 >= a[x] - 1], lambda x, z: 4 - (X(x) - 8) * .5, 14, (4, 8, 12), under=True)
    b.big((3, 9)[i], 5, 4, "kei_van", E); at(s, X(10), 3, 12, weed(r)); at(s, X(6), 5, 3, stone(r, .5)); at(s, X(8), 4, 11, "traffic_cone")
    fan(b, X(2), 12, 3); fan(b, X(14), 6, 2, 1); fan(b, X(7), 0, 1, 1); fan(b, X(2), 3, 2, 2)
    b.put(X(0), 1, 1, "crate_stack"); b.put(X(15), 1, 1, f"cardboard_boxes[facing={(W, E)[i]}]"); b.put(X(0), 1, 9, f"traffic_barrier[facing={(W, E)[i]}]")


@highway("bridge", "", 1, 2)
def way_down(s, i):
    """A stair for emergencies at the pier, which was the last thing on this road that worked."""
    deck(s, cracks=6, lamps=False); s.leads, s.hatch = True, {(x, z) for x in range(11, 15) for z in (1, 2)}
    b = below(s)
    t = Canvas(16, 16, "stair")
    pier(b, 1, 11, ladder=False)
    b.clear(10, 11, 1, 15, 11, 2)
    s.clear(11, 0, 1, 14, 1, 2)
    for z in (1, 2): t.put(10, 1, z, "weathered_concrete"); t.put(9, 1, z, "weathered_concrete_stairs[facing=east]"); t.put(10, 7, z, "weathered_concrete")
    for y in (2, 8): t.stairs_u(11, y, 2, E, N, block="steel_stairs", landing="weathered_concrete")
    for z in (1, 2): t.fill(15, 1, z, 15, 11, z, "gantry_steel_truss")
    for (x, y, z), l in t.cells.items(): at(s, x, y, z, l)
    s.clear(10, 2, 1, 14, 4, 2)
    for x in range(11, 15): s.put(x, 2, 3, "guard_pipe[facing=south]")
    s.put(15, 2, 2, "guard_pipe[facing=east]"); s.put(9, 2, 1, "caution_a_frame[facing=west]"); s.put(9, 2, 3, "traffic_cone")
    s.big((2, 9)[i], 2, (9, 10)[i], ("kei_van", "kei_car")[i], W); s.big((2, 3)[i], 2, 3, ("sedan_wreck", "kei_truck")[i], E); heap(s, (12, 4)[i], 8); litter(s)
    # what stood under it: bicycles, bins, a car out of the rain
    b.big((2, 11)[i], 1, (11, 10)[i], ("kei_car", "kei_van")[i], E); b.big((2, 11)[i], 1, 5, ("sedan_wreck", "kei_truck")[i], W)
    for x in (0, 2, 4): b.big(x, 1, 1, "bicycle", S)
    b.put(6, 1, 13, "trash_cage[facing=south]"); b.put(9, 1, 12, "trash_bags[facing=south]"); b.big(10, 1, 14, "drink_machine_red", N); b.put(14, 1, 7, "crate_stack"); b.put(13, 1, 14, "planter[facing=south]"); b.put(7, 1, 7, "jersey_barrier[facing=west]"); b.put(7, 1, 8, "jersey_barrier[facing=west]")


@highway("bridge", "", 1)
def dry_place(s, i):
    """Where it never rained: huts of tin and tarpaulin against the pier, a fire, carts with all they had."""
    deck(s, cracks=6, hatch=True)
    s.big(3, 2, 2, "kei_truck", E); s.big(9, 2, 10, "sedan_wreck", W); heap(s, 6, 10); litter(s)
    b = below(s)
    pier(b, 1, 11)
    for x0, z0, x1, z1, door in ((2, 1, 5, 4, (4, 4)), (10, 11, 13, 14, (11, 11))):
        b.ring(x0, z0, x1, z1, 1, 2, "town_corrugated_blue" if x0 == 2 else "town_corrugated_rust"); b.fill(x0, 3, z0, x1, 3, z1, "roof_tin_red_slab[type=bottom]")
        b.fill(door[0], 1, door[1], door[0], 2, door[1], None); b.put(door[0], 2, door[1], f"quarantine_strip_curtain[facing={'south' if x0 == 2 else 'north'}]")
    b.put(3, 1, 2, "sleeping_bag[facing=south]"); b.put(4, 1, 2, "cardboard_boxes[facing=south]"); b.put(12, 1, 13, "sleeping_bag[facing=north]"); b.put(11, 1, 13, "ration_box[facing=north]")
    b.put(5, 1, 7, "oil_drum"); b.put(4, 1, 7, "folding_chair[facing=east]"); b.put(5, 1, 9, "floor_cushion[facing=north]"); b.put(6, 1, 8, "field_stove[facing=west]")
    b.put(12, 1, 8, "shopping_cart[facing=south]"); b.put(13, 1, 8, "shopping_cart[facing=west]"); b.put(13, 1, 6, "laundry_rack[facing=west]"); b.put(9, 1, 13, "trash_bags[facing=north]"); b.put(6, 1, 3, "crate_stack"); b.put(10, 1, 4, "water_jerrycan[facing=south]")
    b.big(1, 1, 11, "kei_van", E); b.put(2, 1, 8, "wood_debris[facing=south]"); b.put(11, 1, 5, "trash_cage[facing=south]")


@highway("bridge", "_bi", 1, 2)
def junction(s, i):
    deck(s, cracks=7)
    if i == 0: s.big(6, 2, 5, "kei_van", E); s.big(9, 2, 8, "sedan_wreck", S); s.put(4, 2, 9, "traffic_cone")
    else:
        heap(s, 8, 8, 2)
        for x in (5, 6, 7): s.put(x, 2, 4, "jersey_barrier[facing=north]")
        s.big(11, 2, 10, "kei_truck", W)
    litter(s, 10)


@highway("bridge", "_bend", 1, 2)
def curve(s, i):
    deck(s, cracks=7)
    s.big((3, 7)[i], 2, (8, 3)[i], ("kei_car", "sedan_wreck")[i], (E, S)[i]); s.big((9, 2)[i], 2, 10, ("kei_van", "kei_truck")[i], (N, W)[i]); heap(s, 12, 3); litter(s, 10)


@highway("bridge", "_t", 1, 2)
def fork(s, i):
    deck(s, cracks=7)
    s.big((2, 10)[i], 2, 3, ("sedan_wreck", "kei_van")[i], E); s.big((9, 4)[i], 2, 9, "kei_car", (S, N)[i])
    for x in range(6, 10): s.put(x, 2, 7, "jersey_barrier[facing=south]", over=False)
    litter(s, 10)


# ---- level with a town, and under it -----------------------------------------------------------------------------------------------------------
def level(shape, cars):
    def draw(s, i):
        deck(s, "ramp", lamps=False)
        for x, z, what, to in cars[i]: s.big(x, 2, z, what, to)
        for x in (2, 3, 4, 11, 12): s.put(x, 2, 7, "guardrail[facing=north]", over=False) if shape == "" else None
        litter(s, 10)
    draw.__name__ = "level"
    return highway("open", shape, 1, len(cars))(draw)


level("", [[(2, 2, "kei_car", E), (9, 10, "kei_van", W)], [(8, 3, "sedan_wreck", E), (3, 10, "kei_truck", W)]])
level("_bi", [[(6, 5, "kei_van", E), (9, 9, "kei_car", S)]])
level("_bend", [[(4, 6, "sedan_wreck", E)]])
level("_t", [[(3, 3, "kei_van", E), (9, 9, "kei_car", S)]])


def under(shape, times=1):
    def draw(s, i):
        deck(s, "wall", lamps=False, holes=0)
        s.fill(0, 5, 0, 15, 5, 15, "highway_soffit"); s.note("float", 0, 4, 0, 15, 5, 15)
        for x in (3, 11):
            if shape == "": s.put(x, 4, 7, "mall_ceiling_light[state=off]")
        s.big((9, 3)[i], 2, (3, 9)[i], ("kei_car", "kei_van")[i], (E, W)[i]); s.put((3, 12)[i], 2, 9, "traffic_cone"); heap(s, (4, 11)[i], (12, 4)[i])
    draw.__name__ = "under"
    return highway("tunnel", shape, 1, times)(draw)


under("", 2); under("_bi"); under("_bend"); under("_t")


# ---- bridges of streets ----------------------------------------------------------------------------------------------------------------------------
def bridges():
    """A street over water or a valley, between two pieces of town. The engine lays the same part both ways without turning any block,
    so there is nothing on it that looks one way; what carries it are plain columns (BRIDGE in town.py)."""
    out = []
    for name, wide, i in (("bridge_1", (4, 11), 0), ("bridge_2", (4, 11), 1), ("bridge_wide_1", (2, 13), 2)):
        s = Street(f"bridge/{name}", DECK, "straight")
        s.shape, s.counted = "joined", False
        a, b = wide
        r = s.rng
        s.fill(0, 0, a - 2, 15, 0, b + 2, "sidewalk_paver"); s.fill(0, 0, a, 15, 0, b, "asphalt_road")
        for _ in range(7): s.blot(r.randrange(16), r.randint(a, b), r.randint(4, 12), "road_cracked")
        for _ in range(2): s.blot(r.randrange(16), r.randint(a, b), r.randint(2, 5), "road_gravel_shoulder", ("asphalt_road", "road_cracked"), lambda q: weed(q))
        for x in range(16):
            for z in (a - 2, b + 2):
                if r.random() < .93: s.put(x, 1, z, "weathered_concrete_wall")
        for x in (2, 13):
            for z in (a - 1, b + 1): s.put(x, 1, z, "oil_drum") if r.random() < .5 else s.put(x, 1, z, "crate_stack") if r.random() < .3 else None
        s.heap((5, 11, 7)[i], (6, 9, 8)[i], 2, .4); s.heap((12, 3, 13)[i], (9, 5, 4)[i], 1, .5)
        s.part = "wide" if name.startswith("bridge_wide") else "small"
        s.no_ground = True
        out.append(s)
    return out
