"""The elevated highway, and the bridges of streets.

The engine puts the deck 12 over the lowest streets. A deck part starts with its underside (y 0), the road is on y 1, one drives at y 2.
What carries it comes from `piers()`: one part for all shapes, set under the deck and repeated downwards until it meets something.
A straight one runs along x, a bend opens west and south, a T west, east and south; the engine turns them. In the part a cell left
empty is cut free, so a deck through a hillside has its room.

A deck may have something of its own on the street under it (`below`): what fell, a stair, somebody's camp. It is laid instead of the
piers, and of all that stood in that piece of street (apoc-city's change UNDER to the engine), but only in a town and with the deck
UP over the street; elsewhere it stands on piers, or on columns at its corners if its middle is gone. Such a one is drawn in the street's own heights, `at` puts each
block where it belongs.

Kinds: `bridge` in the air, `open` level with a town's streets, `tunnel` under them; each straight, bi (a crossing), bend, t."""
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


def deck(s, edge="parapet", cracks=5, holes=1, lamps=True):
    """Underside, road, lines, and what stands along the closed sides."""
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
    s.fill(x, 2, z, x, 7, z, "utility_pole"); s.put(x, 8, z, f"street_lamp_head[facing={to}]")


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
    for z in (0, 15):
        for x in range(16): c.put(x, y1, z, mix((3, None), (1, "ivy_hanging[facing=north]"), (1, "ivy_hanging[facing=east]")))


def piers():
    """One part, forty high and more than any deck stands over ground, with a ladder up the northern column."""
    c = Canvas(16, 16, "piers"); pier(c, 0, 39)
    return c


# ---- on the street under it ---------------------------------------------------------------------------------------------------------------
def below(s):
    """The piece of street under this deck, to put things on: y 1 is where one walks."""
    s.below = b = Street(s.id.replace("highway/", "under/"), DECK, "all")
    b.meta = {}; b.counted = False
    if getattr(s, "torn", False): s.meta = {**s.meta, "support": "$"}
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


SLOPE = "weathered_concrete_stairs"


def leaning(s, x, y, up, zs=(2, 13), torn=()):
    """One row of a slab that slopes: what is left of the road on it, bare concrete between, a rim with its parapet, the slab under it,
    girders under that. The road lies in plates a block high, so the bare part is the easy way."""
    r = s.rng
    a, b = zs
    s.plates = {z for z in range(a + 1, b) if r.random() < (.75 if z in getattr(s, "plates", ()) else .4)}
    for z in range(a, b + 1):
        if (z in torn): continue
        rim = z in (a, b)
        at(s, x, y, z, "weathered_concrete" if rim else r.choice(("asphalt_road", "road_cracked", "road_cracked", "road_patched")) if z in s.plates and z not in (6, 7, 8) else f"{SLOPE}[facing={up}]")
        if rim and r.random() < .8: at(s, x, y + 1, z, f"highway_parapet[facing={N if z == a else S}]")
        if y > 1: at(s, x, y - 1, z, "highway_girder" if rim else "highway_soffit")
        if y > 2 and z in (a, a + 4, b - 4, b): at(s, x, y - 2, z, "highway_girder")


def bars(s, x, to, y=(0, 1), much=.45):
    """Iron out of the broken end of a deck, which is one cell before x on the other side."""
    for z in range(1, 15):
        for h in y:
            if s.rng.random() < much and (x, h, z) not in s.cells and s.name(x - B.STEP[to][0], h, z): s.put(x, h, z, f"rebar_burst[facing={to}]")


# ---- in the air ---------------------------------------------------------------------------------------------------------------------------
@highway("bridge", "", 2, 2)
def left_behind(s, i):
    """Cars that got this far."""
    deck(s)
    s.big((1, 9)[i], 2, 2, ("kei_car", "sedan_wreck")[i], E); s.big((7, 2)[i], 2, 4 + i, ("sedan_wreck", "kei_van")[i], E); s.big((10, 5)[i], 2, 9, ("kei_van", "kei_truck")[i], W)
    s.big((3, 11)[i], 2, 11, ("kei_truck", "kei_car")[i], W); heap(s, (13, 2)[i], (5, 12)[i]); litter(s)


@highway("bridge", "", 1, 2)
def hatch(s, i):
    """A hole over the ladder on the pier: the way up from the street."""
    deck(s)
    s.clear(9, 0, 2, 9, 1, 2); s.fill(9, 0, 2, 9, 1, 2, "caged_ladder[facing=east]"); s.put(9, 2, 1, "traffic_cone"); s.put(10, 2, 1, "caution_a_frame[facing=south]"); s.put(8, 2, 1, "traffic_cone")
    s.big((2, 11)[i], 2, (9, 10)[i], ("kei_van", "sedan_wreck")[i], W); s.big((11, 2)[i], 2, 3, "kei_car", E)
    s.put((4, 6)[i], 2, 5, "crate_stack"); s.put((5, 5)[i], 2, 5, "oil_drum"); litter(s)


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
    deck(s, lamps=False)
    for z in (0, 15): s.fill(11, 2, z, 11, 8, z, "highway_girder")
    s.fill(11, 9, 0, 11, 9, 15, "highway_girder")
    s.big(10, 8, 2, "gantry_sign_green", W); s.big(12, 8, 10, "gantry_sign_blue", E); s.note("float", 10, 8, 0, 12, 9, 15)
    s.big(2, 2, 9, "sedan_wreck", W); s.big(5, 2, 2, "kei_truck", E); heap(s, 13, 12); litter(s)


