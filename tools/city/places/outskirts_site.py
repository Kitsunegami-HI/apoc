"""A building that was never finished: a frame of concrete three floors high behind its scaffold, iron sticking out of the top; the larger
site has the site office and a crane one can climb, the highest thing in a town of houses."""
from kits.outskirts import SOIL, fence, flip, green, litter, mound, patch, pile, yard
from lib.canvas import E, N, S, W, Canvas, Place

TOWNS = {"homes": 1, "shops": 2, "centre": 1, "edge": 4}
FRAME = "weathered_concrete"


def frame(c, i):
    """Fourteen by eleven, floors four apart, a stair that turns in the back corner, one bay of the top floor still open to the bars."""
    r = c.rng
    xs, zs = (1, 7, 14), (1, 6, 11)
    c.fill(1, 0, 1, 14, 0, 11, FRAME)
    for f in range(3):
        y = 4 * f
        for x in xs:
            for z in zs: c.fill(x, y + 1, z, x, y + 3, z, FRAME)
        c.fill(1, y + 4, 1, 14, y + 4, 11, FRAME)
    c.fill(8, 12, 2, 13, 12, 5, None); c.fill(8, 12, 6, 14, 12, 11, None); c.fill(14, 12, 2, 14, 12, 5, None)          # the top floor stops halfway
    for z in (3, 8, 10): c.put(8, 12, z, "rebar_burst[facing=east]")
    for y in range(9, 13): c.back(8, y, 6, W, "caged_ladder")
    for x in xs:
        for z in zs:
            if x < 14 or z == 1: c.put(x, 13, z, "rebar_burst[facing=up]")
    c.fill(14, 9, 6, 14, 11, 6, None); c.put(14, 9, 6, "rebar_burst[facing=up]"); c.fill(14, 10, 11, 14, 11, 11, None); c.put(14, 10, 11, "rebar_burst[facing=up]"); c.fill(8, 12, 1, 14, 12, 1, FRAME)
    # walls of block, some of them begun
    for x0, x1, z, y, h in ((2, 6, 1, 1, 3), (8, 13, 1, 1, 2), (2, 6, 1, 5, 2), (2, 4, 11, 5, 1), (10, 13, 11, 5, 1), (8, 13, 1, 9, 1)): c.fill(x0, y, z, x1, y + h - 1, z, "town_block_wall")
    for z0, z1, x, y, h in ((2, 5, 1, 1, 3), (7, 10, 1, 5, 1), (2, 5, 14, 1, 3), (7, 10, 14, 5, 1), (2, 4, 7, 5, 3), (2, 5, 1, 5, 2)): c.fill(x, y, z0, x, y + h - 1, z1, "town_block_wall")
    c.clear(3, 1, 1, 4, 2, 1); c.put(9, 2, 1, None); c.put(10, 2, 1, None)
    # the stair, two flights to a floor against the east wall
    for y in (1, 5):
        c.fill(13, y + 3, 3, 13, y + 3, 6, None); c.stairs(13, y, 6, N, 4, block="weathered_concrete_stairs"); c.put(13, y + 3, 2, FRAME)
    c.fill(12, 9, 3, 12, 9, 6, "catwalk_railing[facing=east]")
    # what the men left: iron, bags, a mixer's worth of sand, blocks on pallets, props under the slab
    c.fill(3, 1, 8, 5, 1, 8, "pipe_large[axis=x]"); c.put(9, 1, 8, "pallet_cargo[facing=west]"); c.fill(10, 1, 3, 11, 1, 3, "town_block_wall"); c.put(10, 2, 3, "town_block_wall"); c.put(3, 1, 3, "crate_stack"); c.put(5, 1, 3, "wood_debris[facing=south]")
    c.back(2, 5, 3, W, "industrial_toolbox"); c.put(9, 5, 9, "sandbag[damaged=false,facing=south,layers=2]"); c.put(10, 5, 9, "sandbag[damaged=true,facing=south,layers=3]"); c.put(3, 5, 8, "town_block_wall"); c.put(4, 5, 8, "town_block_wall"); c.put(4, 6, 8, "town_block_wall"); c.put(6, 5, 3, "cardboard_boxes[facing=west]")
    c.put(9, 5, 3, "mechanical_parts_crate[facing=south]"); c.put(11, 5, 7, "cable_reel[facing=west]"); c.put(4, 9, 4, "hardware_shelf[condition=collapsed,facing=south]"); c.put(3, 9, 9, "crate_stack"); c.put(9, 9, 9, "wood_debris[facing=east]")
    c.put(10, 9, 9, "sandbag[damaged=false,facing=east,layers=3]"); c.put(11, 9, 9, "industrial_shelf[condition=stocked,facing=south]"); c.put(9, 9, 6, "town_block_wall"); c.put(4, 13, 4, "crate_stack"); c.put(3, 13, 8, "town_block_wall"); c.put(4, 13, 8, "town_block_wall")


