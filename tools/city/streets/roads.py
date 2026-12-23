"""The roads of a town: for each of the three widths every shape the engine asks for, each in several versions.

main   the wide roads (`largeparts`): 10 of asphalt, 2 of pavement and a kerb on each side
minor  the streets (`parts`): 8 of asphalt, 3 of pavement and a kerb
alley  the dead ends (`tertiaryparts`): 6 of asphalt between front yards

To add a version: write a function that draws on a Street, put @road(...) over it. A road stays open to one on foot, 2 wide, from each
end to each other, has cover every 5 to 8 blocks, and at most 60 solid blocks in its first five layers (the checker looks)."""
from lib import blocks as B
from lib.canvas import E, N, S, W, mix
from .kit import ALLEY, LOW_WIRES, MAIN, MINOR, WIRES, Street, stone, weed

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
        plain(s)
        out.append((kind.key, shape, weight, s))
    return out


MOST_FINDS = 3      # things to search in one chunk of road: what is worth the walk is in the houses, not along the kerb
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
def minor(s, cracks=4, holes=1, line=True, green=6, lamp=True):
    s.bed()
    s.age(cracks, holes, 1, s.rng.randint(0, 1))
    s.broken_paving(2)
    if s.shape == "straight" and line:
        for x in range(16):
            if x % 8 < 4: paint(s, x, 7, "road_line_edge", S)
            paint(s, x, 5, "road_line_edge", S); paint(s, x, 10, "road_line_edge", N)
    if s.shape == "straight":
        s.line()
        for x in (4, 11): s.put(x, 0, 4, "gutter_grate[facing=north]"); s.put(15 - x, 0, 11, "gutter_grate[facing=south]")
        if lamp: s.lamp_post(6, 13, N)
    elif s.open: s.corner_lines()
    return s.rng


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


def alley(s, cracks=3, holes=1, ground="road_gravel_shoulder"):
    """Six of asphalt, no pavement: on each side the edge of somebody's yard. The row along the houses stays free to walk."""
    s.bed(pavement="sidewalk_paver")
    for x in range(16):
        for z in range(16):
            if s.is_road(x, z): continue
            deep = min(z, 15 - z) if s.shape in ("straight", "end", "t") else min(z, 15 - z, x, 15 - x)
            if deep and s.rng.random() < .93: s.put(x, 0, z, ground)
    s.age(cracks, holes, 1, s.rng.randint(0, 1))
    if s.shape == "straight": s.line()
    elif s.open: s.corner_lines()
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
@road(MINOR, "straight", 2, 3)
def quiet(s, i):
    r = minor(s)
    s.car("n", (3, 8, 11)[i], ("kei_car", "kei_truck", "kei_van")[i])
    s.car("s", (9, 1, 4)[i], ("kei_van", "kei_car", "kei_car")[i])
    machines(s, "n", (10, 3, 6)[i], *(("red", "white"), ("blue",), ("white", "red"))[i])
    s.set("n", (13, 6, 3)[i], 2, "post_box") if i else s.set("s", 4, 2, "road_sign[kind=no_parking]")
    fence_off(s, "s", (10, 11, 9)[i], (13, 14, 11)[i])
    s.set("s", (2, 3, 13)[i], 1, "trash_bags"); s.set("n", (2, 13, 15)[i], 1, "planter")
    s.green(7)


@road(MINOR, "straight", 1, 2)
def bus_stop(s, i):
    r = minor(s)
    x = (8, 10)[i]
    s.set("s", x, 2, "bus_stop_sign")
    for k in range(3): s.set("s", x + 1 + k, 0, "bus_shelter_seat")
    if i == 0:
        for k in range(6): s.set("s", x - 1 + k, 0, "metal_catwalk", y=3); s.set("s", x - 1 + k, 1, "metal_catwalk", y=3)
        for k in (-1, 4):
            for y in (1, 2): s.set("s", x + k, 0, "mast_pole[foot=%s]" % ("true" if y == 1 else "false"), y=y)
    s.car("n", (9, 3)[i], ("kei_van", "kei_car")[i]); s.car("s", 1, "kei_truck")
    machines(s, "s", (14, 7)[i], "blue")
    fence_off(s, "n", (2, 9)[i], (5, 13)[i], "guardrail")
    s.set("n", 7, 1, "trash_cage"); s.heap(14, 8, 1)
    s.green(6)


@road(MINOR, "straight", 1, 2)
def bicycles(s, i):
    r = minor(s)
    for k, x in enumerate(((3, 5, 7), (9, 11, 13))[i]):
        s.big_at("n", x, 1, "bicycle", "house" if k == 1 else "road")
    s.set("n", (10, 3)[i], 1, "standing_board"); s.set("n", (12, 5)[i], 1, "planter"); s.set("n", (13, 6)[i], 1, "planter")
    s.car("s", (8, 3)[i], "kei_car", E if i else W); s.car("n", (11, 3)[i], "kei_van")
    s.set("s", (3, 12)[i], 1, "trash_bags"); s.set("s", (4, 13)[i], 1, "trash_cage")
    s.set("s", (2, 14)[i], 2, "traffic_cone")
    s.green(8)


