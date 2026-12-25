"""The roads of a town: for each of the three widths every shape the engine asks for, each in several versions.

main   the wide roads (`largeparts`): 10 of asphalt, 2 of pavement and a kerb on each side
minor  the streets (`parts`): 8 of asphalt from wall to wall, a white line at each edge, no pavement
alley  the lanes and dead ends (`tertiaryparts`): 6 of asphalt and a strip of gravel on each side

In the narrow ones the four rows to each side belong to what is beside the street (`frontage`): draw nothing there but at joinings, where the squares
between two open sides are the road's own. To add a version: write a function that draws on a Street, put @road(...) over it. A road stays open to one on
foot, 2 wide, from each end to each other, has cover every 5 to 8 blocks, and is not too full (the checker looks)."""
from lib import blocks as B
from lib.canvas import E, N, S, W, mix
from kits.outskirts import TURF as TURF_
from .kit import ALLEY, CARS, LOW_WIRES, MAIN, MINOR, WIRES, Street, stone, weed

ROADS = []      # (road, shape, name, weight, function)


def road(kind, shape, weight=1, times=1):
    """Registers a version of a road. `times` draws it that often with other chances: cars and cracks elsewhere."""
    def take(f):
        for i in range(times): ROADS.append((kind, shape, f.__name__ + (f"_{i + 1}" if times > 1 else ""), weight, f, i))
        return f
    return take


def streets():
    """All of them: [(road key, shape, weight, Street)]"""
    out = []
    for kind, shape, name, weight, f, i in ROADS:
        s = Street(f"{kind.key}/{shape}_{name}", kind, shape)
        f(s, i)
        s.leave_poles()
        plain(s)
        out.append((kind.key, shape, weight, s))
    return out


MOST_FINDS = 2      # things to search in one chunk of road: what is worth the walk is in the houses, not along the kerb
PLAIN = (("trash_bags", "wood_debris"), ("cardboard_boxes", "crate_stack"), ("washing_machine", "crate_stack"), ("trash_cage", "mall_trash_bin"))


def plain(s):
    """Has things nobody searches instead of some that are, where there are too many: bags first, then boxes; cars and machines stay."""
    many = sum(1 for l in s.cells.values() if B.searchable(l.state)) - MOST_FINDS
    for of, to in PLAIN:
        for (x, y, z), l in sorted(s.cells.items()):
            name, state = B.split(l.state)
            if many <= 0 or name.split(":")[1] != of: continue
            s.put(x, y, z, B.facing(to, state["facing"]) if to != "crate_stack" else to)
            many -= 1


# ---- what all of a width share ----------------------------------------------------------------------------------------------------
def minor(s, cracks=4, holes=1, line=True):
    s.bed()
    s.age(cracks, holes, 1, s.rng.randint(0, 1))
    s.broken_paving(2)
    if s.shape == "straight" and line:
        for x in range(16): paint(s, x, 5, "road_line_edge", S); paint(s, x, 10, "road_line_edge", N)
    if s.shape == "straight":
        s.line()
        for x in (5, 12): s.put(x, 0, 4, "gutter_grate[facing=north]"); s.put(15 - x, 0, 11, "gutter_grate[facing=south]")
    elif s.open: s.corner_lines(); squares(s)
    return s.rng


def squares(s):
    """The corners at a joining between two roads that come in, four by four: a bit of paving, and what ended up there."""
    r, p, q = s.rng, s.road.pole, 15 - s.road.pole
    for a, b, x0, z0 in (("w", "n", 0, 0), ("n", "e", 12, 0), ("w", "s", 0, 12), ("e", "s", 12, 12)):
        if a not in s.open or b not in s.open: continue
        inner = 3 if x0 == 0 else 0, 3 if z0 == 0 else 0
        for x in range(4):
            for z in range(4):
                if r.random() < .25: s.put(x0 + x, 0, z0 + z, "road_gravel_shoulder")
        cx, cz = x0 + 3 - inner[0], z0 + 3 - inner[1]          # the cell in the angle of the two houses
        to = E if x0 == 0 else W
        k = r.randrange(5)
        near = cx + (1 if x0 == 0 else -1), cz + (1 if z0 == 0 else -1)
        if k == 0: s.big(cx, 1, cz, f"drink_machine_{r.choice(('red', 'white', 'blue'))}", to); s.put(cx, 1, near[1], "mall_trash_bin" if r.random() < .5 else "crate_stack")
        elif k == 1: s.put(cx, 1, cz, "shrub"); s.put(near[0], 1, cz, "planter"); s.put(cx, 1, near[1], "shrub")
        elif k == 2: s.put(cx, 1, cz, "crate_stack"); s.put(cx, 1, near[1], f"standing_board[facing={to},text=1]")
        elif k == 3: s.put(near[0], 1, near[1], f"post_box[facing={to}]"); s.put(cx, 1, cz, "shrub")
        else: s.put(cx, 1, near[1], f"trash_cage[facing={to}]"); s.put(cx, 1, cz, "wood_debris")
        for x in range(4):
            for z in range(4):
                c = x0 + x, 1, z0 + z
                if c not in s.cells and r.random() < .2: s.put(*c, weed(r))


def main(s, cracks=5, holes=1):
    s.bed()
    s.age(cracks, holes, 2, 1)
    s.broken_paving(1)
    if s.shape == "straight":
        for x in range(16):
            paint(s, x, 7, "road_line_yellow", E)
            paint(s, x, 4, "road_line_edge", N); paint(s, x, 11, "road_line_edge", S)
        s.line()
        s.lamp_post(13, 14, N, 7)
        for x in (5, 12): s.put(x, 0, 3, "gutter_grate[facing=north]"); s.put(15 - x, 0, 12, "gutter_grate[facing=south]")
    elif s.open: s.corner_lines()
    return s.rng