def scaffold(c, x0, x1, z, floors, gaps=()):
    """Tubes and boards before the front, a deck at each floor; one can go along them and in at every opening."""
    for f in range(floors):
        y = 4 * f
        for x in range(x0, x1 + 1):
            if (f, x) in gaps: continue
            if (x - x0) % 3 == 0 or x == x1:
                for k in (1, 2, 3): c.put(x, y + k, z, "steel_scaffolding")
            c.put(x, y + 4, z, "steel_scaffolding" if (x - x0) % 3 == 0 or x == x1 else "pier_timber_slab[type=top]")


def small(i):
    c = Canvas(16, 16, f"site {i}")
    yard(c, 0, 0, 15, 14, grass=.05, dirt=.25); c.fill(0, 0, 15, 15, 0, 15, "sidewalk_paver")
    frame(c, i); scaffold(c, 1, 14, 12, 2, gaps={(0, 6), (0, 7), (1, 9), (1, 10), (1, 11), (1, 12), (1, 13)} if i else {(1, 2), (1, 3)})
    # a hoarding, its gate gone
    fence(c, 0, 14, 4, 14, 2, "corrugated_sheet[facing=south]"); fence(c, 10, 14, 15, 14, 2, "corrugated_sheet[facing=south]"); c.put(5, 1, 14, "traffic_barrier[facing=south]"); c.put(9, 1, 13, "traffic_barrier[facing=west]"); c.put(4, 1, 13, "sandbag[damaged=false,facing=south,layers=1]")
    c.put(11, 1, 13, "caution_a_frame[facing=south]"); c.put(8, 1, 13, "wood_debris[facing=south]"); c.put(2, 1, 13, "oil_drum")
    return c