@road(MINOR, "straight", 1, 2)
def crossing(s, i):
    r = minor(s, holes=0)
    x = 9
    s.drop_kerb(x, 0, x + 2, 15, "tactile_bars[facing=south]")
    for k in range(3):
        for z in range(4, 12): s.put(x + k, 0, z, "road_crossing[facing=east]")
    for z in range(4, 8): s.put(x - 2, 0, z, "road_stop_line[facing=east]")
    for z in range(8, 12): s.put(x + 4, 0, z, "road_stop_line[facing=west]")
    s.put(x - 1, 1, 2, "road_sign[kind=crossing,facing=west]"); s.put(x + 3, 1, 13, "road_sign[kind=crossing,facing=east]")
    fence_off(s, "n", 3, 6); fence_off(s, "s", 1, 4)
    s.car("n", 2, ("kei_car", "kei_van")[i]); s.car("s", 1, ("kei_truck", "kei_car")[i])
    machines(s, "n", 13, "white", "red"); s.set("s", 14, 1, "street_bench")
    if i: s.big(9, 1, 6, "kei_van", S)
    else: s.heap(13, 10, 1)
    s.green(5)


@road(MINOR, "straight", 1, 2)
def sunk(s, i):
    """The road has gone in: a hole to walk round, cones someone put out."""
    r = minor(s, cracks=6, holes=2)
    x = (6, 10)[i]
    s.blot(x, 7, 26, "road_gravel_shoulder", ("asphalt_road", "road_cracked", "road_line_edge", "road_patched"), lambda q: weed(q) if q.random() < .5 else stone(q, .1) if q.random() < .25 else None)
    for dx, dz in ((-3, 5), (3, 5), (-3, 10), (3, 10)): s.put(x + dx, 1, dz, "traffic_cone") if (x + dx, 1, dz) not in s.cells else None
    s.put(x, 1, 5, "caution_a_frame[facing=north]") if (x, 1, 5) not in s.cells else None
    for k in range(3): s.put(x - 1 + k, 1, 10, "traffic_barrier[facing=south]", over=True)
    s.car("n", (11, 1)[i], "kei_car"); s.car("s", (11, 2)[i], ("kei_van", "kei_truck")[i], None)
    s.set("s", (2, 13)[i], 1, "paper_box_stack"); s.set("n", 4, 1, "trash_bags")
    s.green(5)


@road(MINOR, "straight", 1, 2)
def jam(s, i):
    """They tried to leave: cars every way, one across the road."""
    r = minor(s)
    if i == 0:
        s.car("n", 1, "kei_car", W); s.car("n", 6, "kei_van", W); s.big(12, 1, 6, "kei_truck", S)
        s.car("s", 3, "sedan_wreck", E)
    else:
        s.car("s", 10, "kei_van"); s.car("s", 5, "kei_car"); s.big(3, 1, 5, "kei_car", N)
        s.car("n", 9, "sedan_wreck", W)
    s.set("n", (4, 12)[i], 1, "cardboard_boxes"); s.set("s", (13, 2)[i], 1, "trash_bags")
    s.set("s", (9, 3)[i], 2, "road_sign[kind=speed]")
    for x, z in (((10, 5), (10, 8)), ((7, 7), (8, 4)))[i]: s.put(x, 1, z, "broken_glass_debris", over=False)
    s.green(6)


@road(MINOR, "straight", 1, 2)
def barricade(s, i):
    """Somebody held this street for a while."""
    r = minor(s)
    x = (7, 9)[i]
    for z in (3, 4, 5, 6): s.put(x, 1, z, "jersey_barrier[facing=west]")
    for z in (9, 10, 11, 12): s.put(x + 1, 1, z, f"sandbag[facing=west,layers=3,damaged={'true' if z == 10 else 'false'}]")
    s.put(x + 2, 1, 9, "sandbag[facing=north,layers=2]")
    s.put(x + 1, 1, 7, "oil_drum"); s.put(x + 2, 1, 5, "wood_debris[facing=east]"); s.put(x - 1, 1, 10, "czech_hedgehog")
    s.big(x + 4, 1, 4, "kei_van", E) if i == 0 else s.big(1, 1, 4, "kei_van", W)
    s.car("s", (1, 12)[i], ("kei_car", "kei_truck")[i])
    s.put((3, 13)[i], 1, 1, "crate_stack")
    machines(s, "s", (12, 3)[i], "red"); s.set("s", (4, 14)[i], 1, "street_bench")
    s.green(5)


@road(MINOR, "straight", 1, 2)
def fallen_wall(s, i):
    """A front has come down over half the road."""
    r = minor(s, cracks=6)
    x = (10, 5)[i]
    side = ("n", "s")[i]
    for dx in range(-3, 4):
        for deep in range(0, 7 - abs(dx)):
            cx, cz = s.at(side, x + dx, deep)
            if (cx, 1, cz) in s.cells or deep == 1 and abs(dx) == 3: continue
            if r.random() < .8: s.put(cx, 1, cz, stone(r, .38 if deep < 5 else .1))
    s.big_at(side, x - 1, 3, "broken_slab", over=True)
    s.car(("s", "n")[i], (3, 10)[i], "kei_car"); s.car(("s", "n")[i], (12, 1)[i], "kei_truck") if i == 0 else None
    s.set(side, (2, 13)[i], 1, "planter"); s.set(("s", "n")[i], 8, 1, "trash_bags")
    machines(s, ("s", "n")[i], (9, 5)[i], "white")
    s.green(5)


