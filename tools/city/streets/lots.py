"""Lots without a house. A part of one brings its own ground (y 0; `ground` in its meta, apoc-city's change LOTS to the engine) and is
not turned, so it must be open on all sides: no telling where the street is."""
from lib import blocks as B
from lib.canvas import E, N, S, W, look
from kits.outskirts import SOIL, patch, tent, tree, yard
from .kit import Road, Street, stone, weed

LOT = Road("lot", 0, 0, kerb=False)
LOTS = []
EARTH = look("road_gravel_shoulder")      # where the engine lays ground by itself


def lot(weight=1, towns=("shops", "centre", "homes")):
    def take(f):
        LOTS.append((f.__name__, weight, towns, f)); return f
    return take


def lots():
    """[(weight, kinds of town, Street)]"""
    out = []
    for name, weight, towns, f in LOTS:
        s = Street(f"lot/{name}", LOT, "all")
        yard(s, 0, 0, 15, 15, grass=.16, dirt=.12); s.counted = False; s.meta = {"ground": True}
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
    s.put(4, 1, 5, "crate_stack"); s.put(11, 1, 10, "jersey_barrier[facing=west]"); s.put(11, 1, 9, "jersey_barrier[facing=west]"); s.put(8, 1, 3, "oil_drum")
    s.put(9, 1, 3, "oil_drum"); s.big(5, 1, 9, "kei_truck", E); s.put(12, 1, 5, "trash_bags[facing=west]")
    grass(s, 26)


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
            s.put(x, 0, z, SOIL)
            if r.random() < .55: s.put(x, 1, z, "planter[facing=south]" if r.random() < .05 else r.choice(("shrub", "weeds[variant=3]", "weeds[variant=0]", "weeds[variant=1]")))
    s.put(1, 1, 2, "oil_drum"); s.put(1, 1, 3, "crate_stack"); s.put(14, 1, 8, "street_bench[facing=west]"); s.put(14, 1, 12, "laundry_rack[facing=north]"); s.heap(7, 14, 1)
    s.put(1, 1, 4, "industrial_toolbox[facing=east]"); s.put(14, 1, 9, "cardboard_boxes[facing=west]")
    s.fill(3, 1, 8, 5, 1, 8, "jersey_barrier[facing=north]")


@lot(3)
def playground(s, r):
    """A swing, a hill of concrete to slide from, sand, a bench under a tree."""
    for x, z in ((3, 11), (12, 4), (8, 8)): patch(s, x, z, 14, SOIL)
    # the hill: stairs on two sides, a slide on the third, pipes through it
    s.fill(8, 1, 9, 13, 1, 13, "weathered_concrete"); s.fill(9, 2, 9, 12, 2, 12, "weathered_concrete"); s.fill(9, 3, 9, 12, 3, 11, "weathered_concrete")
    for i in range(3): s.fill(7 + i, 1 + i, 10, 7 + i, 1 + i, 11, "weathered_concrete_stairs[facing=east]")
    for i in range(3): s.fill(11, 3 - i, 12 + i, 12, 3 - i, 12 + i, "quay_concrete_stairs[facing=north]")
    s.fill(10, 1, 9, 12, 2, 10, None); s.fill(8, 1, 9, 9, 2, 9, "weathered_concrete"); s.put(9, 4, 9, "guard_pipe[facing=north]"); s.fill(10, 4, 9, 12, 4, 9, "guard_pipe[facing=north]")
    # the swing, one seat gone
    for x in (2, 7): s.fill(x, 1, 4, x, 3, 4, "pier_piling[axis=y]")
    s.fill(2, 4, 4, 7, 4, 4, "pier_piling[axis=x]")
    for x in (4, 6): s.fill(x, 2, 4, x, 3, 4, "chain[axis=y]"); s.put(x, 1, 4, "pier_timber_slab[type=top]") if x == 4 else None
    # sand, a bench, the lamp, a tricycle's worth of things
    s.fill(2, 0, 8, 5, 0, 12, "gravel"); s.ring(1, 7, 6, 13, 1, 1, "pier_timber_slab[type=bottom]"); s.put(1, 1, 10, None); s.put(6, 1, 9, None); s.put(4, 1, 10, "wood_debris[facing=south]")
    tree(s, 13, 3, 5, 2, "oak_leaves", .15); s.put(11, 1, 2, "street_bench[facing=south]"); s.put(10, 1, 2, "mall_trash_bin[facing=south]"); s.big(9, 1, 6, "bicycle", S); s.put(14, 1, 7, "trash_bags[facing=west]"); s.put(1, 1, 1, "standing_board[facing=south]")
    grass(s, 7)