def alley(s, cracks=3, holes=1):
    """Six of asphalt, gravel at its edges."""
    s.bed(pavement="road_gravel_shoulder")
    s.age(cracks, holes, 1, s.rng.randint(0, 1))
    if s.shape == "straight": s.line()
    elif s.open: s.corner_lines(); squares(s)
    return s.rng


def paint(s, x, z, mark, facing):
    """A line, but not over a hole or a patch laid later than it."""
    if s.name(x, 0, z) in ("asphalt_road", "road_cracked") and not (s.name(x, 0, z) == "road_cracked" and s.rng.random() < .5):
        s.put(x, 0, z, f"{mark}[facing={facing}]")


def zebra(s, side, deep=2, stop=True, at=1):
    """A crossing over the arm on one side, and the stop line before it on the left half of it."""
    a, b = s.road.a, s.road.b
    for i in range(a, b + 1):
        for j in range(at, at + deep):
            x, z = {"w": (j, i), "e": (15 - j, i), "n": (i, j), "s": (i, 15 - j)}[side]
            if s.name(x, 0, z) != "road_gravel_shoulder": s.put(x, 0, z, f"road_crossing[facing={E if side in 'we' else S}]")
    if stop and at > 0:
        half = range(a, 8) if side in "we" else range(8, b + 1)
        if side in "es": half = range(8, b + 1) if side == "e" else range(a, 8)
        for i in half:
            x, z = {"w": (at - 1, i), "e": (16 - at, i), "n": (i, at - 1), "s": (i, 16 - at)}[side]
            s.put(x, 0, z, f"road_stop_line[facing={ {'w': E, 'e': W, 'n': S, 's': N}[side]}]")


def fence_off(s, side, x0, x1, what="guard_pipe"):
    for x in range(x0, x1 + 1): s.set(side, x, s.road.a - 2, what)


def machines(s, side, x, *colours):
    for i, c in enumerate(colours): s.big_at(side, x + i, 0, f"drink_machine_{c}")


# ---- minor, straight -------------------------------------------------------------------------------------------------------------------
@road(MINOR, "straight", 3, 4)
def quiet(s, i):
    """One car at the kerb and years of nothing."""
    minor(s, cracks=(3, 5, 4, 6)[i])
    if i != 3: s.car("ns"[i % 2], (3, 9, 10)[i], ("kei_car", "kei_van", "kei_car")[i])
    else: s.heap(9, 9, 1)
    if i % 2: s.put((13, 4, 13, 4)[i], 1, 11, "road_sign[kind=no_parking,facing=west]")
    else: s.put((12, 3, 4, 11)[i], 1, 11, "traffic_cone")
    s.lamp(); s.green((3, 4, 3, 5)[i])


@road(MINOR, "straight", 1, 2)
def bus_stop(s, i):
    minor(s)
    x = (8, 10)[i]
    s.put(x, 1, 11, "bus_stop_sign[facing=north]"); s.put(x + 1, 1, 11, "street_bench[facing=north]")
    s.car("n", (10, 3)[i], ("kei_van", "kei_car")[i]); s.heap((3, 13)[i], 8, 1)
    s.lamp(); s.green(3)


@road(MINOR, "straight", 1, 2)
def bicycles(s, i):
    minor(s)
    for k, x in enumerate(((4, 7, 9), (8, 10, 13))[i]): s.big(x, 1, 10, "bicycle", E if k else W)
    s.car("n", (10, 3)[i], ("kei_car", "kei_truck")[i]); s.put((13, 2)[i], 1, 11, "traffic_cone")
    s.lamp(); s.green(3)


@road(MINOR, "straight", 1, 2)
def crossing(s, i):
    r = minor(s, holes=0)
    x = 9
    for k in range(3):
        for z in range(4, 12): s.put(x + k, 0, z, "road_crossing[facing=east]")
    for z in range(5, 8): s.put(x - 2, 0, z, "road_stop_line[facing=east]")
    for z in range(8, 11): s.put(x + 4, 0, z, "road_stop_line[facing=west]")
    s.put(x - 1, 1, 4, "road_sign[kind=crossing,facing=west]"); s.put(x + 3, 1, 11, "road_sign[kind=crossing,facing=east]")
    s.car("n", 2, ("kei_car", "kei_van")[i]) if i == 0 else s.big(9, 1, 6, "kei_van", S)
    s.heap((14, 3)[i], (9, 9)[i], 1)
    s.green(3)


@road(MINOR, "straight", 1, 2)
def sunk(s, i):
    """The road has gone in: a hole to walk round, cones someone put out."""
    r = minor(s, cracks=6, holes=2)
    x = (6, 10)[i]
    s.blot(x, 8, 20, "road_gravel_shoulder", ("asphalt_road", "road_cracked", "road_line_edge", "road_patched"), lambda q: weed(q) if q.random() < .5 else stone(q, .1) if q.random() < .3 else None)
    for dx, dz in ((-3, 6), (3, 6), (3, 10)): s.put(x + dx, 1, dz, "traffic_cone") if (x + dx, 1, dz) not in s.cells else None
    for k in range(3): s.put(x - 1 + k, 1, 11, "traffic_barrier[facing=south]", over=True)
    s.put(x - 3, 1, 10, "caution_a_frame[facing=west]", over=True)
    s.car("n", (11, 2)[i], ("kei_car", "kei_truck")[i]); s.green(3)