@road(MINOR, "straight", 1, 2)
def delivery(s, i):
    r = minor(s)
    s.car("n", (8, 3)[i], "box_truck_wreck", W, 4)
    s.put((7, 2)[i], 1, 1, "crate_stack"); s.set("n", (6, 10)[i], 1, "cardboard_boxes"); s.set("n", (6, 9)[i], 2, "paper_box_stack")
    s.car("s", (2, 9)[i], ("kei_car", "kei_van")[i]); s.set("s", (9, 4)[i], 2, "road_sign[kind=no_parking]")
    fence_off(s, "s", (10, 1)[i], (13, 3)[i]); s.set("s", (14, 13)[i], 1, "trash_cage")
    s.big_at("s", (11, 13)[i], 1, "bicycle") if i == 0 else None
    s.green(6)


@road(MINOR, "straight", 1, 2)
def green_street(s, i):
    """Nobody has come through here for years."""
    r = minor(s, cracks=9, holes=5, line=i == 0)
    s.car("n", (9, 4)[i], ("kei_truck", "kei_car")[i]); s.car("s", (3, 10)[i], ("kei_car", "kei_van")[i])
    for x, deep in (((2, 1), (13, 2), (5, 5)), ((12, 1), (3, 2), (12, 5)))[i]:
        for side in "ns":
            p = s.at(side, (x + (3 if side == "s" else 0)) % 16, deep)
            if (p[0], 1, p[1]) not in s.cells: s.put(p[0], 1, p[1], "shrub")
    for _ in range(9):
        x, z = r.randrange(16), r.choice((0, 2, 4, 6, 9, 11, 13, 15))
        if (x, 1, z) not in s.cells and (x, 2, z) not in s.cells and s.name(x, 0, z) != "road_curb": s.big(x, 1, z, "silver_grass", r.choice(B.SIDES))
    s.set("n", 7, 2, "guardrail"); s.set("n", 6, 2, "guardrail"); s.set("s", 9, 1, "street_bench")
    s.green(14)


@road(MINOR, "straight", 1, 2)
def phone(s, i):
    r = minor(s)
    x = (12, 4)[i]
    s.big_at("n", x, 1, "phone_booth"); s.set("n", x - 2, 1, "street_bench"); s.set("n", x + 1, 2, "post_box")
    s.car("n", (5, 8)[i], ("kei_van", "sedan_wreck")[i]); s.car("s", (11, 2)[i], "kei_car", E)
    s.set("s", 3, 1, "planter"); s.set("s", 9, 1, "planter"); machines(s, "s", (1, 11)[i], "red", "blue")
    s.wires(8, 3, 8, 12, 9)
    s.pole(8, 13, S, True, high=9); s.pole(8, 2, E, False)
    s.heap((2, 13)[i], 8, 1)
    s.green(7)


# ---- minor, joined --------------------------------------------------------------------------------------------------------------------
@road(MINOR, "end", 2)
def turning(s, i):
    r = minor(s)
    for z in range(5, 11): s.put(13, 1, z, "guardrail[facing=west]")
    s.put(13, 1, 11, "road_sign[kind=stop,facing=west]"); s.put(14, 1, 7, "shrub"); s.big(14, 1, 9, "silver_grass", N); s.put(14, 1, 5, "trash_cage[facing=west]")
    s.big(6, 1, 4, "kei_car", E); s.big(8, 1, 10, "kei_van", W); s.big(4, 1, 0, "drink_machine_red", S)
    s.heap(10, 7, 1); s.green(7)


@road(MINOR, "end")
def dump(s, i):
    r = minor(s, cracks=7, holes=3)
    s.heap(11, 6, 3, .35)
    s.put(12, 1, 10, "trash_bags[facing=west]"); s.put(13, 1, 10, "trash_bags[facing=north]"); s.put(13, 1, 11, "wood_debris[facing=west]")
    s.big(5, 1, 10, "kei_truck", W); s.put(9, 1, 2, "street_bench[facing=south]"); s.put(5, 1, 1, "planter[facing=south]")
    s.big(3, 1, 4, "kei_car", W); s.green(8)


@road(MINOR, "bend", 1, 3)
def corner(s, i):
    r = minor(s)
    if i == 0:
        s.big(9, 1, 6, "kei_van", N); s.big(3, 1, 10, "kei_car", W); s.put(12, 1, 11, "shrub")
        for z in (6, 7, 8, 9): s.put(13, 1, z, "guard_pipe[facing=west]")
    if i == 1:
        s.heap(10, 10, 2); s.big(4, 1, 4, "kei_truck", W); s.big(13, 1, 6, "phone_booth", W); s.put(6, 1, 14, "street_bench[facing=north]")
        s.put(8, 1, 14, "trash_bags[facing=north]")
    if i == 2:
        s.big(5, 1, 7, "sedan_wreck", E); s.big(10, 1, 1, "kei_car", S); s.put(13, 1, 9, "post_box[facing=west]")
        for x in (6, 7, 8, 9): s.put(x, 1, 13, "guardrail[facing=north]")
    s.put(2, 1, 1, "planter[facing=south]") if (2, 1, 1) not in s.cells else None
    s.green(7)


