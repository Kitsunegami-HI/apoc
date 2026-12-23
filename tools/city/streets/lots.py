"""Lots without a house. The engine lays ground at y 0 (a mix of grass, dirt and gravel, GRASS in town.py) and sets the part on it;
it is not turned, so it must be open on all sides: no telling where the street is."""
from lib import blocks as B
from lib.canvas import E, N, S, W, mix
from .kit import Road, Street, stone, weed

LOT = Road("lot", 0, 0, kerb=False)
LOTS = []
EARTH = mix((9, "road_gravel_shoulder"), (4, "grass_block"), (1, "coarse_dirt"))      # ours is dull; more of the bright grass would shout


def lot(weight=1, towns=("shops", "centre", "homes")):
    def take(f):
        LOTS.append((f.__name__, weight, towns, f)); return f
    return take


def lots():
    """[(weight, kinds of town, Street)]"""
    out = []
    for name, weight, towns, f in LOTS:
        s = Street(f"lot/{name}", LOT, "all")
        s.fill(0, 0, 0, 15, 0, 15, EARTH); s.counted = False
        f(s, s.rng)
        for _ in range(26):
            x, z = s.rng.randrange(16), s.rng.randrange(16)
            if (x, 1, z) not in s.cells: s.put(x, 1, z, weed(s.rng))
        out.append((weight, towns, s))
    return out


def grass(s, many):
    r = s.rng
    for _ in range(many):
        x, z = r.randrange(16), r.randrange(16)
        if (x, 1, z) in s.cells or (x, 2, z) in s.cells: continue
        if r.random() < .3: s.put(x, 1, z, "shrub")
        else: s.big(x, 1, z, "silver_grass", r.choice(B.SIDES))


@lot(2)
def pulled_down(s, r):
    """A house was here: a stump of its walls, its heap, its bath."""
    for x0, z0, x1, z1 in ((3, 3, 8, 3), (3, 3, 3, 9), (12, 6, 12, 12), (7, 12, 12, 12)):
        for x in range(x0, x1 + 1):
            for z in range(z0, z1 + 1):
                h = r.choice((0, 1, 1, 2))
                for y in range(1, h + 1): s.put(x, y, z, "town_block_wall")
    s.heap(8, 7, 3, .4); s.big(5, 1, 10, "broken_slab", S); s.put(5, 1, 5, "washing_machine[facing=south]"); s.put(10, 1, 10, "wood_debris[facing=west]"); s.put(4, 1, 4, "cardboard_boxes[facing=east]")
    s.put(10, 1, 4, "roof_debris[facing=west]")
    grass(s, 5)


@lot(2)
def parking(s, r):
    """A few places to park by the month, cars that were never fetched."""
    s.fill(1, 0, 1, 14, 0, 14, "asphalt_road")
    for x in (1, 5, 9, 13):
        for z in (2, 3, 4, 11, 12, 13): s.put(x, 0, z, "road_line_white[facing=east]")
    s.big(3, 1, 1, "kei_car", S); s.big(10, 1, 1, "kei_van", N); s.big(6, 1, 11, "sedan_wreck", N); s.big(11, 1, 11, "kei_truck", S)
    for x in (3, 7, 11): s.put(x, 1, 6, "traffic_cone") if r.random() < .6 else None
    s.big(14, 1, 7, "drink_machine_red", W); s.big(14, 1, 8, "drink_machine_blue", W); s.put(1, 1, 8, "road_sign[kind=no_parking,facing=west]")
    s.heap(5, 8, 1); s.lamp_post(8, 7, S); s.put(14, 1, 9, "trash_cage[facing=west]")


@lot(2)
def overgrown(s, r):
    """Years of grass, and pipes for a drain nobody laid."""
    grass(s, 26)
    s.put(4, 1, 5, "crate_stack"); s.put(11, 1, 10, "jersey_barrier[facing=west]"); s.put(11, 1, 9, "jersey_barrier[facing=west]"); s.put(8, 1, 3, "oil_drum")
    s.put(9, 1, 3, "oil_drum"); s.big(5, 1, 9, "kei_truck", E, over=True)


@lot(1)
def dumped(s, r):
    """Where the street brought what it no longer wanted."""
    s.heap(7, 7, 2, .3)
    for x, z, what in ((4, 5, "washing_machine[facing=south]"), (5, 5, "washing_machine[facing=east]"), (10, 5, "trash_bags[facing=west]"), (10, 6, "trash_bags[facing=north]"), (4, 9, "trash_cage[facing=west]"),
                       (10, 9, "tv_old[facing=south]"), (9, 10, "paper_box_stack[facing=south]"), (5, 10, "wood_debris[facing=south]"), (11, 8, "oil_drum")): s.put(x, 1, z, what)
    s.big(2, 1, 11, "sedan_wreck", E); s.big(12, 1, 2, "kei_car", S); grass(s, 9)


@lot(2, ("homes", "shops"))
def vegetables(s, r):
    """Rows somebody kept up for a while after the shops shut."""
    for z in (3, 5, 7, 10, 12):
        for x in range(2, 14):
            s.put(x, 0, z, "coarse_dirt")
            if r.random() < .55: s.put(x, 1, z, "planter[facing=south]" if r.random() < .05 else r.choice(("shrub", "weeds[variant=3]", "weeds[variant=0]", "weeds[variant=1]")))
    s.put(1, 1, 2, "oil_drum"); s.put(1, 1, 3, "crate_stack"); s.put(14, 1, 8, "street_bench[facing=west]"); s.put(14, 1, 12, "laundry_rack[facing=north]"); s.heap(7, 14, 1)
    s.fill(3, 1, 8, 5, 1, 8, "jersey_barrier[facing=north]")