@road(MINOR, "straight", 1, 2)
def jam(s, i):
    """They tried to leave: cars every way, one across the road."""
    r = minor(s)
    if i == 0: s.car("n", 2, "kei_car", W); s.big(8, 1, 6, "kei_truck", S); s.car("s", 12, "sedan_wreck", E)
    else: s.car("s", 11, "kei_van"); s.big(5, 1, 5, "kei_car", N); s.car("n", 9, "sedan_wreck", W)
    s.put((5, 8)[i], 1, 11, "crate_stack"); s.put((6, 3)[i], 1, 9, "wood_debris[facing=east]")
    for x, z in (((11, 5), (11, 8)), ((8, 7), (9, 9)))[i]: s.put(x, 1, z, "broken_glass_debris", over=False)
    s.lamp(); s.green(3)


@road(MINOR, "straight", 1, 2)
def barricade(s, i):
    """Somebody held this street for a while."""
    r = minor(s)
    x = (7, 9)[i]
    for z in (4, 5, 6): s.put(x, 1, z, "jersey_barrier[facing=west]")
    for z in (9, 10, 11): s.put(x + 1, 1, z, f"sandbag[facing=west,layers=3,damaged={'true' if z == 10 else 'false'}]")
    s.put(x + 2, 1, 9, "sandbag[facing=north,layers=2]")
    s.put(x + 1, 1, 7, "oil_drum"); s.put(x + 2, 1, 5, "wood_debris[facing=east]"); s.put(x - 1, 1, 10, "czech_hedgehog")
    s.big(x + 4, 1, 4, "kei_van", E) if i == 0 else s.big(1, 1, 10, "kei_car", W)
    s.green(3)


@road(MINOR, "straight", 1, 2)
def fallen_wall(s, i):
    """A front has come down over half the road."""
    r = minor(s, cracks=6)
    x = (10, 5)[i]
    side = ("n", "s")[i]
    for dx in range(-3, 4):
        for deep in range(4, 9 - abs(dx)):
            cx, cz = s.at(side, x + dx, deep)
            if (cx, 1, cz) in s.cells: continue
            if r.random() < .85: s.put(cx, 1, cz, stone(r, .38 if deep < 7 else .1))
    s.big_at(side, x - 1, 4, "broken_slab", over=True)
    s.car(("s", "n")[i], (2, 11)[i], "kei_car"); s.put((6, 11)[i], 1, (11, 11)[i], "traffic_cone") if i == 0 else None
    s.lamp(); s.green(3)


@road(MINOR, "straight", 1, 2)
def delivery(s, i):
    r = minor(s)
    s.car("n", (8, 3)[i], "box_truck_wreck", W, 4)
    s.put((7, 9)[i], 1, 5, "crate_stack"); s.put((6, 10)[i], 1, 6, "cardboard_boxes[facing=south]"); s.put((6, 10)[i], 1, 5, "paper_box_stack[facing=south]")
    s.put((3, 13)[i], 1, 11, "road_sign[kind=no_parking,facing=west]"); s.big((9, 4)[i], 1, 10, "bicycle", E)
    s.lamp(); s.green(3)


@road(MINOR, "straight", 1, 2)
def green_street(s, i):
    """Nobody has come through here for years."""
    r = minor(s, cracks=9, holes=4, line=i == 0)
    s.car("ns"[i], (9, 4)[i], ("kei_truck", "kei_car")[i])
    for x, z in ((2, 11), (13, 5), (6, 4)) if i == 0 else ((12, 11), (3, 4), (9, 11)):
        if (x, 1, z) not in s.cells: s.put(x, 1, z, "shrub")
    s.heap((4, 12)[i], (8, 7)[i], 1); s.green(9, .9)


@road(MINOR, "straight", 1, 2)
def phone(s, i):
    """Wires that came down, and the pole they hung on."""
    r = minor(s)
    x = (11, 6)[i]
    s.big(x, 1, 11, "phone_booth", N); s.put(x + 1, 1, 11, "post_box[facing=north]")
    s.wires(8, 5, 8, 10, 9); s.note("float", 8, 9, 5, 8, 9, 10)
    s.pole(8, 11, S, True, high=9); s.pole(8, 4, E, False)
    s.car("n", (3, 10)[i], ("kei_van", "sedan_wreck")[i]); s.heap((2, 13)[i], 9, 1); s.green(3)


@road(MINOR, "straight", 1, 2)
def shut_off(s, i):
    """Something large across the road: it ends the view, one squeezes by at one side."""
    r = minor(s, cracks=6)
    if i == 0: s.big(7, 1, 4, "box_truck_wreck", N); s.put(5, 1, 6, "traffic_cone"); s.heap(12, 5, 1)
    else:
        s.heap(8, 9, 3, .4); s.big(6, 1, 9, "broken_slab", S, over=True)
        for k in range(3): s.put(5 + k, 1, 6, "traffic_barrier[facing=south]", over=True)
    s.lamp(); s.green(4)


# ---- minor, joined --------------------------------------------------------------------------------------------------------------------
@road(MINOR, "end", 2)
def turning(s, i):
    r = minor(s)
    for z in range(5, 10): s.put(11, 1, z, "guardrail[facing=west]")
    s.big(4, 1, 4, "kei_car", E); s.heap(8, 9, 1); s.green(4)