@road(MINOR, "t", 1, 4)
def side_street(s, i):
    r = minor(s)
    zebra(s, "n", 2, True, 1)
    s.drop_kerb(0, 0, 15, 3)
    s.put(3, 1, 1, "road_sign[kind=stop,facing=north]")
    if i == 0:
        s.big(2, 1, 10, "kei_car", W); s.big(10, 1, 10, "kei_van", W); machines_at(s, 5, 15, "red", "white")
        s.put(14, 1, 1, "trash_cage[facing=south]")
    if i == 1:
        s.big(6, 1, 6, "kei_van", E); s.big(9, 1, 8, "kei_car", S); s.put(9, 1, 14, "street_bench[facing=north]"); s.put(1, 1, 1, "planter")
        for x in (3, 4, 5, 6): s.put(x, 1, 13, "guard_pipe[facing=north]")
    if i == 2:
        s.heap(9, 9, 2); s.big(1, 1, 4, "kei_truck", W); s.put(6, 1, 13, "post_box[facing=north]"); s.put(7, 1, 14, "standing_board[facing=north]")
        s.big(12, 1, 10, "kei_car", E)
    if i == 3:
        for z in (5, 6, 7): s.put(4, 1, z, f"sandbag[facing=west,layers={3 if z < 7 else 2}]")
        for x in (9, 10, 11): s.put(x, 1, 4, "jersey_barrier[facing=north]")
        s.big(7, 1, 10, "box_truck_wreck", E); s.put(3, 1, 14, "trash_bags[facing=north]"); s.put(12, 1, 7, "oil_drum")
    s.green(6)


def machines_at(s, x, z, *colours, facing=N):
    for i, c in enumerate(colours): s.big(x + i, 1, z, f"drink_machine_{c}", facing)


@road(MINOR, "all", 1, 4)
def crossroads(s, i):
    r = minor(s)
    s.drop_kerb(0, 0, 15, 15)
    for side in ("wens", "ns", "we", "wens")[i]: zebra(s, side, 2, True, 1)
    if i == 0:
        s.big(6, 1, 5, "kei_car", E); s.big(9, 1, 7, "kei_van", S); s.put(1, 1, 1, "post_box[facing=south]"); s.put(14, 1, 14, "trash_bags[facing=west]")
    if i == 1:
        s.heap(8, 8, 2); s.big(4, 1, 0, "kei_truck", N); s.put(14, 1, 1, "road_sign[kind=one_way,facing=south]"); s.put(1, 1, 14, "road_sign[kind=stop,facing=west]")
        s.put(13, 1, 0, "planter")
    if i == 2:
        s.big(5, 1, 6, "sedan_wreck", E); s.put(4, 1, 9, "traffic_cone"); s.put(11, 1, 5, "traffic_cone"); s.put(10, 1, 9, "traffic_cone")
        s.big(10, 1, 12, "kei_van", N); s.put(1, 1, 1, "trash_cage[facing=south]")
    if i == 3:
        for x, z in ((6, 6), (7, 6), (8, 6), (9, 6)): s.put(x, 1, z, "jersey_barrier[facing=north]")
        for x, z in ((6, 9), (7, 9), (8, 9), (9, 9)): s.put(x, 1, z, "sandbag[facing=south,layers=3]")
        s.put(5, 1, 7, "sandbag[facing=west,layers=2]"); s.put(7, 1, 7, "crate_stack"); s.put(12, 1, 8, "czech_hedgehog")
    s.green(6)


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
@road(MAIN, "straight", 4, 3)
def avenue(s, i):
    r = main(s)
    s.car("n", (2, 9, 5)[i], ("sedan_wreck", "kei_van", "kei_car")[i]); s.car("s", (8, 2, 10)[i], ("kei_van", "sedan_wreck", "kei_truck")[i])
    s.big((11, 4, 1)[i], 1, (8, 6, 8)[i], ("kei_car", "kei_truck", "sedan_wreck")[i], (E, W, E)[i]) if i != 1 else s.big(12, 1, 8, "sedan_wreck", S)
    for x in range((9, 2, 11)[i], (13, 6, 15)[i]): s.set("n", x, 1, "guardrail")
    for x in range((1, 10, 2)[i], (5, 14, 6)[i]): s.set("s", x, 1, "guardrail")
    s.set("n", (5, 12, 8)[i], 1, "road_sign[kind=speed]"); s.set("s", (12, 6, 9)[i], 0, "trash_cage") if i != 0 else machines(s, "s", 12, "blue", "white")
    s.green(8)


@road(MAIN, "straight", 3, 2)
def bus(s, i):
    r = main(s)
    if i == 0: s.big(4, 1, 4, "bus_wreck", W)
    else: s.big(2, 1, 9, "bus_wreck", E)
    s.car(("s", "n")[i], (3, 9)[i], "kei_car"); s.set(("n", "s")[i], 6, 1, "bus_stop_sign")
    for k in range(3): s.set(("n", "s")[i], 9 + k, 0, "bus_shelter_seat")
    for x in range(10, 14): s.set(("s", "n")[i], x, 1, "guardrail")
    s.put((1, 13)[i], 1, (9, 5)[i], "traffic_cone"); s.heap((13, 2)[i], (9, 5)[i], 1)
    s.green(7)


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
    else: s.big(11, 1, 5, "kei_van", E)
    s.put(x - 1, 1, 7, "czech_hedgehog"); s.put(x, 1, 13, "warning_post")
    s.put((13, 14)[i], 1, 0, "crate_stack")
    s.set("s", (3, 3)[i], 1, "oil_drum"); s.put((4, 13)[i], 1, 10, "traffic_cone")
    s.car("s", (11, 3)[i], "kei_car") if i == 0 else None
    s.green(6)