@highway("bridge", "", 1, 2)
def green_deck(s, i):
    deck(s, cracks=9, holes=6)
    r = s.rng
    for _ in range(9):
        x, z = r.randrange(16), r.randrange(1, 15)
        if (x, 2, z) not in s.cells and (x, 3, z) not in s.cells: s.big(x, 2, z, "silver_grass", r.choice(B.SIDES))
    for x, z in (((3, 1), (12, 14)), ((8, 1), (2, 13)))[i]: s.put(x, 2, z, "shrub", over=False)
    s.big((9, 4)[i], 2, (4, 9)[i], ("kei_car", "kei_van")[i], (E, W)[i], over=True); litter(s, 12)


@highway("bridge", "", 2, 2)
def noise_walls(s, i):
    deck(s, "noise", cracks=6)
    s.big((2, 9)[i], 2, 2, ("kei_van", "sedan_wreck")[i], E); s.big((8, 3)[i], 2, 10, ("kei_truck", "kei_car")[i], W)
    heap(s, (13, 6)[i], (6, 5)[i]); s.put((6, 12)[i], 2, 7, "traffic_cone"); litter(s)


@highway("bridge", "", 1)
def strip(s, i):
    """The span is gone but for a strip on one side."""
    deck(s, cracks=8, lamps=False)
    r = s.rng
    a, b = 6, 11
    lo = hi = 0
    for z in range(12):
        lo, hi = max(-2, min(2, lo + r.choice((-1, 0, 1)))), max(-2, min(2, hi + r.choice((-1, 0, 1))))
        x0, x1 = a + lo, b + hi
        s.clear(x0, 0, z, x1, 5, z)
        for x in (x0, x1):
            if r.random() < .5: s.put(x, 0, z, "highway_soffit"); s.put(x, 1, z, stone(r, .2))      # the slab breaks lower than the road
    s.put(1, 2, 7, "traffic_barrier[facing=west]"); s.put(14, 2, 7, "traffic_barrier[facing=east]"); s.put(14, 2, 5, "traffic_cone")
    s.meta = {"support": "$"}; s.torn = True


@highway("bridge", "", 2, 2)
def fallen(s, i):
    """The span came down at one end and leans on the street: the way up for whoever does not mind walking on a wreck."""
    deck(s, cracks=8, lamps=False)
    s.torn = s.leads = True
    b, r = below(s), s.rng
    X, up = (lambda x: 15 - x if i else x), (W, E)[i]
    for z in range(16):
        for x in range(3, 13 + r.choice((0, 0, 1))): s.clear(X(x), 0, z, X(x), 6, z)
    for k in range(13):
        torn = {2, 3, 4} if k in (7, 8) else {12, 13} if k in (3, 4) else {13} if k == 11 else {8, 9} if k == 5 else ()
        leaning(s, X(3 + k), 13 - k, up, torn=torn)
    bars(s, X(12), (W, E)[i]); s.put(X(3), 0, 0, f"rebar_burst[facing={(E, W)[i]}]"); s.put(X(3), 1, 15, f"rebar_burst[facing={(E, W)[i]}]")
    s.put(X(1), 2, 4, "traffic_cone"); s.put(X(2), 2, 11, "traffic_barrier[facing=north]")
    # on the street: what was under it, what slid off it
    b.big((4, 8)[i], 1, 5, "sedan_wreck", E); b.big((3, 9)[i], 1, 9, "kei_van", (W, E)[i])
    b.heap(X(10), 1, 1, .3); b.heap(X(6), 14, 1, .4); b.heap(X(13), 14, 1, .2)
    b.put(X(2), 1, 2, "crate_stack"); b.put(X(1), 1, 12, "trash_bags[facing=south]"); b.put(X(2), 1, 13, "oil_drum"); b.put(X(12), 1, 0, "traffic_barrier[facing=south]")