@road(MINOR, "end")
def dump(s, i):
    r = minor(s, cracks=7, holes=3)
    s.heap(9, 6, 2, .35)
    s.put(10, 1, 10, "trash_bags[facing=west]"); s.put(11, 1, 10, "wood_debris[facing=west]"); s.put(10, 1, 11, "washing_machine[facing=west]")
    s.big(3, 1, 10, "kei_truck", W); s.green(5)


@road(MINOR, "bend", 1, 3)
def corner(s, i):
    r = minor(s)
    if i == 0: s.big(5, 1, 9, "kei_van", W); s.put(10, 1, 9, "traffic_cone")
    if i == 1: s.heap(8, 8, 2); s.put(5, 1, 10, "crate_stack")
    if i == 2: s.big(5, 1, 6, "sedan_wreck", E); s.put(10, 1, 9, "road_sign[kind=stop,facing=west]")
    s.green(4)


@road(MINOR, "t", 1, 4)
def side_street(s, i):
    r = minor(s)
    zebra(s, "n", 2, True, 1)
    s.put(3, 1, 3, "road_sign[kind=stop,facing=north]", over=True)
    if i == 0: s.big(6, 1, 10, "kei_van", W)
    if i == 1: s.big(6, 1, 6, "kei_van", E); s.heap(12, 9, 1)
    if i == 2: s.heap(8, 8, 2); s.big(1, 1, 5, "kei_truck", W)
    if i == 3:
        for z in (5, 6, 7): s.put(4, 1, z, f"sandbag[facing=west,layers={3 if z < 7 else 2}]")
        for x in (9, 10): s.put(x, 1, 4, "jersey_barrier[facing=north]")
        s.big(8, 1, 10, "box_truck_wreck", E); s.put(12, 1, 7, "oil_drum")
    s.green(4)


@road(MINOR, "all", 1, 4)
def crossroads(s, i):
    r = minor(s)
    for side in ("wens", "ns", "we", "wens")[i]: zebra(s, side, 2, True, 1)
    if i == 0: s.big(6, 1, 6, "kei_car", E); s.put(9, 1, 9, "traffic_cone")
    if i == 1: s.heap(8, 8, 2)
    if i == 2: s.big(5, 1, 7, "sedan_wreck", E); s.put(5, 1, 9, "traffic_cone"); s.put(10, 1, 6, "traffic_cone")
    if i == 3:
        for x, z in ((7, 6), (8, 6), (9, 6)): s.put(x, 1, z, "jersey_barrier[facing=north]")
        for x, z in ((6, 9), (7, 9), (8, 9)): s.put(x, 1, z, "sandbag[facing=south,layers=3]")
        s.put(6, 1, 7, "sandbag[facing=west,layers=2]"); s.put(7, 1, 7, "crate_stack")
    s.green(4)


@road(MINOR, "none")
def corner_square(s, i):
    s.bed(); s.broken_paving(6)
    for x, z in ((4, 4), (11, 4), (4, 11), (11, 11)): s.put(x, 1, z, "planter")
    for x in (6, 9): s.put(x, 1, 5, "street_bench[facing=south]"); s.put(x, 1, 10, "street_bench[facing=north]")
    s.put(7, 1, 7, "shrub"); s.put(8, 1, 8, "shrub"); s.big(13, 1, 2, "phone_booth", W); s.put(2, 1, 13, "trash_cage[facing=east]")
    s.lamp_post(3, 7, E)
    for _ in range(14):
        x, z = s.rng.randrange(16), s.rng.randrange(16)
        if (x, 1, z) not in s.cells: s.put(x, 1, z, weed(s.rng))


# ---- main -------------------------------------------------------------------------------------------------------------------------------------
# The row along the walls belongs to what is beside the road here too, and so does the air over the pavement; `bare` says that a version wants both free.
@road(MAIN, "straight", 3, 4)
def avenue(s, i):
    r = main(s, cracks=(5, 7, 4, 8)[i])
    s.car("nsns"[i], (2, 8, 9, 3)[i], ("sedan_wreck", "kei_van", "kei_car", "kei_truck")[i])
    if i == 0: s.big(10, 1, 8, "kei_car", S)
    if i == 2: s.car("s", 2, "sedan_wreck")
    if i == 3: s.heap(11, 6, 2)
    for x in range((9, 2, 11, 5)[i], (13, 6, 15, 9)[i]): s.set("n", x, 1, "guardrail")
    for x in range((1, 9, 4, 8)[i], (5, 13, 8, 12)[i]): s.set("s", x, 1, "guardrail")
    s.set("n", (5, 12, 8, 3)[i], 1, "road_sign[kind=speed]"); s.put((7, 5, 7, 8)[i], 1, (8, 5, 9, 11)[i], "traffic_cone")
    s.green(4)


@road(MAIN, "straight", 3, 2)
def bus(s, i):
    r = main(s)
    if i == 0: s.big(4, 1, 4, "bus_wreck", W)
    else: s.big(2, 1, 9, "bus_wreck", E)
    s.set(("n", "s")[i], 5, 1, "bus_stop_sign")
    for k in range(3): s.set(("n", "s")[i], 8 + k, 1, "bus_shelter_seat")
    for x in range(3, 7): s.set(("s", "n")[i], x, 1, "guardrail")
    s.put((12, 13)[i], 1, (9, 5)[i], "traffic_cone"); s.heap((14, 2)[i], (9, 5)[i], 1)
    s.green(4)