@road(MAIN, "straight", 1, 2)
def sign_bridge(s, i):
    """A gantry with the direction board over the road."""
    r = main(s)
    x = 13
    for z in (1, 14):
        s.fill(x, 1, z, x, 6, z, "highway_girder")
    s.fill(x, 7, 1, x, 7, 14, "highway_girder")
    s.big(x - 1, 6, 4, ("gantry_sign_blue", "gantry_sign_green")[i], W); s.big(x + 1, 6, 9, ("gantry_sign_green", "gantry_sign_blue")[i], E)
    s.note("float", x - 1, 6, 4, x + 1, 7, 11)
    s.car("n", (3, 5)[i], ("kei_van", "kei_car")[i]); s.car("s", (4, 1)[i], ("kei_truck", "sedan_wreck")[i]); s.heap((13, 4)[i], 8, 2)
    for k in range(3, 7): s.set("s", k, 1, "guardrail")
    s.set("n", 11, 0, "planter"); s.set("n", 14, 0, "trash_bags")
    s.green(7)


@road(MAIN, "straight", 1, 2)
def footbridge(s, i):
    """A footbridge: up on one pavement, over, down on the other. Cover below, a view from above."""
    r = main(s)
    deck, x = 5, 10
    for z, toward in ((0, E), (15, E)):
        s.stairs(x - 5, 1, z, E, 5, 1, "weathered_concrete_stairs", head=2)
        s.put(x - 1, 1, z, "weathered_concrete"); s.put(x - 1, 2, z, "weathered_concrete"); s.put(x - 1, 3, z, "weathered_concrete"); s.put(x - 1, 4, z, "weathered_concrete")
    s.fill(x, deck, 0, x + 1, deck, 15, "highway_soffit")
    for z in (1, 14): s.fill(x + 1, 1, z, x + 1, deck - 1, z, "highway_girder")
    for z in range(0, 16):
        s.put(x + 1, deck + 1, z, "balcony_railing[facing=east]")
        if z not in (0, 15) and not (z == 8 and i): s.put(x, deck + 1, z, "balcony_railing[facing=west]")
    s.put(8, 6, 14, None); s.wires(1, 1, 15, 1)
    s.car("n", (2, 3)[i], ("kei_van", "kei_car")[i])
    s.car("s", (4, 5)[i], ("kei_car", "sedan_wreck")[i])
    s.put(12, 1, 6, stone(r, 1)); s.heap(13, 9, 1); s.set("s", 14, 0, "trash_bags")
    s.green(7)


@road(MAIN, "straight", 3)
def wide_green(s, i):
    r = main(s, cracks=10, holes=6)
    for x in range(1, 16, 2):
        z = r.choice((6, 7, 8, 9))
        if (x, 1, z) not in s.cells and (x, 2, z) not in s.cells: s.big(x, 1, z, "silver_grass", r.choice(B.SIDES))
    s.big(3, 1, 9, "kei_van", W); s.big(9, 1, 4, "ambulance", W); s.set("n", 5, 0, "planter"); s.put(13, 1, 10, "shrub"); s.put(2, 1, 5, "shrub")
    s.green(16)


@road(MAIN, "end", 1, 2)
def last_block(s, i):
    r = main(s, cracks=7, holes=3)
    for z in range(4, 12): s.put(13, 1, z, "guardrail[facing=west]") if z != 8 else None
    s.big(6, 1, 4, ("kei_car", "kei_van")[i], W); s.big(8, 1, (9, 10)[i], ("sedan_wreck", "kei_truck")[i], E); s.heap(11, 7, 1)
    s.put(14, 1, 5, "shrub"); s.put(14, 1, 9, "shrub"); s.big(14, 1, 7, "silver_grass", W); s.put(10, 1, 1, "street_bench[facing=south]")
    s.green(8)


@road(MAIN, "bend", 1, 2)
def wide_corner(s, i):
    r = main(s, cracks=6, holes=2)
    for k in range(6, 13): s.put(13, 1, k - 1, "guardrail[facing=west]"); s.put(k - 1, 1, 13, "guardrail[facing=north]")
    if i == 0: s.big(8, 1, 5, "kei_van", S); s.big(2, 1, 9, "sedan_wreck", W); s.heap(11, 11, 1)
    else: s.big(4, 1, 5, "box_truck_wreck", E); s.heap(9, 9, 2)
    s.put(1, 1, 0, "trash_bags"); s.green(8)


def signals(s, sides):
    """A traffic light for each arm, on the pole at the far corner, over the road."""
    p, q = s.road.pole, 15 - s.road.pole
    for side in sides:
        x, z, dx, dz, f = {"w": (q, q, 0, -1, W), "n": (p, q, 1, 0, N), "s": (q, p, -1, 0, S), "e": (p, p, 0, 1, E)}[side]
        if s.name(x, 5, z) is None: continue
        for k in (1, 2): s.put(x + dx * k, 6, z + dz * k, f"signal_arm[facing={f}]")
        s.put(x + dx * 3, 6, z + dz * 3, f"traffic_light[facing={f},kind=car]")
        s.note("float", x, 6, z, x + dx * 3, 6, z + dz * 3)