@highway("bridge", "", 1)
def sagging(s, i):
    """The pier sank: the span hangs in its middle, down one side and up the other, seven over the street."""
    deck(s, cracks=4, lamps=False)
    s.torn = True
    b, r = below(s), s.rng
    s.clear(1, 0, 0, 14, 6, 15)
    for k in range(1, 7):
        torn = {0, 1} if k == 5 else {14, 15} if k in (3, 4) else {6, 7} if k == 6 else ()
        leaning(s, k, 13 - k + 1, W, (0, 15), torn if k != 6 else ()); leaning(s, 15 - k, 13 - k + 1, E, (0, 15), () if k != 4 else {0, 1, 2})
    for x in (7, 8):
        for z in range(16):
            if (x, z) in ((7, 3), (8, 3), (8, 4), (7, 12)): continue
            b.put(x, 7, z, "road_cracked" if r.random() < .7 else "weathered_concrete"); b.put(x, 6, z, "highway_soffit")
        for z in (2, 13): b.fill(x, 1, z, x, 5, z, "weathered_concrete"); b.put(x, 1, z + (1 if z == 2 else -1), stone(r, .5))
        b.fill(x, 5, 2, x, 5, 13, "weathered_concrete")
    b.big(7, 8, 6, "kei_car", S); b.heap(7, 8, 2, .4); b.put(7, 8, 11, stone(r, .5)); b.put(8, 8, 13, weed(r)); b.put(8, 8, 1, stone(r, .3))
    b.big(1, 1, 11, "kei_truck", E); b.big(10, 1, 3, "sedan_wreck", W); b.put(12, 1, 12, "crate_stack"); b.put(13, 1, 12, "oil_drum"); b.put(3, 1, 3, "trash_bags[facing=south]"); b.put(2, 1, 3, "jersey_barrier[facing=south]")


@highway("bridge", "", 1)
def hanging(s, i):
    """Broken off in the middle: one end hangs by its iron, the rest is a heap in the street, the sign that was over it in front."""
    deck(s, cracks=8, lamps=False)
    s.torn = True
    b, r = below(s), s.rng
    for z in range(16): s.clear(5 + r.choice((0, 0, 1)), 0, z, 11 - r.choice((0, 0, 1)), 6, z)
    foot = 6
    for z in range(2, 14):
        foot = max(3, min(8, foot + r.choice((-1, 0, 0, 1))))
        if z in (6, 7): continue
        for y in range(foot, UP + 1): at(s, 5, y, z, "highway_soffit" if y < UP + 1 else "asphalt_road")
        if r.random() < .6: b.put(6, foot + r.choice((0, 1)), z, "rebar_burst[facing=east]")
        s.put(5, 1, z, "road_cracked")
    b.note("float", 4, 1, 1, 6, 11, 14)
    bars(s, 10, W)
    mound(b, 11, 8, 4, 4); mound(b, 9, 3, 2, 2); b.big(8, 1, 12, "broken_slab", E)
    b.big(1, 1, 4, "gantry_sign_green", W); b.note("float", 1, 1, 4, 1, 3, 9); b.big(1, 1, 12, "kei_car", E); b.put(3, 1, 2, "traffic_cone"); b.put(14, 1, 2, "trash_cage[facing=west]"); b.put(4, 1, 9, "wood_debris[facing=south]")


@highway("bridge", "", 1)
def flat(s, i):
    """It dropped as one piece and lies on the street with the van still on it."""
    deck(s, cracks=8, lamps=False)
    s.torn = True
    b, r = below(s), s.rng
    for z in range(16): s.clear(2 + r.choice((0, 0, 1)), 0, z, 13 - r.choice((0, 0, 1)), 6, z)
    bars(s, 3, E); bars(s, 12, W)
    top = {x: 4 if x < 7 else 3 if x < 11 else 2 for x in range(3, 13)}
    for x, y in top.items():
        for z in range(2, 14):
            if (x < 5 and z > 11) or (x, z) in ((12, 2), (12, 3), (3, 2), (6, 13)): continue
            rim = z in (2, 13)
            b.fill(x, 1, z, x, y - 1, z, "highway_girder" if rim and y > 2 else "highway_soffit")
            b.put(x, y, z, "weathered_concrete" if rim else f"{SLOPE}[facing=west]" if x in (7, 11) else r.choice(("asphalt_road", "road_cracked", "road_cracked")) if z != 7 else "road_line_yellow[facing=east]")
            if rim and r.random() < .75: b.put(x, y + 1, z, f"highway_parapet[facing={N if z == 2 else S}]")
    for z in range(5, 11): b.put(13, 1, z, f"{SLOPE}[facing=west]") if z != 8 else b.put(13, 1, z, stone(r, .5))
    b.big(3, 5, 4, "kei_van", E); b.put(9, 4, 10, "traffic_cone"); b.put(8, 4, 4, weed(r)); b.put(10, 4, 5, stone(r, .4)); b.put(5, 5, 9, stone(r, .5)); b.put(12, 3, 9, weed(r))
    mound(b, 4, 13, 2, 2); b.heap(2, 6, 1, .5); b.heap(14, 12, 1, .4); b.heap(8, 15, 1, .3); b.heap(10, 1, 1, .2)
    b.put(1, 1, 1, "crate_stack"); b.put(14, 1, 2, "cardboard_boxes[facing=west]"); b.put(1, 1, 9, "traffic_barrier[facing=west]")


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
    deck(s, cracks=6)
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