@road(MAIN, "straight", 1, 2)
def checkpoint(s, i):
    """Where the army stopped people."""
    r = main(s)
    x = (6, 8)[i]
    for z in (3, 4, 5): s.put(x, 1, z, "jersey_barrier[facing=west]")
    for z in (10, 11, 12): s.put(x + 1, 1, z, "jersey_barrier[facing=west]")
    for z in (8, 9): s.put(x + 3, 1, z, "sandbag[facing=west,layers=3]")
    s.put(x + 4, 1, 9, "sandbag[facing=south,layers=2]")
    if i: s.big(x - 5, 1, 4, "army_truck", E)
    else: s.big(11, 1, 4, "kei_van", E)
    s.put(x - 1, 1, 7, "czech_hedgehog"); s.put(x, 1, 13, "warning_post")
    s.set("s", 3, 1, "oil_drum"); s.put((4, 13)[i], 1, 10, "traffic_cone")
    s.green(3)


@road(MAIN, "straight", 1, 4)
def sign_bridge(s, i):
    """A gantry with the direction board over the road. One has come down on it."""
    r = main(s)
    s.meta["bare"] = True
    x, one, two = 13, f"gantry_sign_{('blue', 'green')[i % 2]}[text={i % 3}]", f"gantry_sign_{('green', 'blue')[i % 2]}[text={(i + 1) % 3}]"
    if i == 3:
        for z in (1, 14): s.fill(x, 1, z, x, (5, 3)[z > 9], z, "highway_girder")
        s.fill(9, 1, 3, 9, 1, 12, "highway_girder"); s.fill(10, 1, 12, 12, 1, 13, "highway_girder"); s.big(8, 1, 5, one, W); s.heap(11, 5, 1); s.heap(7, 10, 1)
        s.car("s", 1, "kei_car"); s.green(4); return
    for z in (1, 14): s.fill(x, 1, z, x, 6, z, "highway_girder")
    s.fill(x, 7, 1, x, 7, 14, "highway_girder")
    s.big(x - 1, 6, 4, one, W)
    if i != 1: s.big(x + 1, 6, 9, two, E)
    s.note("float", x - 1, 6, 4, x + 1, 7, 11)
    s.car("ns"[i % 2], (3, 5, 7)[i], ("kei_van", "kei_car", "sedan_wreck")[i]); s.heap((13, 4, 4)[i], 8, 2)
    for k in range(3, 7): s.set("sn"[i % 2], k, 1, "guardrail")
    s.green(4)


@road(MAIN, "straight", 1, 2)
def footbridge(s, i):
    """A footbridge: up on one pavement, over, down on the other. Cover below, a view from above."""
    r = main(s)
    s.meta["bare"] = True
    deck, x = 5, 10
    for z in (1, 14):
        s.stairs(x - 5, 1, z, E, 5, 1, "weathered_concrete_stairs", head=2)
        s.fill(x - 1, 1, z, x - 1, 4, z, "weathered_concrete")
    s.fill(x, deck, 1, x + 1, deck, 14, "highway_soffit")
    for z in (2, 13): s.fill(x + 1, 1, z, x + 1, deck - 1, z, "highway_girder")
    for z in range(1, 15):
        s.put(x + 1, deck + 1, z, "balcony_railing[facing=east]")
        if z not in (1, 14) and not (z == 8 and i): s.put(x, deck + 1, z, "balcony_railing[facing=west]")
    for z, f in ((1, N), (14, S)): s.put(x, deck + 1, z, f"balcony_railing[facing={f}]")
    s.car("n", (4, 3)[i], ("kei_van", "kei_car")[i])
    s.put(12, 1, 6, stone(r, 1)); s.heap(13, 9, 1); s.car("s", 5, "sedan_wreck") if i else None
    s.green(4)


@road(MAIN, "straight", 2, 2)
def wide_green(s, i):
    """What pushed through the asphalt when nobody drove: low and in bands, a shrub in the worst holes."""
    r = main(s, cracks=10, holes=5)
    s.car("s", (3, 9)[i], "kei_van"); s.big(9, 1, 4, "ambulance", W) if i == 0 else s.heap(4, 5, 2)
    for x, z in ((13, 10), (2, 5), (7, 11)) if i == 0 else ((12, 4), (3, 11), (8, 4)):
        if (x, 1, z) not in s.cells: s.put(x, 1, z, "shrub")
    s.green(10, .9)


@road(MAIN, "straight", 2, 3)
def shut(s, i):
    """Something across the road that ends the view: a bus, a lorry, a front that fell out over it. One gets by at one side."""
    r = main(s, cracks=6)
    if i == 0: s.big(6, 1, 4, "box_truck_wreck", N); s.big(9, 1, 8, "kei_car", N); s.put(5, 1, 10, "traffic_cone")
    if i == 1: s.big(7, 1, 3, "bus_wreck", N); s.put(5, 1, 9, "wood_debris[facing=east]")
    if i == 2:
        s.heap(8, 5, 4, .42); s.big(5, 1, 4, "broken_slab", S, over=True); s.big(9, 1, 6, "broken_slab", E, over=True)
        for k in range(3): s.put(6 + k, 1, 10, "traffic_barrier[facing=south]", over=True)
    for x in range(2, 5): s.set("s", x, 1, "guardrail")
    s.green(5)


@road(MAIN, "end", 1, 2)
def last_block(s, i):
    r = main(s, cracks=7, holes=3)
    for z in range(4, 12): s.put(12, 1, z, "guardrail[facing=west]") if z not in (8, 9) else None
    s.big(5, 1, (4, 9)[i], ("kei_car", "sedan_wreck")[i], W); s.heap(9, 7, 1)
    s.green(5)