@road(MAIN, "t", 1, 3)
def main_t(s, i):
    r = main(s)
    s.drop_kerb(0, 0, 2, 2); s.drop_kerb(13, 0, 15, 2)
    zebra(s, "n", 2, False, 0); signals(s, "wen")
    if i == 0: s.big(6, 1, 8, "sedan_wreck", E); s.big(10, 1, 4, "kei_car", S); s.put(5, 1, 14, "street_bench[facing=north]")
    if i == 1: s.big(3, 1, 9, "bus_wreck", E); s.heap(9, 5, 1); s.put(12, 1, 14, "trash_cage[facing=north]")
    if i == 2:
        s.heap(7, 7, 2); s.big(11, 1, 10, "kei_truck", W); s.big(2, 1, 4, "kei_van", W)
        for x in range(5, 10): s.put(x, 1, 14, "guardrail[facing=north]")
    s.green(8)


@road(MAIN, "all", 1, 3)
def main_crossing(s, i):
    r = main(s)
    s.drop_kerb(0, 0, 15, 15)
    for side in "wens": zebra(s, side, 2, False, 0)
    signals(s, "wens")
    if i == 0: s.big(6, 1, 5, "kei_van", E); s.big(9, 1, 8, "sedan_wreck", S); s.put(5, 1, 9, "traffic_cone"); s.put(1, 1, 0, "post_box[facing=south]")
    if i == 1: s.big(3, 1, 6, "bus_wreck", E); s.heap(10, 10, 1); s.put(14, 1, 0, "trash_bags")
    if i == 2:
        s.heap(8, 7, 2); s.big(4, 1, 9, "kei_car", N); s.big(10, 1, 10, "kei_truck", E)
        for x in (5, 6, 7): s.put(x, 1, 4, "jersey_barrier[facing=north]")
    s.green(8)


@road(MAIN, "none")
def main_square(s, i):
    corner_square(s, i)


# ---- alley ---------------------------------------------------------------------------------------------------------------------------------
def garden_wall(s, side, x0, x1, deep=4, high=1, gaps=(), what="weathered_concrete_wall"):
    for x in range(x0, x1 + 1):
        cx, cz = s.at(side, x, deep)
        if x in gaps or (cx, 1, cz) in s.cells: continue
        s.fill(cx, 1, cz, cx, high, cz, what)


@road(ALLEY, "straight", 1, 3)
def back_lane(s, i):
    r = alley(s)
    garden_wall(s, "n", *((3, 8), (6, 12), (2, 6))[i]); garden_wall(s, "s", *((6, 13), (1, 5), (8, 14))[i])
    s.put((5, 9, 4)[i], 1, 3, "shrub"); s.put((7, 11, 3)[i], 1, 3, "shrub"); s.put((8, 3, 12)[i], 1, 12, "shrub"); s.put((11, 2, 10)[i], 1, 13, "shrub")
    s.big((10, 1, 9)[i], 1, (2, 2, 2)[i], ("kei_car", "kei_van", "kei_truck")[i], (E, W, E)[i])
    s.big_at("s", (2, 9, 4)[i], 3, "bicycle")
    s.set("s", (4, 7, 6)[i], 4, "trash_bags"); s.set("n", (12, 14, 14)[i], 4, "planter"); s.set("s", (1, 13, 1)[i], 2, "laundry_rack")
    s.lamp_post((14, 8, 7)[i], 12, N, 5)
    s.heap((6, 12, 12)[i], 8, 1); s.put((1, 4, 11)[i], 1, 6, weed(r))


@road(ALLEY, "straight", 1, 2)
def lane_of_things(s, i):
    r = alley(s, holes=2)
    s.big_at("n", (4, 9)[i], 3, "drink_machine_red"); s.big_at("n", (5, 10)[i], 3, "drink_machine_blue")
    for k, x in enumerate(((8, 9, 10), (3, 4, 5))[i]): s.set("n", x, 4, ("planter", "standing_board", "planter")[k])
    s.big((9, 2)[i], 1, 9, ("kei_van", "kei_car")[i], (W, E)[i])
    s.set("s", (3, 11)[i], 3, "washing_machine"); s.set("s", (4, 12)[i], 3, "cardboard_boxes"); s.set("s", (6, 14)[i], 4, "trash_cage")
    s.put((13, 13)[i], 1, 3, "shrub"); s.put((5, 9)[i], 1, 13, "shrub"); s.lamp_post((2, 1)[i], 12, N, 5)
    garden_wall(s, "s", (7, 6)[i], (8, 9)[i]); s.heap((2, 14)[i], 6, 1)


@road(ALLEY, "straight", 1, 2)
def overgrown_lane(s, i):
    r = alley(s, cracks=6, holes=6)
    garden_wall(s, "n", 2, 13, gaps=(5, 6, 9) if i else (3, 8, 9)); garden_wall(s, "s", 2, 7) if i else garden_wall(s, "s", 9, 14)
    for _ in range(16):
        x, z = r.randrange(16), r.choice((1, 2, 3, 6, 9, 11, 12, 13, 14))
        if (x, 1, z) in s.cells or (x, 2, z) in s.cells: continue
        if r.random() < .4: s.put(x, 1, z, "shrub")
        else: s.big(x, 1, z, "silver_grass", r.choice(B.SIDES))
    s.big((4, 8)[i], 1, 8, ("kei_truck", "kei_car")[i], (W, E)[i], over=True)
    s.heap((12, 3)[i], 7, 1)
    s.green(4)