def large(i):
    c = Canvas(32, 16, f"site {i}")
    yard(c, 0, 0, 31, 14, grass=.05, dirt=.3); c.fill(0, 0, 15, 31, 0, 15, "sidewalk_paver")
    frame(c, i); scaffold(c, 1, 14, 12, 2, gaps={(1, 6), (1, 7)})
    # the crane: a mast with a ladder in it, a cab, an arm over the street of the site with a load still on it
    m = "gantry_steel_truss"
    c.fill(18, 0, 3, 20, 0, 5, FRAME); c.fill(18, 1, 3, 20, 1, 5, "weathered_concrete_slab[type=bottom]"); c.fill(19, 1, 4, 19, 23, 4, m)
    for y in range(1, 22): c.back(19, y, 5, N, "caged_ladder")
    for dx, dz in ((-1, 0), (1, 0), (0, -1)): c.fill(19 + dx, 1, 4 + dz, 19 + dx, 3, 4 + dz, m)
    c.fill(18, 21, 3, 20, 21, 6, "metal_catwalk[facing=north]"); c.put(19, 21, 5, "caged_ladder[facing=south]"); c.put(19, 21, 4, m)
    c.fill(4, 22, 4, 27, 22, 4, m); c.fill(19, 23, 4, 19, 25, 4, m); c.fill(25, 21, 4, 27, 21, 4, "weathered_concrete"); c.back(20, 22, 6, S, "catwalk_railing"); c.back(18, 22, 6, S, "catwalk_railing"); c.fill(18, 22, 5, 18, 22, 5, "catwalk_railing[facing=east]")
    c.put(20, 22, 5, "crane_seat[facing=west]"); c.put(9, 21, 4, "chain_hoist[facing=south]"); c.fill(8, 19, 4, 10, 19, 4, "pier_piling[axis=x]"); c.note("float", 7, 18, 3, 11, 21, 5); c.note("closed", 1, 13, 4, 7, 15, 4)
    # the site office: two rooms on one another, white tin, steps outside
    c.ring(24, 1, 30, 5, 1, 6, "mall_cladding_ivory"); c.fill(24, 0, 1, 30, 0, 5, FRAME); c.fill(25, 3, 2, 29, 3, 4, "pier_timber_planks"); c.fill(24, 7, 1, 30, 7, 5, "roof_tin_red_slab[type=bottom]")
    c.fill(24, 3, 5, 30, 3, 5, "town_fascia_stripes")
    c.door(25, 1, 5, S, "apartment_door", "left", True); c.window(27, 2, 5, S, 3, 1, "window_sliding", ["whole", "broken", "whole"]); c.window(27, 5, 5, S, 3, 1, "window_sliding", ["broken", "whole", "broken"]); c.window(28, 5, 1, N, 2, 1, "window_sliding", ["whole", "broken"])
    c.stairs(29, 1, 6, W, 3, block="steel_stairs"); c.fill(25, 3, 6, 26, 3, 6, "metal_catwalk[facing=north]"); c.door(25, 4, 5, S, "apartment_door", "left", True)
    c.back(29, 1, 2, E, "tall_locker_bottom"); c.back(29, 2, 2, E, "tall_locker_top"); c.back(29, 1, 3, E, "crew_locker"); c.back(28, 1, 2, N, "crew_locker"); c.fill(28, 1, 4, 29, 1, 4, "folding_table[facing=south]"); c.put(26, 1, 2, "folding_chair[facing=south]")
    c.put(27, 4, 3, "office_desk[facing=south]"); c.put(27, 4, 2, "folding_chair[facing=south]"); c.back(29, 4, 2, E, "customs_file_cabinet"); c.back(29, 4, 3, E, "photocopier"); c.back(26, 4, 2, N, "briefing_board"); c.back(31, 1, 3, W, "ac_outdoor_unit")
    # earth they had dug, iron and pipes, a truck, the hoarding
    mound(c, 18, 9, 3, 3, what=SOIL, top=None); pile(c, 22, 8, 27, 9, 2, "pipe_large[axis=x]"); c.big(26, 1, 11, "kei_truck", E); c.put(23, 1, 11, "pallet_cargo[facing=south]"); c.put(22, 1, 12, "crate_stack"); c.put(24, 1, 11, "oil_drum")
    c.put(29, 1, 8, "field_generator[facing=south,state=broken]"); c.fill(30, 1, 9, 30, 2, 9, "town_block_wall"); c.put(30, 1, 10, "town_block_wall"); c.put(16, 1, 4, "cable_reel[facing=west]"); c.put(16, 1, 5, "mechanical_parts_crate[facing=east]")
    fence(c, 0, 14, 15, 14, 2, "corrugated_sheet[facing=south]", gaps=1); fence(c, 23, 14, 31, 14, 2, "corrugated_sheet[facing=south]", gaps=1); c.put(17, 1, 14, "traffic_barrier[facing=south]"); c.put(21, 1, 13, "traffic_barrier[facing=west]"); c.put(16, 1, 13, "caution_a_frame[facing=south]")
    for x in (16, 22): c.fill(x, 1, 14, x, 3, 14, m)
    return c


def places():
    for n, (make, i, turn) in enumerate(((small, 0, False), (large, 0, False), (small, 1, True), (large, 1, True))):
        c = make(i)
        if turn: c = flip(c)
        p = Place(f"outskirts_site_{n + 1}", lots=(c.w // 16, 1), seed=n, about="an unfinished frame of concrete, scaffold; the larger with a crane and a site office", fronts=False)
        p.paste(c, 0, 0, 0)
        p.marker(*((c.w - 1 - 4, 5, 6) if turn else (4, 5, 6)), chance=.2)
        for y in (1, 5, 9): litter(p, 0, 1, p.w - 1, 11, y=y, much=.05)
        green(p, 0, 0, p.w - 1, 14, much=.35)
        yield p