@road(MAIN, "bend", 1, 2)
def wide_corner(s, i):
    r = main(s, cracks=6, holes=2)
    for k in range(6, 12): s.put(13, 1, k - 1, "guardrail[facing=west]"); s.put(k - 1, 1, 13, "guardrail[facing=north]")
    if i == 0: s.big(8, 1, 5, "kei_van", S); s.heap(11, 11, 1)
    else: s.big(4, 1, 5, "box_truck_wreck", E); s.heap(9, 9, 2)
    s.green(4)


def signals(s, sides):
    """A traffic light for each arm, on a post at the far corner, over the road."""
    p, q = s.road.pole, 15 - s.road.pole
    for side in sides:
        x, z, dx, dz, f = {"w": (q, q, 0, -1, W), "n": (p, q, 1, 0, N), "s": (q, p, -1, 0, S), "e": (p, p, 0, 1, E)}[side]
        s.put(x, 1, z, "utility_pole_base[band=true]"); s.fill(x, 2, z, x, 6, z, "utility_pole[sheet=0]")
        for k in (1, 2): s.put(x + dx * k, 6, z + dz * k, f"signal_arm[facing={f}]")
        s.put(x + dx * 3, 6, z + dz * 3, f"traffic_light[facing={f},kind=car]")
        s.note("float", x, 6, z, x + dx * 3, 6, z + dz * 3)


@road(MAIN, "t", 1, 3)
def main_t(s, i):
    r = main(s)
    s.drop_kerb(0, 0, 2, 2); s.drop_kerb(13, 0, 15, 2)
    zebra(s, "n", 2, False, 0); signals(s, "we")
    if i == 0: s.big(6, 1, 8, "sedan_wreck", E); s.put(5, 1, 13, "post_box[facing=north]")
    if i == 1: s.big(3, 1, 9, "bus_wreck", E); s.heap(9, 5, 1)
    if i == 2:
        s.heap(7, 7, 2); s.big(2, 1, 4, "kei_van", W)
        for x in range(5, 10): s.put(x, 1, 13, "guardrail[facing=north]")
    s.green(5)


@road(MAIN, "all", 1, 3)
def main_crossing(s, i):
    r = main(s)
    s.drop_kerb(0, 0, 15, 15)
    for side in "wens": zebra(s, side, 2, False, 0)
    signals(s, "we")
    if i == 0: s.big(6, 1, 5, "kei_van", E); s.put(5, 1, 9, "traffic_cone"); s.put(1, 1, 0, "post_box[facing=south]")
    if i == 1: s.big(3, 1, 6, "bus_wreck", E); s.heap(10, 10, 1); s.put(14, 1, 0, "trash_bags")
    if i == 2:
        s.heap(8, 7, 2); s.big(4, 1, 9, "kei_car", N)
        for x in (5, 6, 7): s.put(x, 1, 4, "jersey_barrier[facing=north]")
    s.green(5)


@road(MAIN, "none")
def main_square(s, i):
    corner_square(s, i)


# ---- alley ---------------------------------------------------------------------------------------------------------------------------------
@road(ALLEY, "straight", 2, 3)
def back_lane(s, i):
    r = alley(s, cracks=(3, 5, 4)[i])
    if i != 1: s.big((9, 0, 4)[i], 1, (5, 0, 9)[i], ("kei_car", "", "kei_truck")[i], (E, E, W)[i])
    else: s.big(5, 1, 10, "bicycle", W); s.heap(11, 6, 1)
    s.put((3, 11, 13)[i], 1, 11, ("trash_bags[facing=north]", "planter[facing=north]", "crate_stack")[i]); s.put((13, 6, 8)[i], 1, 4, "shrub")
    s.lamp(high=5); s.green(4)


@road(ALLEY, "straight", 1, 2)
def lane_of_things(s, i):
    r = alley(s, holes=2)
    for x, z, what in (((3, 11, "washing_machine[facing=north]"), (4, 11, "crate_stack"), (9, 4, "standing_board[facing=south,text=1]"), (12, 5, "wood_debris[facing=east]"), (7, 10, "oil_drum")),
                       ((11, 11, "crate_stack"), (12, 11, "oil_drum"), (5, 4, "planter[facing=south]"), (6, 5, "paper_box_stack[facing=south]"), (3, 10, "wood_debris[facing=west]")))[i]: s.put(x, 1, z, what)
    s.big((13, 8)[i], 1, (10, 5)[i], "bicycle", E); s.heap((14, 2)[i], 7, 1)
    s.lamp(high=5); s.green(4)


@road(ALLEY, "straight", 1, 2)
def overgrown_lane(s, i):
    r = alley(s, cracks=6, holes=5)
    for x, z in ((3, 4), (6, 11), (12, 11), (9, 4)) if i == 0 else ((4, 11), (10, 4), (13, 11), (7, 11)): s.put(x, 1, z, "shrub")
    s.big((4, 8)[i], 1, 9, ("kei_truck", "kei_car")[i], (W, E)[i], over=True)
    s.heap((12, 3)[i], 7, 1); s.green(9, .9)