def stall(s, side, x, wide, wall, roof, seen, shut=False):
    """A stall of posts and tin, three deep and as wide as told, that narrows the lane to six: a counter to the lane, a way in at its left end.
    Behind it two rows stay free along the houses, so no door opens on its back."""
    for i in range(wide):
        for y in (1, 2): s.set(side, x + i, 2, wall, "house", y)
        for deep in range(2, 5): s.set(side, x + i, deep, roof, y=3)
        if 0 < i < wide - 1:
            s.set(side, x + i, 4, wall if shut else "izakaya_counter")
            if shut: s.set(side, x + i, 4, wall, y=2)
            elif i % 2: s.set(side, x + i, 5, "bar_stool")
    for i in (0, wide - 1):
        for y in (1, 2): s.set(side, x + i, 4, "pier_piling[axis=y]", y=y)
    s.set(side, x + wide - 1, 3, wall, "east"); s.set(side, x + wide - 1, 3, wall, "east", 2)
    for i, what in enumerate(seen): s.set(side, x + wide - 2 - i, 3, what)


@road(ALLEY, "straight", 2, 3)
def stalls(s, i):
    """Where the quarter used to eat after work: stalls on both sides of what is left of the lane, lanterns over it."""
    r = alley(s)
    rust, blue, tin = "town_corrugated_rust", "town_corrugated_blue", "roof_tin_red_slab"
    stall(s, "n", (2, 8, 1)[i], (6, 6, 5)[i], (rust, blue, rust)[i], tin, (("kitchen_counter", "crate_stack"), ("cardboard_boxes", "oil_drum"), ("kitchen_counter", "oil_drum"))[i])
    stall(s, "s", (8, 1, 7)[i], (6, 5, 6)[i], (blue, rust, "town_wood_siding")[i], tin, (("crate_stack", "oil_drum"), ("kitchen_counter", "crate_stack"), ("cardboard_boxes", "crate_stack"))[i], shut=i == 1)
    if i == 2: stall(s, "n", 10, 5, "town_wood_siding", tin, ("crate_stack", "oil_drum"), shut=True)
    x = (9, 6, 6)[i]
    s.wires(x, 3, x, 12, 6)
    for z in ((5, 8, 10), (6, 9), (5, 7, 10))[i]: s.put(x, 5, z, "lantern_red[facing=east]"); s.note("float", x, 5, z, x, 5, z)
    s.big_at("n", (10, 4, 7)[i], 3, ("drink_machine_red", "drink_machine_blue", "drink_machine_white")[i]); s.big_at("s", (4, 9, 3)[i], 3, "bicycle")
    s.set("s", (2, 7, 1)[i], 4, "trash_bags"); s.set("n", (13, 6, 8)[i], 4, "planter"); s.set("s", (5, 12, 14)[i], 4, "trash_cage"); s.set("n", (11, 2, 6)[i], 4, "standing_board")
    s.lamp_post((15, 14, 5)[i], 12, N, 5)
    s.big((11, 2, 9)[i], 1, 7, "kei_truck", W) if i != 1 else s.heap(12, 7, 1)
    for _ in range(6):
        cx, cz = r.randrange(16), r.choice((1, 6, 7, 8, 9, 14))
        if (cx, 1, cz) not in s.cells: s.put(cx, 1, cz, weed(r))


@road(ALLEY, "end", 1, 2)
def blind_alley(s, i):
    r = alley(s, holes=2)
    for z in range(4, 12):
        if z != (6, 9)[i]: s.put(12, 1, z, "weathered_concrete_wall")
    s.put(11, 1, 5, "trash_bags[facing=west]"); s.put(13, 1, 6, "shrub"); s.put(13, 1, 9, "shrub"); s.put(11, 1, 10, "wood_debris[facing=west]")
    s.big((4, 6)[i], 1, 8, ("kei_van", "kei_car")[i], W); s.big_at("n", (3, 5)[i], 3, "drink_machine_white"); s.put((9, 8)[i], 1, 3, "shrub"); s.heap((8, 3)[i], 6, 1)
    s.put(9, 1, 12, "washing_machine[facing=north]")


@road(ALLEY, "bend", 1)
def lane_corner(s, i):
    r = alley(s)
    for k in range(5, 12): s.put(12, 1, k, "weathered_concrete_wall") if k != 7 else None; s.put(k, 1, 12, "weathered_concrete_wall") if k != 8 else None
    s.put(13, 1, 10, "shrub"); s.put(9, 1, 13, "shrub"); s.big(8, 1, 5, "kei_van", S); s.put(3, 1, 3, "shrub"); s.put(3, 1, 11, "trash_cage[facing=north]")


@road(ALLEY, "t", 1, 2)
def lane_t(s, i):
    r = alley(s)
    garden_wall(s, "s", 4, 11, gaps=(7, 8)); s.put((5, 10)[i], 1, 13, "shrub"); s.put((3, 12)[i], 1, 3, "shrub")
    s.big((5, 7)[i], 1, 8, ("kei_car", "kei_truck")[i], (E, W)[i]); s.put((12, 3)[i], 1, 4, "trash_bags"); s.heap(12, 6, 1)


