"""The elevated highway, and the bridges of streets.

The engine puts the deck 12 over the lowest streets. A deck part starts with its underside (y 0), the road is on y 1, one drives at y 2.
What carries it comes from `piers()`: one part for all shapes, set under the deck and repeated downwards until it meets something.
A straight one runs along x, a bend opens west and south, a T west, east and south; the engine turns them. In the part a cell left
empty is cut free, so a deck through a hillside has its room.

Kinds: `bridge` in the air, `open` level with a town's streets, `tunnel` under them; each straight, bi (a crossing), bend, t."""
from lib import blocks as B
from lib.canvas import E, N, S, W
from .kit import Road, Street, stone, weed

DECK = Road("highway", 1, 0, kerb=False)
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
            if edge == "parapet": s.put(x, 2, z, f"highway_parapet[facing={face}]")
            elif edge == "ramp": s.put(x, 1, z, "sidewalk_paver_slab")
            elif edge == "wall": s.fill(x, 0, z, x, 5, z, "highway_soffit")
    if lamps and edge == "parapet" and "n" not in o: lamp(s, 12, 0, S)
    if lamps and edge == "parapet" and "s" not in o: lamp(s, 4, 15, N)
    return r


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


def piers():
    """One part, forty high and more than any deck stands over ground: a cross beam on two columns, a ladder up the northern one."""
    from lib.canvas import Canvas
    c = Canvas(16, 16, "piers")
    high = 40
    for x in (7, 8):
        for z in (2, 3, 12, 13): c.fill(x, 0, z, x, high - 1, z, "weathered_concrete")
        c.fill(x, high - 2, 1, x, high - 1, 14, "weathered_concrete")
        for z in (4, 11): c.put(x, high - 3, z, "weathered_concrete")
    for z in (1, 6, 9, 14):
        for x in list(range(0, 7)) + list(range(9, 16)): c.put(x, high - 1, z, "highway_girder")
    c.fill(9, 0, 2, 9, high - 1, 2, "caged_ladder[facing=east]")
    return c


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
    s.big((2, 11)[i], 2, (9, 10)[i], ("kei_van", "sedan_wreck")[i], W); s.big((12, 2)[i], 2, 3, "kei_car", E)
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


@highway("bridge", "", 2, 3)
def broken(s, i):
    """The span is gone between two ragged ends, bars hanging out of them. A strip on one side still holds, in one of the three."""
    deck(s, cracks=8, lamps=False)
    r = s.rng
    a, b = ((5, 11), (4, 12), (6, 11))[i]
    lo = hi = 0
    for z in range(16):
        lo, hi = max(-2, min(2, lo + r.choice((-1, 0, 1)))), max(-2, min(2, hi + r.choice((-1, 0, 1))))
        if i == 2 and z >= 12: continue
        x0, x1 = a + lo, b + hi
        for x in range(x0, x1 + 1): s.clear(x, 0, z, x, 4, z)
        if r.random() < .5: s.put(x0, 0, z, f"highway_soffit"); s.put(x0, 1, z, stone(r, .2))      # the slab breaks lower than the road
        if r.random() < .5: s.put(x1, 0, z, f"highway_soffit"); s.put(x1, 1, z, stone(r, .2))
        for x in (x0 - 1, x1 + 1):
            if 0 < z < 15 and (x, 2, z) not in s.cells and (x, 1, z) in s.cells and r.random() < .4: s.put(x, 2, z, f"rebar_burst[facing={r.choice(B.SIDES)}]" if r.random() < .5 else stone(r, .3))
    if i == 1: s.big(0, 2, 4, "kei_car", E, over=True)
    else: s.put(1, 2, 7, "traffic_barrier[facing=west]")
    if i != 1: s.put(14, 2, 7, "traffic_barrier[facing=east]"); s.put(14, 2, 5, "traffic_cone")
    s.meta = {"support": "$"}
    s.torn = True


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