@road(ALLEY, "straight", 2, 3)
def lanterns(s, i):
    """Where the quarter used to eat after work: lanterns on a string over the lane, crates and stools left standing."""
    r = alley(s)
    for x in ((9, 3), (6,), (12, 5))[i]:
        s.wires(x, 3, x, 12, 6); s.note("float", x, 5, 3, x, 6, 12)
        for z in r.sample(range(4, 12), 3): s.put(x, 5, z, "lantern_red[facing=east,text=1]")
    for x, z, what in (((4, 11, "bar_stool"), (11, 4, "crate_stack"), (6, 11, "standing_board[facing=north,text=1]"), (12, 10, "oil_drum")),
                       ((10, 11, "crate_stack"), (3, 5, "bar_stool"), (12, 11, "trash_bags[facing=north]"), (9, 4, "bar_stool")),
                       ((2, 11, "standing_board[facing=north,text=1]"), (9, 11, "crate_stack"), (8, 4, "oil_drum"), (13, 4, "planter[facing=south]")))[i]: s.put(x, 1, z, what)
    s.big((8, 5, 10)[i], 1, 10, "bicycle", E); s.heap((1, 14, 4)[i], 7, 1)
    s.lamp(high=5); s.green(3)


@road(ALLEY, "end", 1, 2)
def blind_alley(s, i):
    r = alley(s, holes=2)
    s.put(10, 1, 5, "trash_bags[facing=west]"); s.put(10, 1, 9, "wood_debris[facing=west]"); s.put(9, 1, 10, "crate_stack"); s.put(10, 1, 10, "shrub")
    s.big((3, 4)[i], 1, 9, ("kei_van", "kei_car")[i], W) if i else s.big(4, 1, 10, "bicycle", E)
    s.heap((7, 3)[i], 6, 1); s.green(4)


@road(ALLEY, "bend", 1)
def lane_corner(s, i):
    r = alley(s)
    s.big(6, 1, 8, "kei_van", W); s.put(10, 1, 7, "crate_stack"); s.green(4)


@road(ALLEY, "t", 1, 2)
def lane_t(s, i):
    r = alley(s)
    s.big((5, 8)[i], 1, 9, ("kei_car", "kei_truck")[i], (E, W)[i]); s.heap((11, 4)[i], 7, 1); s.green(4)


@road(ALLEY, "none", 1)
def yard(s, i):
    """A bit of ground between houses that no lane leads to."""
    s.bed(pavement="road_gravel_shoulder")
    for x, z in ((3, 4), (12, 3), (4, 12)): s.put(x, 1, z, "shrub")
    s.put(7, 1, 7, "laundry_rack"); s.put(8, 1, 4, "washing_machine[facing=south]"); s.put(11, 1, 10, "crate_stack"); s.put(5, 1, 9, "trash_bags[facing=east]"); s.big(9, 1, 11, "bicycle", N)
    for _ in range(14):
        x, z = s.rng.randrange(16), s.rng.randrange(16)
        if (x, 1, z) not in s.cells: s.put(x, 1, z, weed(s.rng))


@road(ALLEY, "all", 1)
def lane_crossing(s, i):
    r = alley(s)
    s.big(7, 1, 6, "kei_car", S); s.put(5, 1, 5, "traffic_cone"); s.heap(10, 10, 1); s.green(4)


# ---- a way down to another road, laid over a main road's pavement; steps ---------------------------------------------------------
def connector(kind, i):
    """Laid over a main road's edge where a smaller one joins it: rows of the smaller one's asphalt through kerb and pavement."""
    s = Street(f"{kind.key}/connector_{i + 1}", kind, "straight")
    s.no_ground = s.torn = True; s.shape = "joined"
    a, b, deep = kind.a if kind is not MAIN else 4, kind.b if kind is not MAIN else 11, MAIN.a
    for x in range(deep):
        for z in range(a, b + 1):
            s.put(x, 0, z, "asphalt_road")
            for y in range(1, 8): s.put(x, y, z, "cave_air")
    s.age(1, 0, 0, 0)
    for z in range(a, b + 1):
        for x in (0, 1): s.put(x, 0, z, "road_crossing[facing=east]")
    for x in range(deep):
        for z in (a - 1, b + 1): s.put(x, 0, z, f"road_curb[facing={S if z < a else N}]")
    s.meta = {"lines": "branch_w"}
    s.put(1, 1, a - 2, "road_sign[kind=stop,facing=west]") if a - 2 != 2 else s.put(1, 1, a - 1, "road_sign[kind=stop,facing=west]")
    return s