@road(ALLEY, "none", 1)
def yard(s, i):
    """A bit of ground between houses that no lane leads to."""
    s.bed(pavement="road_gravel_shoulder")
    for x, z in ((3, 4), (12, 3), (4, 12)): s.put(x, 1, z, "shrub")
    s.put(7, 1, 7, "laundry_rack"); s.put(8, 1, 4, "washing_machine[facing=south]"); s.put(11, 1, 10, "crate_stack"); s.put(5, 1, 9, "trash_bags[facing=east]"); s.big(9, 1, 12, "bicycle", N)
    for _ in range(14):
        x, z = s.rng.randrange(16), s.rng.randrange(16)
        if (x, 1, z) not in s.cells: s.put(x, 1, z, weed(s.rng))


@road(ALLEY, "all", 1)
def lane_crossing(s, i):
    r = alley(s)
    for x, z in ((3, 3), (12, 3), (3, 12), (12, 12)): s.put(x, 1, z, "shrub")
    s.big(6, 1, 6, "kei_car", S); s.put(4, 1, 4, "road_sign[kind=stop,facing=west]"); s.heap(10, 10, 1)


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
    for z in (2, 13):
        for y in (WIRES, LOW_WIRES): s.wires(0, z, 1, z, y)
        s.put(1, 0, z, "sidewalk_paver"); s.pole(1, z, E)
    s.put(1, 1, a - 2, "road_sign[kind=stop,facing=west]") if a - 2 != 2 else s.put(1, 1, a - 1, "road_sign[kind=stop,facing=west]")
    return s


def slope(kind, i):
    """A flight of steps as wide as the road, up to the next level at x 0: six up, two landings, a rail down the middle."""
    s = Street(f"{kind.key}/steps_{i + 1}", kind, "straight")
    s.bed(); s.age(2, 0, 1, 0)
    for x in range(14): s.fill(x, 0, 0, x, 0, 15, "weathered_concrete")
    step = {13: 1, 12: 2, 11: 3, 7: 4, 6: 5, 5: 6}
    top = 0
    for x in range(13, -1, -1):
        top = step.get(x, top)
        for z in range(16):
            s.fill(x, 1, z, x, top - 1 if x in step else top, z, "weathered_concrete") if (top > 1 or x not in step) else None
            if x in step: s.put(x, top, z, "weathered_concrete_stairs[facing=west]")
    for x in range(5):
        for z in range(16):
            edge = kind.a - 1, kind.b + 1
            s.put(x, 6, z, "asphalt_road" if kind.a <= z <= kind.b else f"road_curb[facing={S if z < 8 else N}]" if kind.kerb and z in edge else "sidewalk_paver")
    for z in range(16):
        for x in range(8, 11): s.put(x, 3, z, mix((5, "weathered_concrete"), (1, "road_gravel_shoulder")))
    for x, y in ((13, 2), (12, 3), (11, 4), (10, 4), (9, 4), (8, 4), (7, 5), (6, 6), (5, 7)):
        for z in (7,): s.put(x, y, z, "guard_pipe[facing=north]")
    r = s.rng
    if i == 0:
        s.put(9, 4, 2, "planter"); s.put(9, 4, 13, "street_bench[facing=north]"); s.put(2, 7, 1, "planter"); s.put(10, 4, 11, "trash_bags[facing=north]"); s.put(3, 7, 12, "jersey_barrier[facing=west]"); s.put(3, 7, 11, "jersey_barrier[facing=west]")
    else:
        s.put(9, 4, 4, stone(r, 1)); s.put(8, 4, 5, stone(r, 0)); s.put(10, 4, 4, stone(r, 0)); s.put(9, 4, 12, "shrub"); s.put(3, 7, 3, "trash_cage[facing=south]"); s.put(2, 7, 10, "traffic_cone")
    for _ in range(9):
        x, z = r.choice((8, 9, 10)), r.randrange(16)
        if (x, 4, z) not in s.cells: s.put(x, 4, z, weed(r))
    for y in (WIRES, LOW_WIRES):
        s.wires(1, kind.pole, 15, kind.pole, y)
    s.pole(0, kind.pole, E); s.fill(0, 1, kind.pole, 0, 5, kind.pole, "weathered_concrete"); s.put(0, 6, kind.pole, "sidewalk_paver"); s.put(0, 7, kind.pole, "utility_pole_base")
    s.fill(0, 1, 2, 3, 4, 13, None)       # hollow under the top: the test of a town counts what steps may take
    s.meta = {"z1": 0, "z2": 15}
    s.open, s.climbs, s.counted = "we", True, False
    return s


def flight():
    """Steel steps set up in the road where a higher street ends at a wall: laid over the road, one above the ground."""
    s = Street("steps/flight", MINOR, "straight")
    s.fill(0, 0, 0, 15, 0, 15, "asphalt_road")
    s.stairs(5, 1, 7, W, 6, 2, "steel_stairs", head=3)
    for x in (3, 1):
        for z in (7, 8): s.fill(x, 1, z, x, 5 - x, z, "highway_girder")
    s.meta = {"z1": 5, "z2": 10}
    s.climbs, s.counted = True, False
    return s