@lot(2)
def shrine(s, r):
    """The god of the quarter, still in his house: a gate, a path, two trees older than the street."""
    s.fill(7, 0, 5, 8, 0, 15, "weathered_concrete"); patch(s, 7, 12, 5, "road_gravel_shoulder", ("weathered_concrete",))
    red = "stripped_mangrove_log"
    for x in (5, 10): s.fill(x, 1, 12, x, 4, 12, f"{red}[axis=y]")
    s.fill(4, 5, 12, 11, 5, 12, f"{red}[axis=x]"); s.fill(5, 3, 12, 10, 3, 12, f"{red}[axis=x]"); s.fill(4, 6, 12, 11, 6, 12, "polished_blackstone_slab[type=bottom]"); s.put(5, 1, 12, "polished_blackstone"); s.put(10, 1, 12, "polished_blackstone")
    # his house on its base, a box for coins, two lanterns of stone
    s.fill(5, 1, 1, 10, 1, 5, "quay_concrete"); s.fill(7, 1, 5, 8, 1, 5, "quay_concrete_stairs[facing=north]"); s.fill(6, 2, 2, 9, 3, 3, "town_wood_siding"); s.gable_roof(5, 1, 10, 4, 4, "x", "roof_tile_grey", end="town_wood_siding")
    s.clear(7, 2, 3, 8, 3, 3); s.put(7, 2, 3, "tansu[facing=south]"); s.put(8, 2, 3, "floor_cushion[facing=south]"); s.fill(5, 4, 4, 5, 4, 4, "roof_tile_grey_stairs[facing=north]")
    for x in (5, 10): s.fill(x, 2, 4, x, 3, 4, "pier_piling[axis=y]")
    for x in (4, 11): s.put(x, 1, 8, "cobblestone_wall"); s.put(x, 2, 8, "chiseled_stone_bricks"); s.put(x, 3, 8, "stone_brick_slab")
    tree(s, 2, 4, 7, 3, "dark_oak_leaves", .08); tree(s, 13, 9, 6, 2, "oak_leaves", .12)
    s.put(12, 1, 3, "cardboard_boxes[facing=west]"); s.put(9, 1, 8, "leaf_litter[facing=south]"); s.put(6, 1, 9, "leaf_litter[facing=east]"); s.put(13, 1, 13, "street_bench[facing=north]"); s.put(3, 1, 11, "crate_stack"); s.put(2, 1, 13, "planter[facing=south]")
    grass(s, 8)


@lot(1)
def picket(s, r):
    """A dozen soldiers slept here for a week: one tent, a ring of sandbags, wire."""
    tent(s, 4, 3, 9, 7, door=[(S, 7)], torn=2); s.put(5, 1, 4, "bunk_bed_frame[facing=south]"); s.put(5, 1, 5, "bunk_bed_frame[facing=south]"); s.put(8, 1, 4, "steel_footlocker[facing=south]"); s.put(6, 1, 4, "ration_box[facing=south]"); s.put(8, 1, 6, "folding_chair[facing=west]")
    for x, z, f in ((4, 12, W), (4, 11, W), (5, 13, S), (6, 13, S), (7, 13, S), (10, 13, S), (11, 12, E), (11, 11, E)): s.put(x, 1, z, f"sandbag[damaged={'true' if r.random() < .3 else 'false'},facing={f},layers=3]")
    for x in range(1, 6): s.put(x, 1, 15, "razor_wire[facing=south]")
    for z in range(9, 13): s.put(14, 1, z, "razor_wire[facing=east]")
    s.big(11, 1, 2, "army_truck", S) if r.random() < .5 else s.big(12, 1, 3, "kei_van", S); s.put(3, 1, 9, "field_generator[facing=south,state=broken]"); s.put(2, 1, 9, "fuel_jerrycan[facing=south]"); s.put(8, 1, 10, "czech_hedgehog"); s.put(7, 1, 11, "wood_debris[facing=south]"); s.put(10, 1, 9, "body_bag[facing=south]"); s.put(1, 1, 4, "transit_case[facing=east]"); s.put(1, 1, 5, "crate_stack")
    grass(s, 6)


@lot(2)
def square(s, r):
    """Paving round one big tree, benches, a telephone nobody answers."""
    s.fill(0, 0, 0, 15, 0, 15, "sidewalk_paver")
    for x, z in ((2, 3), (12, 12), (4, 13), (13, 4)): patch(s, x, z, 12, r.choice(("road_gravel_shoulder", "grass_block")), ("sidewalk_paver",))
    s.ring(5, 5, 10, 10, 1, 1, "weathered_concrete"); s.fill(6, 0, 6, 9, 0, 9, SOIL); s.put(7, 1, 5, None); s.put(8, 1, 10, None)
    for x, z in ((7, 7), (8, 7), (7, 8), (8, 8)): s.fill(x, 1, z, x, 5, z, "pier_piling[axis=y]")
    tree(s, 7, 7, 7, 4, "oak_leaves", .25)
    for x, z, f in ((6, 12, S), (9, 3, N), (3, 7, W), (12, 8, E)): s.put(x, 1, z, f"street_bench[facing={f}]")
    s.big(13, 1, 2, "phone_booth", W); s.big(2, 1, 13, "drink_machine_red", S); s.big(3, 1, 13, "drink_machine_white", S); s.put(4, 1, 13, "mall_trash_bin[facing=south]"); s.big(11, 1, 13, "bicycle", S); s.big(11, 1, 14, "bicycle", S)
    s.put(2, 1, 9, "cardboard_boxes[facing=east]"); s.put(13, 1, 10, "planter[facing=south]"); s.put(3, 1, 2, "planter[facing=south]"); s.lamp_post(13, 13, W)
    grass(s, 5)