def slope(kind, i):
    """A street that climbs to the next level at x 0, six up over its length: a slope of asphalt between walls, or steps with two landings. The houses
    beside it keep their doors: along them the ground stays level behind the walls, open to the road at the foot of the slope."""
    s = Street(f"{kind.key}/steps_{i + 1}", kind, "straight")
    r, a, b = s.rng, kind.a, kind.b
    s.fill(0, 0, 0, 15, 0, 15, "sidewalk_paver"); s.fill(0, 0, a - 1, 15, 0, b + 1, "asphalt_road"); s.broken_paving(4)
    # by column the height of the road over the ground, in halves
    high = [max(0, min(12, 15 - x)) for x in range(16)] if i % 2 == 0 else [12, 12, 12, 12, 10, 8, 8, 8, 8, 6, 4, 4, 4, 4, 2, 0]
    steps = {} if i % 2 == 0 else {3: 6, 4: 5, 5: 4, 9: 3, 10: 2, 14: 1}
    for x in range(16):
        whole, half = high[x] // 2, high[x] % 2
        for z in range(a, b + 1):
            if x in steps: s.fill(x, 1, z, x, steps[x] - 1, z, "weathered_concrete") if steps[x] > 1 else None; s.put(x, steps[x], z, "weathered_concrete_stairs[facing=west]"); continue
            if whole: s.fill(x, 1, z, x, whole, z, "weathered_concrete")
            if half: s.put(x, whole + 1, z, "asphalt_slab[type=bottom]")
            elif whole and (i % 2 == 0 or x < 3): s.put(x, whole, z, r.choice(("asphalt_road", "asphalt_road", "road_cracked")))
        top = max(steps.get(x, 0), whole + half)
        if x > 13 or not top: continue
        for z, f in ((a - 1, N), (b + 1, S)):
            s.fill(x, 1, z, x, top, z, "weathered_concrete" if (x + z) % 7 else "town_block_wall")
            s.put(x, top + 1, z, f"guard_pipe[facing={f}]") if (x, z) != (6, b + 1) else None      # a length of it is gone
    level = lambda x: max(steps.get(x, 0), (high[x] + 1) // 2) + 1            # where one stands
    flat = [x for x in range(1, 15) if x not in steps and high[x] % 2 == 0]
    if i % 2 == 0:
        s.put(1, 7, a + 2, "jersey_barrier[facing=west]"); s.put(1, 7, a + 3, "jersey_barrier[facing=west]"); s.put(2, 7, b - 1, "traffic_cone"); s.put(1, 7, b, "traffic_barrier[facing=west]")
        for x, z in ((7, a), (11, b), (5, b)): s.put(x, level(x), z, stone(r, 0)) if x in flat else None
    else:       # beds along the steps, a bench and boxes on the landings, a rail down the middle
        for x in (6, 7, 8, 11, 12, 13):
            for z in (a, b):
                s.put(x, level(x), z, "town_block_wall"); s.put(x, level(x) + 1, z, r.choice(("garden_hedge", "shrub", "shrub")))
        for x in range(3, 15): s.put(x, level(x), 7, "guard_pipe[facing=north]")
        s.put(7, 5, a + 1, "street_bench[facing=south]"); s.put(12, 3, b - 1, "crate_stack"); s.put(6, 5, b - 1, "trash_cage[facing=north]")
        s.put(1, 7, a + 2, "jersey_barrier[facing=west]"); s.put(1, 7, a + 3, "jersey_barrier[facing=west]"); s.put(2, 7, b, "road_sign[kind=stop,facing=west]")
    for x in flat:
        for z in range(a, b + 1):
            by = z in (a, a + 1, b - 1, b)
            if (x, level(x), z) not in s.cells and r.random() < (.38 if by else .06): s.put(x, level(x), z, weed(r))
    for x in range(12):         # down by the houses
        for z in (*range(0, a - 1), *range(b + 2, 16)):
            if r.random() < .16: s.put(x, 1, z, weed(r) if r.random() < .8 else "shrub")
    s.put(1, 1, a - 2, "trash_bags[facing=east]"); s.put(1, 1, b + 2, "crate_stack"); s.put(2, 1, b + 2, "oil_drum")
    s.meta = {"z1": 0, "z2": 15, "lines": f"{kind.pole}s_w"}
    s.for_poles = {(0, kind.pole), (15, 15 - kind.pole)}
    for x, z in s.for_poles:
        for y in range(7 if x == 0 and kind.pole > 2 else 1, 17): s.put(x, y, z, None)
    s.open, s.climbs, s.counted = "we", True, False
    return s


def flight():
    """Steps up a wall to a higher street or an open lot, along it, with a landing at their head; beside them the wall goes up in planted steps. Laid over
    the road, one above the ground."""
    s = Street("steps/flight", MINOR, "straight")
    r = s.rng
    s.fill(0, 0, 0, 15, 0, 15, "asphalt_road")
    s.stairs(0, 1, 13, N, 6, 2, "weathered_concrete_stairs", under="weathered_concrete", head=3)
    for i in range(6):
        z, y = 13 - i, 1 + i
        s.fill(2, 1, z, 2, y, z, "town_block_wall" if i % 3 else "weathered_concrete"); s.put(2, y + 1, z, "guard_pipe[facing=east]")
    s.fill(0, 6, 5, 2, 6, 7, "weathered_concrete"); s.fill(2, 1, 5, 2, 5, 5, "weathered_concrete"); s.fill(0, 1, 7, 2, 5, 7, "weathered_concrete")
    for z in (5, 6, 7): s.put(2, 7, z, "guard_pipe[facing=east]")
    s.put(1, 7, 5, "guard_pipe[facing=north]"); s.put(0, 7, 5, "guard_pipe[facing=north]")
    # planted steps to the north of it, a drain, ivy
    for x, h in ((0, 4), (1, 3), (2, 1)):
        for z in range(0, 5):
            s.fill(x, 1, z, x, h, z, "town_block_wall"); s.put(x, h, z, TURF_)
            if r.random() < .75: s.put(x, h + 1, z, r.choice(("shrub", "garden_hedge" if x < 2 else "shrub", weed(r))))
    for y in (5, 6):
        for z in (0, 3): s.put(0, y, z, "downpipe[facing=east]")
        for z in (1, 2, 4):
            if (0, y, z) not in s.cells: s.put(0, y, z, "ivy[west=true,north=false,south=false,east=false,up=false]")
    s.put(0, 1, 5, "crate_stack"); s.put(1, 1, 6, "wood_debris[facing=east]"); s.put(0, 1, 14, "shrub"); s.put(1, 1, 14, weed(r)); s.put(0, 1, 15, "shrub")
    for y in range(1, 7): s.put(0, y, 15, "downpipe[facing=east]", over=y > 1)
    s.note("float", 0, 5, 0, 0, 6, 15)
    s.meta = {"z1": 6, "z2": 7}
    s.climbs, s.counted = True, False
    return s
